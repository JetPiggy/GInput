package com.jetpiggy.ginput.keyboard

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jetpiggy.ginput.R
import com.jetpiggy.ginput.clipboard.ClipContent
import com.jetpiggy.ginput.clipboard.ClipImage
import com.jetpiggy.ginput.clipboard.ImageRef
import com.jetpiggy.ginput.clipboard.ImageSource
import com.jetpiggy.ginput.clipboard.ImageThumbnail
import com.jetpiggy.ginput.settings.ClipboardRetention
import com.jetpiggy.ginput.settings.label
import java.io.File

/**
 * 剪貼簿面板的內容。historyEnabled 是剪貼簿歷史的設定，關了的話面板說明怎樣開啟；retention 是保留多久，
 * 剪貼簿歷史是空的時候寫出來。images 是常用圖片的檔名；imageTypes 是文字框接受的圖片類型
 * （EditorInfo 的 content MIME types），不接受的圖片變灰。
 */
data class ClipboardContent(
    val history: List<ClipContent> = emptyList(),
    val historyEnabled: Boolean = true,
    val phrases: List<String> = emptyList(),
    val images: List<String> = emptyList(),
    val retention: ClipboardRetention = ClipboardRetention.Hour,
    val imageTypes: List<String> = emptyList(),
) {
    fun accepts(name: String): Boolean = ClipImage.accepts(name, imageTypes)
}

internal enum class ClipboardTab { History, Phrases, Images }

/** 剪貼簿歷史裏圖片縮圖最長的一邊。 */
private val HistoryThumbnail = 96.dp

/** 常用圖片格子每格最少的闊度。 */
private val ImageCell = 84.dp

/** 文字框不接受的圖片的透明度。 */
private const val DisabledAlpha = 0.35f

/**
 * 剪貼簿面板：取代按鍵區，高度相同（keyArea）。最頂一行是複製、貼上和全選；中間是剪貼簿歷史、常用短語或常用圖片；
 * 最底一行是返回鍵（回到字母頁）、三個分頁（常用短語和常用圖片分頁另有「管理」）和 Delete。
 * 文字每項最多顯示兩行，圖片顯示縮圖。按一項就寫入；文字框不接受的圖片，按了只在候選列提示。長按交給 onPrompt。
 */
