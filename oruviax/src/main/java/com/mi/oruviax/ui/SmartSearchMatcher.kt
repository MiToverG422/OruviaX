package com.mi.oruviax.ui

import java.text.Normalizer
import java.util.Locale

/** Fold spelling differences without removing Japanese voicing, Korean syllables or Cyrillic letters. */
internal fun searchText(text: String): String {
    val source = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
    return buildString {
        for (ch in source) when {
            ch == 'đ' -> append('d')
            ch.code >= 128 && Character.UnicodeScript.of(ch.code) == Character.UnicodeScript.LATIN ->
                append(Normalizer.normalize(ch.toString(), Normalizer.Form.NFD).first())
            ch.isLetterOrDigit() -> append(ch)
            isNotEmpty() && last() != ' ' -> append(' ')
        }
    }.trimEnd()
}

private fun Char.isEastAsian() = this in '\u3400'..'\u9fff' ||
    this in '\u3040'..'\u30ff' || this in '\uac00'..'\ud7af'

// Keep Latin words separate for substring tests ("ads" must not match "downloads").
private fun String.hasPhrase(phrase: String): Boolean {
    var start = indexOf(phrase)
    while (start >= 0) {
        val end = start + phrase.length
        if ((start == 0 || phrase.first().isEastAsian() || this[start - 1] == ' ' || this[start - 1].isEastAsian()) &&
            (end == length || phrase.last().isEastAsian() || this[end] == ' ' || this[end].isEastAsian())) return true
        start = indexOf(phrase, start + 1)
    }
    return false
}

private val filler = setOf(
    "how", "do", "to", "i", "my", "can", "why", "does", "the", "for", "and", "with", "from", "please", "want", "when", "without",
    "enable", "disable", "show", "hide", "remove", "stop", "block", "turn", "off", "app", "apps", "phone",
    "如何", "怎么", "能不", "不能", "不要", "想要", "不想", "可以", "能否", "一下", "帮我", "手机", "不让",
    "开启", "关闭", "设置", "功能", "打开", "应用", "显示", "隐藏", "屏蔽", "禁止", "移除", "系统", "自动",
)

private val words = Regex("""[a-z0-9а-яё]{3,}|[\u3400-\u9fff\u3040-\u30ff\uac00-\ud7af]+""")
private fun terms(text: String) = buildSet {
    for (match in words.findAll(text)) {
        val word = match.value
        if (word.first().isEastAsian()) {
            for (i in 1 until word.length) add(word.substring(i - 1, i + 1))
        } else add(word)
    }
    removeAll(filler)
}

/** Replace the longest known expression first, retaining the original query as a separate candidate. */
internal class SearchVocabulary(entries: List<String>) {
    private val concepts = entries.flatMap { line ->
        val variants = line.split('|').map(::searchText)
        variants.filter { it.isNotEmpty() }.map { it to variants.first() }
    }.distinctBy { it.first }.sortedByDescending { it.first.length }.groupBy { it.first.first() }

    fun variants(raw: String, simple: String): List<SearchQuery> {
        val canonical = canonical(simple)
        val core = canonical.split(' ').filterNot { it in filler }.joinToString(" ")
        return listOf(raw, simple, canonical, core).distinct().filter { it.length >= 2 }.map(::SearchQuery)
    }

    fun canonical(text: String) = buildString {
        var pos = 0
        while (pos < text.length) {
            val hit = concepts[text[pos]]?.firstOrNull { (word, _) ->
                val end = pos + word.length
                text.startsWith(word, pos) &&
                    (pos == 0 || word.first().isEastAsian() || text[pos - 1] == ' ' || text[pos - 1].isEastAsian()) &&
                    (end == text.length || word.last().isEastAsian() || text[end] == ' ' || text[end].isEastAsian())
            }
            if (hit == null) append(text[pos++]) else {
                append(hit.second)
                pos += hit.first.length
            }
        }
    }
}

internal class SearchQuery(val text: String) {
    val compact = text.replace(" ", "")
    val tokens = terms(text)
    val cjk = text.any { it.isEastAsian() }
    val allowTypo = compact.length in (if (cjk) 4 else 5)..36
}

/** A single insertion, deletion, substitution or adjacent swap. Never fuzzy-match short abbreviations. */
private fun String.near(other: String): Boolean {
    if (length < other.length) return other.near(this)
    if (length - other.length > 1) return false
    var i = 0
    while (i < other.length && this[i] == other[i]) i++
    if (i == other.length) return true
    if (length != other.length) return regionMatches(i + 1, other, i, other.length - i)
    return regionMatches(i + 1, other, i + 1, length - i - 1) ||
        (i + 1 < length && this[i] == other[i + 1] && this[i + 1] == other[i] &&
            regionMatches(i + 2, other, i + 2, length - i - 2))
}

/** All expensive normalization, title expansion and token preparation is done once per process. */
internal class SearchFields(
    titles: List<String>, aliases: List<String>, descriptions: List<String>, private val phonetic: Set<String>,
) {
    private val names = titles.map(::searchText).filter { it.isNotEmpty() }.distinct()
    private val keys = (names + aliases.map(::searchText)).filter { it.isNotEmpty() }.distinct()
    private val compactNames = names.map { it.replace(" ", "") }
    private val compactKeys = keys.map { it.replace(" ", "") }
    private val details = descriptions.joinToString(" ") { searchText(it) }
    private val tokens = terms(keys.joinToString(" "))
    private val moreTokens = terms(details)

    fun mentioned(q: SearchQuery) = keys.any { it.length >= 2 && q.text.hasPhrase(it) }

    fun score(q: SearchQuery, scope: SearchFields?, isScope: Boolean): Int {
        val text = q.text
        val compact = q.compact
        if (compact in compactNames) return 130
        if (compact in compactKeys) return 120
        if (compact in phonetic) return 110
        if (compact.length < 2) return 0
        if (names.any { it.hasPhrase(text) }) return 100
        if (keys.any { it.hasPhrase(text) }) return 93
        if (details.hasPhrase(text)) return 83
        if (q.allowTypo && compactKeys.any { it.near(compact) }) return 79
        if (!q.cjk && compact.length >= 5 && phonetic.any { it.startsWith(compact) }) return 73
        // An app name inside a sentence is context, never a reason to show every switch in that app.
        if (isScope) return 0
        var best = 0
        for (key in keys) {
            if (key.length < 2 || key in filler || !text.hasPhrase(key)) continue
            if (scope != null && key in scope.keys) continue
            if (key.length == 2 && scope == null && text.length > 5) continue
            best = maxOf(best, 64 + 22 * key.length / text.length)
        }
        // "weather browser" has one useful term after qualifying the app. "weather humidity"
        // has none that match this catalogue. The scope itself must not earn a second hit.
        val intent = if (scope == null) q.tokens else q.tokens - scope.tokens
        val count = intent.size
        if (count >= 2 || (scope != null && count > 0)) {
            val strong = intent.count { it in tokens }
            val weak = intent.count { it !in tokens && it in moreTokens }
            val hits = strong + weak
            if ((hits >= 2 && hits * 3 >= count) || (scope != null && strong > 0)) {
                best = maxOf(best, 50 + (40 * strong + 25 * weak) / count)
            }
        }
        return best
    }
}
