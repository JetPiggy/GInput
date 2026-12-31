package com.jetpiggy.ginput.typing

import com.jetpiggy.ginput.engine.CandidateEngine
import com.jetpiggy.ginput.engine.CandidateMemory
import com.jetpiggy.ginput.engine.CangjieGeneration
import com.jetpiggy.ginput.engine.CharacterEntry
import com.jetpiggy.ginput.engine.EmojiKeywords
import com.jetpiggy.ginput.engine.EngineSettings
import com.jetpiggy.ginput.engine.FakeDictionary
import com.jetpiggy.ginput.engine.JyutpingEntry
import com.jetpiggy.ginput.engine.LearnedPair
import com.jetpiggy.ginput.engine.PairMemory
import com.jetpiggy.ginput.engine.Scheme
import com.jetpiggy.ginput.engine.SentencePart
import com.jetpiggy.ginput.engine.WordEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TypingSessionTest {

    private fun entry(character: String, frequency: Int) =
        CharacterEntry(character, CangjieGeneration.Third, frequency, windowsRank = 0, colloquial = false)

    private fun symbol(character: String) =
        CharacterEntry(character, CangjieGeneration.Third, frequency = 0, windowsRank = 0, colloquial = false, symbol = true)

    private val engine = CandidateEngine(
        FakeDictionary(
            characters = mapOf(
                (Scheme.Quick to "ab") to listOf(entry("明", 10), entry("晴", 5)),
                (Scheme.Quick to "ok") to listOf(entry("你", 10)),
                (Scheme.Quick to "i") to listOf(entry("戈", 1)),
            ),
            words = mapOf("明" to listOf(WordEntry("天", 100, false), WordEntry("白", 50, false))),
        ),
    )
    private var settings = TypingSettings()
    private var now = 0L

    private fun session(
        editor: Editor,
        field: FieldKind = FieldKind.Text,
        composing: Boolean = true,
        engine: CandidateEngine? = this.engine,
        learning: Boolean = true,
        offerCompletions: Boolean = true,
        emojiKeywords: EmojiKeywords? = null,
    ) = TypingSession(
        editor, field, composing, { settings }, { engine }, { emojiKeywords }, { now }, learning, offerCompletions,
    ).also { it.start() }

    private fun TypingSession.type(letters: String) = letters.forEach { letter(it) }

    private val TypingSession.candidateTexts get() = state.candidates.map { it.text }

    @Test
    fun lettersComposeAndShowCandidates() {
        val editor = FakeEditor()
        val session = session(editor)
        session.type("ab")
        assertEquals("ab", editor.composing)
        assertEquals(listOf("明", "晴"), session.candidateTexts)
        assertEquals(listOf("ab"), session.state.englishSuggestions)
        assertFalse(session.state.markTopCandidate)
    }

    @Test
    fun spaceWritesEnglishByDefault() {
        val editor = FakeEditor()
        val session = session(editor)
        session.type("ok")
        session.space()
        assertEquals("ok ", editor.text)
        assertEquals("", editor.composing)
        assertTrue(session.state.candidates.isEmpty())
    }

    @Test
    fun candidateWritesChineseAndShowsAssociations() {
        val editor = FakeEditor()
        val session = session(editor)
        session.type("ab")
        session.candidate("明")
        assertEquals("明", editor.text)
        assertEquals(listOf("天", "白"), session.state.associations)
    }

    @Test
    fun associationsChainAndCanBeDismissed() {
        val editor = FakeEditor()
        val session = session(editor)
        session.type("ab")
        session.candidate("明")
        session.association("天")
        assertEquals("明天", editor.text)
        assertTrue(session.state.associations.isEmpty())

        session.type("ab")
        session.candidate("明")
        session.dismissFollowUps()
        assertTrue(session.state.associations.isEmpty())
    }

    @Test
    fun typingHidesAssociations() {
        val editor = FakeEditor()
        val session = session(editor)
        session.type("ab")
        session.candidate("明")
        session.letter('a')
        assertTrue(session.state.associations.isEmpty())
        assertEquals("a", editor.composing)
    }

    private val keywords = EmojiKeywords(mapOf("明天" to listOf("🌅", "☀️"), "天" to listOf("🌌")))

    @Test
    fun keywordEmojiFollowTheLongestKeywordBeforeTheCursor() {
        settings = TypingSettings(emojiKeywords = true)
        val editor = FakeEditor()
        val session = session(editor, emojiKeywords = keywords)
        session.type("ab")
        session.candidate("明")
        assertTrue(session.state.keywordEmoji.isEmpty())
        // 「天」沒有聯想，Emoji 照出。
        session.association("天")
        assertEquals(listOf("🌅", "☀️"), session.state.keywordEmoji)
        assertTrue(session.state.associations.isEmpty())
        session.symbol("🌅")
        assertEquals("明天🌅", editor.text)
        assertTrue(session.state.keywordEmoji.isEmpty())
    }

    @Test
    fun keywordEmojiHideWithAssociations() {
        settings = TypingSettings(emojiKeywords = true)
        val editor = FakeEditor("明")
        val session = session(editor, emojiKeywords = EmojiKeywords(mapOf("明明" to listOf("💡"))))
        session.type("ab")
        session.candidate("明")
        assertEquals(listOf("💡"), session.state.keywordEmoji)
        assertEquals(listOf("天", "白"), session.state.associations)
        session.dismissFollowUps()
        assertTrue(session.state.keywordEmoji.isEmpty())

        session.type("ab")
        session.candidate("明")
        session.letter('a')
        assertTrue(session.state.keywordEmoji.isEmpty())
    }

    @Test
    fun keywordEmojiOnlyLookAtTheWrittenTextWhenTheAppIsBehind() {
        settings = TypingSettings(emojiKeywords = true)
        val editor = FakeEditor("開心")
        // 寫入後讀到的仍是舊文字，像稍後才套用寫入的 App。
        val behind = object : Editor by editor {
            override fun textBeforeCursor(length: Int) = "開心"
        }
        val session = session(behind, emojiKeywords = EmojiKeywords(mapOf("開心" to listOf("😊"), "天" to listOf("🌌"))))
        session.type("ab")
        session.candidate("明")
        assertTrue(session.state.keywordEmoji.isEmpty())
        session.association("天")
        assertEquals(listOf("🌌"), session.state.keywordEmoji)
        assertEquals("開心明天", editor.text)
    }

    @Test
    fun keywordEmojiAreOffByDefault() {
        val editor = FakeEditor()
        val session = session(editor, emojiKeywords = keywords)
        session.type("ab")
        session.candidate("明")
        session.association("天")
        assertTrue(session.state.keywordEmoji.isEmpty())
    }

    @Test
    fun selectChineseModeWritesTheTopCandidateWithSpace() {
        settings = TypingSettings(spaceMode = SpaceMode.SelectChinese)
        val editor = FakeEditor()
        val session = session(editor)
        session.type("ab")
        assertTrue(session.state.markTopCandidate)
        session.space()
        assertEquals("明", editor.text)
        session.type("xyz")
        session.space()
        assertEquals("明xyz ", editor.text)
    }

    @Test
    fun splitSpaceChineseHalfWritesTheTopCandidate() {
        settings = TypingSettings(spaceMode = SpaceMode.Split)
        val editor = FakeEditor()
        val session = session(editor)
        session.type("ab")
        assertTrue(session.state.markTopCandidate)
        session.space(SpaceChoice.Chinese)
        assertEquals("明", editor.text)
        // 沒有候選字時，選中文的一半也當英文寫入。
        session.type("xyz")
        session.space(SpaceChoice.Chinese)
        assertEquals("明xyz ", editor.text)
    }

    @Test
    fun splitSpaceEnglishHalfWritesTheLetters() {
        settings = TypingSettings(spaceMode = SpaceMode.Split)
        val editor = FakeEditor()
        val session = session(editor)
        session.type("ab")
        session.space(SpaceChoice.English)
        assertEquals("ab ", editor.text)
        // 沒有組字時兩半都只打空格。
        session.space(SpaceChoice.Chinese)
        session.space(SpaceChoice.English)
        assertEquals("ab   ", editor.text)
    }

    @Test
    fun otherSpaceModesIgnoreTheHalfThatWasPressed() {
        settings = TypingSettings(spaceMode = SpaceMode.WriteEnglish)
        val editor = FakeEditor()
        val session = session(editor)
        session.type("ab")
        session.space(SpaceChoice.Chinese)
        assertEquals("ab ", editor.text)
        settings = TypingSettings(spaceMode = SpaceMode.SelectChinese)
        session.type("ab")
        session.space(SpaceChoice.English)
        // 智能刪空格刪掉了 ab 後面的空格。
        assertEquals("ab明", editor.text)
    }

    @Test
    fun enterWritesComposingLettersWithoutSendingEnter() {
        val editor = FakeEditor()
        val session = session(editor)
        session.type("ok")
        session.enter()
        assertEquals("ok", editor.text)
        assertTrue(editor.keys.isEmpty())
        session.enter()
        assertEquals(listOf("ENTER"), editor.keys)
    }

    @Test
    fun deleteRemovesComposingLettersBeforeText() {
        val editor = FakeEditor("你")
        val session = session(editor)
        session.type("ab")
        session.delete()
        assertEquals("a", editor.composing)
        session.delete()
        assertEquals("", editor.composing)
        assertEquals("你", editor.text)
        assertTrue(editor.keys.isEmpty())
        session.delete()
        assertEquals(listOf("DEL"), editor.keys)
        assertEquals("", editor.text)
    }

    @Test
    fun punctuationFollowsThePreviousCharacter() {
        val editor = FakeEditor()
        val session = session(editor)
        // 欄位開頭出半形，中文之後出全形。
        assertFalse(session.state.fullWidthPunctuation)
        session.punctuation(PunctuationKey.Comma)
        session.type("ab")
        session.candidate("明")
        assertTrue(session.state.fullWidthPunctuation)
        session.punctuation(PunctuationKey.Period)
        assertEquals(",明。", editor.text)
    }

    @Test
    fun punctuationAfterEnglishIsHalfWidthAndRemovesTheAutoSpace() {
        val editor = FakeEditor()
        val session = session(editor)
        session.type("ok")
        session.space()
        assertFalse(session.state.fullWidthPunctuation)
        session.punctuation(PunctuationKey.Comma)
        assertEquals("ok,", editor.text)
    }

    @Test
    fun punctuationWritesComposingLettersAsEnglishFirst() {
        val editor = FakeEditor()
        val session = session(editor)
        session.type("ok")
        assertFalse(session.state.fullWidthPunctuation)
        session.punctuation(PunctuationKey.Period)
        assertEquals("ok.", editor.text)
    }

    @Test
    fun symbolKeysFollowThePreviousCharacterToo() {
        val editor = FakeEditor("你好")
        val session = session(editor)
        assertEquals("！", session.state.punctuation(PunctuationKey.Exclamation))
        session.punctuation(PunctuationKey.Exclamation)
        session.type("ok")
        session.punctuation(PunctuationKey.Question)
        assertEquals("你好！ok?", editor.text)
    }

    @Test
    fun closingParenthesisMatchesTheOpeningOne() {
        val editor = FakeEditor("我哋（Peter")
        val session = session(editor)
        assertEquals("）", session.state.punctuation(PunctuationKey.CloseParenthesis))
        assertEquals("!", session.state.punctuation(PunctuationKey.Exclamation))
        session.punctuation(PunctuationKey.CloseParenthesis)
        assertEquals("我哋（Peter）", editor.text)
    }

    @Test
    fun relatedSymbolsReplaceTheWrittenSymbol() {
        val editor = FakeEditor("你好")
        val session = session(editor)
        session.punctuation(PunctuationKey.Exclamation)
        val related = listOf("！", "!", "！！", "‼", "❗")
        assertEquals(related, session.state.relatedSymbols)
        assertEquals("！", session.state.writtenSymbol)

        session.relatedSymbol("!")
        assertEquals("你好!", editor.text)
        // 列表不變，可以再換。
        assertEquals(related, session.state.relatedSymbols)
        assertEquals("!", session.state.writtenSymbol)
        session.relatedSymbol("！！")
        assertEquals("你好！！", editor.text)

        session.type("ab")
        assertTrue(session.state.relatedSymbols.isEmpty())
    }

    @Test
    fun relatedSymbolIsWrittenAtTheCursorIfTheCursorMoved() {
        val editor = FakeEditor("你好")
        val session = session(editor)
        session.punctuation(PunctuationKey.Period)
        editor.cursor = 1
        session.relatedSymbol("……")
        assertEquals("你……好。", editor.text)
        assertTrue(session.state.relatedSymbols.isEmpty())
    }

    @Test
    fun movingTheCursorSelectingTextOrTappingCloseHidesRelatedSymbols() {
        val editor = FakeEditor("你好")
        val session = session(editor)
        session.punctuation(PunctuationKey.Comma)
        // 寫入後文字框回報的新游標位置：仍然在剛打的符號後面。
        session.selectionChanged(3, 3, -1, -1)
        assertEquals(listOf("，", ",", "、"), session.state.relatedSymbols)
        editor.cursor = 1
        session.selectionChanged(1, 1, -1, -1)
        assertTrue(session.state.relatedSymbols.isEmpty())

        editor.cursor = editor.text.length
        session.punctuation(PunctuationKey.Comma)
        session.selectionChanged(0, 2, -1, -1)
        assertTrue(session.state.relatedSymbols.isEmpty())

        session.punctuation(PunctuationKey.Comma)
        session.dismissFollowUps()
        assertTrue(session.state.relatedSymbols.isEmpty())
    }

    @Test
    fun quotesOfferRelatedSymbolsButOtherSymbolsDoNot() {
        val editor = FakeEditor()
        val session = session(editor)
        session.symbol("\"", offerRelated = true)
        assertEquals(listOf("\"", "“", "”", "「", "」"), session.state.relatedSymbols)
        session.symbol("@", offerRelated = true)
        assertTrue(session.state.relatedSymbols.isEmpty())
    }

    @Test
    fun emailAndUrlFieldsOfferDotComAfterAPeriod() {
        for (field in listOf(FieldKind.Email, FieldKind.Url)) {
            val editor = FakeEditor()
            val session = session(editor, field = field)
            session.type("ok")
            session.punctuation(PunctuationKey.Period)
            assertEquals("$field", listOf(".", ".com"), session.state.relatedSymbols)
            session.relatedSymbol(".com")
            assertEquals("$field", "ok.com", editor.text)
            // 其他符號在這些欄位沒有相關符號。
            session.symbol("@", offerRelated = true)
            assertTrue("$field", session.state.relatedSymbols.isEmpty())
            session.punctuation(PunctuationKey.Comma)
            assertTrue("$field", session.state.relatedSymbols.isEmpty())
        }
    }

    @Test
    fun noRelatedSymbolsInPasswordFieldsOrFieldsThatDoNotCompose() {
        for ((field, composing) in listOf(FieldKind.Password to true, FieldKind.Text to false, FieldKind.Url to false)) {
            val editor = FakeEditor()
            val session = session(editor, field = field, composing = composing)
            session.punctuation(PunctuationKey.Period)
            assertTrue("$field", session.state.relatedSymbols.isEmpty())
        }
    }

    @Test
    fun autoSpaceIsRemovedBeforeChinese() {
        val editor = FakeEditor()
        val session = session(editor)
        session.type("ok")
        session.space()
        session.type("ab")
        session.candidate("明")
        assertEquals("ok明", editor.text)
    }

    @Test
    fun autoSpaceIsRemovedBeforeASymbol() {
        val engine = CandidateEngine(FakeDictionary(characters = mapOf((Scheme.Quick to "zd") to listOf(symbol("﹏")))))
        val editor = FakeEditor()
        val session = session(editor, engine = engine)
        session.type("ok")
        session.space()
        session.type("zd")
        session.candidate("﹏")
        assertEquals("ok﹏", editor.text)
    }

    @Test
    fun autoSpaceStaysWhenSmartSpaceRemovalIsOff() {
        settings = TypingSettings(smartSpaceRemoval = false)
        val editor = FakeEditor()
        val session = session(editor)
        session.type("ok")
        session.space()
        session.type("ab")
        session.candidate("明")
        assertEquals("ok 明", editor.text)
    }

    @Test
    fun extraSpacesAreKept() {
        val editor = FakeEditor()
        val session = session(editor)
        session.type("ok")
        session.space()
        session.space()
        session.type("ab")
        session.candidate("明")
        assertEquals("ok  明", editor.text)
    }

    @Test
    fun autoSpaceStaysWhenTheCursorMoved() {
        val editor = FakeEditor()
        val session = session(editor)
        session.type("ok")
        session.space()
        editor.cursor = 0
        session.type("ab")
        session.candidate("明")
        assertEquals("明ok ", editor.text)
    }

    @Test
    fun aLoneLowercaseIBecomesCapital() {
        val editor = FakeEditor()
        val session = session(editor)
        session.type("i")
        session.space()
        session.type("it")
        session.space()
        assertEquals("I it ", editor.text)
    }

    @Test
    fun sentenceStartIsCapitalisedAutomatically() {
        val editor = FakeEditor(capsMode = { it.isEmpty() || it.endsWith(". ") })
        val session = session(editor)
        assertEquals(ShiftState.Auto, session.state.shift)
        session.type("hi")
        assertEquals("Hi", editor.composing)
        assertEquals(ShiftState.Off, session.state.shift)
        session.punctuation(PunctuationKey.Period)
        session.space()
        assertEquals("Hi. ", editor.text)
        assertEquals(ShiftState.Auto, session.state.shift)
    }

    @Test
    fun autoCapitalisationCanBeTurnedOff() {
        settings = TypingSettings(autoCapitalize = false)
        val editor = FakeEditor(capsMode = { it.isEmpty() || it.endsWith(". ") })
        val session = session(editor)
        assertEquals(ShiftState.Off, session.state.shift)
        session.type("hi")
        session.punctuation(PunctuationKey.Period)
        session.space()
        assertEquals(ShiftState.Off, session.state.shift)
        // 單獨的「i」照樣寫成「I」。
        session.type("i")
        session.space()
        assertEquals("hi. I ", editor.text)
    }

    @Test
    fun shiftOnceThenLock() {
        val editor = FakeEditor()
        val session = session(editor)
        session.shift()
        assertEquals(ShiftState.OneShot, session.state.shift)
        session.type("ab")
        assertEquals("Ab", editor.composing)
        now = 1_000
        session.shift()
        now = 1_100
        session.shift()
        assertEquals(ShiftState.Locked, session.state.shift)
        session.type("cd")
        assertEquals("AbCD", editor.composing)
        session.shift()
        assertEquals(ShiftState.Off, session.state.shift)
    }

    @Test
    fun passwordFieldsTypeDirectlyWithoutChinese() {
        val editor = FakeEditor()
        val session = session(editor, FieldKind.Password)
        session.type("ab")
        assertEquals("ab", editor.text)
        assertEquals("", editor.composing)
        assertTrue(session.state.candidates.isEmpty())
        session.punctuation(PunctuationKey.Comma)
        assertEquals("ab,", editor.text)
    }

    @Test
    fun withoutComposingSupportTypedLettersAreReplacedByChinese() {
        val editor = FakeEditor()
        val session = session(editor, composing = false)
        session.type("ab")
        assertEquals("ab", editor.text)
        assertEquals(listOf("明", "晴"), session.candidateTexts)
        session.candidate("明")
        assertEquals("明", editor.text)
        assertEquals(listOf("DEL", "DEL"), editor.keys)
    }

    @Test
    fun withoutComposingSupportSpaceAddsOnlyASpace() {
        val editor = FakeEditor()
        val session = session(editor, composing = false)
        session.type("ok")
        session.space()
        assertEquals("ok ", editor.text)
    }

    @Test
    fun movingTheCursorKeepsTheLettersAsEnglish() {
        val editor = FakeEditor()
        val session = session(editor)
        session.type("ab")
        session.selectionChanged(0, 0, 0, 2)
        assertEquals("", session.state.composition)
        assertEquals("", editor.composing)
        assertEquals("ab", editor.text)
    }

    /** 在 finishComposingText 裏面即刻回報游標改變的文字框，例如和輸入法同一個行程的設定 App 試打框。 */
    private fun reportingDuringFinish(editor: FakeEditor, session: () -> TypingSession, onFinish: () -> Unit) =
        object : Editor by editor {
            override fun finishComposingText() {
                onFinish()
                editor.finishComposingText()
                session().selectionChanged(editor.cursor, editor.cursor, -1, -1)
            }
        }

    @Test
    fun movingTheCursorFinishesOnceWhenTheFieldReportsDuringFinish() {
        val editor = FakeEditor()
        lateinit var session: TypingSession
        var finishes = 0
        session = session(reportingDuringFinish(editor, { session }) { finishes++ })
        session.type("ab")
        session.selectionChanged(0, 0, 0, 2)
        assertEquals(1, finishes)
        assertEquals("", session.state.composition)
        assertEquals("ab", editor.text)
    }

    @Test
    fun closingTheKeyboardFinishesOnceWhenTheFieldReportsDuringFinish() {
        val editor = FakeEditor()
        lateinit var session: TypingSession
        var finishes = 0
        session = session(reportingDuringFinish(editor, { session }) { finishes++ })
        session.type("ab")
        session.selectionChanged(2, 2, 0, 2)
        session.finish()
        assertEquals(1, finishes)
        assertEquals("", editor.composing)
        assertEquals("ab", editor.text)
    }

    @Test
    fun lateUpdateWithoutCompositionIsIgnoredUntilTheEchoArrives() {
        val editor = FakeEditor()
        val session = session(editor)
        session.type("a")
        session.selectionChanged(1, 1, -1, -1)
        assertEquals("a", session.state.composition)
        session.selectionChanged(1, 1, 0, 1)
        session.selectionChanged(1, 1, -1, -1)
        assertEquals("", session.state.composition)
    }

    @Test
    fun emailFieldsUseHalfWidthPunctuation() {
        val editor = FakeEditor()
        val session = session(editor, FieldKind.Email)
        assertFalse(session.state.fullWidthPunctuation)
        session.punctuation(PunctuationKey.Period)
        assertEquals(".", editor.text)
    }

    @Test
    fun symbolsWriteComposingLettersFirst() {
        val editor = FakeEditor()
        val session = session(editor)
        session.type("ok")
        session.symbol("@")
        assertEquals("ok@", editor.text)
    }

    @Test
    fun englishSuggestionWritesTheWordAndASpace() {
        val editor = FakeEditor()
        val session = session(editor)
        session.type("ok")
        session.englishSuggestion("ok")
        assertEquals("ok ", editor.text)
    }

    @Test
    fun pickingACandidateTwiceRemembersIt() {
        val editor = FakeEditor()
        val session = session(editor)
        repeat(2) {
            session.type("ab")
            session.candidate("晴")
        }
        session.type("ab")
        assertEquals(listOf("晴", "明"), session.candidateTexts)
        assertTrue(session.state.candidates.first().remembered)
    }

    @Test
    fun fieldsThatAskNotToLearnRememberNothing() {
        val editor = FakeEditor()
        val session = session(editor, learning = false)
        repeat(2) {
            session.type("ab")
            session.candidate("晴")
        }
        session.type("ab")
        assertEquals(listOf("明", "晴"), session.candidateTexts)
    }

    @Test
    fun writesReportTheirKindWithoutContent() {
        val kinds = mutableListOf<WriteKind>()
        val session = TypingSession(
            FakeEditor(), FieldKind.Text, true, { settings }, { engine }, clock = { now },
            onWrite = { kinds += it },
        ).also { it.start() }
        session.type("ab")
        session.candidate("明")
        session.association("天")
        session.type("ok")
        session.space()
        session.type("ok")
        session.englishSuggestion("okay")
        assertEquals(
            listOf(WriteKind.Chinese, WriteKind.Association, WriteKind.English, WriteKind.EnglishSuggestion),
            kinds,
        )
    }

    @Test
    fun handwritingWritesAtTheCursorWithAssociationsButIsNotRemembered() {
        val kinds = mutableListOf<WriteKind>()
        val editor = FakeEditor("好")
        val session = TypingSession(
            editor, FieldKind.Text, true, { settings }, { engine }, clock = { now },
            onWrite = { kinds += it },
        ).also { it.start() }
        session.handwriting("明")
        assertEquals("好明", editor.text)
        assertEquals(listOf("天", "白"), session.state.associations)
        assertEquals(listOf(WriteKind.Handwriting), kinds)
        session.type("ab")
        assertFalse(session.state.candidates.any { it.remembered })
    }

    @Test
    fun turningMemoryOffStopsRecording() {
        val saved = mutableListOf<Map<String, Int>>()
        val engine = CandidateEngine(
            FakeDictionary(characters = mapOf((Scheme.Quick to "ab") to listOf(entry("明", 1)))),
            CandidateMemory(onChanged = { saved += it }),
        )
        settings = TypingSettings(engine = EngineSettings(rememberCandidates = false))
        val session = session(FakeEditor(), engine = engine)
        session.type("ab")
        session.candidate("明")
        assertTrue(saved.isEmpty())
    }

    @Test
    fun symbolsAreNotRemembered() {
        val saved = mutableListOf<Map<String, Int>>()
        val engine = CandidateEngine(
            FakeDictionary(characters = mapOf((Scheme.Quick to "zd") to listOf(symbol("。"), symbol("﹏")))),
            CandidateMemory(onChanged = { saved += it }),
        )
        settings = TypingSettings(spaceMode = SpaceMode.SelectChinese)
        val session = session(FakeEditor(), engine = engine)
        repeat(2) {
            session.type("zd")
            session.candidate("﹏")
            session.type("zd")
            session.space()
        }
        assertTrue(saved.isEmpty())
    }

    @Test
    fun onlyPickedCandidatesAreRecordedNotAssociations() {
        val saved = mutableListOf<Map<String, Int>>()
        val engine = CandidateEngine(
            FakeDictionary(
                characters = mapOf((Scheme.Quick to "ab") to listOf(entry("明", 1))),
                words = mapOf("明" to listOf(WordEntry("天", 1, false))),
            ),
            CandidateMemory(onChanged = { saved += it }),
        )
        val session = session(FakeEditor(), engine = engine)
        session.type("ab")
        session.candidate("明")
        session.association("天")
        assertEquals(listOf(mapOf("明" to 1)), saved)
    }

    @Test
    fun forgettingPutsTheCharacterBack() {
        val editor = FakeEditor()
        val session = session(editor)
        repeat(2) {
            session.type("ab")
            session.candidate("晴")
        }
        session.type("ab")
        session.forget("晴")
        assertEquals(listOf("明", "晴"), session.candidateTexts)
        assertFalse(session.state.candidates.any { it.remembered })
    }

    private fun translationEngine(memory: CandidateMemory = CandidateMemory()) = CandidateEngine(
        FakeDictionary(
            characters = mapOf((Scheme.Cangjie to "duck") to listOf(entry("匆", 1))),
            words = mapOf("鴨" to listOf(WordEntry("仔", 1, false))),
            english = mapOf("duck" to 3, "ducky" to 9),
            translations = mapOf("duck" to listOf("鴨", "鴨仔")),
        ),
        memory,
    )

    @Test
    fun translationsComeWithWholeEnglishWordsAndWriteLikeCandidates() {
        val kinds = mutableListOf<WriteKind>()
        val editor = FakeEditor()
        val session = TypingSession(
            editor, FieldKind.Text, true, { settings }, { translationEngine() }, clock = { now },
            onWrite = { kinds += it },
        ).also { it.start() }
        session.type("ok")
        session.space()
        session.type("duck")
        assertEquals(listOf("鴨", "鴨仔"), session.state.translations)
        assertEquals(listOf("duck", "ducky"), session.state.englishSuggestions)
        session.translation("鴨")
        assertEquals("ok鴨", editor.text)
        assertEquals("", editor.composing)
        assertTrue(session.state.translations.isEmpty())
        assertEquals(listOf("仔"), session.state.associations)
        assertEquals(listOf(WriteKind.English, WriteKind.Translation), kinds)
        session.type("ducks")
        assertEquals(listOf("鴨", "鴨仔"), session.state.translations)
    }

    @Test
    fun spaceNeverWritesATranslation() {
        settings = TypingSettings(spaceMode = SpaceMode.SelectChinese)
        val editor = FakeEditor()
        val session = session(editor, engine = translationEngine())
        session.type("ducks")
        assertTrue(session.state.candidates.isEmpty())
        assertFalse(session.state.markTopCandidate)
        session.space()
        assertEquals("ducks ", editor.text)
        settings = TypingSettings(
            engine = EngineSettings(schemes = listOf(Scheme.Cangjie)),
            spaceMode = SpaceMode.SelectChinese,
        )
        session.type("duck")
        assertEquals(listOf("匆"), session.candidateTexts)
        session.space()
        assertEquals("ducks匆", editor.text)
    }

    @Test
    fun translationsAreNotRemembered() {
        val saved = mutableListOf<Map<String, Int>>()
        val session = session(FakeEditor(), engine = translationEngine(CandidateMemory(onChanged = { saved += it })))
        repeat(2) {
            session.type("duck")
            session.translation("鴨")
        }
        assertTrue(saved.isEmpty())
    }

    @Test
    fun noTranslationsWhenTurnedOffOrTheFieldRefusesSuggestions() {
        val refusing = session(FakeEditor(), engine = translationEngine(), offerCompletions = false)
        refusing.type("duck")
        assertTrue(refusing.state.translations.isEmpty())
        settings = TypingSettings(englishChinese = false)
        val off = session(FakeEditor(), engine = translationEngine())
        off.type("duck")
        assertTrue(off.state.translations.isEmpty())
    }

    @Test
    fun englishSuggestionsFollowTheTypedLetters() {
        val engine = CandidateEngine(FakeDictionary(english = mapOf("ok" to 2, "okay" to 3)))
        val session = session(FakeEditor(), engine = engine)
        session.type("ok")
        assertEquals(listOf("ok", "okay"), session.state.englishSuggestions)
    }

    @Test
    fun fieldsThatRefuseSuggestionsOnlyGetTheTypedLetters() {
        val engine = CandidateEngine(FakeDictionary(english = mapOf("ok" to 2, "okay" to 3)))
        val session = session(FakeEditor(), engine = engine, offerCompletions = false)
        session.type("ok")
        assertEquals(listOf("ok"), session.state.englishSuggestions)
    }

    @Test
    fun movingTheCursorLeavesComposingLettersAsEnglish() {
        val editor = FakeEditor()
        val session = session(editor)
        session.type("ab")
        session.moveCursor(-1)
        assertEquals("", editor.composing)
        assertEquals("ab", editor.text)
        assertEquals(1, editor.cursor)
        assertEquals("", session.state.composition)
    }

    @Test
    fun slidingWithShiftExtendsTheSelectionFromWhereItStarted() {
        val editor = FakeEditor("hello world")
        val session = session(editor)
        session.moveCursor(-5, select = true)
        assertEquals("world", editor.selected)
        session.moveCursor(2, select = true)
        assertEquals("rld", editor.selected)
        assertEquals(listOf("SHIFT+LEFT×5", "SHIFT+RIGHT×2"), editor.keys)
    }

    @Test
    fun selectingWithShiftLeavesComposingLettersAsEnglish() {
        val editor = FakeEditor()
        val session = session(editor)
        session.type("ab")
        session.moveCursor(-1, select = true)
        assertEquals("ab", editor.text)
        assertEquals("", editor.composing)
        assertEquals("b", editor.selected)
        assertEquals("", session.state.composition)
    }

    @Test
    fun swipingLeftOnDeleteSelectsWordByWordThenDeletes() {
        val editor = FakeEditor("call me 2026 你好")
        val session = session(editor)
        session.selectBackward(1, wholeLine = false)
        assertEquals("好", editor.selected)
        session.selectBackward(2, wholeLine = false)
        assertEquals("你好", editor.selected)
        // 英文和數字以連續一串算一個；空格連同前面的字詞一起選取。
        session.selectBackward(3, wholeLine = false)
        assertEquals("2026 你好", editor.selected)
        session.selectBackward(4, wholeLine = false)
        assertEquals("me 2026 你好", editor.selected)
        session.finishBackwardSelection(delete = true)
        assertEquals("call ", editor.text)
    }

    @Test
    fun swipingLeftSelectsACharacterOutsideTheBmpAsOne() {
        val editor = FakeEditor("lift 𨋢")
        val session = session(editor)
        session.selectBackward(1, wholeLine = false)
        assertEquals("𨋢", editor.selected)
        session.selectBackward(2, wholeLine = false)
        assertEquals("lift 𨋢", editor.selected)
    }

    @Test
    fun swipingToTheEdgeSelectsTheWholeLine() {
        val editor = FakeEditor("first line\nsecond line")
        val session = session(editor)
        session.selectBackward(0, wholeLine = true)
        assertEquals("second line", editor.selected)
        session.finishBackwardSelection(delete = true)
        assertEquals("first line\n", editor.text)
    }

    @Test
    fun swipingBackRestoresTheCursorWithoutDeleting() {
        val editor = FakeEditor("hello world")
        val session = session(editor)
        session.selectBackward(1, wholeLine = false)
        session.selectBackward(0, wholeLine = false)
        session.finishBackwardSelection(delete = false)
        assertEquals("hello world", editor.text)
        assertEquals("", editor.selected)
        assertEquals(11, editor.cursor)
    }

    private val jyutpingEngine = CandidateEngine(
        FakeDictionary(
            jyutping = listOf(
                JyutpingEntry("你", "nei", 100, colloquial = false),
                JyutpingEntry("你好", "nei hou", 50, colloquial = false),
                JyutpingEntry("嗎", "maa", 40, colloquial = false),
            ),
            words = mapOf("嗎" to listOf(WordEntry("啡", 1, false))),
        ),
    )

    private val jyutpingSettings = TypingSettings(engine = EngineSettings(schemes = listOf(Scheme.Jyutping)))

    @Test
    fun jyutpingCandidateLeavesTheRemainingLettersComposing() {
        settings = jyutpingSettings
        val editor = FakeEditor()
        val session = session(editor, engine = jyutpingEngine)
        session.type("neihoumaa")
        assertEquals(listOf("你好", "你"), session.candidateTexts)
        session.candidate("你好")
        assertEquals("你好maa", editor.text)
        assertEquals("maa", editor.composing)
        assertEquals("maa", session.state.composition)
        assertEquals(listOf("嗎"), session.candidateTexts)
        assertTrue(session.state.associations.isEmpty())
        session.candidate("嗎")
        assertEquals("你好嗎", editor.text)
        assertEquals("", editor.composing)
        assertEquals(listOf("啡"), session.state.associations)
    }

    @Test
    fun selectChineseModeWritesJyutpingPartByPart() {
        settings = jyutpingSettings.copy(spaceMode = SpaceMode.SelectChinese)
        val editor = FakeEditor()
        val session = session(editor, engine = jyutpingEngine)
        session.type("neimaa")
        session.space()
        assertEquals("你maa", editor.text)
        session.space()
        assertEquals("你嗎", editor.text)
    }

    @Test
    fun withoutComposingSupportTheRemainingLettersAreTypedAgain() {
        settings = jyutpingSettings
        val editor = FakeEditor()
        val session = session(editor, composing = false, engine = jyutpingEngine)
        session.type("neihoumaa")
        session.candidate("你好")
        assertEquals("你好maa", editor.text)
        session.candidate("嗎")
        assertEquals("你好嗎", editor.text)
    }

    @Test
    fun movingTheCursorAfterAPartialPickKeepsTheRestAsEnglish() {
        settings = jyutpingSettings
        val editor = FakeEditor()
        val session = session(editor, engine = jyutpingEngine)
        session.type("neimaa")
        session.candidate("你")
        session.selectionChanged(0, 0, 1, 4)
        assertEquals("", session.state.composition)
        assertEquals("你maa", editor.text)
    }

    @Test
    fun beforeTheDictionaryLoadsOnlyEnglishIsOffered() {
        val editor = FakeEditor()
        val session = session(editor, engine = null)
        session.type("ab")
        assertTrue(session.state.candidates.isEmpty())
        assertEquals(listOf("ab"), session.state.englishSuggestions)
    }

    private val continuousCharacters = mapOf(
        (Scheme.Quick to "hi") to listOf(entry("我", 1000)),
        (Scheme.Quick to "vd") to listOf(entry("妹", 600), entry("好", 500)),
        (Scheme.Quick to "of") to listOf(entry("你", 800)),
    )

    private fun continuousEngine(memory: CandidateMemory = CandidateMemory(), pairs: PairMemory = PairMemory()) =
        CandidateEngine(
            FakeDictionary(characters = continuousCharacters, words = mapOf("我" to listOf(WordEntry("哋", 1, true)))),
            memory,
            pairs,
        )

    private val continuousSettings = TypingSettings(engine = EngineSettings(continuousTyping = true))

    @Test
    fun continuousTypingOffersAndWritesTheWholeSentence() {
        settings = continuousSettings
        val editor = FakeEditor()
        val session = session(editor, engine = continuousEngine())
        session.type("hivdof")
        assertEquals(listOf("我妹你", "我好你", "我"), session.candidateTexts)
        assertEquals(listOf("hivdof"), session.state.englishSuggestions)
        session.candidate("我妹你")
        assertEquals("我妹你", editor.text)
        assertEquals("", session.state.composition)
    }

    @Test
    fun selectChineseModeWritesTheSentenceWithSpace() {
        settings = continuousSettings.copy(spaceMode = SpaceMode.SelectChinese)
        val editor = FakeEditor()
        val session = session(editor, engine = continuousEngine())
        session.type("hivdof")
        assertTrue(session.state.markTopCandidate)
        session.space()
        assertEquals("我妹你", editor.text)
    }

    @Test
    fun pickingTheFirstCharacterComposesTheRestWithItAsContext() {
        settings = continuousSettings
        val editor = FakeEditor()
        val session = session(editor, engine = continuousEngine(pairs = PairMemory(listOf(LearnedPair("我", "好", 1)))))
        session.type("hivdof")
        session.candidate("我")
        assertEquals("我vdof", editor.text)
        assertEquals("vdof", session.state.composition)
        assertEquals("好你", session.candidateTexts.first())
        assertTrue(session.state.associations.isEmpty())
    }

    @Test
    fun theCharacterBeforeTheCursorIsContext() {
        settings = continuousSettings
        val engine = continuousEngine(pairs = PairMemory(listOf(LearnedPair("我", "好", 1))))
        val afterMe = session(FakeEditor("我"), engine = engine).apply { type("vdof") }
        assertEquals("好你", afterMe.candidateTexts.first())
        val alone = session(FakeEditor(), engine = engine).apply { type("vdof") }
        assertEquals("妹你", alone.candidateTexts.first())
    }

    @Test
    fun sentencesAreNotRememberedButTheirPairsAre() {
        settings = continuousSettings
        val picks = mutableListOf<Map<String, Int>>()
        val learned = mutableListOf<List<LearnedPair>>()
        val engine = continuousEngine(CandidateMemory(onChanged = { picks += it }), PairMemory(onChanged = { learned += it }))
        val session = session(FakeEditor("佢"), engine = engine)
        session.type("hivdof")
        session.candidate("我妹你")
        assertTrue(picks.isEmpty())
        assertEquals(listOf(LearnedPair("佢", "我", 1), LearnedPair("我", "妹", 1), LearnedPair("妹", "你", 1)), learned.last())
        session.type("hi")
        session.candidate("我")
        assertEquals(listOf(mapOf("我" to 1)), picks)
        assertEquals(LearnedPair("你", "我", 1), learned.last().last())
    }

    @Test
    fun associationsArePairedWithTheCharacterBeforeThem() {
        settings = continuousSettings
        val learned = mutableListOf<List<LearnedPair>>()
        val session = session(FakeEditor(), engine = continuousEngine(pairs = PairMemory(onChanged = { learned += it })))
        session.type("hi")
        session.candidate("我")
        assertTrue(learned.isEmpty())
        session.association("哋")
        assertEquals(listOf(listOf(LearnedPair("我", "哋", 1))), learned)
    }

    @Test
    fun pairsNeedContinuousTypingAndMemoryAndAFieldThatAllowsLearning() {
        val learned = mutableListOf<List<LearnedPair>>()
        val engine = continuousEngine(pairs = PairMemory(onChanged = { learned += it }))
        fun typeTwoCharacters(learning: Boolean = true) = session(FakeEditor(), engine = engine, learning = learning).apply {
            type("hi")
            candidate("我")
            type("of")
            candidate("你")
        }
        settings = TypingSettings(engine = EngineSettings(continuousTyping = false))
        typeTwoCharacters()
        settings = TypingSettings(engine = EngineSettings(continuousTyping = true, rememberCandidates = false))
        typeTwoCharacters()
        settings = continuousSettings
        typeTwoCharacters(learning = false)
        assertTrue(learned.isEmpty())
        typeTwoCharacters()
        assertEquals(listOf(LearnedPair("我", "你", 1)), learned.last())
    }

    @Test
    fun fixingACharacterChangesTheSentenceWithoutWritingIt() {
        settings = continuousSettings
        val picks = mutableListOf<Map<String, Int>>()
        val learned = mutableListOf<List<LearnedPair>>()
        val engine = continuousEngine(CandidateMemory(onChanged = { picks += it }), PairMemory(onChanged = { learned += it }))
        val editor = FakeEditor()
        val session = session(editor, engine = engine)
        session.type("hivdof")
        assertEquals(listOf(SentencePart("我", 0, 2), SentencePart("妹", 2, 4), SentencePart("你", 4, 6)), session.state.candidates.first().parts)
        session.startCharacterFix(1)
        assertEquals(SentencePart("妹", 2, 4), session.state.characterFix?.part)
        assertEquals(listOf("妹", "好"), session.state.characterFix?.choices?.map { it.text })
        session.fixCharacter("好")
        assertEquals(null, session.state.characterFix)
        assertEquals("我好你", session.candidateTexts.first())
        assertEquals("hivdof", editor.composing)
        session.candidate("我好你")
        assertEquals("我好你", editor.text)
        // 改好的字跟整句候選一樣，不記錄成記憶字；搭配照常記下。
        assertTrue(picks.isEmpty())
        assertEquals(listOf(LearnedPair("我", "好", 1), LearnedPair("好", "你", 1)), learned.last())
    }

    @Test
    fun onlyTheFixedCharacterChangesUntilMoreLettersAreTyped() {
        settings = continuousSettings
        // 「好」罕用，記下的「好他」不足以令整句用「好」。
        val characters = continuousCharacters + mapOf(
            (Scheme.Quick to "vd") to listOf(entry("妹", 600), entry("好", 1)),
            (Scheme.Quick to "of") to listOf(entry("你", 800), entry("他", 700)),
        )
        val engine = CandidateEngine(
            FakeDictionary(characters = characters),
            pairs = PairMemory(listOf(LearnedPair("好", "他", 3))),
        )
        val session = session(FakeEditor(), engine = engine)
        session.type("hivdof")
        assertEquals("我妹你", session.candidateTexts.first())
        session.startCharacterFix(1)
        session.fixCharacter("好")
        // 重新組句的話是「我好他」；剛改好時其餘的字不變。
        assertEquals("我好你", session.candidateTexts.first())
        session.type("hi")
        assertEquals("我好他我", session.candidateTexts.first())
    }

    @Test
    fun deletingTheLettersOfAFixedCharacterCancelsTheFix() {
        settings = continuousSettings
        val session = session(FakeEditor(), engine = continuousEngine())
        session.type("hivdof")
        session.startCharacterFix(1)
        session.fixCharacter("好")
        repeat(2) { session.delete() }
        assertEquals("我好", session.candidateTexts.first())
        session.delete()
        session.type("d")
        assertEquals("我妹", session.candidateTexts.first())
    }

    @Test
    fun fixesAfterAPartialCommitAreKept() {
        settings = continuousSettings
        val editor = FakeEditor()
        val session = session(editor, engine = continuousEngine())
        session.type("hivdof")
        session.startCharacterFix(1)
        session.fixCharacter("好")
        session.candidate("我")
        assertEquals("vdof", session.state.composition)
        assertEquals(listOf(SentencePart("好", 0, 2), SentencePart("你", 2, 4)), session.state.candidates.first().parts)
    }

    @Test
    fun fixChoicesCloseWithOtherKeysAndTheCloseButton() {
        settings = continuousSettings
        val session = session(FakeEditor(), engine = continuousEngine())
        session.type("hivdof")
        session.startCharacterFix(2)
        assertEquals(SentencePart("你", 4, 6), session.state.characterFix?.part)
        session.dismissFollowUps()
        assertEquals(null, session.state.characterFix)
        assertEquals("我妹你", session.candidateTexts.first())
        session.startCharacterFix(0)
        session.delete()
        assertEquals(null, session.state.characterFix)
        session.type("f")
        session.startCharacterFix(0)
        session.type("hi")
        assertEquals(null, session.state.characterFix)
        assertEquals("hivdofhi", session.state.composition)
    }

    @Test
    fun fixingWithDifferentCodeLengthResegmentsTheRest() {
        settings = continuousSettings
        val codes = mapOf(
            (Scheme.Quick to "wc") to listOf(entry("買", 500)),
            (Scheme.Quick to "my") to listOf(entry("下", 2000)),
            (Scheme.Quick to "km") to listOf(entry("左", 2000)),
            (Scheme.Quick to "m") to listOf(entry("一", 400)),
            (Scheme.Quick to "yk") to listOf(entry("送", 500)),
        )
        val engine = CandidateEngine(FakeDictionary(characters = codes))
        val session = session(FakeEditor(), engine = engine)
        session.type("wcmykm")
        assertEquals("買下左", session.candidateTexts.first())
        session.startCharacterFix(1)
        assertEquals(SentencePart("下", 2, 4), session.state.characterFix?.part)
        assertEquals(listOf("m"), session.state.characterFix?.resegment?.map { it.code })
        // 選單碼「一」（codeLength = 1）：其餘字母 ykm 即時重組成「送一」。
        session.fixCharacter("一", codeLength = 1)
        assertEquals(null, session.state.characterFix)
        assertEquals("買一送一", session.candidateTexts.first())
        assertEquals(
            listOf(SentencePart("買", 0, 2), SentencePart("一", 2, 3), SentencePart("送", 3, 5), SentencePart("一", 5, 6)),
            session.state.candidates.first().parts,
        )
    }

    @Test
    fun keepOpenFixPanelAllowsFixingMultipleCharactersAndResegmenting() {
        settings = continuousSettings
        val codes = mapOf(
            (Scheme.Quick to "hi") to listOf(entry("我", 1000), entry("手", 500)),
            (Scheme.Quick to "vd") to listOf(entry("妹", 600), entry("好", 500)),
            (Scheme.Quick to "of") to listOf(entry("你", 800), entry("他", 700)),
        )
        val engine = CandidateEngine(FakeDictionary(characters = codes))
        val editor = FakeEditor()
        val session = session(editor, engine = engine)
        session.type("hivdof")
        session.startCharacterFix(1, sentenceIndex = 0)
        // keepOpen = true：改完第一個字留在面板，可直接點另一個字再改。
        session.fixCharacter("好", codeLength = 2, keepOpen = true)
        assertEquals("我好你", session.state.characterFix?.sentence?.joinToString("") { it.text })
        assertEquals(SentencePart("好", 2, 4), session.state.characterFix?.part)
        session.startCharacterFix(2)
        assertEquals(SentencePart("你", 4, 6), session.state.characterFix?.part)
        session.fixCharacter("他", codeLength = 2, keepOpen = true)
        assertEquals("我好他", session.state.characterFix?.sentence?.joinToString("") { it.text })
        session.candidate("我好他")
        assertEquals("我好他", editor.text)
        assertEquals(null, session.state.characterFix)
    }

    @Test
    fun startCharacterFixCanTargetASecondarySentence() {
        settings = continuousSettings
        val codes = mapOf(
            (Scheme.Quick to "hi") to listOf(entry("我", 1000)),
            (Scheme.Quick to "vd") to listOf(entry("妹", 600), entry("好", 500)),
            (Scheme.Quick to "of") to listOf(entry("你", 800), entry("他", 700)),
        )
        val engine = CandidateEngine(FakeDictionary(characters = codes))
        val session = session(FakeEditor(), engine = engine)
        session.type("hivdof")
        // 第 1 條整句是「我妹你」，第 2 條是「我妹他」或「我好你」。
        val second = session.state.candidates.filter { it.sentence }[1]
        session.startCharacterFix(2, sentenceIndex = 1)
        assertEquals(second.parts, session.state.characterFix?.sentence)
        session.fixCharacter("他")
        assertEquals(second.parts.dropLast(1).joinToString("") { it.text } + "他", session.candidateTexts.first())
    }

    @Test
    fun resegmentingASecondarySentenceKeepsItsEarlierCharacters() {
        settings = continuousSettings
        val codes = mapOf(
            (Scheme.Quick to "wc") to listOf(entry("買", 600), entry("四", 500)),
            (Scheme.Quick to "my") to listOf(entry("下", 2000)),
            (Scheme.Quick to "km") to listOf(entry("左", 2000)),
            (Scheme.Quick to "m") to listOf(entry("一", 400)),
            (Scheme.Quick to "yk") to listOf(entry("送", 500)),
        )
        val engine = CandidateEngine(FakeDictionary(characters = codes))
        val session = session(FakeEditor(), engine = engine)
        session.type("wcmykm")
        // 首選是「買下左」，次選是「四下左」；揀次選的第 1 字「下」改拆成單碼「一」後，首字應保持「四」而非跳回「買」。
        val sentences = session.state.candidates.filter { it.sentence }
        val secondIndex = sentences.indexOfFirst { it.text == "四下左" }
        assertTrue(secondIndex >= 0)
        session.startCharacterFix(index = 1, sentenceIndex = secondIndex)
        session.fixCharacter("一", codeLength = 1)
        assertEquals("四一送一", session.candidateTexts.first())
    }

    @Test
    fun asyncCursorContextUpdatesStateWithoutBlockingTheAction() {
        var syncReads = 0
        val editor = object : Editor by FakeEditor("你好") {
            override fun capsModeAtCursor(): Boolean {
                syncReads++
                return true
            }

            override fun textBeforeCursor(length: Int): String {
                syncReads++
                return "你好"
            }
        }
        val pending = mutableListOf<(CursorContext) -> Unit>()
        val session = TypingSession(
            editor, FieldKind.Text, true, { settings }, { engine }, clock = { now },
            readCursorContext = { _, _, deliver -> pending += deliver },
        ).also { it.start() }

        // 啟動和刪除都經由背景查詢，不會同步阻塞呼叫 editor。
        assertEquals(0, syncReads)
        assertEquals(1, pending.size)
        pending.removeLast().invoke(CursorContext(capsMode = false, textBefore = "你好"))
        assertTrue(session.state.fullWidthPunctuation)
        assertEquals(ShiftState.Off, session.state.shift)

        session.delete()
        assertEquals(0, syncReads)
        assertEquals(1, pending.size)
        // 刪除後樂觀保留前面的中文字，背景回覆才把自動大寫打開。
        assertTrue(session.state.fullWidthPunctuation)
        pending.removeLast().invoke(CursorContext(capsMode = true, textBefore = ""))
        assertEquals(ShiftState.Auto, session.state.shift)
        assertFalse(session.state.fullWidthPunctuation)
    }

    @Test
    fun staleAsyncCursorContextIsIgnoredAfterNewerActionShiftOrFinish() {
        val pending = mutableListOf<(CursorContext) -> Unit>()
        val session = TypingSession(
            FakeEditor(), FieldKind.Text, true, { settings }, { engine }, clock = { now },
            readCursorContext = { _, _, deliver -> pending += deliver },
        ).also { it.start() }

        val fromStart = pending.removeLast()
        // 使用者先手動開 Shift，較早的背景查詢遲到不應蓋過。
        session.shift()
        assertEquals(ShiftState.OneShot, session.state.shift)
        fromStart(CursorContext(capsMode = false, textBefore = "你好"))
        assertEquals(ShiftState.OneShot, session.state.shift)
        assertFalse(session.state.fullWidthPunctuation)

        // 按鍵後舊查詢遲到也不應套用。
        session.delete()
        val fromFirstDelete = pending.removeLast()
        session.delete()
        val fromSecondDelete = pending.removeLast()
        fromFirstDelete(CursorContext(capsMode = true, textBefore = "你好"))
        assertEquals(ShiftState.OneShot, session.state.shift)
        assertFalse(session.state.fullWidthPunctuation)

        // finish 之後遲到的查詢同樣略過。
        session.finish()
        fromSecondDelete(CursorContext(capsMode = true, textBefore = "你好"))
        assertFalse(session.state.fullWidthPunctuation)
    }

    @Test
    fun nullCursorContextFromATimeoutPreservesOptimisticPunctuation() {
        val editor = FakeEditor("你好")
        val pending = mutableListOf<(CursorContext) -> Unit>()
        val session = TypingSession(
            editor, FieldKind.Text, true, { settings }, { engine }, clock = { now },
            readCursorContext = { _, _, deliver -> pending += deliver },
        ).also { it.start() }
        pending.removeLast().invoke(CursorContext(capsMode = false, textBefore = "你好"))
        assertTrue(session.state.fullWidthPunctuation)

        // 刪除一個字後對方 App 逾時（回傳 null）：仍保留樂觀推算的「你」，標點維持全形。
        session.delete()
        pending.removeLast().invoke(CursorContext(capsMode = null, textBefore = null))
        assertTrue(session.state.fullWidthPunctuation)
        session.punctuation(PunctuationKey.Comma)
        assertEquals("你，", editor.text)
    }

    @Test
    fun deferredDeleteAndCursorSlideOnlyQueryContextWhenRefreshed() {
        var queries = 0
        val session = TypingSession(
            FakeEditor("你好世界"), FieldKind.Text, true, { settings }, { engine }, clock = { now },
            readCursorContext = { _, _, deliver ->
                queries++
                deliver(CursorContext(capsMode = false, textBefore = "你好"))
            },
        ).also { it.start() }
        assertEquals(1, queries)

        session.delete(refreshContext = false)
        session.delete(refreshContext = false)
        session.moveCursor(-1, refreshContext = false)
        assertEquals(1, queries)

        session.refreshCursorContext()
        assertEquals(2, queries)
    }

    @Test
    fun movingTheCursorViaSelectionChangedRefreshesCursorContext() {
        val editor = FakeEditor("你好 hi")
        var queries = 0
        val session = TypingSession(
            editor, FieldKind.Text, true, { settings }, { engine }, clock = { now },
            readCursorContext = { _, _, deliver ->
                queries++
                deliver(CursorContext(capsMode = editor.cursor == 0, textBefore = editor.textBeforeCursor(200)))
            },
        ).also { it.start() }
        assertEquals(1, queries)
        assertFalse(session.state.fullWidthPunctuation)

        editor.cursor = 2
        session.selectionChanged(2, 2, -1, -1)
        assertEquals(2, queries)
        assertTrue(session.state.fullWidthPunctuation)

        // 游標沒有再移動，重複回報不重查。
        session.selectionChanged(2, 2, -1, -1)
        assertEquals(2, queries)
    }

    @Test
    fun actionsAfterFinishReviveCursorContextUpdates() {
        val pending = mutableListOf<(CursorContext) -> Unit>()
        val session = TypingSession(
            FakeEditor(), FieldKind.Text, true, { settings }, { engine }, clock = { now },
            readCursorContext = { _, _, deliver -> pending += deliver },
        ).also { it.start() }
        pending.removeLast().invoke(CursorContext(capsMode = false, textBefore = ""))

        // 模擬貼上圖片呼叫 finish() 後繼續留在同一個 session 打字。
        session.finish()
        session.space()
        assertEquals(1, pending.size)
        pending.removeLast().invoke(CursorContext(capsMode = true, textBefore = "你好"))
        assertEquals(ShiftState.Auto, session.state.shift)
        assertTrue(session.state.fullWidthPunctuation)

        session.selectionChanged(2, 2, -1, -1)
        assertEquals(1, pending.size)
    }

    @Test
    fun selectionChangedDuringDeferredDeleteOrSlideDoesNotQueryUntilReleased() {
        val editor = FakeEditor("你好世界")
        var queries = 0
        val session = TypingSession(
            editor, FieldKind.Text, true, { settings }, { engine }, clock = { now },
            readCursorContext = { _, _, deliver ->
                queries++
                deliver(CursorContext(capsMode = false, textBefore = editor.textBeforeCursor(200)))
            },
        ).also { it.start() }
        assertEquals(1, queries)

        // 模擬 Android 每次連刪或移游標後都回報 onUpdateSelection：延後期間不應觸發查詢。
        session.delete(refreshContext = false)
        session.selectionChanged(3, 3, -1, -1)
        session.delete(refreshContext = false)
        session.selectionChanged(2, 2, -1, -1)
        session.moveCursor(-1, refreshContext = false)
        session.selectionChanged(1, 1, -1, -1)
        assertEquals(1, queries)

        session.refreshCursorContext()
        assertEquals(2, queries)
        // 放手後同一位置的重複 onUpdateSelection 也不會多查一次。
        session.selectionChanged(1, 1, -1, -1)
        assertEquals(2, queries)
    }

    @Test
    fun relatedSymbolsHideViaAsyncContextWithoutSyncEditorReads() {
        var syncReads = 0
        val base = FakeEditor("你好")
        val editor = object : Editor by base {
            override fun textBeforeCursor(length: Int): String {
                syncReads++
                return base.textBeforeCursor(length)
            }
        }
        val pending = mutableListOf<(CursorContext) -> Unit>()
        val session = TypingSession(
            editor, FieldKind.Text, true, { settings }, { engine }, clock = { now },
            initialContext = CursorContext(capsMode = false, textBefore = "你好"),
            readCursorContext = { _, _, deliver -> pending += deliver },
            readTextBefore = { _, _ -> },
        ).also { it.start() }
        pending.clear()

        session.punctuation(PunctuationKey.Comma)
        assertEquals(listOf("，", ",", "、"), session.state.relatedSymbols)
        assertEquals(0, syncReads)
        pending.clear()

        // 寫入標點後的游標回報仍在標點後面：保留相關符號。
        session.selectionChanged(3, 3, -1, -1)
        assertEquals(0, syncReads)
        pending.removeLast().invoke(CursorContext(capsMode = false, textBefore = "你好，"))
        assertEquals(listOf("，", ",", "、"), session.state.relatedSymbols)

        // 使用者點到別處：背景讀回新位置文字後收起相關符號，全程零同步讀取。
        session.selectionChanged(1, 1, -1, -1)
        assertEquals(0, syncReads)
        pending.removeLast().invoke(CursorContext(capsMode = false, textBefore = "你"))
        assertTrue(session.state.relatedSymbols.isEmpty())
    }

    @Test
    fun initialContextAndOptimisticAutoCapWorkBeforeAsyncReplies() {
        val editor = FakeEditor()
        val pending = mutableListOf<(CursorContext) -> Unit>()
        val session = TypingSession(
            editor, FieldKind.Text, true, { settings }, { engine }, clock = { now },
            autoCapMode = AutoCapMode.Sentences,
            initialContext = CursorContext(capsMode = true, textBefore = ""),
            initialSelStart = 0,
            initialSelEnd = 0,
            readCursorContext = { _, _, deliver -> pending += deliver },
            readTextBefore = { _, _ -> },
        ).also { it.start() }

        // 第一幀已直接處於自動大寫，而且初始相同位置的 onUpdateSelection 不會多查一次。
        assertEquals(ShiftState.Auto, session.state.shift)
        assertEquals(1, pending.size)
        session.selectionChanged(0, 0, -1, -1)
        assertEquals(1, pending.size)
        pending.clear()

        // 背景完全未回覆前快速連續打完一句加空格，下一句首字母仍然即時自動大寫。
        session.type("hi")
        session.punctuation(PunctuationKey.Period)
        session.space()
        assertEquals(ShiftState.Auto, session.state.shift)
        session.type("ok")
        session.space()
        assertEquals("Hi. Ok ", editor.text)
    }

    @Test
    fun jumpingToStartOfFieldClearsStaleContinuousTypingContextImmediately() {
        settings = continuousSettings
        val engine = continuousEngine(pairs = PairMemory(listOf(LearnedPair("我", "好", 1))))
        val pending = mutableListOf<(CursorContext) -> Unit>()
        val session = TypingSession(
            FakeEditor("我"), FieldKind.Text, true, { settings }, { engine }, clock = { now },
            initialContext = CursorContext(capsMode = false, textBefore = "我"),
            readCursorContext = { _, _, deliver -> pending += deliver },
            readTextBefore = { _, _ -> },
        ).also { it.start() }
        pending.clear()

        // 點回文字框開頭 (0, 0) 後不等背景回覆即刻打字，不應誤用舊位置的「我」做上文。
        session.selectionChanged(0, 0, -1, -1)
        session.type("vdof")
        assertEquals("妹你", session.candidateTexts.first())
    }

    @Test
    fun asyncRelatedSymbolBackwardSwipeAndAutoSpaceRemainSafeUnderConcurrency() {
        val editor = FakeEditor("你好")
        val textChecks = mutableListOf<(String?) -> Unit>()
        val backwardChecks = mutableListOf<(BackwardContext?) -> Unit>()
        val session = TypingSession(
            editor, FieldKind.Text, true, { settings }, { engine }, clock = { now },
            initialContext = CursorContext(capsMode = false, textBefore = "你好"),
            readCursorContext = { _, _, _ -> },
            readTextBefore = { _, deliver -> textChecks += deliver },
            readBackwardContext = { deliver -> backwardChecks += deliver },
        ).also { it.start() }

        // 換相關符號查詢未回來之前使用者已繼續打字：遲到的回呼不可亂刪新打的字。
        session.punctuation(PunctuationKey.Period)
        session.relatedSymbol("……")
        assertEquals(1, textChecks.size)
        session.type("a")
        textChecks.removeLast().invoke("。")
        assertEquals("你好。a", editor.text)
        session.delete()

        // 向左掃在背景讀位置期間連續掃過多格，讀回後直接套用最新格數；若先放手則安全取消。
        session.selectBackward(1, wholeLine = false)
        session.selectBackward(2, wholeLine = false)
        assertEquals(1, backwardChecks.size)
        backwardChecks.removeLast().invoke(BackwardContext(editor.cursor, editor.textBeforeCursor(1000)))
        assertEquals("好。", editor.selected)
        session.finishBackwardSelection(delete = true)
        assertEquals("你", editor.text)

        session.selectBackward(1, wholeLine = false)
        session.finishBackwardSelection(delete = true)
        backwardChecks.removeLast().invoke(BackwardContext(editor.cursor, editor.textBeforeCursor(1000)))
        assertEquals("你", editor.text)

        // 智能刪空格的背景核對會忽略已套用進文字框的組字前綴。
        session.type("ok")
        session.space()
        session.type("ab")
        assertEquals(1, textChecks.size)
        textChecks.removeLast().invoke("你ok a")
        session.candidate("明")
        assertEquals("你ok明", editor.text)
    }
}
