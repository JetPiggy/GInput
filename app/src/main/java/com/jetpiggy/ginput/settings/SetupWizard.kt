package com.jetpiggy.ginput.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.jetpiggy.ginput.R
import com.jetpiggy.ginput.engine.Scheme
import com.jetpiggy.ginput.keyboard.colors
import com.jetpiggy.ginput.typing.SpaceMode

private enum class SetupStep { Enable, Default, Scheme, Style, Stats, Try }

/** 首次設定導航精選的 6 款代表主題，首排展示預設與招牌飛豬品牌主題。 */
private val FeaturedThemes = listOf(
    KeyboardTheme.JetPiggyCloudSea,
    KeyboardTheme.JetPiggySticker,
    KeyboardTheme.Default,
    KeyboardTheme.MilkTea,
    KeyboardTheme.ChaChaanTeng,
    KeyboardTheme.Sunset,
)

/**
 * 首次設定精靈（6 步）：啟用 GInput → 設為預設輸入法 → 輸入方案（可多選）與連打 → 打字習慣與外觀（空白鍵模式、按鍵標示、精選主題）
 * → 使用統計（預設參加，可即時關掉，ADR 0016）→ 互動試打與手勢小貼士。
 * 啟用和設為預設兩步，在系統設定做好後自動到下一步；從設定「關於」重開時提供取消返回設定。
 */
