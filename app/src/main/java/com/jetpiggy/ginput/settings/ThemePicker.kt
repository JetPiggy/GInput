package com.jetpiggy.ginput.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jetpiggy.ginput.R
import com.jetpiggy.ginput.engine.Candidate
import com.jetpiggy.ginput.engine.Scheme
import com.jetpiggy.ginput.keyboard.ClipboardContent
import com.jetpiggy.ginput.keyboard.CustomBackgroundState
import com.jetpiggy.ginput.keyboard.CustomBackgroundStore
import com.jetpiggy.ginput.keyboard.KeyboardColors
import com.jetpiggy.ginput.keyboard.KeyboardScreen
import com.jetpiggy.ginput.keyboard.NavigationBarSpace
import com.jetpiggy.ginput.keyboard.colors
import com.jetpiggy.ginput.keyboard.keyShadow
import com.jetpiggy.ginput.keyboard.keyboardBackground
import com.jetpiggy.ginput.keyboard.swatchColor
import com.jetpiggy.ginput.typing.FieldKind
import com.jetpiggy.ginput.typing.KeyboardState
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val SampleShape = RoundedCornerShape(12.dp)
private val PreviewShape = RoundedCornerShape(16.dp)
private val MiniKeyCorner = 3.dp
private val ChipShape = RoundedCornerShape(MiniKeyCorner)
private val SwatchShape = RoundedCornerShape(6.dp)
private val SwatchKeyCorner = 1.5.dp
private const val THEME_FADE_MILLIS = 200

/** 主題頁頂部的預覽是真正鍵盤的六成大小；窄的手機再縮小，右邊最少留這麼闊寫主題名稱。 */
private const val THEME_PREVIEW_SCALE = 0.6f
private val ThemeInfoMinWidth = 112.dp
private val ThemeHeaderGap = 16.dp

/** 主題深淺的切換在平板上不拉得太闊。 */
private val ThemeModeMaxWidth = 480.dp

/** 主題頁的樣本：每行最少 3 個，螢幕闊就按最窄的闊度加到最多 6 個。 */
private const val MIN_THEMES_PER_ROW = 3
private const val MAX_THEMES_PER_ROW = 6
private val ThemeSampleMinWidth = 96.dp
private val ThemeGridGap = 12.dp

/** 主題頁左右的邊距；格子的邊距是它減去樣本之間一半的間距，因為每個樣本左右各有一半的間距。 */
private val ThemePageMargin = 16.dp
private val ThemeGridMargin = ThemePageMargin - ThemeGridGap / 2

/** 系列分頁標籤的文字左右各留的位置，和 Material 3 的 Tab 一樣。 */
private val TabTextPadding = 16.dp

/** 鍵盤預覽的候選列：打字打到一半，第一個是記憶字，看得到記憶字的顏色。 */
private val PreviewState = KeyboardState(
    composition = "nei",
    candidates = listOf("你", "妳", "尼", "膩", "餌", "伱").mapIndexed { index, text ->
        Candidate(text, Scheme.Jyutping, codeLength = 3, remembered = index == 0)
    },
)

