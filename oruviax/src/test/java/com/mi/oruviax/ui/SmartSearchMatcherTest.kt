package com.mi.oruviax.ui

import org.junit.Assert.*
import org.junit.Test

class SmartSearchMatcherTest {
    private val fields = SearchFields(
        listOf("隐藏应用工作空间角标", "Hide work-profile badges"),
        listOf("小公文包", "briefcase", "工作资料标志"),
        listOf("图标上的公文包角标"), setOf("xiaogongwenbao", "xgwb"),
    )
    private fun score(query: String) = fields.score(SearchQuery(searchText(query)), null, false)

    @Test fun foldFullWidthLatinVietnameseAndKeepNonLatinLetters() {
        assertEquals("ota cap nhat dien thoai", searchText("ＯＴＡ ⋅ Cập nhật điện thoại"))
        assertEquals("배터리 バッテリー батарея", searchText("배터리 バッテリー Батарея"))
    }

    @Test fun longestPhraseWinsAndLatinShortWordsNeedBoundaries() {
        val vocabulary = SearchVocabulary(listOf("广告|ads", "开屏广告|splash ads", "天气|weather"))
        assertEquals("downloads", vocabulary.canonical("downloads"))
        assertEquals("天气 开屏广告", vocabulary.canonical("weather splash ads"))
        assertEquals("天气广告", vocabulary.canonical("天气ads"))
    }

    @Test fun exactTitlesOutrankAliasesAndTypos() {
        assertTrue(score("隐藏应用工作空间角标") > score("小公文包"))
        assertTrue(score("小公文包") > score("公文包"))
        assertTrue(score("briefcase") > score("briecfase"))
        for (input in listOf("xgwb", "xiao gong wen bao", "briecfase", "briefcas", "briefcaase", "角标 工作")) {
            assertTrue(input, score(input) > 0)
        }
        for (input in listOf("xyz", "a", "??", "工作天气预报", "bl")) assertEquals(input, 0, score(input))
    }

    @Test fun irrelevantLatinSubstringsDoNotMatch() {
        val updates = SearchFields(listOf("Disable automatic downloads"), emptyList(), emptyList(), emptySet())
        assertEquals(0, updates.score(SearchQuery("ads"), null, false))
    }
}