@Composable
internal fun SetupWizard(
    settings: UserSettings,
    onChange: ((UserSettings) -> UserSettings) -> Unit,
    onFinish: () -> Unit,
    reopened: Boolean = false,
    onCancel: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val status = rememberImeStatus()
    var step by rememberSaveable {
        mutableStateOf(
            when {
                !status.enabled -> SetupStep.Enable
                !status.isDefault -> SetupStep.Default
                else -> SetupStep.Scheme
            },
        )
    }
    // 只在狀態改變時自動前進，按「上一步」回來的話可以停留。
    LaunchedEffect(status.enabled) {
        if (status.enabled && step == SetupStep.Enable) step = SetupStep.Default
    }
    LaunchedEffect(status.isDefault) {
        if (status.isDefault && step == SetupStep.Default) step = SetupStep.Scheme
    }
    val previous = SetupStep.entries.getOrNull(step.ordinal - 1)
    BackHandler(enabled = previous != null || onCancel != null) {
        if (previous != null) step = previous else onCancel?.invoke()
    }
    val next = { SetupStep.entries.getOrNull(step.ordinal + 1)?.let { step = it } ?: onFinish() }
    val primaryScheme = settings.typing.engine.schemes.firstOrNull() ?: Scheme.Quick
    val cangjieOrQuick = settings.enabledSchemes.any { it != Scheme.Jyutping }

    Scaffold { padding ->
        // 試打時鍵盤升起，按鈕要留在鍵盤上面。
        Column(
            modifier = Modifier
                .padding(padding)
                .imePadding()
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.setup_welcome), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = stringResource(R.string.setup_step, step.ordinal + 1, SetupStep.entries.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (reopened && onCancel != null) {
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
                }
            }
            LinearProgressIndicator(
                progress = { (step.ordinal + 1f) / SetupStep.entries.size },
                modifier = Modifier.fillMaxWidth(),
            )
            val pinStylePreview = step == SetupStep.Style && LocalConfiguration.current.screenHeightDp >= 700
            if (pinStylePreview) {
                KeyboardPreview(
                    keyboard = settings.keyboardOnScreen,
                    markTopCandidate = settings.spaceMode.marksTopCandidate,
                    portraitScale = 0.72f,
                    showHint = false,
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (step) {
                    SetupStep.Enable -> StepText(
                        title = stringResource(R.string.setup_enable_title),
                        body = stringResource(if (status.enabled) R.string.setup_enable_done else R.string.setup_enable_body),
                    )
                    SetupStep.Default -> StepText(
                        title = stringResource(R.string.setup_default_title),
                        body = stringResource(if (status.isDefault) R.string.setup_default_done else R.string.setup_default_body),
                    )
                    SetupStep.Scheme -> {
                        StepText(stringResource(R.string.setup_scheme_title), stringResource(R.string.setup_scheme_body))
                        SchemeMultiChoice(settings, onChange)
                        SettingsGroup(horizontalPadding = 0.dp) {
                            SwitchRow(
                                title = stringResource(R.string.continuous_typing),
                                summary = stringResource(R.string.continuous_typing_summary),
                                checked = settings.continuousTyping,
                                enabled = cangjieOrQuick,
                                disabledSummary = stringResource(R.string.requires_quick_or_cangjie),
                                onCheckedChange = { value -> onChange { it.copy(continuousTyping = value) } },
                            )
                        }
                    }
                    SetupStep.Style -> {
                        StepText(stringResource(R.string.setup_style_title), stringResource(R.string.setup_style_body))
                        StyleStepContent(settings, showInlinePreview = !pinStylePreview, onChange = onChange)
                    }
                    SetupStep.Stats -> {
                        StepText(stringResource(R.string.setup_stats_title), stringResource(R.string.setup_stats_body))
                        SettingsGroup(horizontalPadding = 0.dp) {
                            SwitchRow(
                                title = stringResource(R.string.setup_stats_switch),
                                summary = null,
                                checked = settings.usageStats,
                                onCheckedChange = { value -> onChange { it.copy(usageStats = value) } },
                            )
                        }
                        TextButton(onClick = { uriHandler.openUri(privacyPolicyUrl()) }) {
                            Text(stringResource(R.string.privacy_policy))
                        }
                    }
                    SetupStep.Try -> {
                        TryStepContent(settings, primaryScheme)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (previous != null) {
                    TextButton(onClick = { step = previous }) { Text(stringResource(R.string.action_previous)) }
                }
                Spacer(Modifier.weight(1f))
                when {
                    step == SetupStep.Enable && !status.enabled ->
                        Button(onClick = { openKeyboardSettings(context) }) {
                            Text(stringResource(R.string.setup_enable_button))
                        }
                    step == SetupStep.Default && !status.isDefault -> {
                        TextButton(onClick = next) { Text(stringResource(R.string.action_skip)) }
                        Button(onClick = { showKeyboardPicker(context) }) {
                            Text(stringResource(R.string.setup_default_button))
                        }
                    }
                    step == SetupStep.Try -> Button(onClick = onFinish) { Text(stringResource(R.string.action_done)) }
                    else -> Button(onClick = next) { Text(stringResource(R.string.action_next)) }
                }
            }
        }
    }
}

@Composable
private fun StepText(title: String, body: String) {
    Text(title, style = MaterialTheme.typography.headlineSmall)
    Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** 首次設定可同時勾選多個輸入方案（至少保留一個）。 */
@Composable
private fun SchemeMultiChoice(settings: UserSettings, onChange: ((UserSettings) -> UserSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (scheme in UserSettings.DEFAULT_SCHEME_ORDER) {
            val enabled = scheme in settings.enabledSchemes
            val canToggle = !enabled || settings.enabledSchemes.size > 1
            OutlinedCard(
                Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = enabled,
                        enabled = canToggle,
                        role = Role.Checkbox,
                        onValueChange = { on -> onChange { it.withSchemeEnabled(scheme, on) } },
                    ),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = enabled, onCheckedChange = null, enabled = canToggle)
                    RowText(schemeName(scheme), schemeSummary(scheme), Modifier.padding(start = 12.dp))
                }
            }
        }
    }
}