/**
 * 鍵盤預覽：真正的鍵盤畫面，用現在的主題、鍵盤高度、按鍵標示、數字行和分體鍵盤，改了即時看到。
 * 只供觀看：上面蓋了一層接收觸控的空位，按鍵按不到；預覽跟着設定一起捲動時，在上面拖動仍然可以捲動。
 * 傳入 onPreviewLandscapeChange 時，上方提供「直向／橫向」切換，直拎手機也能即時預覽橫向分體鍵盤與中縫闊度。
 * TalkBack 只讀「鍵盤預覽」。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KeyboardPreview(
    keyboard: KeyboardSettings,
    modifier: Modifier = Modifier,
    previewLandscape: Boolean? = null,
    onPreviewLandscapeChange: ((Boolean) -> Unit)? = null,
    markTopCandidate: Boolean = keyboard.splitSpace != null,
    portraitScale: Float = 1f,
    showHint: Boolean = true,
) {
    val dark = keyboard.themeMode.dark(isSystemInDarkTheme())
    val config = LocalConfiguration.current
    val landscape = previewLandscape ?: (config.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
    // 預覽橫向分體鍵盤時用空閒狀態（composition 為空），手機橫向才看得到頂部「1–5｜工具鍵｜6–0」分體數字列。
    val previewState = if (landscape && keyboard.splitKeyboard) {
        KeyboardState()
    } else {
        PreviewState.copy(markTopCandidate = markTopCandidate)
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onPreviewLandscapeChange != null) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(false to R.string.preview_portrait, true to R.string.preview_landscape)
                    .forEachIndexed { index, (isLand, labelRes) ->
                        SegmentedButton(
                            selected = landscape == isLand,
                            onClick = { onPreviewLandscapeChange(isLand) },
                            shape = SegmentedButtonDefaults.itemShape(index, count = 2),
                            icon = {},
                        ) {
                            Text(stringResource(labelRes), maxLines = 1)
                        }
                    }
            }
        }
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            val landscapeWidth = maxOf(config.screenWidthDp, config.screenHeightDp).dp.coerceAtLeast(LANDSCAPE_PREVIEW_WIDTH)
            val targetWidth = if (landscape) landscapeWidth else maxWidth
            val scale = if (landscape) (maxWidth / targetWidth).coerceAtMost(1f) else portraitScale.coerceIn(0.4f, 1f)
            KeyboardPreviewFrame(
                keyboard = keyboard,
                dark = dark,
                scale = scale,
                shape = PreviewShape,
                modifier = if (scale < 1f && !landscape) Modifier else Modifier.fillMaxWidth(),
                previewState = previewState,
                forceLandscape = previewLandscape,
                virtualWidth = targetWidth,
            )
        }
        if (showHint) {
            Text(
                text = stringResource(R.string.keyboard_preview_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private val LANDSCAPE_PREVIEW_WIDTH = 680.dp

/**
 * 鍵盤預覽的鍵盤：用主題的深色或淺色那組顏色。scale 小於 1 時，按 virtualWidth（真正鍵盤的闊度）畫，
 * 再按比例縮小，佔的位置也跟着縮小。
 */
@Composable
private fun KeyboardPreviewFrame(
    keyboard: KeyboardSettings,
    dark: Boolean,
    scale: Float,
    shape: Shape,
    modifier: Modifier,
    previewState: KeyboardState = PreviewState,
    forceLandscape: Boolean? = null,
    virtualWidth: Dp = LocalConfiguration.current.screenWidthDp.dp,
) {
    val description = stringResource(R.string.keyboard_preview)
    val navigationBar = remember { NavigationBarSpace() }
    Box(
        modifier
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clearAndSetSemantics { contentDescription = description },
    ) {
        Crossfade(
            targetState = Triple(keyboard.theme, dark, forceLandscape),
            animationSpec = tween(THEME_FADE_MILLIS),
            label = "theme",
            modifier = if (scale < 1f) Modifier.scaled(virtualWidth, scale) else Modifier,
        ) { (theme, themeDark, land) ->
            KeyboardScreen(
                state = previewState,
                settings = keyboard.copy(theme = theme, keyPreview = false, keySound = false),
                field = FieldKind.Text,
                emojiCategories = emptyList(),
                recentEmoji = emptyList(),
                clipboard = ClipboardContent(),
                onKey = {},
                navigationBar = navigationBar,
                dark = themeDark,
                forceLandscape = land,
            )
        }
        // 觸控只到這一層（不會傳給下面的按鍵），沒有用掉的拖動交給外面捲動。
        Spacer(
            Modifier
                .matchParentSize()
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
        )
    }
}

