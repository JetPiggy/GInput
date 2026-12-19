package com.jetpiggy.ginput.ime

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.text.InputType
import android.util.Log
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager.LayoutParams
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import androidx.lifecycle.lifecycleScope
import com.jetpiggy.ginput.BuildConfig
import com.jetpiggy.ginput.R
import com.jetpiggy.ginput.clipboard.ClipContent
import com.jetpiggy.ginput.clipboard.ClipImage
import com.jetpiggy.ginput.clipboard.ClipboardHistory
import com.jetpiggy.ginput.clipboard.ClipboardHistoryFile
import com.jetpiggy.ginput.clipboard.ImageFiles
import com.jetpiggy.ginput.clipboard.ImageProvider
import com.jetpiggy.ginput.clipboard.ImageRef
import com.jetpiggy.ginput.clipboard.ImageSource
import com.jetpiggy.ginput.clipboard.ImageType
import com.jetpiggy.ginput.clipboard.PhraseStore
import com.jetpiggy.ginput.clipboard.SavedImageStore
import com.jetpiggy.ginput.clipboard.SavedImages
import com.jetpiggy.ginput.clipboard.SavedPhrases
import com.jetpiggy.ginput.cloudtext.CloudTextClient
import com.jetpiggy.ginput.cloudtext.CloudTextState
import com.jetpiggy.ginput.cloudtext.CloudTextStatus
import com.jetpiggy.ginput.cloudtext.CloudTool
import com.jetpiggy.ginput.cloudtext.DailyAllowance
import com.jetpiggy.ginput.cloudtext.DailyAllowanceFile
import com.jetpiggy.ginput.cloudtext.FailReason
import com.jetpiggy.ginput.cloudtext.SourceField
import com.jetpiggy.ginput.cloudtext.SourceRead
import com.jetpiggy.ginput.cloudtext.SourceText
import com.jetpiggy.ginput.cloudtext.TextTask
import com.jetpiggy.ginput.dictionary.BundledDictionary
import com.jetpiggy.ginput.dictionary.CandidateMemoryFile
import com.jetpiggy.ginput.dictionary.PairMemoryFile
import com.jetpiggy.ginput.emoji.EmojiCatalog
import com.jetpiggy.ginput.emoji.EmojiCategory
import com.jetpiggy.ginput.emoji.EmojiRecentsFile
import com.jetpiggy.ginput.engine.CandidateEngine
import com.jetpiggy.ginput.engine.CandidateMemory
import com.jetpiggy.ginput.engine.EmojiKeywords
import com.jetpiggy.ginput.engine.LearnedPair
import com.jetpiggy.ginput.engine.OpenCcChineseConverter
import com.jetpiggy.ginput.engine.PairMemory
import com.jetpiggy.ginput.engine.Scheme
import com.jetpiggy.ginput.handwriting.Handwriting
import com.jetpiggy.ginput.handwriting.InkStrokes
import com.jetpiggy.ginput.keyboard.ClipboardContent
import com.jetpiggy.ginput.keyboard.HandwritingState
import com.jetpiggy.ginput.keyboard.KeyAction
import com.jetpiggy.ginput.keyboard.KeyboardLayout
import com.jetpiggy.ginput.keyboard.KeyboardScreen
import com.jetpiggy.ginput.keyboard.NavigationBarSpace
import com.jetpiggy.ginput.keyboard.VoiceInputKey
import com.jetpiggy.ginput.keyboard.colors
import com.jetpiggy.ginput.keyboard.keyboardLayout
import com.jetpiggy.ginput.settings.ClipboardRetention
import com.jetpiggy.ginput.settings.KeyboardSettings
import com.jetpiggy.ginput.settings.MainActivity
import com.jetpiggy.ginput.settings.SettingsStore
import com.jetpiggy.ginput.settings.SplitGap
import com.jetpiggy.ginput.typing.BackwardContext
import com.jetpiggy.ginput.typing.CursorContext
import com.jetpiggy.ginput.typing.FieldKind
import com.jetpiggy.ginput.typing.KeyboardState
import com.jetpiggy.ginput.typing.TypingSession
import com.jetpiggy.ginput.typing.WriteKind
import com.jetpiggy.ginput.update.UpdateNotices
import com.jetpiggy.ginput.update.WhatsNew
import com.jetpiggy.ginput.usagestats.UsageEvent
import com.jetpiggy.ginput.usagestats.UsageStats
import com.jetpiggy.ginput.ui.theme.GInputTheme
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class GInputImeService : LifecycleInputMethodService() {

    private val editor = InputConnectionEditor(this)
    private var engine: CandidateEngine? = null
    private var emojiKeywords: EmojiKeywords? = null
    private lateinit var settingsStore: SettingsStore
    private lateinit var phraseStore: PhraseStore
    private lateinit var savedImageStore: SavedImageStore
    private lateinit var usageStats: UsageStats

    /** 網站公佈的新版本和公告。 */
    private lateinit var updates: UpdateNotices

    /** 字庫載入完成前收到「清除全部記憶」，載入後再清。 */
    private var memoryClearPending = false

    private var session: TypingSession? = null

    /** 目前的文字框容許學習（不是無痕模式）：記錄記憶字和最近使用的 Emoji。 */
    private var learning = true

    /** 目前的文字框是密碼欄位，包括只收數字的密碼（例如 PIN）。 */
    private var passwordField = false
    private var keyboardState by mutableStateOf(KeyboardState())
    private var keyboardSettings by mutableStateOf(KeyboardSettings())
    private var field by mutableStateOf(FieldKind.Text)
    private var voiceInput by mutableStateOf(VoiceInputKey.Hidden)

    /** 手機有其他可以切換的輸入法：手機橫向版面的側欄才顯示切換輸入法。 */
    private var canSwitchInputMethod by mutableStateOf(false)
    private var emojiCategories by mutableStateOf<List<EmojiCategory>>(emptyList())
    private var recentEmoji by mutableStateOf<List<String>>(emptyList())
    private var clipboardHistory by mutableStateOf(ClipboardHistory())
    private var clipboardHistoryEnabled by mutableStateOf(true)
    private var clipboardRetention by mutableStateOf(ClipboardRetention.Hour)
    private var phrases by mutableStateOf(SavedPhrases())
    private var savedImages by mutableStateOf(SavedImages())

    /** 目前的文字框接受的圖片類型（EditorInfo 的 content MIME types）；空的就是不接受圖片。 */
    private var imageTypes by mutableStateOf<List<String>>(emptyList())

    /** 剪貼簿歷史的圖片檔逐件處理：讀入和刪除不會同時進行。 */
    private val clipboardImageFiles = Dispatchers.IO.limitedParallelism(1)

    /** 向文字框查詢自動大寫和游標前文字用的單一背景執行緒：避免對方 App 卡住時阻塞主執行緒造成 ANR。 */
    private val cursorContextDispatcher = Dispatchers.IO.limitedParallelism(1)
    private var cursorContextJob: Job? = null
    private var cursorTextJob: Job? = null
    private var backwardContextJob: Job? = null

    /** 手寫辨識和雲端工具讀取原文各自用獨立的單一背景執行緒，不會被游標查詢互相拖慢。 */
    private val handwritingContextDispatcher = Dispatchers.IO.limitedParallelism(1)
    private var handwritingContextJob: Job? = null
    private val cloudSourceDispatcher = Dispatchers.IO.limitedParallelism(1)
    private var cloudSourceJob: Job? = null
    private var writeImageJob: Job? = null
    private var cloudText by mutableStateOf(CloudTextState())

    /** 工具列有「手寫」（設定，預設開啟）。未同意說明（handwriting.accepted）之前不碰 ML Kit（ADR 0015）。 */
    private var handwritingEnabled by mutableStateOf(false)
    /** 簡體中文輸出模式：開啟時所有候選字、聯想、譯詞和手寫候選字都轉為簡體中文。 */
    private var simplifiedChinese by mutableStateOf(false)
    private var handwriting by mutableStateOf(HandwritingState())
    private var handwritingJob: Job? = null
    private var scriptConvertJob: Job? = null

    /** 更新了 GInput 之後，還未按「知道了」的新版簡介；見 WhatsNew。 */
    private var whatsNew by mutableStateOf(false)

    /** 導航列在鍵盤視窗裏佔的位置。 */
    private val navigationBar = NavigationBarSpace()

    /** 鍵盤視窗正在顯示；由隱藏變成顯示時，先向系統讀導航列的高度。 */
    private var windowVisible = false

    private var clipboardManager: ClipboardManager? = null
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { recordClip(startup = false) }
    private var purgeJob: Job? = null

    /** 打開了的翻譯面板或改寫面板；沒有打開是 null。 */
    private var cloudTool: CloudTool? = null

    /** 送出了的原文，取代前用來核對文字框有沒有改動。 */
    private var cloudSource: SourceText? = null
    private var cloudJob: Job? = null
    private val cloudClient = CloudTextClient()

    /** 每日次數。檔案載入完成（allowanceLoad）之前不數，以免蓋掉檔案裏的次數。 */
    private var allowance = DailyAllowance()
    private lateinit var allowanceLoad: Job

    /** 最近收到的選取範圍有沒有文字：有的話原文是選取的部分，否則是整個文字框。 */
    private var hasSelection = false

    private val memoryWriter = LatestWriter<Map<String, Int>>("記憶字") {
        CandidateMemoryFile.save(applicationContext, it)
    }
    private val pairsWriter = LatestWriter<List<LearnedPair>>("搭配記憶") {
        PairMemoryFile.save(applicationContext, it)
    }
    private val recentsWriter = LatestWriter<List<String>>("最近使用的 Emoji") {
        EmojiRecentsFile.save(applicationContext, it)
    }
    private val historyWriter = LatestWriter<ClipboardHistory>("剪貼簿歷史") {
        ClipboardHistoryFile.save(applicationContext, it)
    }
    private val allowanceWriter = LatestWriter<DailyAllowance>("每日次數") {
        DailyAllowanceFile.save(applicationContext, it)
    }

    override fun onCreate() {
        super.onCreate()
        // 手機打橫時開孔在鍵盤的左邊或右邊（螢幕的短邊）：鍵盤視窗伸到開孔旁邊，底色不會斷開；按鍵由鍵盤畫面避開開孔。
        // Android 15 起 SHORT_EDGES 已淘汰，改用 ALWAYS。
        window.window?.let { softInput ->
            softInput.attributes = softInput.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    @Suppress("DEPRECATION")
                    LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            // 三按鈕導航時系統在導航列加半透明的遮罩，淺色鍵盤上差不多全白；圖示已經按底色揀深淺，不用遮罩。
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) softInput.isNavigationBarContrastEnforced = false
        }
        settingsStore = SettingsStore.get(this)
        phraseStore = PhraseStore.get(this)
        savedImageStore = SavedImageStore.get(this)
        keyboardSettings = settingsStore.settings.value.keyboardOnScreen
        whatsNew = checkWhatsNew()
        usageStats = UsageStats(applicationContext, settingsStore, lifecycleScope).also { it.load() }
        updates = UpdateNotices.get(applicationContext).also { it.load(lifecycleScope) }
        lifecycleScope.launch {
            var stats = settingsStore.settings.value.usageStats
            settingsStore.settings.collect {
                keyboardSettings = it.keyboardOnScreen
                clipboardHistoryEnabled = it.clipboardHistory
                cloudText = cloudText.copy(noticeAccepted = it.cloudNoticeAccepted)
                handwritingEnabled = it.handwriting
                if (simplifiedChinese != it.simplifiedChinese) {
                    simplifiedChinese = it.simplifiedChinese
                    session?.refreshCandidatesForSettings()
                }
                handwriting = handwriting.copy(accepted = it.handwritingAccepted)
                // 使用者關了使用統計，就刪掉未送出的次數。
                if (stats && !it.usageStats) usageStats.clear()
                stats = it.usageStats
                // 關了剪貼簿歷史，就刪除已記下的全部項目（連檔案）。
                if (!it.clipboardHistory) updateHistory(ClipboardHistory())
                // 改了保留多久：縮短了就即時刪去過期的項目，並按新的時間安排下次刪除。
                if (it.clipboardRetention != clipboardRetention) {
                    clipboardRetention = it.clipboardRetention
                    purgeClipboard()
                }
                // 開了連打，就在背景載入碼表，第一次打字才不會卡一下；已經載入的話甚麼都不做。
                val loaded = engine
                if (loaded != null && it.continuousTyping) {
                    launch(Dispatchers.IO) { loaded.loadContinuousTyping(it.typing.engine) }
                }
            }
        }
        lifecycleScope.launch {
            phraseStore.phrases.collect { phrases = it }
        }
        lifecycleScope.launch {
            savedImageStore.images.collect { savedImages = it }
        }
        // 只讀狀態，不會初始化 ML Kit。
        lifecycleScope.launch {
            Handwriting.get(applicationContext).status.collect { handwriting = handwriting.copy(status = it) }
        }
        lifecycleScope.launch {
            Handwriting.get(applicationContext).percent.collect { handwriting = handwriting.copy(percent = it) }
        }
        allowanceLoad = lifecycleScope.launch {
            allowance = withContext(Dispatchers.IO) { DailyAllowanceFile.load(applicationContext) }
        }
        lifecycleScope.launch {
            CandidateMemoryFile.clears.collect { clearMemory() }
        }
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val memory = CandidateMemory(CandidateMemoryFile.load(applicationContext), onChanged = memoryWriter::save)
                    val pairs = PairMemory(PairMemoryFile.load(applicationContext), onChanged = pairsWriter::save)
                    // 手機字型顯示不到的符號不列出（符號碼）。
                    val paint = Paint()
                    CandidateEngine(BundledDictionary.open(applicationContext), memory, pairs, canDisplay = paint::hasGlyph).also {
                        // 粵拼的拼法和連打的碼表在背景先載入，第一次打字時才不會卡一下。
                        val settings = settingsStore.settings.value
                        if (Scheme.Jyutping in settings.enabledSchemes) it.loadJyutping()
                        if (settings.continuousTyping) it.loadContinuousTyping(settings.typing.engine)
                    }
                }
            }.onSuccess { loaded ->
                engine = loaded
                if (memoryClearPending) clearMemory()
            }.onFailure {
                Log.e(TAG, "無法載入字庫", it)
            }
        }
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val categories = EmojiCatalog.load(applicationContext)
                    Triple(
                        categories,
                        EmojiRecentsFile.load(applicationContext),
                        EmojiCatalog.loadKeywords(applicationContext, categories),
                    )
                }
            }.onSuccess { (categories, recents, keywords) ->
                emojiCategories = categories
                recentEmoji = recents
                emojiKeywords = keywords
            }.onFailure {
                Log.e(TAG, "無法載入 Emoji", it)
            }
        }
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { OpenCcChineseConverter.warmUp() }
        }
        lifecycleScope.launch { startClipboardHistory() }
    }

    override fun onDestroy() {
        clipboardManager?.removePrimaryClipChangedListener(clipListener)
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        installViewTreeOwners()
        return ComposeView(this).apply {
            setContent {
                val updateState by updates.state.collectAsState()
                val settingsBadge = remember(updateState) { updateState.unseen(BuildConfig.VERSION_CODE) }
                GInputTheme {
                    val dark = keyboardSettings.themeMode.dark(isSystemInDarkTheme())
                    val darkIcons = keyboardSettings.theme.colors(dark).darkNavigationIcons
                    LaunchedEffect(darkIcons) { useDarkNavigationIcons(darkIcons) }
                    KeyboardScreen(
                        state = keyboardState,
                        settings = keyboardSettings,
                        field = field,
                        emojiCategories = emojiCategories,
                        recentEmoji = recentEmoji,
                        clipboard = ClipboardContent(
                            history = clipboardHistory.items.map { it.content },
                            historyEnabled = clipboardHistoryEnabled,
                            retention = clipboardRetention,
                            phrases = phrases.items,
                            images = savedImages.items,
                            imageTypes = imageTypes,
                        ),
                        onKey = ::handleKey,
                        navigationBar = navigationBar,
                        voiceInput = voiceInput,
                        cloudText = cloudText,
                        handwritingEnabled = handwritingEnabled,
                        simplifiedChinese = simplifiedChinese,
                        handwriting = handwriting,
                        onHandwritingInk = ::recognizeHandwriting,
                        onUsage = ::recordUsage,
                        whatsNew = whatsNew,
                        settingsBadge = settingsBadge,
                        canSwitchInputMethod = canSwitchInputMethod,
                        dark = dark,
                    )
                }
            }
            navigationBar.follow(this)
        }
    }

    /**
     * 鍵盤底部導航列的圖示用深色還是白色：系統按鍵盤視窗的設定畫，預設是白色，在淺色的鍵盤上看不清楚。
     * 只改鍵盤視窗，不影響其他 App。
     */
    private fun useDarkNavigationIcons(dark: Boolean) {
        val softInput = window.window ?: return
        WindowCompat.getInsetsController(softInput, softInput.decorView).isAppearanceLightNavigationBars = dark
    }

    override fun onWindowShown() {
        super.onWindowShown()
        // 鍵盤視窗由隱藏變成顯示：先向系統讀導航列現在的高度，視窗第一次量度就計在內。
        if (!windowVisible) navigationBar.beforeShow()
        windowVisible = true
    }

    override fun onWindowHidden() {
        windowVisible = false
        super.onWindowHidden()
    }

    // 橫向時也不用全螢幕的抽取文字框。
    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateImeButtons()
    }

    /**
     * 手機橫向版面收起系統在鍵盤底部加的按鈕列（手勢導航時的收起鍵盤和切換輸入法），改由側欄提供，鍵盤貼近螢幕底部；
     * 其他版面照樣顯示。Android 15 起系統才讓輸入法收起這排按鈕：較舊的版本收起了，按鈕仍然畫在按鍵上面。
     */
    private fun updateImeButtons() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val controller = window.window?.insetsController ?: return
        val configuration = resources.configuration
        val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (keyboardLayout(configuration.smallestScreenWidthDp, landscape) == KeyboardLayout.PhoneLandscape) {
            controller.hide(WindowInsets.Type.captionBar())
        } else {
            controller.show(WindowInsets.Type.captionBar())
        }
    }

    override fun onStartInputView(editorInfo: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(editorInfo, restarting)
        cancelTypingQueries()
        writeImageJob?.cancel()
        session?.finish()
        val info = editorInfo ?: EditorInfo()
        val previousField = field
        field = info.fieldKind()
        hasSelection = info.initialSelStart >= 0 && info.initialSelStart != info.initialSelEnd
        learning = info.allowsLearning()
        passwordField = info.isPassword()
        imageTypes = EditorInfoCompat.getContentMimeTypes(info).toList()
        // 每次打開鍵盤都重新查看，使用者剛到系統設定啟用了語音輸入法也看得到。
        voiceInput = when {
            passwordField || info.disallowsMicrophone() -> VoiceInputKey.Hidden
            findVoiceInput() != null -> VoiceInputKey.Available
            else -> VoiceInputKey.NotEnabled
        }
        canSwitchInputMethod = shouldOfferSwitchingToNextInputMethod()
        updateImeButtons()
        session = TypingSession(
            editor = editor,
            field = field,
            composingSupported = info.supportsComposing(),
            settings = { settingsStore.settings.value.typing },
            engine = { engine },
            emojiKeywords = { emojiKeywords },
            learning = learning,
            offerCompletions = (info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) == 0,
            onStateChanged = { keyboardState = it },
            onWrite = { kind -> kind.usageEvent?.let(::recordUsage) },
            autoCapMode = info.autoCapMode(),
            initialContext = info.initialCursorContext(TypingSession.PUNCTUATION_CONTEXT_LENGTH),
            initialSelStart = info.initialSelStart,
            initialSelEnd = info.initialSelEnd,
            readCursorContext = ::readCursorContext,
            readTextBefore = ::readTextBefore,
            readBackwardContext = ::readBackwardContext,
        ).also { it.start() }
        // 文字框的種類沒變的話，鍵盤仍然停在翻譯面板或改寫面板：同一個文字框保留處理中的工作和結果，
        // 換了文字框就重新讀原文。種類變了，鍵盤會回到字母頁。
        cloudTool?.let { tool ->
            when {
                field != previousField -> closeCloudTool()
                restarting -> refreshCloudSource()
                else -> startCloudTool(tool)
            }
        }
        usageStats.sendIfDue()
        updates.checkIfDue(lifecycleScope)
        purgeClipboard()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        cancelTypingQueries()
        cloudSourceJob?.cancel()
        scriptConvertJob?.cancel()
        writeImageJob?.cancel()
        session?.finish()
        cloudJob?.cancel()
        clearHandwriting()
        handwriting = handwriting.copy(hidden = handwriting.hidden + 1)
        usageStats.save()
        super.onFinishInputView(finishingInput)
    }

    private fun cancelTypingQueries() {
        cursorContextJob?.cancel()
        cursorTextJob?.cancel()
        backwardContextJob?.cancel()
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        hasSelection = newSelStart != newSelEnd
        session?.selectionChanged(newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        refreshCloudSource()
    }

    private fun handleKey(action: KeyAction) {
        action.usageEvent?.let(::recordUsage)
        when (action) {
            KeyAction.ShowInputMethodPicker -> getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
            KeyAction.HideKeyboard -> requestHideSelf(0)
            KeyAction.Copy -> currentInputConnection?.performContextMenuAction(android.R.id.copy)
            KeyAction.Paste -> currentInputConnection?.performContextMenuAction(android.R.id.paste)
            KeyAction.SelectAll -> currentInputConnection?.performContextMenuAction(android.R.id.selectAll)
            KeyAction.OpenSettings ->
                startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            KeyAction.OpenClipboard -> purgeClipboard()
            KeyAction.ManagePhrases -> startActivity(MainActivity.phrasesIntent(this))
            KeyAction.ManageImages -> startActivity(MainActivity.imagesIntent(this))
            KeyAction.VoiceInput -> switchToVoiceInput()
            KeyAction.VoiceInputSettings ->
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            is KeyAction.SavePhrase -> savePhrase(action.text)
            is KeyAction.DeleteClipboardItem -> updateHistory(clipboardHistory.remove(action.content))
            is KeyAction.DeletePhrase -> phraseStore.update { it.remove(action.text) }
            is KeyAction.WriteImage -> writeImage(action.image)
            is KeyAction.SaveImage -> saveImage(action.name)
            is KeyAction.DeleteSavedImage -> savedImageStore.update { it.remove(action.name) }
            is KeyAction.OpenCloudTool -> openCloudTool(action.tool)
            KeyAction.AcceptCloudNotice -> settingsStore.update { it.copy(cloudNoticeAccepted = true) }
            is KeyAction.RunTextTask -> runTextTask(action.task)
            KeyAction.ApplyTextResult -> applyTextResult()
            KeyAction.CloseCloudTool -> closeCloudTool()
            KeyAction.OpenHandwriting, KeyAction.RetryHandwritingDownload ->
                if (handwritingEnabled && handwriting.accepted) Handwriting.get(applicationContext).prepare(warmUp = true)
            // 第一次按「手寫」時看了說明，按「開啟」：之後才初始化 ML Kit 和下載模型（ADR 0015）。
            KeyAction.AcceptHandwriting -> if (handwritingEnabled) {
                settingsStore.update { it.copy(handwritingAccepted = true) }
                handwriting = handwriting.copy(accepted = true)
                Handwriting.get(applicationContext).prepare(warmUp = true)
            }
            KeyAction.CloseHandwriting -> clearHandwriting()
            KeyAction.DismissWhatsNew -> {
                whatsNew = false
                settingsStore.update { it.copy(whatsNewSeen = WhatsNew.VERSION) }
            }
            is KeyAction.SetKeyboardHeight -> settingsStore.update {
                it.copy(keyboard = it.keyboard.copy(height = it.keyboard.height.withPercent(action.landscape, action.percent)))
            }
            is KeyAction.SetSplitKeyboard -> settingsStore.update {
                val gap = action.gapPercent?.let { percent -> SplitGap.nearest(percent.toFloat()) } ?: it.keyboard.splitGapPercent
                it.copy(keyboard = it.keyboard.copy(splitKeyboard = action.enabled, splitGapPercent = gap))
            }
            KeyAction.ToggleSimplified -> toggleSimplified()
            else -> session?.let { type(it, action) }
        }
    }

    private fun type(session: TypingSession, action: KeyAction) {
        when (action) {
            is KeyAction.Letter -> session.letter(action.letter)
            is KeyAction.Text -> session.symbol(action.text, offerRelated = true)
            is KeyAction.SmartPunctuation -> session.punctuation(action.key)
            KeyAction.Space -> session.space()
            is KeyAction.SplitSpace -> session.space(action.choice)
            KeyAction.Enter -> session.enter()
            KeyAction.Delete -> session.delete()
            KeyAction.DeleteRepeat -> session.delete(refreshContext = false)
            KeyAction.Shift -> session.shift()
            is KeyAction.PickCandidate -> session.candidate(action.text)
            is KeyAction.PickEnglish -> session.englishSuggestion(action.word)
            is KeyAction.PickAssociation -> session.association(action.text)
            is KeyAction.PickTranslation -> session.translation(action.text)
            is KeyAction.PickRelatedSymbol -> session.relatedSymbol(action.text)
            KeyAction.DismissFollowUps -> session.dismissFollowUps()
            is KeyAction.ForgetCandidate -> session.forget(action.text)
            is KeyAction.StartCharacterFix -> session.startCharacterFix(action.index)
            is KeyAction.FixCharacter -> session.fixCharacter(action.text)
            is KeyAction.PickHandwriting -> {
                clearHandwriting()
                session.handwriting(action.text)
            }
            is KeyAction.CommitEmoji -> {
                session.symbol(action.emoji)
                if (learning) rememberEmoji(action.emoji)
            }
            is KeyAction.PickKeywordEmoji -> {
                session.symbol(action.emoji)
                if (learning) rememberEmoji(action.emoji)
            }
            is KeyAction.WriteClipboardItem -> session.symbol(action.text)
            is KeyAction.WritePhrase -> session.symbol(action.text)
            is KeyAction.MoveCursor -> session.moveCursor(action.steps, action.select, refreshContext = false)
            KeyAction.RefreshCursorContext -> session.refreshCursorContext()
            is KeyAction.SelectBackward -> session.selectBackward(action.words, action.wholeLine)
            is KeyAction.FinishBackwardSelection -> session.finishBackwardSelection(action.delete)
            KeyAction.ShowInputMethodPicker,
            KeyAction.HideKeyboard,
            KeyAction.Copy,
            KeyAction.Paste,
            KeyAction.SelectAll,
            KeyAction.OpenSettings,
            KeyAction.OpenClipboard,
            KeyAction.ManagePhrases,
            KeyAction.ManageImages,
            KeyAction.VoiceInput,
            KeyAction.VoiceInputSettings,
            is KeyAction.SavePhrase,
            is KeyAction.DeleteClipboardItem,
            is KeyAction.DeletePhrase,
            is KeyAction.WriteImage,
            is KeyAction.SaveImage,
            is KeyAction.DeleteSavedImage,
            is KeyAction.OpenCloudTool,
            KeyAction.AcceptCloudNotice,
            is KeyAction.RunTextTask,
            KeyAction.ApplyTextResult,
            KeyAction.CloseCloudTool,
            KeyAction.OpenHandwriting,
            KeyAction.AcceptHandwriting,
            KeyAction.RetryHandwritingDownload,
            KeyAction.CloseHandwriting,
            KeyAction.DismissWhatsNew,
            is KeyAction.SetKeyboardHeight,
            is KeyAction.SetSplitKeyboard,
            KeyAction.ToggleSimplified -> Unit
        }
    }

    /** 要不要顯示新版簡介。全新安裝的話當作已經看過，之後更新了才顯示新的簡介。 */
    private fun checkWhatsNew(): Boolean {
        if (settingsStore.settings.value.whatsNewSeen >= WhatsNew.VERSION) return false
        val updated = WhatsNew.updated(this)
        if (!updated) settingsStore.update { it.copy(whatsNewSeen = WhatsNew.VERSION) }
        return updated
    }

    /** 密碼欄位和要求不學習的欄位（無痕模式）不數。 */
    private fun recordUsage(event: UsageEvent) {
        if (learning && !passwordField) usageStats.record(event)
    }

    /** 手寫不數進使用統計（docs/spec/v1.md 的「手寫」）。 */
    private val WriteKind.usageEvent: UsageEvent?
        get() = when (this) {
            WriteKind.Chinese -> UsageEvent.Chinese
            WriteKind.Association -> UsageEvent.Association
            WriteKind.English -> UsageEvent.English
            WriteKind.EnglishSuggestion -> UsageEvent.EnglishSuggestion
            WriteKind.Translation -> UsageEvent.Translation
            WriteKind.Handwriting -> null
        }

    /** 由按鍵動作得出的使用統計項目；寫入文字的由 TypingSession 的 onWrite 數，這裏不重複。 */
    private val KeyAction.usageEvent: UsageEvent?
        get() = when (this) {
            is KeyAction.CommitEmoji -> UsageEvent.Emoji
            is KeyAction.PickKeywordEmoji -> UsageEvent.KeywordEmoji
            is KeyAction.WriteClipboardItem -> UsageEvent.ClipboardItem
            is KeyAction.WritePhrase -> UsageEvent.Phrase
            is KeyAction.SavePhrase -> UsageEvent.SavePhrase
            is KeyAction.WriteImage -> UsageEvent.Image
            is KeyAction.SaveImage -> UsageEvent.SaveImage
            KeyAction.OpenClipboard -> UsageEvent.ClipboardPanel
            is KeyAction.FinishBackwardSelection -> if (delete) UsageEvent.DeleteSwipe else null
            is KeyAction.ForgetCandidate -> UsageEvent.Forget
            KeyAction.Copy -> UsageEvent.Copy
            KeyAction.Paste -> UsageEvent.Paste
            KeyAction.SelectAll -> UsageEvent.SelectAll
            KeyAction.OpenSettings -> UsageEvent.OpenSettings
            KeyAction.ShowInputMethodPicker -> UsageEvent.KeyboardSwitch
            KeyAction.VoiceInput -> UsageEvent.VoiceInput
            KeyAction.HideKeyboard -> UsageEvent.HideKeyboard
            else -> null
        }

    private fun findVoiceInput() = getSystemService(InputMethodManager::class.java)?.enabledVoiceInput(packageName)

    /**
     * 切換到語音輸入法，用完由它切換回來；沒有語音輸入法就切換到鍵盤上有咪高峰鍵的輸入法。
     * 剛好被停用了的話，再按就會提示到設定啟用。
     */
    private fun switchToVoiceInput() {
        val target = findVoiceInput() ?: run {
            voiceInput = VoiceInputKey.NotEnabled
            return
        }
        runCatching {
            val subtype = target.subtype
            if (subtype != null) switchInputMethod(target.method.id, subtype) else switchInputMethod(target.method.id)
        }.onFailure { Log.w(TAG, "無法切換到語音輸入法", it) }
    }

    /** 工具列的「翻譯」或「改寫」。已經打開同一個面板的話，只重新讀原文。 */
    private fun openCloudTool(tool: CloudTool) {
        if (tool == cloudTool) refreshCloudSource() else startCloudTool(tool)
    }

    /** 開始用翻譯面板或改寫面板：在背景讀原文；之前未完成的處理不再理會。 */
    private fun startCloudTool(tool: CloudTool) {
        cloudJob?.cancel()
        cloudSourceJob?.cancel()
        cloudTool = tool
        cloudSource = null
        cloudText = cloudText.copy(
            remaining = allowance.remaining(LocalDate.now()),
            source = "",
            status = CloudTextStatus.Ready,
        )
        val connection = currentInputConnection
        val selection = hasSelection
        cloudSourceJob = lifecycleScope.launch {
            val read = withContext(cloudSourceDispatcher) {
                SourceText.read(readOnlySourceField(connection), selection)
            }
            if (cloudTool == tool && cloudText.status !is CloudTextStatus.Working && cloudText.status !is CloudTextStatus.Done) {
                cloudText = cloudText.copy(source = read.preview, status = read.status)
            }
        }
    }

    /**
     * 選取範圍變了：在背景重新讀原文，例如原文太長時選取了其中一部分。處理中或已有結果時不變，取代前會再核對。
     * 原文沒有變的話，保留失敗的訊息。
     */
    private fun refreshCloudSource() {
        val status = cloudText.status
        if (cloudTool == null || status is CloudTextStatus.Working || status is CloudTextStatus.Done) return
        cloudSourceJob?.cancel()
        val connection = currentInputConnection
        val selection = hasSelection
        cloudSourceJob = lifecycleScope.launch {
            val read = withContext(cloudSourceDispatcher) {
                SourceText.read(readOnlySourceField(connection), selection)
            }
            val currentStatus = cloudText.status
            if (cloudTool == null || currentStatus is CloudTextStatus.Working || currentStatus is CloudTextStatus.Done) return@launch
            val unchanged = read.preview == cloudText.source &&
                (read.status == currentStatus || currentStatus is CloudTextStatus.Failed && read is SourceRead.Found)
            if (!unchanged) cloudText = cloudText.copy(source = read.preview, status = read.status)
        }
    }

    /** 翻譯面板或改寫面板的選項：把原文送出處理。只有成功才計入每日次數。 */
    private fun runTextTask(task: TextTask) {
        if (!cloudText.noticeAccepted || cloudText.status == CloudTextStatus.Working(task)) return
        // 以鍵盤正在顯示的面板為準。
        if (task.tool != cloudTool) {
            cloudJob?.cancel()
            cloudSourceJob?.cancel()
            cloudTool = task.tool
            cloudSource = null
        }
        if (allowance.remaining(LocalDate.now()) == 0) {
            cloudText = cloudText.copy(remaining = 0)
            return
        }
        cloudSourceJob?.cancel()
        cloudJob?.cancel()
        val connection = currentInputConnection
        val selection = hasSelection
        cloudText = cloudText.copy(status = CloudTextStatus.Working(task))
        cloudJob = lifecycleScope.launch {
            // 按下時在背景再讀一次原文：打開面板之後文字框可能改動過。
            val read = withContext(cloudSourceDispatcher) {
                SourceText.read(readOnlySourceField(connection), selection)
            }
            if (read !is SourceRead.Found) {
                cloudText = cloudText.copy(source = read.preview, status = read.status)
                return@launch
            }
            val source = read.source
            cloudSource = source
            cloudText = cloudText.copy(source = read.preview, status = CloudTextStatus.Working(task))
            val outcome = withContext(Dispatchers.IO) { cloudClient.run(task, source.trimmed) }
            if (outcome is CloudTextClient.Outcome.Done) {
                allowanceLoad.join()
                allowance = allowance.use(LocalDate.now())
                allowanceWriter.save(allowance)
                recordUsage(if (task.tool == CloudTool.Translation) UsageEvent.CloudTranslation else UsageEvent.Rewrite)
            }
            cloudText = cloudText.copy(
                remaining = allowance.remaining(LocalDate.now()),
                status = when (outcome) {
                    is CloudTextClient.Outcome.Done -> CloudTextStatus.Done(task, outcome.result)
                    CloudTextClient.Outcome.Busy -> CloudTextStatus.Failed(task, FailReason.Busy)
                    CloudTextClient.Outcome.Offline -> CloudTextStatus.Failed(task, FailReason.Offline)
                    CloudTextClient.Outcome.Failed -> CloudTextStatus.Failed(task, FailReason.Error)
                },
            )
        }
    }

    /** 用結果取代原文；文字框改動過就不取代，並提示。面板按下「取代」後即刻關閉，所以先記下需要的欄位。 */
    private fun applyTextResult() {
        val done = cloudText.status as? CloudTextStatus.Done ?: return
        val source = cloudSource ?: return
        val connection = currentInputConnection ?: return
        val selection = hasSelection
        lifecycleScope.launch {
            val current = withContext(cloudSourceDispatcher) {
                source.matchingCurrent(SourceText.read(readOnlySourceField(connection), selection))
            }
            if (currentInputConnection === connection && current != null) {
                val text = source.withResult(done.result)
                if (current.selection) {
                    editor.replaceSelection(text)
                } else {
                    editor.replaceAroundCursor(current.before, current.after, text)
                }
                // 文字框的內容換了，自動大寫等狀態要重新看。
                session?.finish()
                session?.start()
            } else {
                Toast.makeText(this@GInputImeService, R.string.cloud_changed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * 切換繁簡中文輸出模式，並即時更新目前候選字／聯想詞；
     * 若文字框內已有已輸入的中文，同時自動將其轉為目標字體（啟用簡體時繁→簡，關閉時簡→繁）。
     */
    private fun toggleSimplified() {
        val next = !simplifiedChinese
        simplifiedChinese = next
        settingsStore.update { it.copy(simplifiedChinese = next) }
        session?.refreshCandidatesForSettings()
        convertFieldScriptTo(simplified = next)
    }

    /**
     * 把文字框內已打出的文字自動轉為目標字體（簡體或繁體）。
     * 文字框空白、讀不到或沒有可轉換字元時安靜略過，只保留輸出模式切換。
     */
    private fun convertFieldScriptTo(simplified: Boolean) {
        val connection = currentInputConnection ?: return
        val selection = hasSelection
        val activeComposition = keyboardState.composition
        scriptConvertJob?.cancel()
        scriptConvertJob = lifecycleScope.launch {
            if (activeComposition.isNotEmpty()) {
                val before = withContext(cloudSourceDispatcher) {
                    readOnlySourceField(connection).textBeforeCursor(SourceText.MAX_LENGTH + 1)
                }
                if (before.length > SourceText.MAX_LENGTH) {
                    Toast.makeText(
                        this@GInputImeService,
                        getString(R.string.convert_script_too_long, SourceText.MAX_LENGTH),
                        Toast.LENGTH_SHORT,
                    ).show()
                    return@launch
                }
                if (!before.endsWith(activeComposition)) return@launch
                val committedBefore = before.dropLast(activeComposition.length)
                if (committedBefore.isEmpty()) return@launch
                val convertedBefore = withContext(Dispatchers.Default) {
                    if (simplified) {
                        OpenCcChineseConverter.toSimplified(committedBefore)
                    } else {
                        OpenCcChineseConverter.toTraditional(committedBefore)
                    }
                }
                if (convertedBefore == committedBefore) return@launch
                if (currentInputConnection !== connection || keyboardState.composition != activeComposition) return@launch
                editor.beginBatchEdit()
                editor.setComposingText("")
                editor.finishComposingText()
                editor.replaceAroundCursor(committedBefore.length, 0, convertedBefore)
                editor.setComposingText(activeComposition)
                editor.endBatchEdit()
                return@launch
            }

            val read = withContext(cloudSourceDispatcher) {
                SourceText.read(readOnlySourceField(connection), selection)
            }
            when (read) {
                SourceRead.Empty, SourceRead.Unreadable -> return@launch
                SourceRead.TooLong -> {
                    Toast.makeText(
                        this@GInputImeService,
                        getString(R.string.convert_script_too_long, SourceText.MAX_LENGTH),
                        Toast.LENGTH_SHORT,
                    ).show()
                    return@launch
                }
                is SourceRead.Found -> Unit
            }
            val source = read.source
            val converted = withContext(Dispatchers.Default) {
                if (simplified) {
                    OpenCcChineseConverter.toSimplified(source.trimmed)
                } else {
                    OpenCcChineseConverter.toTraditional(source.trimmed)
                }
            }
            if (converted == source.trimmed) return@launch
            if (currentInputConnection !== connection) return@launch
            val current = withContext(cloudSourceDispatcher) {
                source.matchingCurrent(SourceText.read(readOnlySourceField(connection), hasSelection))
            }
            if (currentInputConnection === connection && current != null) {
                val text = source.withResult(converted)
                if (current.selection) {
                    editor.replaceSelection(text)
                } else {
                    editor.replaceAroundCursor(current.before, current.after, text)
                }
                session?.refreshCursorContext()
            }
        }
    }

    /** 離開翻譯面板或改寫面板：未完成的處理不再理會，也不保留原文和結果。 */
    private fun closeCloudTool() {
        cloudJob?.cancel()
        cloudJob = null
        cloudSourceJob?.cancel()
        cloudSourceJob = null
        cloudTool = null
        cloudSource = null
        cloudText = cloudText.copy(source = "", status = CloudTextStatus.Ready)
    }

    /** 在背景執行緒向固定的 InputConnection 讀取原文；前一次呼叫已卡住逾時就略過第二次呼叫。 */
    private fun readOnlySourceField(connection: InputConnection?): SourceField = object : SourceField {
        private var stalled = false

        override fun selectedText(): String? =
            runCatching { connection?.getSelectedText(0)?.toString() }.getOrNull()

        override fun textBeforeCursor(length: Int): String {
            if (connection == null) return ""
            val started = SystemClock.elapsedRealtime()
            val text = runCatching { connection.getTextBeforeCursor(length, 0)?.toString().orEmpty() }.getOrDefault("")
            stalled = SystemClock.elapsedRealtime() - started >= CURSOR_CONTEXT_STALL_MILLIS
            return text
        }

        override fun textAfterCursor(length: Int): String {
            if (connection == null || stalled) return ""
            return runCatching { connection.getTextAfterCursor(length, 0)?.toString().orEmpty() }.getOrDefault("")
        }

        override fun replaceSelection(text: String) = Unit
        override fun replaceAroundCursor(before: Int, after: Int, text: String) = Unit
    }

    /**
     * 在背景向文字框查詢游標處的自動大寫和游標前文字。
     * RemoteInputConnection 的查詢最多會阻塞 2 秒；在主執行緒直接呼叫的話，對方 App 慢或卡住時連按兩鍵就會觸發 ANR。
     * 連續按鍵會取消尚未執行的舊查詢；若前一個查詢已經卡住逾時，就不必再做第二個查詢，保留現有狀態。
     */
    private fun readCursorContext(
        needCaps: Boolean,
        needTextBefore: Boolean,
        deliver: (CursorContext) -> Unit,
    ) {
        val connection = currentInputConnection
        val info = currentInputEditorInfo
        val checkCaps = needCaps && info?.requestsAutoCapitalize() == true
        if (!checkCaps && !needTextBefore) {
            cursorContextJob?.cancel()
            deliver(CursorContext(capsMode = if (needCaps) false else null))
            return
        }
        if (connection == null) {
            cursorContextJob?.cancel()
            deliver(CursorContext(capsMode = if (needCaps) false else null, textBefore = if (needTextBefore) "" else null))
            return
        }
        val inputType = info?.inputType ?: 0
        cursorContextJob?.cancel()
        cursorContextJob = lifecycleScope.launch {
            val context = withContext(cursorContextDispatcher) {
                var stalled = false
                val capsMode = when {
                    !needCaps -> null
                    !checkCaps -> false
                    else -> {
                        val started = SystemClock.elapsedRealtime()
                        val result = runCatching { connection.getCursorCapsMode(inputType) != 0 }.getOrNull()
                        stalled = SystemClock.elapsedRealtime() - started >= CURSOR_CONTEXT_STALL_MILLIS
                        if (stalled) null else result
                    }
                }
                val textBefore = if (needTextBefore && !stalled && isActive) {
                    runCatching {
                        connection.getTextBeforeCursor(TypingSession.PUNCTUATION_CONTEXT_LENGTH, 0)?.toString()
                    }.getOrNull()
                } else {
                    null
                }
                CursorContext(capsMode = capsMode, textBefore = textBefore)
            }
            deliver(context)
        }
    }

    /** 在背景讀取游標前最多 length 個字元（換相關符號和核對智能刪空格用）。 */
    private fun readTextBefore(length: Int, deliver: (String?) -> Unit) {
        val connection = currentInputConnection
        if (connection == null) {
            cursorTextJob?.cancel()
            deliver("")
            return
        }
        cursorTextJob?.cancel()
        cursorTextJob = lifecycleScope.launch {
            val text = withContext(cursorContextDispatcher) {
                runCatching { connection.getTextBeforeCursor(length, 0)?.toString() }.getOrNull()
            }
            deliver(text)
        }
    }

    /** 在背景讀取 Delete 鍵向左掃所需的游標位置和游標前文字；若讀位置已逾時就略過讀文字。 */
    private fun readBackwardContext(deliver: (BackwardContext?) -> Unit) {
        val connection = currentInputConnection
        if (connection == null) {
            backwardContextJob?.cancel()
            deliver(null)
            return
        }
        backwardContextJob?.cancel()
        backwardContextJob = lifecycleScope.launch {
            val context = withContext(cursorContextDispatcher) {
                val started = SystemClock.elapsedRealtime()
                val request = ExtractedTextRequest().apply { hintMaxChars = TypingSession.BACKWARD_CONTEXT_LENGTH }
                val extracted = runCatching { connection.getExtractedText(request, 0) }.getOrNull()
                val cursor = if (extracted == null || extracted.selectionEnd < 0) {
                    null
                } else {
                    extracted.startOffset + extracted.selectionEnd
                }
                val stalled = SystemClock.elapsedRealtime() - started >= CURSOR_CONTEXT_STALL_MILLIS
                if (cursor == null || stalled || !isActive) {
                    null
                } else {
                    val before = runCatching {
                        connection.getTextBeforeCursor(TypingSession.BACKWARD_CONTEXT_LENGTH, 0)?.toString()
                    }.getOrNull()
                    before?.let { BackwardContext(cursor, it) }
                }
            }
            deliver(context)
        }
    }

    /**
     * 手寫板的筆跡改變了：辨識整個字，候選列列出結果。筆跡清走了就收起候選字。
     * 游標前的文字只交給手機上的 ML Kit 提高準確度，不會送出；獨立執行緒加上短逾時，對方 App 卡住也不拖慢出字。
     */
    private fun recognizeHandwriting(ink: InkStrokes) {
        handwritingJob?.cancel()
        handwritingContextJob?.cancel()
        if (ink.isEmpty || !handwritingEnabled || !handwriting.accepted) {
            handwriting = handwriting.copy(candidates = emptyList())
            return
        }
        val connection = currentInputConnection
        val fallback = session?.knownTextBefore(Handwriting.PRE_CONTEXT_LENGTH).orEmpty()
        val query = lifecycleScope.async(handwritingContextDispatcher) {
            runCatching { connection?.getTextBeforeCursor(Handwriting.PRE_CONTEXT_LENGTH, 0)?.toString() }.getOrNull()
        }
        handwritingContextJob = query
        handwritingJob = lifecycleScope.launch {
            val before = withTimeoutOrNull(HANDWRITING_CONTEXT_TIMEOUT_MILLIS) { query.await() } ?: fallback
            val raw = Handwriting.get(applicationContext).recognize(ink, before)
            val candidates = if (simplifiedChinese) {
                withContext(Dispatchers.Default) { raw.map(OpenCcChineseConverter::toSimplified).distinct() }
            } else {
                raw
            }
            handwriting = handwriting.copy(candidates = candidates)
        }
    }

    /** 不再理會未完成的辨識，收起手寫的候選字。 */
    private fun clearHandwriting() {
        handwritingJob?.cancel()
        handwritingJob = null
        handwritingContextJob?.cancel()
        handwritingContextJob = null
        if (handwriting.candidates.isNotEmpty()) handwriting = handwriting.copy(candidates = emptyList())
    }

    /** 面板顯示的原文：去掉前後空白；讀不到原文就是空白。 */
    private val SourceRead.preview: String
        get() = (this as? SourceRead.Found)?.source?.trimmed.orEmpty()

    private val SourceRead.status: CloudTextStatus
        get() = when (this) {
            is SourceRead.Found -> CloudTextStatus.Ready
            SourceRead.Empty -> CloudTextStatus.NoText
            SourceRead.TooLong -> CloudTextStatus.TooLong
            SourceRead.Unreadable -> CloudTextStatus.Unreadable
        }

    private fun clearMemory() {
        val engine = engine
        memoryClearPending = engine == null
        engine?.clearMemory()
    }

    private fun rememberEmoji(emoji: String) {
        recentEmoji = (listOf(emoji) + recentEmoji.filter { it != emoji }).take(EmojiRecentsFile.MAX_RECENTS)
        recentsWriter.save(recentEmoji)
    }

    /** 已有的常用短語只移到最前；滿了就不加，並提示。 */
    private fun savePhrase(text: String) {
        val current = phraseStore.phrases.value
        val message = if (current.full && text !in current.items) {
            getString(R.string.phrases_full, SavedPhrases.MAX_PHRASES)
        } else {
            phraseStore.update { it.add(text) }
            getString(R.string.phrase_saved)
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    /** 把剪貼簿歷史的一張圖片存成常用圖片；已有的只移到最前，滿了就不加，並提示。 */
    private fun saveImage(name: String) {
        lifecycleScope.launch {
            val result = savedImageStore.addFromClipboard(name)
            val message = when {
                result.added > 0 -> getString(R.string.image_saved)
                result.full > 0 -> getString(R.string.saved_images_full, SavedImages.MAX_IMAGES)
                else -> getString(R.string.image_not_saved)
            }
            Toast.makeText(this@GInputImeService, message, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * 用 Commit Content API 把圖片交給文字框所在的 App，只讓它暫時讀取這一張（ImageProvider）。
     * 面板只在文字框接受這種圖片時才送來；這裏再查一次，以防文字框剛換了。在背景送出以免對方 App 卡住主執行緒，完成後重啟打字狀態。
     */
    private fun writeImage(image: ImageRef) {
        val connection = currentInputConnection ?: return
        val info = currentInputEditorInfo ?: return
        val type = ImageType.fromName(image.name) ?: return
        if (!ClipImage.accepts(image.name, EditorInfoCompat.getContentMimeTypes(info).toList())) return
        session?.finish()
        val content = InputContentInfoCompat(
            ImageProvider.uri(this, image),
            ClipDescription(getString(if (type == ImageType.Gif) R.string.clipboard_gif else R.string.clipboard_image), arrayOf(type.mimeType)),
            null,
        )
        writeImageJob?.cancel()
        writeImageJob = lifecycleScope.launch {
            val written = withContext(Dispatchers.IO) {
                runCatching {
                    InputConnectionCompat.commitContent(
                        connection,
                        info,
                        content,
                        InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION,
                        null,
                    )
                }.getOrDefault(false)
            }
            if (!written) Toast.makeText(this@GInputImeService, R.string.clipboard_image_not_accepted, Toast.LENGTH_SHORT).show()
            if (currentInputConnection === connection) session?.start()
        }
    }

    /** 載入剪貼簿歷史，開始記錄系統剪貼簿，並補記 GInput 啟動前複製的文字。 */
    private suspend fun startClipboardHistory() {
        val saved = withContext(Dispatchers.IO) {
            if (settingsStore.settings.value.clipboardHistory) {
                ClipboardHistoryFile.load(applicationContext)
            } else {
                // 關了的話檔案應該已經刪掉；以防萬一再刪一次。
                ClipboardHistoryFile.delete(applicationContext)
                ClipboardHistory()
            }
        }
        // 載入期間關了剪貼簿歷史的話，就不用載入的項目。
        if (settingsStore.settings.value.clipboardHistory) clipboardHistory = saved
        // 刪去歷史以外的圖片，例如上次寫了一半的檔案。這時還未開始記錄，沒有正在讀入的圖片。
        val keep = clipboardHistory.imageNames
        withContext(clipboardImageFiles) { ImageFiles.deleteExcept(applicationContext, ImageSource.Clipboard, keep) }
        clipboardManager = getSystemService(ClipboardManager::class.java)?.also {
            it.addPrimaryClipChangedListener(clipListener)
        }
        recordClip(startup = true)
        purgeClipboard()
    }

    /**
     * 系統剪貼簿有新複製的內容時記下；startup 是 GInput 啟動時補記保留時間內複製、未見過的文字。
     * 鍵盤正在密碼欄位或無痕欄位的話，補記也不記，只當作見過：GInput 剛啟動時，那段文字可能是在這個欄位複製的。
     * 規則見 docs/spec/v1.md 的「剪貼簿和常用短語」。
     */
    private fun recordClip(startup: Boolean) {
        if (!settingsStore.settings.value.clipboardHistory) return
        // 例外的訊息可能帶有複製的文字，所以讀不到就算，不記錄。
        val clip = runCatching { clipboardManager?.primaryClip }.getOrNull() ?: return
        val now = System.currentTimeMillis()
        val copiedAt = clip.description.timestamp.takeIf { it > 0 } ?: now
        if (startup && (copiedAt <= clipboardHistory.lastSeen || ClipboardHistory.expired(copiedAt, now, clipboardKeepMillis))) return
        val item = if (clip.itemCount > 0) clip.getItemAt(0) else null
        val record = item != null && !clip.description.isSensitive() && clipboardAllowedHere()
        // 圖片：剪貼簿只有連結，而且很快會失效，所以現在就抄一份。類型和大小在讀入時檢查。
        val uri = item?.uri
        if (record && uri != null && clip.description.hasMimeType("image/*")) {
            updateHistory(clipboardHistory.seen(copiedAt))
            importClipboardImage(uri, copiedAt)
            return
        }
        // 文字；影片、檔案等只有連結的內容，text 是 null，不記。
        val text = item?.text?.toString()
        updateHistory(
            if (text != null && record) clipboardHistory.add(text, copiedAt) else clipboardHistory.seen(copiedAt),
        )
    }

    /** 在背景讀入剪貼簿的圖片，存好了才加進剪貼簿歷史；不是收的類型、太大或讀不到就不記。 */
    private fun importClipboardImage(uri: Uri, copiedAt: Long) {
        lifecycleScope.launch {
            val name = withContext(clipboardImageFiles) {
                ImageFiles.import(contentResolver, uri, ImageSource.Clipboard, applicationContext)
            } ?: return@launch
            // 讀入期間關了剪貼簿歷史的話，就不記，並刪掉剛存的檔案。
            if (settingsStore.settings.value.clipboardHistory) updateHistory(clipboardHistory.addImage(name, copiedAt))
            if (name !in clipboardHistory.imageNames) deleteClipboardImages(setOf(name))
        }
    }

    /** 刪除剪貼簿歷史不再用的圖片檔。 */
    private fun deleteClipboardImages(names: Set<String>) {
        if (names.isEmpty()) return
        lifecycleScope.launch {
            withContext(clipboardImageFiles) {
                // 輪到刪除時再看一次：同一張圖片可能剛再複製，又加回歷史。
                val inUse = clipboardHistory.imageNames
                names.filter { it !in inUse }.forEach { ImageRef(ImageSource.Clipboard, it).file(applicationContext).delete() }
            }
        }
    }

    /** 鍵盤正在密碼欄位（包括數字密碼）或要求不學習的欄位（例如無痕模式）時，複製的不記錄。 */
    private fun clipboardAllowedHere(): Boolean {
        val info = currentInputEditorInfo
        if (!currentInputStarted || info == null) return true
        return !info.isPassword() && info.allowsLearning()
    }

    private fun updateHistory(next: ClipboardHistory) {
        if (next != clipboardHistory) {
            val removed = clipboardHistory.imageNames - next.imageNames
            clipboardHistory = next
            historyWriter.save(next)
            deleteClipboardImages(removed)
        }
        schedulePurge()
    }

    /** 刪去過期的項目（連檔案）。 */
    private fun purgeClipboard() = updateHistory(clipboardHistory.fresh(System.currentTimeMillis(), clipboardKeepMillis))

    /** 剪貼簿歷史每一項保留多久（設定）；null 是不限時間。 */
    private val clipboardKeepMillis: Long?
        get() = settingsStore.settings.value.clipboardRetention.millis

    /**
     * 到最早的一項過期時刪去它。delay 在手機睡眠時不計時間，可能遲了才刪，
     * 所以打開鍵盤和剪貼簿面板時也會刪一次。
     */
    private fun schedulePurge() {
        purgeJob?.cancel()
        val expiry = clipboardHistory.nextExpiry(clipboardKeepMillis) ?: return
        purgeJob = lifecycleScope.launch {
            delay((expiry - System.currentTimeMillis()).coerceAtLeast(MIN_PURGE_DELAY_MILLIS))
            purgeClipboard()
        }
    }

    /**
     * App 標記為敏感的內容，例如密碼管理器複製的密碼。鍵是 ClipDescription.EXTRA_IS_SENSITIVE（Android 13），
     * 之前的版本也有 App 用同一個鍵。
     */
    private fun ClipDescription.isSensitive(): Boolean = extras?.getBoolean(EXTRA_IS_SENSITIVE) == true

    /** 在背景寫檔；連續改動時只寫最新的一份。記錄錯誤時不會帶有檔案內容。 */
    private inner class LatestWriter<T : Any>(private val name: String, private val write: (T) -> Unit) {
        private val lock = Mutex()
        private val pending = AtomicReference<T?>(null)

        fun save(value: T) {
            pending.set(value)
            lifecycleScope.launch(Dispatchers.IO) {
                lock.withLock {
                    val latest = pending.getAndSet(null) ?: return@withLock
                    runCatching { write(latest) }.onFailure { Log.e(TAG, "無法儲存$name", it) }
                }
            }
        }
    }

    private companion object {
        const val TAG = "GInput"
        const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"
        const val MIN_PURGE_DELAY_MILLIS = 1_000L

        /** 跨行程查詢超過這個時間視為對方 App 卡住，略過後續查詢並保留現有狀態。 */
        const val CURSOR_CONTEXT_STALL_MILLIS = 1_000L

        /** 手寫辨識等待游標前文字的上限：逾時就即刻改用本機記住的文字，不拖慢出字。 */
        const val HANDWRITING_CONTEXT_TIMEOUT_MILLIS = 150L
    }
}