@Composable
internal fun ClipboardPanel(
    content: ClipboardContent,
    keyArea: Dp,
    colors: KeyboardColors,
    onKey: (KeyAction) -> Unit,
    onPrompt: (BarPrompt) -> Unit,
    onBackToLetters: () -> Unit,
) {
    val dimensions = LocalKeyboardDimensions.current
    val context = LocalContext.current
    // 未選分頁時：剪貼簿歷史是空的，就先看常用短語。
    var selected by remember { mutableStateOf<ClipboardTab?>(null) }
    val tab = selected ?: if (content.history.isEmpty() && content.phrases.isNotEmpty()) ClipboardTab.Phrases else ClipboardTab.History
    val empty = when (tab) {
        ClipboardTab.History -> content.history.isEmpty()
        ClipboardTab.Phrases -> content.phrases.isEmpty()
        ClipboardTab.Images -> content.images.isEmpty()
    }
    val itemActions = stringResource(R.string.clipboard_item_actions)
    val imageActions = stringResource(R.string.clipboard_image_actions)
    val delete = stringResource(R.string.clipboard_delete)

    // 按一張圖片：文字框接受就寫入，否則在候選列提示，留在面板。
    val writeImage = { image: ImageRef ->
        if (content.accepts(image.name)) onKey(KeyAction.WriteImage(image)) else onPrompt(BarPrompt.ImageNotAccepted)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(dimensions.barHeight),
    ) {
        val edits = listOf(
            ToolbarItem(R.drawable.ic_content_copy, stringResource(R.string.clipboard_copy)) { onKey(KeyAction.Copy) },
            ToolbarItem(R.drawable.ic_content_paste_go, stringResource(R.string.clipboard_paste)) { onKey(KeyAction.Paste) },
            ToolbarItem(R.drawable.ic_select_all, stringResource(R.string.clipboard_select_all)) { onKey(KeyAction.SelectAll) },
        )
        edits.forEach { ToolbarButton(it, showLabel = true, colors = colors, weight = 1f) }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(keyArea - dimensions.rowHeight - dimensions.barHeight),
    ) {
        if (empty) {
            Text(
                text = when {
                    tab == ClipboardTab.Phrases -> stringResource(R.string.clipboard_phrases_empty)
                    tab == ClipboardTab.Images -> stringResource(R.string.clipboard_images_empty)
                    !content.historyEnabled -> stringResource(R.string.clipboard_history_off)
                    content.retention.millis == null -> stringResource(R.string.clipboard_history_empty_unlimited)
                    else -> stringResource(R.string.clipboard_history_empty, stringResource(content.retention.label))
                },
                color = colors.secondaryLabel,
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp),
            )
        } else {
            key(tab) {
                when (tab) {
                    ClipboardTab.History -> LazyColumn(Modifier.fillMaxSize()) {
                        items(content.history) { item ->
                            when (item) {
                                is ClipContent.Text -> TextItem(
                                    text = item.text,
                                    colors = colors,
                                    longPressLabel = itemActions,
                                    onTap = { onKey(KeyAction.WriteClipboardItem(item.text)) },
                                    onLongPress = { onPrompt(BarPrompt.ClipboardItem(item.text)) },
                                )
                                is ClipContent.Image -> {
                                    val image = ImageRef(ImageSource.Clipboard, item.name)
                                    ImageItem(
                                        file = image.file(context),
                                        name = item.name,
                                        accepted = content.accepts(item.name),
                                        colors = colors,
                                        longPressLabel = imageActions,
                                        onTap = { writeImage(image) },
                                        onLongPress = { onPrompt(BarPrompt.ClipboardImage(item.name)) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp, vertical = 2.dp),
                                    ) { file, alpha ->
                                        Box(
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(8.dp),
                                        ) {
                                            ImageThumbnail(file, HistoryThumbnail, alpha = alpha)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    ClipboardTab.Phrases -> LazyColumn(Modifier.fillMaxSize()) {
                        items(content.phrases) { text ->
                            TextItem(
                                text = text,
                                colors = colors,
                                longPressLabel = delete,
                                onTap = { onKey(KeyAction.WritePhrase(text)) },
                                onLongPress = { onPrompt(BarPrompt.Phrase(text)) },
                            )
                        }
                    }
                    ClipboardTab.Images -> LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = ImageCell),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(content.images) { name ->
                            val image = ImageRef(ImageSource.Saved, name)
                            ImageItem(
                                file = image.file(context),
                                name = name,
                                accepted = content.accepts(name),
                                colors = colors,
                                longPressLabel = delete,
                                onTap = { writeImage(image) },
                                onLongPress = { onPrompt(BarPrompt.SavedImage(name)) },
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .padding(3.dp),
                            ) { file, alpha ->
                                ImageThumbnail(
                                    file = file,
                                    maxSize = ImageCell * 2,
                                    alpha = alpha,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(4.dp),
                                    placeholder = Modifier,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    KeyRow(bottom = true) {
        BackToLettersKey(colors, onBackToLetters)
        Row(
            modifier = Modifier
                .weight(7f)
                .fillMaxHeight(),
        ) {
            PanelTab(stringResource(R.string.clipboard_tab_history), tab == ClipboardTab.History, colors) {
                selected = ClipboardTab.History
            }
            PanelTab(stringResource(R.string.clipboard_tab_phrases), tab == ClipboardTab.Phrases, colors) {
                selected = ClipboardTab.Phrases
            }
            PanelTab(stringResource(R.string.clipboard_tab_images), tab == ClipboardTab.Images, colors) {
                selected = ClipboardTab.Images
            }
            if (tab == ClipboardTab.History) {
                Box(Modifier.weight(1f))
            } else {
                val manage = stringResource(R.string.clipboard_manage)
                PressableBox(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(vertical = 5.dp, horizontal = 2.dp),
                    color = Color.Transparent,
                    pressedColor = colors.pressedKey,
                    description = manage,
                    onTap = { onKey(if (tab == ClipboardTab.Phrases) KeyAction.ManagePhrases else KeyAction.ManageImages) },
                ) {
                    Text(text = manage, color = colors.secondaryLabel, fontSize = 15.sp, maxLines = 1)
                }
            }
        }
        DeleteKey(colors, weight = 1.5f, onKey = onKey)
    }
}

/** 剪貼簿歷史或常用短語的一段文字，最多顯示兩行。 */
@Composable
private fun TextItem(text: String, colors: KeyboardColors, longPressLabel: String, onTap: () -> Unit, onLongPress: () -> Unit) {
    PressableBox(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .keyShadow(colors.keyShadow),
        color = colors.key,
        pressedColor = colors.pressedKey,
        description = text,
        onTap = onTap,
        onLongPress = onLongPress,
        longPressLabel = longPressLabel,
    ) {
        Text(
            text = text,
            color = colors.label,
            fontSize = 16.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

/**
 * 一張圖片。文字框不接受的變灰，TalkBack 另外讀出「不能貼在這裏」。GIF 在角落標示。
 * thumbnail 畫縮圖，第二個參數是透明度。
 */
@Composable
private fun ImageItem(
    file: File,
    name: String,
    accepted: Boolean,
    colors: KeyboardColors,
    longPressLabel: String,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier,
    thumbnail: @Composable BoxScope.(File, Float) -> Unit,
) {
    val gif = ClipImage.isGif(name)
    val alpha = if (accepted) 1f else DisabledAlpha
    PressableBox(
        modifier = modifier.keyShadow(colors.keyShadow),
        color = colors.key,
        pressedColor = colors.pressedKey,
        description = stringResource(if (gif) R.string.clipboard_gif else R.string.clipboard_image),
        stateDescription = if (accepted) null else stringResource(R.string.clipboard_image_not_here),
        onTap = onTap,
        onLongPress = onLongPress,
        longPressLabel = longPressLabel,
    ) {
        thumbnail(file, alpha)
        if (gif) {
            Text(
                text = "GIF",
                color = colors.secondaryLabel.copy(alpha = colors.secondaryLabel.alpha * alpha),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(horizontal = 6.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun RowScope.PanelTab(
    name: String,
    selected: Boolean,
    colors: KeyboardColors,
    onTap: () -> Unit,
) {
    PressableBox(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .padding(vertical = 5.dp, horizontal = 2.dp),
        color = if (selected) colors.functionKey else Color.Transparent,
        pressedColor = colors.pressedKey,
        description = name,
        stateDescription = if (selected) stringResource(R.string.state_selected) else null,
        onTap = onTap,
    ) {
        Text(text = name, color = colors.label, fontSize = 15.sp, maxLines = 1)
    }
}