/** 按 width 量度內容，再縮小 scale 倍顯示；佔的位置也跟着縮小。 */
private fun Modifier.scaled(width: Dp, scale: Float): Modifier = layout { measurable, _ ->
    val full = width.roundToPx()
    val placeable = measurable.measure(Constraints(minWidth = full, maxWidth = full))
    layout((placeable.width * scale).roundToInt(), (placeable.height * scale).roundToInt()) {
        placeable.placeWithLayer(0, 0) {
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0f, 0f)
        }
    }
}

/** 「鍵盤外觀」頁的主題：目前的主題、深淺和小樣本，按一下打開主題頁。 */
@Composable
internal fun ThemeRow(keyboard: KeyboardSettings, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RowText(
            title = stringResource(R.string.keyboard_theme),
            summary = stringResource(
                R.string.theme_row_summary,
                themeName(keyboard.theme),
                stringResource(if (keyboard.themeMode == ThemeMode.System) R.string.theme_mode_system_summary else keyboard.themeMode.label),
            ),
            modifier = Modifier.weight(1f),
        )
        ThemeSwatch(keyboard)
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 主題頁的內容：主題按系列分段，每段一個標題，下面是小鍵盤樣本，按一下就套用。樣本用 dark 那組顏色，和鍵盤一樣。
 * 選中「自訂相片」時在品牌系列下方展開選相、鍵帽顏色與不透明度控制。
 * header 不是 null 的話（矮的螢幕）放在最頂，跟着一起捲動。
 */
@Composable
internal fun ThemeGrid(
    state: LazyGridState,
    keyboard: KeyboardSettings,
    dark: Boolean,
    onChange: ((KeyboardSettings) -> KeyboardSettings) -> Unit,
    header: (@Composable () -> Unit)?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { CustomBackgroundStore.get(context) }
    val photo by store.state.collectAsState()
    val failedText = stringResource(R.string.custom_photo_failed)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            if (!store.importUri(uri)) Toast.makeText(context, failedText, Toast.LENGTH_LONG).show()
        }
    }
    val launchPicker = {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val columns = ((screenWidth - ThemePageMargin * 2 + ThemeGridGap) / (ThemeSampleMinWidth + ThemeGridGap)).toInt()
        .coerceIn(MIN_THEMES_PER_ROW, MAX_THEMES_PER_ROW)
    val showCustomControls = keyboard.theme == KeyboardTheme.CustomPhoto
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = state,
        modifier = Modifier
            .fillMaxSize()
            .selectableGroup(),
        contentPadding = PaddingValues(start = ThemeGridMargin, end = ThemeGridMargin, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (header != null) {
            item(key = "header", span = { GridItemSpan(maxLineSpan) }) { header() }
        }
        for (series in ThemeSeries.entries) {
            item(key = series, span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = seriesName(series),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(start = ThemeGridGap / 2, end = ThemeGridGap / 2, top = 8.dp)
                        .semantics { heading() },
                )
            }
            items(KeyboardTheme.entries.filter { it.series == series }, key = { it }) { theme ->
                val colors = if (theme == KeyboardTheme.CustomPhoto) {
                    keyboard.copy(theme = theme).colors(dark, photo)
                } else {
                    theme.colors(dark)
                }
                ThemeOption(theme, colors, selected = theme == keyboard.theme) {
                    onChange { it.copy(theme = theme) }
                    if (theme == KeyboardTheme.CustomPhoto && !photo.hasPhoto) launchPicker()
                }
            }
            if (series == ThemeSeries.Brand && showCustomControls) {
                item(key = "custom_photo_controls", span = { GridItemSpan(maxLineSpan) }) {
                    SettingsGroup(horizontalPadding = ThemeGridGap / 2) {
                        CustomPhotoControls(
                            keyboard = keyboard,
                            dark = dark,
                            photo = photo,
                            onPickPhoto = launchPicker,
                            onClearPhoto = { scope.launch { store.clear() } },
                            onChange = onChange,
                        )
                    }
                }
            }
        }
    }
}

