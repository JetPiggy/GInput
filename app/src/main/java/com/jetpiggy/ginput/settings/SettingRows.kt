package com.jetpiggy.ginput.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jetpiggy.ginput.R
import com.jetpiggy.ginput.typing.SpaceMode

private val GroupShape = RoundedCornerShape(16.dp)

@Composable
internal fun SectionTitle(text: String, topPadding: Dp = 20.dp) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 20.dp, end = 20.dp, top = topPadding, bottom = 8.dp)
            .semantics { heading() },
    )
}

/** 設定子頁的圓角分組卡片：和設定主頁一致的淺底圓角外觀，把同類選項清楚包成一組。 */
@Composable
internal fun SettingsGroup(
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = GroupShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding),
    ) {
        Column(content = content)
    }
}

/** 分組卡片內每項之間的細分隔線。 */
@Composable
internal fun GroupDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
    )
}

@Composable
internal fun RowText(title: String, summary: String?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    // 不能用的設定照 Material 的做法灰掉：文字用 38% 不透明度。
    val disabled = MaterialTheme.colorScheme.onSurface.copy(alpha = DISABLED_ALPHA)
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = if (enabled) Color.Unspecified else disabled)
        if (summary != null) {
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else disabled,
            )
        }
    }
}

private const val DISABLED_ALPHA = 0.38f

@Composable
/** 開關；enabled 為 false 時灰掉，按了也不會變。有 disabledSummary 時會在說明最前標明原因。 */
internal fun SwitchRow(
    title: String,
    summary: String?,
    checked: Boolean,
    enabled: Boolean = true,
    disabledSummary: String? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    val shownSummary = when {
        !enabled && disabledSummary != null && summary != null -> "$disabledSummary\n$summary"
        !enabled && disabledSummary != null -> disabledSummary
        else -> summary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(title, shownSummary, Modifier.weight(1f), enabled)
        Switch(checked = checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.padding(start = 16.dp))
    }
}

/** 一行文字；有 onClick 才可以按並預設在右邊顯示 › 箭咀，純說明文字則沒有箭咀。 */
@Composable
internal fun ActionRow(
    title: String,
    summary: String?,
    enabled: Boolean = true,
    showArrow: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val clickable = onClick != null && enabled
    val disabled = MaterialTheme.colorScheme.onSurface.copy(alpha = DISABLED_ALPHA)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (clickable) Modifier.clickable(onClick = onClick!!) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(title, summary, Modifier.weight(1f), enabled)
        if (onClick != null && showArrow) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else disabled,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

/** 顯示目前的選擇；按下後在對話框裏選。enabled 為 false 時灰掉並顯示 disabledSummary。 */
@Composable
internal fun <T> ChoiceRow(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    enabled: Boolean = true,
    summary: String? = null,
    disabledSummary: String? = null,
    optionDescriptions: Map<T, String> = emptyMap(),
    optionPreview: (@Composable (T) -> Unit)? = null,
    onSelect: (T) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == selected }?.second
    val shownSummary = when {
        !enabled && disabledSummary != null -> disabledSummary
        summary != null -> summary
        else -> selectedLabel
    }
    ActionRow(
        title = title,
        summary = shownSummary,
        enabled = enabled,
        onClick = { if (enabled) open = true },
    )
    if (!open || !enabled) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = {
            Column(Modifier.selectableGroup()) {
                for ((value, label) in options) {
                    val desc = optionDescriptions[value]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = value == selected,
                                role = Role.RadioButton,
                                onClick = {
                                    onSelect(value)
                                    open = false
                                },
                            )
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        RadioButton(
                            selected = value == selected,
                            onClick = null,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        Column(
                            modifier = Modifier.padding(start = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                            if (desc != null) {
                                Text(
                                    text = desc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (optionPreview != null) {
                                optionPreview(value)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { open = false }) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/** 空白鍵模式的迷你鍵帽示意圖，用於設定對話框和首次設定導航，一眼看明三種模式分別。 */
@Composable
internal fun SpaceModeGraphic(mode: SpaceMode, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(6.dp)
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val bgColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = modifier
            .padding(top = 2.dp)
            .width(164.dp)
            .height(26.dp)
            .clip(shape)
            .background(bgColor)
            .border(1.dp, borderColor, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (mode) {
            SpaceMode.WriteEnglish -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("hi  →  hi␣", fontSize = 11.sp, color = textColor)
            }
            SpaceMode.SelectChinese -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("hi  →  我", fontSize = 11.sp, color = textColor)
            }
            SpaceMode.Split -> {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.key_space_label_chinese) + " · 我", fontSize = 11.sp, color = textColor)
                }
                Box(
                    Modifier
                        .width(1.dp)
                        .height(14.dp)
                        .background(borderColor),
                )
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.key_space_label_english) + " · hi␣", fontSize = 11.sp, color = textColor)
                }
            }
        }
    }
}

/** 設定頁底部的「還原預設」按鈕，按下先彈出確認對話框避免誤按。 */
@Composable
internal fun ResetDefaultsButton(
    label: String,
    confirmTitle: String,
    confirmBody: String,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        OutlinedButton(onClick = { confirming = true }) {
            Text(label)
        }
    }
    if (!confirming) return
    AlertDialog(
        onDismissRequest = { confirming = false },
        title = { Text(confirmTitle) },
        text = { Text(confirmBody) },
        confirmButton = {
            TextButton(
                onClick = {
                    confirming = false
                    onReset()
                },
            ) {
                Text(stringResource(R.string.reset_confirm_action))
            }
        },
        dismissButton = {
            TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/** 標題列左邊的返回鍵。 */
@Composable
internal fun BackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
    }
}
