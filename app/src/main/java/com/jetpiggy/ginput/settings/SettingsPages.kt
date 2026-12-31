package com.jetpiggy.ginput.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.jetpiggy.ginput.R
import com.jetpiggy.ginput.clipboard.ClipboardHistoryFile
import com.jetpiggy.ginput.dictionary.CandidateMemoryFile
import com.jetpiggy.ginput.dictionary.PairMemoryFile
import com.jetpiggy.ginput.engine.CangjieGeneration
import com.jetpiggy.ginput.engine.Scheme
import com.jetpiggy.ginput.engine.SharedCodeOrder
import com.jetpiggy.ginput.handwriting.Handwriting
import com.jetpiggy.ginput.handwriting.HandwritingModelStatus
import com.jetpiggy.ginput.keyboard.CustomBackgroundStore
import com.jetpiggy.ginput.keyboard.KeyHaptic
import com.jetpiggy.ginput.keyboard.KeyHaptics
import com.jetpiggy.ginput.typing.SpaceMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val CONTACT_EMAIL = "ginput@jetpiggy.com"

/** 螢幕有這麼高（dp）才把鍵盤預覽固定在頁頂；矮的螢幕（例如橫放）預覽跟着設定一起捲動。 */
private const val PIN_PREVIEW_MIN_HEIGHT_DP = 700