/** 自訂相片主題的設定列：選擇／更換／清除相片、8 款鍵帽顏色圓點、以及 50%–95% 鍵帽不透明度滑桿。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CustomPhotoControls(
    keyboard: KeyboardSettings,
    dark: Boolean,
    photo: CustomBackgroundState,
    onPickPhoto: () -> Unit,
    onClearPhoto: () -> Unit,
    onChange: ((KeyboardSettings) -> KeyboardSettings) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RowText(
                title = stringResource(R.string.custom_photo_title),
                summary = stringResource(if (photo.hasPhoto) R.string.custom_photo_summary else R.string.custom_photo_empty_summary),
                modifier = Modifier.weight(1f),
            )
            Column(horizontalAlignment = Alignment.End) {
                FilledTonalButton(onClick = onPickPhoto) {
                    Text(stringResource(if (photo.hasPhoto) R.string.custom_photo_change else R.string.custom_photo_pick))
                }
                if (photo.hasPhoto) {
                    TextButton(onClick = onClearPhoto) {
                        Text(stringResource(R.string.custom_photo_clear))
                    }
                }
            }
        }
        GroupDivider()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.custom_keycap_color), style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = customKeycapColorName(keyboard.customKeycapColor),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (option in CustomKeycapColor.entries) {
                    KeycapColorSwatch(
                        option = option,
                        dark = dark,
                        selected = keyboard.customKeycapColor == option,
                        onSelect = { onChange { it.copy(customKeycapColor = option) } },
                    )
                }
            }
        }
        GroupDivider()
        val steps = ((CustomKeycapOpacity.MAX - CustomKeycapOpacity.MIN) / CustomKeycapOpacity.STEP) - 1
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.custom_keycap_opacity), style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = stringResource(R.string.height_percent, keyboard.customKeycapOpacity),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Slider(
                value = keyboard.customKeycapOpacity.toFloat(),
                onValueChange = { raw ->
                    val snapped = CustomKeycapOpacity.nearest(raw)
                    if (snapped != keyboard.customKeycapOpacity) {
                        onChange { it.copy(customKeycapOpacity = snapped) }
                    }
                },
                valueRange = CustomKeycapOpacity.MIN.toFloat()..CustomKeycapOpacity.MAX.toFloat(),
                steps = steps,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun KeycapColorSwatch(
    option: CustomKeycapColor,
    dark: Boolean,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val label = customKeycapColorName(option)
    val fill = option.swatchColor(dark)
    val ringColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val checkTint = if (option == CustomKeycapColor.Charcoal || (option == CustomKeycapColor.Auto && dark)) {
        Color.White
    } else if (fill.luminance() > 0.45f) {
        Color(0xFF161616)
    } else {
        Color.White
    }
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .border(if (selected) 2.5.dp else 1.dp, ringColor, CircleShape)
            .padding(if (selected) 3.dp else 1.dp)
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (option == CustomKeycapColor.Auto) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(Color(0xFFFFFFFF))
                drawPath(
                    path = Path().apply {
                        moveTo(size.width, 0f)
                        lineTo(size.width, size.height)
                        lineTo(0f, size.height)
                        close()
                    },
                    color = Color(0xFF232730),
                )
            }
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(fill, CircleShape),
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = if (option == CustomKeycapColor.Auto) MaterialTheme.colorScheme.primary else checkTint,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
internal fun customKeycapColorName(color: CustomKeycapColor): String = stringResource(
    when (color) {
        CustomKeycapColor.Auto -> R.string.custom_keycap_color_auto
        CustomKeycapColor.White -> R.string.custom_keycap_color_white
        CustomKeycapColor.Charcoal -> R.string.custom_keycap_color_charcoal
        CustomKeycapColor.PiggyPink -> R.string.custom_keycap_color_pink
        CustomKeycapColor.SkyBlue -> R.string.custom_keycap_color_sky
        CustomKeycapColor.MintTeal -> R.string.custom_keycap_color_teal
        CustomKeycapColor.MilkTea -> R.string.custom_keycap_color_milk_tea
        CustomKeycapColor.Lavender -> R.string.custom_keycap_color_lavender
    },
)

/** 主題頁格子裏每個系列標題的位置；header 在最頂或品牌系列下方展開了自訂相片設定時，後面的系列相應後移。 */
internal fun seriesIndex(series: ThemeSeries, header: Boolean, extraAfterBrand: Boolean = false): Int =
    (if (header) 1 else 0) +
        (if (extraAfterBrand && series.ordinal > ThemeSeries.Brand.ordinal) 1 else 0) +
        ThemeSeries.entries.takeWhile { it != series }
            .sumOf { previous -> 1 + KeyboardTheme.entries.count { it.series == previous } }