/** 第 4 步：空白鍵模式（配白話說明與鍵帽示意）、按鍵標示（四個選項）及精選主題預覽。 */
@Composable
private fun StyleStepContent(
    settings: UserSettings,
    showInlinePreview: Boolean,
    onChange: ((UserSettings) -> UserSettings) -> Unit,
) {
    val keyboard = settings.keyboardOnScreen
    val dark = keyboard.themeMode.dark(isSystemInDarkTheme())
    Text(stringResource(R.string.space_mode), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    val spaceItems = listOf(
        Triple(SpaceMode.WriteEnglish, R.string.space_english, R.string.space_english_desc),
        Triple(SpaceMode.SelectChinese, R.string.space_chinese, R.string.space_chinese_desc),
        Triple(SpaceMode.Split, R.string.space_split, R.string.space_split_desc),
    )
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((mode, titleRes, descRes) in spaceItems) {
            OutlinedCard(
                Modifier
                    .fillMaxWidth()
                    .selectable(
                        selected = settings.spaceMode == mode,
                        role = Role.RadioButton,
                        onClick = { onChange { it.copy(spaceMode = mode) } },
                    ),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                    RadioButton(selected = settings.spaceMode == mode, onClick = null, modifier = Modifier.padding(top = 2.dp))
                    Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(titleRes), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = stringResource(descRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SpaceModeGraphic(mode)
                    }
                }
            }
        }
    }

    Text(stringResource(R.string.key_labels), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    SettingsGroup(horizontalPadding = 0.dp) {
        ChoiceRow(
            title = stringResource(R.string.key_labels),
            options = listOf(
                KeyLabels.LettersLarge to stringResource(R.string.labels_letters),
                KeyLabels.RadicalsLarge to stringResource(R.string.labels_radicals),
                KeyLabels.LettersOnly to stringResource(R.string.labels_letters_only),
                KeyLabels.RadicalsOnly to stringResource(R.string.labels_radicals_only),
            ),
            selected = keyboard.labels,
            enabled = keyboard.radicals,
            disabledSummary = stringResource(R.string.requires_quick_or_cangjie_setting),
            onSelect = { value -> onChange { it.copy(keyboard = it.keyboard.copy(labels = value)) } },
        )
    }

    Text(stringResource(R.string.setup_themes_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Text(
        text = stringResource(R.string.setup_themes_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (showInlinePreview) {
        KeyboardPreview(
            keyboard = keyboard,
            markTopCandidate = settings.spaceMode.marksTopCandidate,
            portraitScale = 0.72f,
            showHint = false,
        )
    }
    ThemeModeButtons(
        mode = keyboard.themeMode,
        onModeChange = { mode -> onChange { it.copy(keyboard = it.keyboard.copy(themeMode = mode)) } },
        modifier = Modifier.fillMaxWidth(),
    )
    // 3 × 2 精選主題樣本
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (row in FeaturedThemes.chunked(3)) {
            Row(Modifier.fillMaxWidth()) {
                for (theme in row) {
                    ThemeOption(
                        theme = theme,
                        colors = theme.colors(dark),
                        selected = keyboard.theme == theme,
                        modifier = Modifier.weight(1f),
                    ) {
                        onChange { it.copy(keyboard = it.keyboard.copy(theme = theme)) }
                    }
                }
            }
        }
    }
}

/** 第 6 步：按使用者剛才揀好的輸入方案、連打與空白鍵模式度身提示試打任務，附 3 條手勢貼士。 */
@Composable
private fun TryStepContent(settings: UserSettings, primaryScheme: Scheme) {
    val schemeTip = stringResource(
        when {
            primaryScheme == Scheme.Quick && settings.continuousTyping -> R.string.setup_try_quick_continuous
            primaryScheme == Scheme.Quick -> R.string.setup_try_quick
            primaryScheme == Scheme.Cangjie && settings.continuousTyping -> R.string.setup_try_cangjie_continuous
            primaryScheme == Scheme.Cangjie -> R.string.setup_try_cangjie
            else -> R.string.setup_try_jyutping
        },
    )
    val spaceTip = stringResource(
        when (settings.spaceMode) {
            SpaceMode.WriteEnglish -> R.string.setup_try_space_english
            SpaceMode.SelectChinese -> R.string.setup_try_space_chinese
            SpaceMode.Split -> R.string.setup_try_space_split
        },
    )
    StepText(
        title = stringResource(R.string.setup_try_title),
        body = "$schemeTip\n$spaceTip",
    )
    var sample by rememberSaveable { mutableStateOf("") }
    OutlinedTextField(
        value = sample,
        onValueChange = { sample = it },
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(stringResource(R.string.setup_try_hint)) },
        minLines = 3,
    )
    SettingsGroup(horizontalPadding = 0.dp) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.setup_try_tips_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(stringResource(R.string.setup_try_tip_cursor), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.setup_try_tip_delete), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.setup_try_tip_split), style = MaterialTheme.typography.bodySmall)
        }
    }
}