/**
 * 分類的子頁：標題列有返回鍵，內容可以捲動。pinned 固定在標題列下面，不跟着捲動；overlay 蓋在整頁上面。
 * tryField 的子頁底部有試打欄，改設定時可以即時試打。scrollContent 是 false 的話，內容自己捲動（例如格子）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubPage(
    title: String,
    onBack: () -> Unit,
    tryField: Boolean = false,
    snackbar: SnackbarHostState? = null,
    pinned: @Composable () -> Unit = {},
    overlay: @Composable BoxScope.() -> Unit = {},
    scrollContent: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = { BackButton(onBack) },
            )
        },
        bottomBar = { if (tryField) TryKeyboardBar(rememberImeStatus().isDefault) },
        snackbarHost = { if (snackbar != null) SnackbarHost(snackbar) },
    ) { padding ->
        Box(
            Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            Column(Modifier.fillMaxSize()) {
                pinned()
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .then(if (scrollContent) Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp) else Modifier),
                    content = content,
                )
            }
            overlay()
        }
    }
}

/** 輸入方案：按輸入方案與次序、速成和倉頡、粵拼、手寫與記憶四組分卡顯示；不適用的項目灰掉並說明原因。 */
@Composable
internal fun SchemesPage(settings: UserSettings, onChange: ((UserSettings) -> UserSettings) -> Unit, onBack: () -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val sectionTitle = stringResource(R.string.section_schemes)
    val resetDone = stringResource(R.string.reset_done)
    val cangjieOrQuick = settings.enabledSchemes.any { it != Scheme.Jyutping }
    val jyutping = Scheme.Jyutping in settings.enabledSchemes
    val needQuickOrCangjie = stringResource(R.string.requires_quick_or_cangjie)
    val needJyutping = stringResource(R.string.requires_jyutping)
    val needLoose = stringResource(R.string.requires_loose_spelling)
    SubPage(sectionTitle, onBack, tryField = true, snackbar = snackbar) {
        SectionTitle(stringResource(R.string.section_schemes_enabled), topPadding = 12.dp)
        SettingsGroup {
            settings.schemeOrder.forEachIndexed { index, scheme ->
                if (index > 0) GroupDivider()
                val enabled = scheme in settings.enabledSchemes
                SchemeRow(
                    name = schemeName(scheme),
                    summary = schemeSummary(scheme),
                    enabled = enabled,
                    // 至少要啟用一個輸入方案。
                    canToggle = !enabled || settings.enabledSchemes.size > 1,
                    canMoveUp = index > 0,
                    canMoveDown = index < settings.schemeOrder.lastIndex,
                    onToggle = { on -> onChange { it.withSchemeEnabled(scheme, on) } },
                    onMove = { offset -> onChange { it.withSchemeMoved(scheme, offset) } },
                )
            }
        }
        Text(
            text = stringResource(R.string.scheme_order_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        )

        SectionTitle(stringResource(R.string.section_schemes_cangjie_quick))
        SettingsGroup {
            ChoiceRow(
                title = stringResource(R.string.cangjie_generation),
                options = listOf(
                    CangjieGeneration.entries.toSet() to stringResource(R.string.generation_both),
                    setOf(CangjieGeneration.Third) to stringResource(R.string.generation_third),
                    setOf(CangjieGeneration.Fifth) to stringResource(R.string.generation_fifth),
                ),
                selected = settings.cangjieGenerations,
                enabled = cangjieOrQuick,
                disabledSummary = needQuickOrCangjie,
                onSelect = { value -> onChange { it.copy(cangjieGenerations = value) } },
            )
            GroupDivider()
            SwitchRow(
                title = stringResource(R.string.continuous_typing),
                summary = stringResource(R.string.continuous_typing_summary),
                checked = settings.continuousTyping,
                enabled = cangjieOrQuick,
                disabledSummary = needQuickOrCangjie,
                onCheckedChange = { value -> onChange { it.copy(continuousTyping = value) } },
            )
            GroupDivider()
            ChoiceRow(
                title = stringResource(R.string.shared_code_order),
                options = listOf(
                    SharedCodeOrder.Frequency to stringResource(R.string.order_frequency),
                    SharedCodeOrder.Windows to stringResource(R.string.order_windows),
                ),
                selected = settings.sharedCodeOrder,
                enabled = cangjieOrQuick,
                disabledSummary = needQuickOrCangjie,
                onSelect = { value -> onChange { it.copy(sharedCodeOrder = value) } },
            )
        }

        SectionTitle(stringResource(R.string.section_schemes_jyutping))
        SettingsGroup {
            SwitchRow(
                title = stringResource(R.string.loose_spelling),
                summary = stringResource(R.string.loose_spelling_summary),
                checked = settings.looseSpelling,
                enabled = jyutping,
                disabledSummary = needJyutping,
                onCheckedChange = { value -> onChange { it.copy(looseSpelling = value) } },
            )
            GroupDivider()
            SwitchRow(
                title = stringResource(R.string.english_spelling),
                summary = stringResource(R.string.english_spelling_summary),
                checked = settings.englishSpelling,
                enabled = jyutping && settings.looseSpelling,
                disabledSummary = if (!jyutping) needJyutping else needLoose,
                onCheckedChange = { value -> onChange { it.copy(englishSpelling = value) } },
            )
        }

        SectionTitle(stringResource(R.string.section_schemes_handwriting_memory))
        SettingsGroup {
            // 關掉手寫就要再同意說明（ADR 0015）。
            HandwritingRow(settings.handwriting, settings.handwritingAccepted) { on ->
                onChange { it.copy(handwriting = on, handwritingAccepted = on && it.handwritingAccepted) }
            }
            GroupDivider()
            SwitchRow(
                title = stringResource(R.string.remember_candidates),
                summary = stringResource(R.string.remember_candidates_summary),
                checked = settings.rememberCandidates,
                onCheckedChange = { value -> onChange { it.copy(rememberCandidates = value) } },
            )
            GroupDivider()
            ClearMemoryRow(snackbar)
        }

        ResetDefaultsButton(
            label = stringResource(R.string.reset_page_defaults),
            confirmTitle = stringResource(R.string.reset_page_confirm_title, sectionTitle),
            confirmBody = stringResource(R.string.reset_page_confirm_body),
            onReset = {
                onChange { it.resetSchemes() }
                scope.launch { snackbar.showSnackbar(resetDone) }
            },
        )
    }
}

@Composable
private fun SchemeRow(
    name: String,
    summary: String,
    enabled: Boolean,
    canToggle: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggle: (Boolean) -> Unit,
    onMove: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .toggleable(value = enabled, enabled = canToggle, role = Role.Checkbox, onValueChange = onToggle)
                .padding(start = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = enabled, onCheckedChange = null, enabled = canToggle)
            RowText(name, summary, Modifier.padding(start = 4.dp))
        }
        IconButton(onClick = { onMove(-1) }, enabled = canMoveUp) {
            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = stringResource(R.string.scheme_move_up, name))
        }
        IconButton(onClick = { onMove(1) }, enabled = canMoveDown) {
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = stringResource(R.string.scheme_move_down, name))
        }
    }
}