/** 格子裏第 index 個項目屬於哪個系列；header 算作第一個系列。 */
private fun seriesAt(index: Int, header: Boolean, extraAfterBrand: Boolean = false): ThemeSeries =
    ThemeSeries.entries.lastOrNull { seriesIndex(it, header, extraAfterBrand) <= index } ?: ThemeSeries.entries.first()

/**
 * 系列的分頁標籤：按一下捲到該段；捲動時跟着目前看到的系列，捲到最底就是最後一個系列。
 * 全部標籤平均分闊度放得下就這樣放，否則（例如英文）可以橫向捲動。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SeriesTabs(state: LazyGridState, header: Boolean, extraAfterBrand: Boolean = false) {
    val scope = rememberCoroutineScope()
    // 按了標籤之後，捲到底也可能捲不到那一段的標題：手指再拖動之前，標籤停在按了的那個。
    var tapped by remember { mutableStateOf<ThemeSeries?>(null) }
    LaunchedEffect(state) {
        state.interactionSource.interactions.collect { if (it is DragInteraction.Start) tapped = null }
    }
    val visible by remember(state, header, extraAfterBrand) {
        derivedStateOf {
            if (!state.canScrollForward && state.firstVisibleItemIndex > 0) return@derivedStateOf ThemeSeries.entries.last()
            // 頂部那一格大半已經捲走（例如只剩名稱），就看下一格。
            val layout = state.layoutInfo
            val first = layout.visibleItemsInfo
                .firstOrNull { it.offset.y + it.size.height / 2 >= layout.viewportStartOffset }?.index
                ?: state.firstVisibleItemIndex
            seriesAt(first, header, extraAfterBrand)
        }
    }
    val current = tapped ?: visible
    val names = ThemeSeries.entries.map { seriesName(it) }
    val tabs = @Composable {
        ThemeSeries.entries.forEachIndexed { index, series ->
            Tab(
                selected = series == current,
                onClick = {
                    tapped = series
                    scope.launch {
                        state.animateScrollToItem(if (series.ordinal == 0) 0 else seriesIndex(series, header, extraAfterBrand))
                    }
                },
                text = { Text(names[index], maxLines = 1) },
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.titleSmall
    val padding = with(LocalDensity.current) { (TabTextPadding * 2).roundToPx() }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widest = names.maxOf { measurer.measure(it, style).size.width }
        if ((widest + padding) * names.size <= constraints.maxWidth) {
            PrimaryTabRow(selectedTabIndex = current.ordinal, tabs = tabs)
        } else {
            PrimaryScrollableTabRow(selectedTabIndex = current.ordinal, edgePadding = ThemePageMargin, tabs = tabs)
        }
    }
}

/**
 * 主題頁頂部：縮小的鍵盤預覽，右邊是目前的主題和「直向／橫向」切換；下面是「跟隨系統／淺色／深色」，
 * 這是鍵盤真正的設定，預覽和樣本跟着它。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ThemeHeader(
    keyboard: KeyboardSettings,
    previewLandscape: Boolean,
    onPreviewLandscapeChange: (Boolean) -> Unit,
    onModeChange: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val config = LocalConfiguration.current
    val screenWidth = config.screenWidthDp.dp
    val previewBoxWidth = minOf(
        screenWidth * THEME_PREVIEW_SCALE,
        (screenWidth - ThemePageMargin * 2 - ThemeHeaderGap - ThemeInfoMinWidth).coerceAtLeast(120.dp),
    )
    val virtualWidth = if (previewLandscape) {
        maxOf(config.screenWidthDp, config.screenHeightDp).dp.coerceAtLeast(LANDSCAPE_PREVIEW_WIDTH)
    } else {
        screenWidth
    }
    val scale = (previewBoxWidth / virtualWidth).coerceAtMost(1f)
    val gap = with(LocalDensity.current) { ThemeHeaderGap.roundToPx() }
    val dark = keyboard.themeMode.dark(isSystemInDarkTheme())
    val previewState = if (previewLandscape && keyboard.splitKeyboard) KeyboardState() else PreviewState
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Layout(
            content = {
                KeyboardPreviewFrame(
                    keyboard = keyboard,
                    dark = dark,
                    scale = scale,
                    shape = SampleShape,
                    modifier = Modifier,
                    previewState = previewState,
                    forceLandscape = previewLandscape,
                    virtualWidth = virtualWidth,
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.theme_current),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(themeName(keyboard.theme), style = MaterialTheme.typography.titleLarge, maxLines = 2)
                    Text(
                        text = stringResource(R.string.theme_series_label, seriesName(keyboard.theme.series)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        ) { measurables, constraints ->
            val preview = measurables[0].measure(Constraints())
            val infoWidth = (constraints.maxWidth - preview.width - gap).coerceAtLeast(0)
            val info = measurables[1].measure(Constraints(minWidth = infoWidth, maxWidth = infoWidth))
            val height = maxOf(preview.height, info.height)
            // 主題名稱對着預覽的中間。
            layout(constraints.maxWidth, height) {
                preview.placeRelative(0, (height - preview.height) / 2)
                info.placeRelative(preview.width + gap, (height - info.height) / 2)
            }
        }
        SingleChoiceSegmentedButtonRow(Modifier.widthIn(max = ThemeModeMaxWidth).fillMaxWidth()) {
            listOf(false to R.string.preview_portrait, true to R.string.preview_landscape)
                .forEachIndexed { index, (isLand, labelRes) ->
                    SegmentedButton(
                        selected = previewLandscape == isLand,
                        onClick = { onPreviewLandscapeChange(isLand) },
                        shape = SegmentedButtonDefaults.itemShape(index, count = 2),
                        icon = {},
                    ) {
                        Text(stringResource(labelRes), maxLines = 1)
                    }
                }
        }
        ThemeModeButtons(keyboard.themeMode, onModeChange, Modifier.widthIn(max = ThemeModeMaxWidth).fillMaxWidth())
    }
}

/** 主題用淺色還是深色：跟隨系統、淺色、深色三格。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ThemeModeButtons(mode: ThemeMode, onModeChange: (ThemeMode) -> Unit, modifier: Modifier) {
    SingleChoiceSegmentedButtonRow(modifier) {
        ThemeMode.entries.forEachIndexed { index, value ->
            SegmentedButton(
                selected = mode == value,
                onClick = { onModeChange(value) },
                shape = SegmentedButtonDefaults.itemShape(index, count = ThemeMode.entries.size),
                icon = {},
            ) {
                Text(stringResource(value.label), maxLines = 1)
            }
        }
    }
}

/** 主題深淺的名稱，例如「跟隨系統」。 */
@get:StringRes
internal val ThemeMode.label: Int
    get() = when (this) {
        ThemeMode.System -> R.string.theme_mode_system
        ThemeMode.Light -> R.string.theme_mode_light
        ThemeMode.Dark -> R.string.theme_mode_dark
    }

