package com.jetpiggy.ginput.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChineseConverterTest {

    @Test
    fun convertsTraditionalToSimplifiedAndBack() {
        assertEquals("香港繁体中文", OpenCcChineseConverter.toSimplified("香港繁體中文"))
        assertEquals("电脑软件", OpenCcChineseConverter.toSimplified("電腦軟件"))
        assertEquals("香港繁體中文", OpenCcChineseConverter.toTraditional("香港繁体中文"))
    }

    @Test
    fun preservesEnglishCasingAndCantoneseCharacters() {
        assertEquals("Hello 呢啲香港繁体", OpenCcChineseConverter.toSimplified("Hello 呢啲香港繁體"))
        assertEquals("OK 唔該曬", OpenCcChineseConverter.toTraditional("OK 唔该晒"))
    }

    @Test
    fun toggleScriptSwitchesDirectionAutomatically() {
        val simplified = OpenCcChineseConverter.toggleScript("香港繁體中文")
        assertEquals("香港繁体中文", simplified)
        assertEquals("香港繁體中文", OpenCcChineseConverter.toggleScript(simplified))
        assertEquals("Hello World 123", OpenCcChineseConverter.toggleScript("Hello World 123"))
    }

    @Test
    fun candidateEngineOutputsSimplifiedCandidatesAssociationsAndTranslations() {
        val dictionary = FakeDictionary(
            characters = mapOf(
                (Scheme.Quick to "ab") to listOf(
                    CharacterEntry("體", frequency = 100, windowsRank = 1, generation = CangjieGeneration.Fifth),
                    CharacterEntry("腦", frequency = 90, windowsRank = 2, generation = CangjieGeneration.Fifth),
                ),
            ),
            wordsAfter = mapOf(
                "繁" to listOf(WordEntry("體中文", frequency = 100)),
            ),
            englishWords = listOf("computer"),
            translations = mapOf("computer" to listOf("電腦", "計算機")),
        )
        val engine = CandidateEngine(dictionary)
        val simplifiedSettings = EngineSettings(
            schemes = listOf(Scheme.Quick),
            simplifiedChinese = true,
        )

        val candidates = engine.candidates("ab", simplifiedSettings).map { it.text }
        assertEquals(listOf("体", "脑"), candidates)

        val associations = engine.associations("繁", simplifiedSettings)
        assertEquals(listOf("体中文"), associations)

        val translations = engine.translations("computer", simplified = true)
        assertEquals(listOf("电脑", "计算机"), translations)

        // 簡體模式下記憶字仍能正常提升排序
        engine.recordPick("脑", simplified = true)
        engine.recordPick("脑", simplified = true)
        val promoted = engine.candidates("ab", simplifiedSettings)
        assertEquals("脑", promoted.first().text)
        assertTrue(promoted.first().remembered)
    }
}