/**
 * 手寫（ADR 0013、0015）：工具列有沒有「手寫」，預設開啟。第一次在鍵盤按「手寫」時才說明並同意，之後才下載模型；
 * 關掉就刪除模型，再打開要重新同意。已同意的話，下面一行寫出模型的狀態和下載百分比，下載失敗時按一下再試。
 * 未同意時不碰 ML Kit。
 */
@Composable
private fun HandwritingRow(enabled: Boolean, accepted: Boolean, onEnabledChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    val handwriting = remember { Handwriting.get(context) }
    val status by handwriting.status.collectAsState()
    val percent by handwriting.percent.collectAsState()
    val active = enabled && accepted
    // 已同意的話，查看模型（例如從備份還原了設定，模型未下載）。
    LaunchedEffect(active) { if (active) handwriting.prepare() }
    SwitchRow(
        title = stringResource(R.string.handwriting),
        summary = stringResource(R.string.handwriting_summary),
        checked = enabled,
        onCheckedChange = { on ->
            onEnabledChange(on)
            if (!on && accepted) handwriting.turnOff()
        },
    )
    if (!enabled) return
    GroupDivider()
    val model = stringResource(R.string.handwriting_model)
    when {
        !accepted -> ActionRow(model, stringResource(R.string.handwriting_status_not_accepted))
        status == HandwritingModelStatus.Ready -> ActionRow(model, stringResource(R.string.handwriting_status_ready))
        status == HandwritingModelStatus.Failed ->
            ActionRow(model, stringResource(R.string.handwriting_status_failed)) { handwriting.prepare() }
        status == HandwritingModelStatus.Downloading ->
            ActionRow(model, stringResource(R.string.handwriting_status_downloading, percent))
        else -> ActionRow(model, stringResource(R.string.handwriting_status_preparing))
    }
}