/** 一個主題的樣本：小鍵盤下面寫名稱；選中的有粗邊框和剔號。 */
@Composable
internal fun ThemeOption(
    theme: KeyboardTheme,
    colors: KeyboardColors,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .padding(horizontal = ThemeGridGap / 2)
            .clip(SampleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box {
            MiniKeyboard(
                colors = colors,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = SampleShape,
                    ),
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(20.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                        .padding(3.dp),
                )
            }
        }
        Text(
            text = themeName(theme),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.Medium else null,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 小鍵盤樣本：候選列的記憶字和候選字，下面三行按鍵。Shift 用大寫鎖定的顏色，看得出主題的強調色。 */
@Composable
private fun MiniKeyboard(colors: KeyboardColors, modifier: Modifier) {
    Column(
        modifier = modifier
            .clip(SampleShape)
            .keyboardBackground(colors)
            .padding(6.dp)
            // 樣本只是圖案；TalkBack 讀主題名稱就夠。
            .clearAndSetSemantics {},
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "後",
                color = colors.remembered,
                fontSize = 12.sp,
                maxLines = 1,
                modifier = Modifier
                    .clip(ChipShape)
                    .background(colors.rememberedChip)
                    .padding(horizontal = 3.dp),
            )
            Text("段", color = colors.label, fontSize = 12.sp, maxLines = 1)
            Text("般", color = colors.label, fontSize = 12.sp, maxLines = 1)
        }
        MiniRow {
            repeat(5) { MiniKey(colors.key, colors) }
        }
        MiniRow {
            MiniKey(colors.accent, colors, weight = 1.5f)
            repeat(3) { MiniKey(colors.key, colors) }
            MiniKey(colors.functionKey, colors, weight = 1.5f)
        }
        MiniRow {
            MiniKey(colors.emojiKeyColor ?: colors.functionKey, colors, weight = 1.5f)
            MiniKey(colors.spaceKeyColor ?: colors.key, colors, weight = 3f)
            MiniKey(colors.enterKeyColor ?: colors.functionKey, colors, weight = 1.5f)
        }
    }
}

