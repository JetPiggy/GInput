package com.jetpiggy.ginput.engine

import com.jetpiggy.ginput.engine.CangjieGeneration.Fifth
import com.jetpiggy.ginput.engine.CangjieGeneration.Third
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContinuousTypingTest {

    private fun entry(
        character: String,
        frequency: Int,
        windowsRank: Int = 0,
        generation: CangjieGeneration = Third,
    ) = CharacterEntry(character, generation, frequency, windowsRank, colloquial = false)

    private val quickCodes = mapOf(
        (Scheme.Quick to "hi") to listOf(entry("我", 1000, windowsRank = 2), entry("手", 100, windowsRank = 1)),
        (Scheme.Quick to "vd") to listOf(entry("好", 500), entry("妹", 600)),
        (Scheme.Quick to "of") to listOf(entry("你", 800)),
        (Scheme.Quick to "h") to listOf(entry("竹", 10)),
        (Scheme.Quick to "i") to listOf(entry("戈", 10)),
        (Scheme.Quick to "v") to listOf(entry("女", 50)),
        (Scheme.Quick to "d") to listOf(entry("木", 50)),
    )

    private fun engine(
        codes: Map<Pair<Scheme, String>, List<CharacterEntry>> = quickCodes,
        words: Map<String, List<WordEntry>> = emptyMap(),
        english: Map<String, Int> = emptyMap(),
        jyutping: List<JyutpingEntry> = emptyList(),
        pairs: PairMemory = PairMemory(),
    ) = CandidateEngine(FakeDictionary(codes, words, english, jyutping), pairs = pairs)

    private val on = EngineSettings(continuousTyping = true)

    private fun CandidateEngine.texts(code: String, settings: EngineSettings = on, before: String = "") =
        candidates(code, settings, before).map { it.text }

    private fun CandidateEngine.sentence(code: String, settings: EngineSettings = on, before: String = "") =
        candidates(code, settings, before).firstOrNull { it.sentence }?.text

    private fun CandidateEngine.sentences(code: String, settings: EngineSettings = on, before: String = "") =
        candidates(code, settings, before).filter { it.sentence }.map { it.text }

    @Test
    fun symbolCodesAreNotUsedInSentences() {
        fun symbol(character: String, windowsRank: Int) =
            CharacterEntry(character, Third, frequency = 0, windowsRank = windowsRank, colloquial = false, symbol = true)
        val engine = engine(quickCodes + ((Scheme.Quick to "zd") to listOf(symbol("。", 1), symbol("﹏", 2))))
        assertEquals(null, engine.sentence("hizd"))
        assertEquals(null, engine.sentence("zdhi"))
        assertEquals(listOf("。", "﹏"), engine.texts("zd"))
    }

    @Test
    fun onByDefaultAndCanBeTurnedOff() {
        assertTrue(EngineSettings().continuousTyping)
        assertEquals("我妹", engine().sentence("hivd", EngineSettings()))
        assertEquals(emptyList<String>(), engine().texts("hivd", EngineSettings(continuousTyping = false)))
    }

    @Test
    fun sentenceComesFirstThenTheCharactersOfTheFirstCode() {
        val candidates = engine().candidates("hivd", on)
        // 前三句是 2+2 拆法，另保留一條拆法不同的整句（我女木，2+1+1），之後才是開頭部分的字。
        assertEquals(listOf("我妹", "我好", "手妹", "我女木", "我", "手", "竹"), candidates.map { it.text })
        assertEquals(listOf(true, true, true, true, false, false, false), candidates.map { it.sentence })
        // 開頭部分的字只用了前面的字母，選了就分段寫入。
        assertEquals(listOf(4, 4, 4, 4, 2, 2, 1), candidates.map { it.codeLength })
    }

    @Test
    fun charactersOfTheFirstCodeFollowTheChosenOrder() {
        val windows = on.copy(sharedCodeOrder = SharedCodeOrder.Windows)
        assertEquals(listOf("我妹", "我好", "手妹", "我女木", "手", "我", "竹"), engine().texts("hivd", windows))
    }

    @Test
    fun wordsBeatSeparateCharactersAndAreOfferedBeforeThem() {
        val engine = engine(words = mapOf("我" to listOf(WordEntry("好", 300, false))))
        val candidates = engine.candidates("hivdof", on)
        assertEquals("我好你", candidates.first { it.sentence }.text)
        val nonSentences = candidates.filterNot { it.sentence }
        assertEquals(listOf("我好", "我", "手", "竹"), nonSentences.map { it.text })
        assertEquals(4, nonSentences.first().codeLength)
    }

    @Test
    fun aSingleCodeKeepsItsUsualCandidates() {
        assertEquals(listOf("我", "手"), engine().texts("hi"))
        assertEquals(listOf("妹", "好"), engine().texts("vd"))
    }

    @Test
    fun firstCodesThatLeaveLettersNoCodeCanUseAreLeftOut() {
        val codes = mapOf(
            (Scheme.Quick to "ab") to listOf(entry("明", 100)),
            (Scheme.Quick to "a") to listOf(entry("日", 100)),
            (Scheme.Quick to "bz") to listOf(entry("凹", 10)),
        )
        assertEquals(listOf("日凹", "日"), engine(codes).texts("abz"))
        assertEquals(emptyList<String>(), engine(codes).texts("abx"))
    }

    @Test
    fun englishWordsTheirBeginningsAndInflectionsGetNoSentence() {
        val codes = quickCodes + mapOf(
            (Scheme.Quick to "c") to listOf(entry("金", 10)),
            (Scheme.Quick to "a") to listOf(entry("日", 10)),
            (Scheme.Quick to "t") to listOf(entry("廿", 10)),
            (Scheme.Quick to "s") to listOf(entry("尸", 10)),
        )
        val engine = engine(codes, english = mapOf("hive" to 1, "cat" to 2))
        assertEquals(emptyList<String>(), engine.texts("hiv"))
        assertEquals(null, engine.sentence("cat"))
        assertEquals(null, engine.sentence("cats"))
        assertEquals("金日尸", engine.sentence("cas"))
        assertEquals("我妹", engine.sentence("hivd"))
    }

    @Test
    fun capitalsAfterTheFirstLetterMeanEnglish() {
        assertEquals(null, engine().sentence("hiVd"))
        assertEquals("我妹", engine().sentence("Hivd"))
    }

    @Test
    fun wholeJyutpingMatchesStayBeforeTheSentence() {
        val codes = mapOf(
            (Scheme.Quick to "n") to listOf(entry("弓", 10)),
            (Scheme.Quick to "e") to listOf(entry("水", 10)),
            (Scheme.Quick to "i") to listOf(entry("戈", 10)),
            (Scheme.Quick to "h") to listOf(entry("竹", 10)),
            (Scheme.Quick to "o") to listOf(entry("人", 10)),
            (Scheme.Quick to "u") to listOf(entry("山", 10)),
        )
        val engine = engine(codes, jyutping = listOf(JyutpingEntry("你好", "nei hou", 100, false)))
        val settings = on.copy(schemes = listOf(Scheme.Quick, Scheme.Jyutping))
        val candidates = engine.candidates("neihou", settings)
        assertEquals(listOf("你好", "弓水戈竹人山", "弓"), candidates.map { it.text })
        assertEquals(Scheme.Jyutping, candidates.first().scheme)
        assertTrue(candidates[1].sentence)
    }

    @Test
    fun quickAndCangjieShareOneSentence() {
        val codes = quickCodes + mapOf((Scheme.Cangjie to "vnd") to listOf(entry("好", 500)))
        val both = on.copy(schemes = listOf(Scheme.Quick, Scheme.Cangjie))
        assertEquals("我好", engine(codes).sentence("hivnd", both))
        assertEquals(null, engine(codes).sentence("hivnd"))
    }

    @Test
    fun generationSettingAppliesToSentences() {
        val codes = quickCodes + mapOf(
            (Scheme.Quick to "vd") to listOf(entry("好", 500), entry("妹", 600, generation = Fifth)),
        )
        assertEquals("我妹", engine(codes).sentence("hivd"))
        assertEquals("我好", engine(codes).sentence("hivd", on.copy(cangjieGenerations = setOf(Third))))
    }

    @Test
    fun learnedPairsChangeTheSentence() {
        val pairs = PairMemory()
        val engine = engine(pairs = pairs)
        assertEquals("我妹", engine.sentence("hivd"))
        engine.rememberPairs(before = "", text = "我好")
        assertEquals("我好", engine.sentence("hivd"))
        assertEquals("我妹", engine.sentence("hivd", on.copy(rememberCandidates = false)))
    }

    @Test
    fun theCharacterBeforeTheCompositionIsContext() {
        val engine = engine()
        engine.rememberPairs(before = "", text = "佢好")
        assertEquals("妹你", engine.sentence("vdof"))
        assertEquals("好你", engine.sentence("vdof", before = "佢"))
        assertEquals("妹你", engine.sentence("vdof", before = "佢 "))
    }

    @Test
    fun learnedCharactersAreUsedEvenIfRare() {
        // 「呀」排第 11，平時不用來組句；記下過搭配之後就用。
        val common = "丁七丈三上下丌不与丐".map { entry(it.toString(), 1000) }
        val codes = quickCodes + mapOf((Scheme.Quick to "rm") to common + entry("呀", 300))
        val engine = engine(codes)
        assertEquals("我丁", engine.sentence("hirm"))
        engine.rememberPairs(before = "", text = "我呀")
        assertEquals("我呀", engine.sentence("hirm"))
    }

    @Test
    fun clearingMemoryForgetsPairsToo() {
        val engine = engine()
        engine.rememberPairs(before = "", text = "我好")
        engine.clearMemory()
        assertEquals("我妹", engine.sentence("hivd"))
    }

    private fun CandidateEngine.parts(code: String, fixes: List<SentencePart> = emptyList()) =
        candidates(code, on, fixes = fixes).firstOrNull { it.sentence }?.parts

    @Test
    fun sentenceListsEachCharacterWithItsLettersEvenInsideWords() {
        val engine = engine(words = mapOf("我" to listOf(WordEntry("好", 300, false))))
        assertEquals(
            listOf(SentencePart("我", 0, 2), SentencePart("好", 2, 4), SentencePart("你", 4, 6)),
            engine.parts("hivdof"),
        )
        // 其他候選字沒有逐個字列出。
        assertTrue(engine.candidates("hivdof", on).filterNot { it.sentence }.all { it.parts.isEmpty() })
    }

    @Test
    fun aFixedCharacterStaysAndBreaksTheWordItWasIn() {
        val engine = engine(words = mapOf("我" to listOf(WordEntry("妹", 300, false))))
        assertEquals("我妹你", engine.sentence("hivdof"))
        val fixed = listOf(SentencePart("好", 2, 4))
        assertEquals(listOf("我", "好", "你"), engine.parts("hivdof", fixed)?.map { it.text })
        // 開頭部分的詞碰到改好的字，也不再列出。
        val candidates = engine.candidates("hivdof", on, fixes = fixed)
        assertEquals("我好你", candidates.first { it.sentence }.text)
        assertEquals(listOf("我", "手", "竹"), candidates.filterNot { it.sentence }.map { it.text })
    }

    @Test
    fun rareCharactersCanBeFixedIn() {
        val common = "丁七丈三上下丌不与丐".map { entry(it.toString(), 1000) }
        val engine = engine(quickCodes + mapOf((Scheme.Quick to "rm") to common + entry("呀", 300)))
        assertEquals("我丁", engine.sentence("hirm"))
        assertEquals("我呀", engine.parts("hirm", listOf(SentencePart("呀", 2, 4)))?.joinToString("") { it.text })
    }

    @Test
    fun noSentenceWhenNothingSplitsThroughTheFixedCharacter() {
        val engine = engine(quickCodes - (Scheme.Quick to "d"))
        assertEquals("我妹你", engine.sentence("hivdof"))
        assertEquals(null, engine.parts("hivdof", listOf(SentencePart("女", 2, 3))))
    }

    @Test
    fun fixChoicesUseTheSameLettersInTheUsualOrder() {
        val part = SentencePart("妹", 2, 4)
        assertEquals(listOf("妹", "好"), engine().fixChoices("hivdof", part, on).map { it.text })
        val windows = on.copy(sharedCodeOrder = SharedCodeOrder.Windows)
        val codes = quickCodes + mapOf((Scheme.Quick to "vd") to listOf(entry("好", 500, windowsRank = 1), entry("妹", 600, windowsRank = 2)))
        assertEquals(listOf("好", "妹"), engine(codes).fixChoices("hivdof", part, windows).map { it.text })
    }

    @Test
    fun multipleSentencesKeepAnAlternativeSegmentationWhenTopThreeShareOne() {
        // 前 3 句都用 1+2 拆法（一講 / 一遇 / 一請），分數接近的 2+1 拆法（下月）仍會保留在整句候選裏。
        val codes = mapOf(
            (Scheme.Quick to "m") to listOf(entry("一", 4000)),
            (Scheme.Quick to "yb") to listOf(entry("講", 1000), entry("遇", 900), entry("請", 800)),
            (Scheme.Quick to "my") to listOf(entry("下", 700)),
            (Scheme.Quick to "b") to listOf(entry("月", 600)),
        )
        val sentences = engine(codes).sentences("myb")
        assertEquals(listOf("一講", "一遇", "一請", "下月"), sentences)
    }

    @Test
    fun singleLetterCodeBonusHelpsOneLetterWordBeatTwoLetterMerger() {
        // 兩個單碼組成的詞（十月，j+b）加上單碼補償後，不會輕易被同碼的雙碼字（輪，jb）吞併。
        val codes = mapOf(
            (Scheme.Quick to "j") to listOf(entry("十", 300)),
            (Scheme.Quick to "b") to listOf(entry("月", 300)),
            (Scheme.Quick to "jb") to listOf(entry("輪", 400)),
            (Scheme.Quick to "m") to listOf(entry("一", 1000)),
            (Scheme.Quick to "a") to listOf(entry("日", 500)),
        )
        val words = mapOf(
            "十" to listOf(WordEntry("月", 100, false)),
            "一" to listOf(WordEntry("日", 300, false)),
        )
        assertEquals("十月一日", engine(codes, words).sentence("jbma"))
    }

    @Test
    fun fixResegmentChoicesOffersOnlyLengthsThatKeepSuffixValid() {
        val codes = mapOf(
            (Scheme.Quick to "wc") to listOf(entry("買", 500)),
            (Scheme.Quick to "my") to listOf(entry("下", 800)),
            (Scheme.Quick to "km") to listOf(entry("左", 800)),
            (Scheme.Quick to "m") to listOf(entry("一", 1000)),
            (Scheme.Quick to "yk") to listOf(entry("送", 500)),
        )
        val engine = engine(codes)
        // 「下」(2..4) 可改拆成單碼 m（「一」），因為剩下的 ykm 可拆成 yk + m。
        val resegment = engine.fixResegmentChoices("wcmykm", SentencePart("下", 2, 4), on)
        assertEquals(listOf("m"), resegment.map { it.code })
        assertEquals(listOf("一"), resegment.single().choices.map { it.text })
        // 若缺少 yk，單碼 m 後面的 ykm 拆不到，不列出改拆選項。
        val broken = engine(codes - (Scheme.Quick to "yk"))
        assertEquals(emptyList<ResegmentChoices>(), broken.fixResegmentChoices("wcmykm", SentencePart("下", 2, 4), on))
    }
}