/** 清除全部記憶：先問一次，再刪掉檔案並通知執行中的輸入法。 */
@Composable
private fun ClearMemoryRow(snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val done = stringResource(R.string.clear_memory_done)
    var confirming by rememberSaveable { mutableStateOf(false) }
    ActionRow(stringResource(R.string.clear_memory), stringResource(R.string.clear_memory_summary)) {
        confirming = true
    }
    if (!confirming) return
    AlertDialog(
        onDismissRequest = { confirming = false },
        title = { Text(stringResource(R.string.clear_memory_confirm_title)) },
        text = { Text(stringResource(R.string.clear_memory_summary)) },
        confirmButton = {
            TextButton(
                onClick = {
                    confirming = false
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            CandidateMemoryFile.delete(context)
                            PairMemoryFile.delete(context)
                        }
                        CandidateMemoryFile.clears.emit(Unit)
                        snackbar.showSnackbar(done)
                    }
                },
            ) {
                Text(stringResource(R.string.clear_memory_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/** 打字：口語優先、空白鍵模式（分邊時多一行分邊次序）、智能刪空格、自動大寫、Emoji 關鍵字、英漢詞典；下面是手感。 */
@Composable
internal fun TypingPage(settings: UserSettings, onChange: ((UserSettings) -> UserSettings) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val sectionTitle = stringResource(R.string.section_typing)
    val resetDone = stringResource(R.string.reset_done)
    val spaceOptions = listOf(
        SpaceMode.WriteEnglish to stringResource(R.string.space_english),
        SpaceMode.SelectChinese to stringResource(R.string.space_chinese),
        SpaceMode.Split to stringResource(R.string.space_split),
    )
    val spaceDescriptions = mapOf(
        SpaceMode.WriteEnglish to stringResource(R.string.space_english_desc),
        SpaceMode.SelectChinese to stringResource(R.string.space_chinese_desc),
        SpaceMode.Split to stringResource(R.string.space_split_desc),
    )
    val currentSpaceLabel = spaceOptions.first { it.first == settings.spaceMode }.second
    SubPage(sectionTitle, onBack, tryField = true, snackbar = snackbar) {
        Spacer(Modifier.height(12.dp))
        SettingsGroup {
            SwitchRow(
                title = stringResource(R.string.colloquial_priority),
                summary = stringResource(R.string.colloquial_priority_summary),
                checked = settings.colloquialPriority,
                onCheckedChange = { value -> onChange { it.copy(colloquialPriority = value) } },
            )
            GroupDivider()
            ChoiceRow(
                title = stringResource(R.string.space_mode),
                options = spaceOptions,
                selected = settings.spaceMode,
                summary = stringResource(R.string.space_mode_row_summary, currentSpaceLabel),
                optionDescriptions = spaceDescriptions,
                optionPreview = { SpaceModeGraphic(it) },
                onSelect = { value -> onChange { it.copy(spaceMode = value) } },
            )
            if (settings.spaceMode == SpaceMode.Split) {
                GroupDivider()
                ChoiceRow(
                    title = stringResource(R.string.space_split_order),
                    options = listOf(
                        SplitSpaceOrder.ChineseLeft to stringResource(R.string.split_chinese_left),
                        SplitSpaceOrder.EnglishLeft to stringResource(R.string.split_english_left),
                    ),
                    selected = settings.splitSpaceOrder,
                    onSelect = { value -> onChange { it.copy(splitSpaceOrder = value) } },
                )
            }
            GroupDivider()
            SwitchRow(
                title = stringResource(R.string.smart_space_removal),
                summary = stringResource(R.string.smart_space_removal_summary),
                checked = settings.smartSpaceRemoval,
                onCheckedChange = { value -> onChange { it.copy(smartSpaceRemoval = value) } },
            )
            GroupDivider()
            SwitchRow(
                title = stringResource(R.string.auto_capitalize),
                summary = stringResource(R.string.auto_capitalize_summary),
                checked = settings.autoCapitalize,
                onCheckedChange = { value -> onChange { it.copy(autoCapitalize = value) } },
            )
            GroupDivider()
            SwitchRow(
                title = stringResource(R.string.emoji_keywords),
                summary = stringResource(R.string.emoji_keywords_summary),
                checked = settings.emojiKeywords,
                onCheckedChange = { value -> onChange { it.copy(emojiKeywords = value) } },
            )
            GroupDivider()
            SwitchRow(
                title = stringResource(R.string.english_chinese),
                summary = stringResource(R.string.english_chinese_summary),
                checked = settings.englishChinese,
                onCheckedChange = { value -> onChange { it.copy(englishChinese = value) } },
            )
        }
        SectionTitle(stringResource(R.string.section_feel))
        SettingsGroup {
            SwitchRow(
                title = stringResource(R.string.key_preview),
                summary = stringResource(R.string.key_preview_summary),
                checked = settings.keyboard.keyPreview,
                onCheckedChange = { value -> onChange { it.copy(keyboard = it.keyboard.copy(keyPreview = value)) } },
            )
            GroupDivider()
            ChoiceRow(
                title = stringResource(R.string.key_vibration),
                options = KeyVibration.entries.map { it to stringResource(it.label) },
                selected = settings.keyboard.vibration,
                onSelect = { value ->
                    onChange { it.copy(keyboard = it.keyboard.copy(vibration = value)) }
                    // 即時震一下，讓使用者感受揀了的強弱。
                    KeyHaptics.create(context, value).perform(view, KeyHaptic.Press)
                },
            )
            GroupDivider()
            SwitchRow(
                title = stringResource(R.string.key_sound),
                summary = stringResource(R.string.key_sound_summary),
                checked = settings.keyboard.keySound,
                onCheckedChange = { value -> onChange { it.copy(keyboard = it.keyboard.copy(keySound = value)) } },
            )
        }
        ResetDefaultsButton(
            label = stringResource(R.string.reset_page_defaults),
            confirmTitle = stringResource(R.string.reset_page_confirm_title, sectionTitle),
            confirmBody = stringResource(R.string.reset_page_confirm_body),
            onReset = {
                onChange { it.resetTyping() }
                scope.launch { snackbar.showSnackbar(resetDone) }
            },
        )
    }
}

/**
 * 鍵盤外觀：頂部鍵盤預覽附直向／橫向切換，可即時預覽橫向分體鍵盤與中縫闊度；下面分主題與版面兩組。
 * 螢幕夠高的話，預覽固定在頁頂，捲到下面改版面時仍然看得到。
 */
@Composable
internal fun AppearancePage(
    keyboard: KeyboardSettings,
    onChange: ((KeyboardSettings) -> KeyboardSettings) -> Unit,
    onReset: () -> Unit,
    onOpenThemes: () -> Unit,
    onBack: () -> Unit,
) {
    val configuration = LocalConfiguration.current
    val pinPreview = configuration.screenHeightDp >= PIN_PREVIEW_MIN_HEIGHT_DP
    var previewLandscape by rememberSaveable(configuration.orientation) {
        mutableStateOf(configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val sectionTitle = stringResource(R.string.section_appearance)
    val resetDone = stringResource(R.string.reset_done)
    SubPage(
        title = sectionTitle,
        onBack = onBack,
        snackbar = snackbar,
        pinned = {
            if (pinPreview) {
                KeyboardPreview(
                    keyboard = keyboard,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp),
                    previewLandscape = previewLandscape,
                    onPreviewLandscapeChange = { previewLandscape = it },
                )
                HorizontalDivider()
            }
        },
    ) {
        if (!pinPreview) {
            KeyboardPreview(
                keyboard = keyboard,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                previewLandscape = previewLandscape,
                onPreviewLandscapeChange = { previewLandscape = it },
            )
        }
        Spacer(Modifier.height(12.dp))
        SettingsGroup {
            ThemeRow(keyboard, onOpenThemes)
            if (keyboard.theme == KeyboardTheme.CustomPhoto) {
                val context = LocalContext.current
                val photoStore = remember(context) { CustomBackgroundStore.get(context) }
                val photo by photoStore.state.collectAsState()
                val failedText = stringResource(R.string.custom_photo_failed)
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                    if (uri == null) return@rememberLauncherForActivityResult
                    scope.launch {
                        if (!photoStore.importUri(uri)) Toast.makeText(context, failedText, Toast.LENGTH_LONG).show()
                    }
                }
                GroupDivider()
                CustomPhotoControls(
                    keyboard = keyboard,
                    dark = keyboard.themeMode.dark(isSystemInDarkTheme()),
                    photo = photo,
                    onPickPhoto = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onClearPhoto = { scope.launch { photoStore.clear() } },
                    onChange = onChange,
                )
            }
        }
        SectionTitle(stringResource(R.string.section_layout))
        SettingsGroup {
            // 鍵盤高度只在鍵盤的調整高度模式改，這裏寫出現況和做法（純提示，無箭咀）。
            ActionRow(
                title = stringResource(R.string.keyboard_height),
                summary = heightSummary(keyboard.height) + "\n" + stringResource(R.string.keyboard_height_how),
            )
            GroupDivider()
            // 只啟用粵拼時灰掉並提示原因，不隱藏。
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
                onSelect = { value -> onChange { it.copy(labels = value) } },
            )
            GroupDivider()
            SwitchRow(
                title = stringResource(R.string.number_row),
                summary = stringResource(R.string.number_row_summary),
                checked = keyboard.numberRow,
                onCheckedChange = { value -> onChange { it.copy(numberRow = value) } },
            )
            GroupDivider()
            SwitchRow(
                title = stringResource(R.string.split_keyboard),
                summary = stringResource(R.string.split_keyboard_summary),
                checked = keyboard.splitKeyboard,
                onCheckedChange = { value ->
                    onChange { it.copy(splitKeyboard = value) }
                    if (value) previewLandscape = true
                },
            )
            if (keyboard.splitKeyboard) {
                GroupDivider()
                SplitGapSliderRow(
                    gapPercent = keyboard.splitGapPercent,
                    onGapChange = { gap ->
                        previewLandscape = true
                        onChange { it.copy(splitGapPercent = gap) }
                    },
                )
            }
        }
        ResetDefaultsButton(
            label = stringResource(R.string.reset_page_defaults),
            confirmTitle = stringResource(R.string.reset_page_confirm_title, sectionTitle),
            confirmBody = stringResource(R.string.reset_page_confirm_body),
            onReset = {
                onReset()
                scope.launch { snackbar.showSnackbar(resetDone) }
            },
        )
    }
}

/** 分體鍵盤中縫闊度的步進滑桿（10%–40%，每格 5%）；拖動時上方橫向預覽即時拉闊或收窄。 */
@Composable
private fun SplitGapSliderRow(gapPercent: Int, onGapChange: (Int) -> Unit) {
    val steps = ((SplitGap.MAX - SplitGap.MIN) / SplitGap.STEP) - 1
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.split_gap), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = stringResource(R.string.height_percent, gapPercent),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            text = stringResource(R.string.split_gap_slider_hint, gapPercent),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
        Slider(
            value = gapPercent.toFloat(),
            onValueChange = { raw ->
                val snapped = SplitGap.nearest(raw)
                if (snapped != gapPercent) onGapChange(snapped)
            },
            valueRange = SplitGap.MIN.toFloat()..SplitGap.MAX.toFloat(),
            steps = steps,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 鍵盤高度，例如「100%」；直向和打橫不同就兩個都寫，例如「直向 110%，打橫 100%」。 */
@Composable
internal fun heightSummary(height: KeyboardHeight): String =
    if (height.portrait == height.landscape) {
        stringResource(R.string.height_percent, height.portrait)
    } else {
        stringResource(R.string.height_portrait_landscape, height.portrait, height.landscape)
    }

/** 剪貼簿歷史保留多久，例如「1 小時」；不限的話寫明最多 20 項（ClipboardHistory.MAX_ITEMS）。 */
@get:StringRes
internal val ClipboardRetention.label: Int
    get() = when (this) {
        ClipboardRetention.Hour -> R.string.clipboard_keep_hour
        ClipboardRetention.Day -> R.string.clipboard_keep_day
        ClipboardRetention.Week -> R.string.clipboard_keep_week
        ClipboardRetention.Unlimited -> R.string.clipboard_keep_unlimited
    }

/** 按鍵震動的名稱，例如「跟隨系統」。 */
@get:StringRes
internal val KeyVibration.label: Int
    get() = when (this) {
        KeyVibration.System -> R.string.vibration_system
        KeyVibration.Off -> R.string.vibration_off
        KeyVibration.Light -> R.string.vibration_light
        KeyVibration.Standard -> R.string.vibration_standard
        KeyVibration.Strong -> R.string.vibration_strong
    }

/**
 * 主題：頂部是縮小的鍵盤預覽、目前的主題和「跟隨系統／淺色／深色」，下面是系列標籤和全部主題，按一下即時套用。
 * 螢幕夠高的話預覽固定在頁頂；矮的螢幕只固定系列標籤，預覽跟着主題一起捲動。打開時捲到目前主題的系列。
 */
@Composable
internal fun ThemesPage(
    keyboard: KeyboardSettings,
    onChange: ((KeyboardSettings) -> KeyboardSettings) -> Unit,
    onBack: () -> Unit,
) {
    val configuration = LocalConfiguration.current
    val pinHeader = configuration.screenHeightDp >= PIN_PREVIEW_MIN_HEIGHT_DP
    var previewLandscape by rememberSaveable(configuration.orientation) {
        mutableStateOf(configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
    }
    val dark = keyboard.themeMode.dark(isSystemInDarkTheme())
    val series = keyboard.theme.series
    val extraAfterBrand = keyboard.theme == KeyboardTheme.CustomPhoto
    val grid = rememberLazyGridState(
        initialFirstVisibleItemIndex = if (series == ThemeSeries.entries.first()) {
            0
        } else {
            seriesIndex(series, header = !pinHeader, extraAfterBrand = extraAfterBrand)
        },
    )
    val header = @Composable { modifier: Modifier ->
        ThemeHeader(
            keyboard = keyboard,
            previewLandscape = previewLandscape,
            onPreviewLandscapeChange = { previewLandscape = it },
            onModeChange = { mode -> onChange { it.copy(themeMode = mode) } },
            modifier = modifier,
        )
    }
    SubPage(
        title = stringResource(R.string.keyboard_theme),
        onBack = onBack,
        scrollContent = false,
        pinned = {
            if (pinHeader) header(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp))
            SeriesTabs(grid, header = !pinHeader, extraAfterBrand = extraAfterBrand)
        },
    ) {
        ThemeGrid(
            state = grid,
            keyboard = keyboard,
            dark = dark,
            onChange = onChange,
            header = if (pinHeader) null else { { header(Modifier.padding(start = 6.dp, end = 6.dp, top = 12.dp)) } },
        )
    }
}

/** 剪貼簿和常用短語：剪貼簿歷史開關和保留多久，以及打開常用短語頁和常用圖片頁。 */
@Composable
internal fun ClipboardPage(
    settings: UserSettings,
    onChange: ((UserSettings) -> UserSettings) -> Unit,
    onOpenPhrases: () -> Unit,
    onOpenImages: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val sectionTitle = stringResource(R.string.section_clipboard)
    val resetDone = stringResource(R.string.reset_done)
    SubPage(sectionTitle, onBack, snackbar = snackbar) {
        Spacer(Modifier.height(12.dp))
        SettingsGroup {
            SwitchRow(
                title = stringResource(R.string.clipboard_history),
                summary = stringResource(R.string.clipboard_history_summary),
                checked = settings.clipboardHistory,
                onCheckedChange = { value ->
                    onChange { it.copy(clipboardHistory = value) }
                    // 執行中的輸入法收到設定改變，也會清除手上的剪貼簿歷史；輸入法沒有執行的話，就靠這裏刪掉檔案。
                    if (!value) scope.launch(Dispatchers.IO) { ClipboardHistoryFile.delete(context) }
                },
            )
            // 縮短了的話，執行中的輸入法即時刪去過期的項目；輸入法沒有執行的話，下次啟動時刪。
            if (settings.clipboardHistory) {
                GroupDivider()
                ChoiceRow(
                    title = stringResource(R.string.clipboard_retention),
                    options = ClipboardRetention.entries.map { it to stringResource(it.label) },
                    selected = settings.clipboardRetention,
                    onSelect = { value -> onChange { it.copy(clipboardRetention = value) } },
                )
            }
            GroupDivider()
            ActionRow(stringResource(R.string.saved_phrases), stringResource(R.string.saved_phrases_summary), onClick = onOpenPhrases)
            GroupDivider()
            ActionRow(stringResource(R.string.saved_images), stringResource(R.string.saved_images_summary), onClick = onOpenImages)
        }
        ResetDefaultsButton(
            label = stringResource(R.string.reset_page_defaults),
            confirmTitle = stringResource(R.string.reset_page_confirm_title, sectionTitle),
            confirmBody = stringResource(R.string.reset_page_confirm_body),
            onReset = {
                onChange { it.resetClipboard() }
                scope.launch { snackbar.showSnackbar(resetDone) }
            },
        )
    }
}

/** 私隱：當機回報、使用統計和私隱政策。 */
@Composable
internal fun PrivacyPage(settings: UserSettings, onChange: ((UserSettings) -> UserSettings) -> Unit, onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    SubPage(stringResource(R.string.section_privacy), onBack) {
        Spacer(Modifier.height(12.dp))
        SettingsGroup {
            SwitchRow(
                title = stringResource(R.string.crash_reports),
                summary = stringResource(R.string.crash_reports_summary),
                checked = settings.crashReports,
                onCheckedChange = { value -> onChange { it.copy(crashReports = value) } },
            )
            GroupDivider()
            SwitchRow(
                title = stringResource(R.string.usage_stats),
                summary = stringResource(R.string.usage_stats_summary),
                checked = settings.usageStats,
                onCheckedChange = { value -> onChange { it.copy(usageStats = value) } },
            )
            GroupDivider()
            ActionRow(stringResource(R.string.privacy_policy), null) { uriHandler.openUri(privacyPolicyUrl()) }
        }
    }
}

/** 關於：品牌卡（版本、網站、原始碼、聯絡我們），下面是重新打開首次設定導航、評分、私隱政策和開源授權。 */
@Composable
internal fun AboutPage(onReopenSetup: () -> Unit, onOpenLicenses: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val noEmailApp = stringResource(R.string.no_email_app, CONTACT_EMAIL)
    var flying by remember { mutableStateOf(false) }
    SubPage(
        title = stringResource(R.string.section_about),
        onBack = onBack,
        snackbar = snackbar,
        overlay = { if (flying) FlyingPig(onFinished = { flying = false }, Modifier.matchParentSize()) },
    ) {
        Spacer(Modifier.height(8.dp))
        AboutCard(
            onContact = {
                try {
                    context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$CONTACT_EMAIL")))
                } catch (e: ActivityNotFoundException) {
                    scope.launch { snackbar.showSnackbar(noEmailApp) }
                }
            },
            onEasterEgg = { flying = true },
        )
        Spacer(Modifier.height(12.dp))
        SettingsGroup {
            ActionRow(stringResource(R.string.setup_reopen), stringResource(R.string.setup_reopen_summary), onClick = onReopenSetup)
            GroupDivider()
            ActionRow(stringResource(R.string.rate_app), stringResource(R.string.rate_app_summary)) {
                openPlayListing(context) { uriHandler.openUri(it) }
            }
            GroupDivider()
            ActionRow(stringResource(R.string.privacy_policy), null) { uriHandler.openUri(privacyPolicyUrl()) }
            GroupDivider()
            ActionRow(stringResource(R.string.licenses), stringResource(R.string.licenses_summary), onClick = onOpenLicenses)
        }
    }
}

/**
 * 打開 Google Play 上 GInput 的頁面，讓使用者評分：有 Play 商店 App 就用它打開；
 * 沒有的話（例如從 GitHub 安裝、手機沒有 Google Play），用 openWeb 打開網頁版。
 */
private fun openPlayListing(context: Context, openWeb: (String) -> Unit) {
    val id = context.packageName
    val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$id"))
        .setPackage("com.android.vending")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(market)
    } catch (e: ActivityNotFoundException) {
        openWeb("https://play.google.com/store/apps/details?id=$id")
    }
}