/** 設定主頁「鍵盤外觀」和「鍵盤外觀」頁主題旁邊的小樣本：只有三行按鍵，看得出主題的顏色。只是圖案，TalkBack 不讀。 */
@Composable
internal fun ThemeSwatch(keyboard: KeyboardSettings) {
    val context = LocalContext.current
    val photo by remember(context) { CustomBackgroundStore.get(context).state }.collectAsState()
    val colors = keyboard.colors(keyboard.themeMode.dark(isSystemInDarkTheme()), photo)
    Column(
        modifier = Modifier
            .width(48.dp)
            .clip(SwatchShape)
            .keyboardBackground(colors)
            .padding(4.dp)
            .clearAndSetSemantics {},
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        MiniRow(height = 6.dp, gap = 2.dp) {
            repeat(5) { MiniKey(colors.key, colors, corner = SwatchKeyCorner) }
        }
        MiniRow(height = 6.dp, gap = 2.dp) {
            MiniKey(colors.accent, colors, weight = 1.5f, corner = SwatchKeyCorner)
            repeat(3) { MiniKey(colors.key, colors, corner = SwatchKeyCorner) }
            MiniKey(colors.functionKey, colors, weight = 1.5f, corner = SwatchKeyCorner)
        }
        MiniRow(height = 6.dp, gap = 2.dp) {
            MiniKey(colors.emojiKeyColor ?: colors.functionKey, colors, weight = 1.5f, corner = SwatchKeyCorner)
            MiniKey(colors.spaceKeyColor ?: colors.key, colors, weight = 3f, corner = SwatchKeyCorner)
            MiniKey(colors.enterKeyColor ?: colors.functionKey, colors, weight = 1.5f, corner = SwatchKeyCorner)
        }
    }
}

