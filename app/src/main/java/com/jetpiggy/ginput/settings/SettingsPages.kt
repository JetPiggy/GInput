package com.jetpiggy.ginput.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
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

/** 輸入方案：啟用和排序、倉頡版本、寬鬆拼法、英式拼法、連打、手寫、重碼次序、記憶字。 */
@Composable
internal fun SchemesPage(settings: UserSettings, onChange: ((UserSettings) -> UserSettings) -> Unit, onBack: () -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    SubPage(stringResource(R.string.section_schemes), onBack, tryField = true, snackbar = snackbar) {
        settings.schemeOrder.forEachIndexed { index, scheme ->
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
        Text(
            text = stringResource(R.string.scheme_order_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        ChoiceRow(
            title = stringResource(R.string.cangjie_generation),
            options = listOf(
                CangjieGeneration.entries.toSet() to stringResource(R.string.generation_both),
                setOf(CangjieGeneration.Third) to stringResource(R.string.generation_third),
                setOf(CangjieGeneration.Fifth) to stringResource(R.string.generation_fifth),
            ),
            selected = settings.cangjieGenerations,
            onSelect = { value -> onChange { it.copy(cangjieGenerations = value) } },
        )
        // 粵拼的設定一直顯示；沒有啟用粵拼時灰掉，不能開關。英式拼法屬於寬鬆拼法，寬鬆拼法關了也灰掉。
        val jyutping = Scheme.Jyutping in settings.enabledSchemes
        SwitchRow(
            title = stringResource(R.string.loose_spelling),
            summary = stringResource(R.string.loose_spelling_summary),
            checked = settings.looseSpelling,
            enabled = jyutping,
            onCheckedChange = { value -> onChange { it.copy(looseSpelling = value) } },
        )
        SwitchRow(
            title = stringResource(R.string.english_spelling),
            summary = stringResource(R.string.english_spelling_summary),
            checked = settings.englishSpelling,
            enabled = jyutping && settings.looseSpelling,
            onCheckedChange = { value -> onChange { it.copy(englishSpelling = value) } },
        )
        if (settings.enabledSchemes.any { it != Scheme.Jyutping }) {
            SwitchRow(
                title = stringResource(R.string.continuous_typing),
                summary = stringResource(R.string.continuous_typing_summary),
                checked = settings.continuousTyping,
                onCheckedChange = { value -> onChange { it.copy(continuousTyping = value) } },
            )
        }
        // 關掉手寫就要再同意說明（ADR 0015）。
        HandwritingRow(settings.handwriting, settings.handwritingAccepted) { on ->
            onChange { it.copy(handwriting = on, handwritingAccepted = on && it.handwritingAccepted) }
        }
        ChoiceRow(
            title = stringResource(R.string.shared_code_order),
            options = listOf(
                SharedCodeOrder.Frequency to stringResource(R.string.order_frequency),
                SharedCodeOrder.Windows to stringResource(R.string.order_windows),
            ),
            selected = settings.sharedCodeOrder,
            onSelect = { value -> onChange { it.copy(sharedCodeOrder = value) } },
        )
        SwitchRow(
            title = stringResource(R.string.remember_candidates),
            summary = stringResource(R.string.remember_candidates_summary),
            checked = settings.rememberCandidates,
            onCheckedChange = { value -> onChange { it.copy(rememberCandidates = value) } },
        )
        ClearMemoryRow(snackbar)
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

/** 打字：口語優先、空白鍵模式（分邊時多一行分邊次序）、智能刪空格、自動大寫、Emoji 關鍵字；下面是手感（按鍵放大預覽、按鍵震動、按鍵音）。 */
@Composable
internal fun TypingPage(settings: UserSettings, onChange: ((UserSettings) -> UserSettings) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    SubPage(stringResource(R.string.section_typing), onBack, tryField = true) {
        SwitchRow(
            title = stringResource(R.string.simplified_chinese),
            summary = stringResource(R.string.simplified_chinese_summary),
            checked = settings.simplifiedChinese,
            onCheckedChange = { value -> onChange { it.copy(simplifiedChinese = value) } },
        )
        SwitchRow(
            title = stringResource(R.string.colloquial_priority),
            summary = stringResource(R.string.colloquial_priority_summary),
            checked = settings.colloquialPriority,
            onCheckedChange = { value -> onChange { it.copy(colloquialPriority = value) } },
        )
        ChoiceRow(
            title = stringResource(R.string.space_mode),
            options = listOf(
                SpaceMode.WriteEnglish to stringResource(R.string.space_english),
                SpaceMode.SelectChinese to stringResource(R.string.space_chinese),
                SpaceMode.Split to stringResource(R.string.space_split),
            ),
            selected = settings.spaceMode,
            onSelect = { value -> onChange { it.copy(spaceMode = value) } },
        )
        if (settings.spaceMode == SpaceMode.Split) {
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
        SwitchRow(
            title = stringResource(R.string.smart_space_removal),
            summary = stringResource(R.string.smart_space_removal_summary),
            checked = settings.smartSpaceRemoval,
            onCheckedChange = { value -> onChange { it.copy(smartSpaceRemoval = value) } },
        )
        SwitchRow(
            title = stringResource(R.string.auto_capitalize),
            summary = stringResource(R.string.auto_capitalize_summary),
            checked = settings.autoCapitalize,
            onCheckedChange = { value -> onChange { it.copy(autoCapitalize = value) } },
        )
        SwitchRow(
            title = stringResource(R.string.emoji_keywords),
            summary = stringResource(R.string.emoji_keywords_summary),
            checked = settings.emojiKeywords,
            onCheckedChange = { value -> onChange { it.copy(emojiKeywords = value) } },
        )
        SwitchRow(
            title = stringResource(R.string.english_chinese),
            summary = stringResource(R.string.english_chinese_summary),
            checked = settings.englishChinese,
            onCheckedChange = { value -> onChange { it.copy(englishChinese = value) } },
        )
        SectionTitle(stringResource(R.string.section_feel))
        SwitchRow(
            title = stringResource(R.string.key_preview),
            summary = stringResource(R.string.key_preview_summary),
            checked = settings.keyboard.keyPreview,
            onCheckedChange = { value -> onChange { it.copy(keyboard = it.keyboard.copy(keyPreview = value)) } },
        )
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
        SwitchRow(
            title = stringResource(R.string.key_sound),
            summary = stringResource(R.string.key_sound_summary),
            checked = settings.keyboard.keySound,
            onCheckedChange = { value -> onChange { it.copy(keyboard = it.keyboard.copy(keySound = value)) } },
        )
    }
}

/**
 * 鍵盤外觀：鍵盤預覽、主題（按一下打開主題頁），下面是版面（鍵盤高度、按鍵標示、數字行）。螢幕夠高的話，預覽固定在頁頂，
 * 捲到下面改版面時仍然看得到。這頁沒有試打欄，預覽已經即時顯示改動。
 */
@Composable
internal fun AppearancePage(
    keyboard: KeyboardSettings,
    onChange: ((KeyboardSettings) -> KeyboardSettings) -> Unit,
    onOpenThemes: () -> Unit,
    onBack: () -> Unit,
) {
    val pinPreview = LocalConfiguration.current.screenHeightDp >= PIN_PREVIEW_MIN_HEIGHT_DP
    SubPage(
        title = stringResource(R.string.section_appearance),
        onBack = onBack,
        pinned = {
            if (pinPreview) {
                KeyboardPreview(keyboard, Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp))
                HorizontalDivider()
            }
        },
    ) {
        if (!pinPreview) KeyboardPreview(keyboard, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        ThemeRow(keyboard.theme, keyboard.themeMode, onOpenThemes)
        SectionTitle(stringResource(R.string.section_layout))
        // 鍵盤高度只在鍵盤的調整高度模式改，這裏寫出現況和做法。
        ActionRow(
            title = stringResource(R.string.keyboard_height),
            summary = heightSummary(keyboard.height) + "\n" + stringResource(R.string.keyboard_height_how),
        )
        // 只啟用粵拼時，按鍵不顯示字根，這項沒有作用。
        if (keyboard.radicals) {
            ChoiceRow(
                title = stringResource(R.string.key_labels),
                options = listOf(
                    KeyLabels.LettersLarge to stringResource(R.string.labels_letters),
                    KeyLabels.RadicalsLarge to stringResource(R.string.labels_radicals),
                    KeyLabels.LettersOnly to stringResource(R.string.labels_letters_only),
                ),
                selected = keyboard.labels,
                onSelect = { value -> onChange { it.copy(labels = value) } },
            )
        }
        SwitchRow(
            title = stringResource(R.string.number_row),
            summary = stringResource(R.string.number_row_summary),
            checked = keyboard.numberRow,
            onCheckedChange = { value -> onChange { it.copy(numberRow = value) } },
        )
        SwitchRow(
            title = stringResource(R.string.split_keyboard),
            summary = stringResource(R.string.split_keyboard_summary),
            checked = keyboard.splitKeyboard,
            onCheckedChange = { value -> onChange { it.copy(splitKeyboard = value) } },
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
    onSelect: (KeyboardTheme) -> Unit,
    onModeChange: (ThemeMode) -> Unit,
    onBack: () -> Unit,
) {
    val pinHeader = LocalConfiguration.current.screenHeightDp >= PIN_PREVIEW_MIN_HEIGHT_DP
    val dark = keyboard.themeMode.dark(isSystemInDarkTheme())
    val series = keyboard.theme.series
    val grid = rememberLazyGridState(
        initialFirstVisibleItemIndex = if (series == ThemeSeries.entries.first()) 0 else seriesIndex(series, header = !pinHeader),
    )
    val header = @Composable { modifier: Modifier -> ThemeHeader(keyboard, onModeChange, modifier) }
    SubPage(
        title = stringResource(R.string.keyboard_theme),
        onBack = onBack,
        scrollContent = false,
        pinned = {
            if (pinHeader) header(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp))
            SeriesTabs(grid, header = !pinHeader)
        },
    ) {
        ThemeGrid(
            state = grid,
            selected = keyboard.theme,
            dark = dark,
            onSelect = onSelect,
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
    SubPage(stringResource(R.string.section_clipboard), onBack) {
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
            ChoiceRow(
                title = stringResource(R.string.clipboard_retention),
                options = ClipboardRetention.entries.map { it to stringResource(it.label) },
                selected = settings.clipboardRetention,
                onSelect = { value -> onChange { it.copy(clipboardRetention = value) } },
            )
        }
        ActionRow(stringResource(R.string.saved_phrases), stringResource(R.string.saved_phrases_summary), onOpenPhrases)
        ActionRow(stringResource(R.string.saved_images), stringResource(R.string.saved_images_summary), onOpenImages)
    }
}

/** 私隱：當機回報、使用統計和私隱政策。 */
@Composable
internal fun PrivacyPage(settings: UserSettings, onChange: ((UserSettings) -> UserSettings) -> Unit, onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    SubPage(stringResource(R.string.section_privacy), onBack) {
        SwitchRow(
            title = stringResource(R.string.crash_reports),
            summary = stringResource(R.string.crash_reports_summary),
            checked = settings.crashReports,
            onCheckedChange = { value -> onChange { it.copy(crashReports = value) } },
        )
        SwitchRow(
            title = stringResource(R.string.usage_stats),
            summary = stringResource(R.string.usage_stats_summary),
            checked = settings.usageStats,
            onCheckedChange = { value -> onChange { it.copy(usageStats = value) } },
        )
        ActionRow(stringResource(R.string.privacy_policy), null) { uriHandler.openUri(privacyPolicyUrl()) }
    }
}

/** 關於：品牌卡（版本、網站、原始碼、聯絡我們），下面是為 GInput 評分、私隱政策和開源授權。連按品牌卡的飛豬，牠會飛過畫面。 */
@Composable
internal fun AboutPage(onOpenLicenses: () -> Unit, onBack: () -> Unit) {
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
        Spacer(Modifier.height(8.dp))
        ActionRow(stringResource(R.string.rate_app), stringResource(R.string.rate_app_summary)) {
            openPlayListing(context) { uriHandler.openUri(it) }
        }
        ActionRow(stringResource(R.string.privacy_policy), null) { uriHandler.openUri(privacyPolicyUrl()) }
        ActionRow(stringResource(R.string.licenses), stringResource(R.string.licenses_summary), onOpenLicenses)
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