@Composable
private fun MiniRow(height: Dp = 12.dp, gap: Dp = 3.dp, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(height),
        horizontalArrangement = Arrangement.spacedBy(gap),
        content = content,
    )
}

/** 一粒小按鍵，連底部陰影與品牌主題外框，和真正的按鍵一樣。 */
@Composable
private fun RowScope.MiniKey(color: Color, colors: KeyboardColors, weight: Float = 1f, corner: Dp = MiniKeyCorner) {
    val shape = RoundedCornerShape(corner)
    Spacer(
        Modifier
            .weight(weight)
            .fillMaxHeight()
            .keyShadow(colors.keyShadow, corner)
            .background(color, shape)
            .then(
                if (colors.keyBorder != null && colors.keyBorderWidth > 0.dp) {
                    Modifier.border(0.6.dp, colors.keyBorder, shape)
                } else {
                    Modifier
                },
            ),
    )
}

@Composable
internal fun themeName(theme: KeyboardTheme): String = stringResource(
    when (theme) {
        KeyboardTheme.JetPiggySticker -> R.string.theme_jetpiggy_sticker
        KeyboardTheme.JetPiggyCloudSea -> R.string.theme_jetpiggy_cloud_sea
        KeyboardTheme.CustomPhoto -> R.string.theme_custom_photo
        KeyboardTheme.Default -> R.string.theme_default
        KeyboardTheme.MilkTea -> R.string.theme_milk_tea
        KeyboardTheme.Tram -> R.string.theme_tram
        KeyboardTheme.Harbour -> R.string.theme_harbour
        KeyboardTheme.Sakura -> R.string.theme_sakura
        KeyboardTheme.Neon -> R.string.theme_neon
        KeyboardTheme.Sunset -> R.string.theme_sunset
        KeyboardTheme.Aurora -> R.string.theme_aurora
        KeyboardTheme.SeaSalt -> R.string.theme_sea_salt
        KeyboardTheme.Holo -> R.string.theme_holo
        KeyboardTheme.RedWhiteBlue -> R.string.theme_red_white_blue
        KeyboardTheme.ChaChaanTeng -> R.string.theme_cha_chaan_teng
        KeyboardTheme.TempleStreet -> R.string.theme_temple_street
        KeyboardTheme.TaiO -> R.string.theme_tai_o
        KeyboardTheme.Taro -> R.string.theme_taro
        KeyboardTheme.Matcha -> R.string.theme_matcha
        KeyboardTheme.MangoSago -> R.string.theme_mango_sago
        KeyboardTheme.BlackSesame -> R.string.theme_black_sesame
        KeyboardTheme.DeepSea -> R.string.theme_deep_sea
        KeyboardTheme.Maple -> R.string.theme_maple
        KeyboardTheme.FirstSnow -> R.string.theme_first_snow
        KeyboardTheme.Beach -> R.string.theme_beach
        KeyboardTheme.HighContrast -> R.string.theme_high_contrast
        KeyboardTheme.Ink -> R.string.theme_ink
        KeyboardTheme.Retro -> R.string.theme_retro
        KeyboardTheme.Morandi -> R.string.theme_morandi
    },
)

@Composable
private fun seriesName(series: ThemeSeries): String = stringResource(
    when (series) {
        ThemeSeries.Brand -> R.string.theme_series_brand
        ThemeSeries.Classic -> R.string.theme_series_classic
        ThemeSeries.Gradient -> R.string.theme_series_gradient
        ThemeSeries.HongKong -> R.string.theme_series_hong_kong
        ThemeSeries.Dessert -> R.string.theme_series_dessert
        ThemeSeries.Nature -> R.string.theme_series_nature
        ThemeSeries.Style -> R.string.theme_series_style
    },
)
