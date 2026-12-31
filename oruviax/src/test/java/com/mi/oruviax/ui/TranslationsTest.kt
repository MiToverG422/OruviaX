package com.mi.oruviax.ui

import java.io.File
import java.security.MessageDigest
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element

class TranslationsTest {
    private val res = File("src/main/res")
    private val directories = mapOf(
        "en" to "values", "zh-CN" to "values-zh-rCN", "zh-TW" to "values-zh-rTW",
        "zh-HK" to "values-zh-rHK",
        "yue-Hans" to "values-b+yue+Hans", "yue-Hant" to "values-b+yue+Hant",
        "ru" to "values-ru", "vi" to "values-vi", "ja" to "values-ja", "ko" to "values-ko",
    )
    private val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()

    @Test fun systemPickerResourcesAndInAppChoicesAgree() {
        val nodes = parser.parse(res.resolve("xml/locales_config.xml")).getElementsByTagName("locale")
        val system = List(nodes.length) { (nodes.item(it) as Element).getAttribute("android:name") }
        val options = AppLanguage.entries.drop(1)
        assertEquals(directories.keys, system.toSet())
        assertEquals(system.size, directories.size)
        assertEquals(directories.keys, options.map { it.tag }.toSet())
        assertEquals(options.size, options.map { it.nativeName }.distinct().size)
        assertEquals("繁體中文（台灣）", AppLanguage.TraditionalChinese.nativeName)
        assertEquals("繁體中文（香港）", AppLanguage.HongKongChinese.nativeName)
        assertEquals("粤语（简体）", AppLanguage.SimplifiedCantonese.nativeName)
        assertEquals("粵語（繁體）", AppLanguage.Cantonese.nativeName)
        for (language in AppLanguage.entries) assertEquals(language, AppLanguage.fromTag(language.tag))
    }

    @Test fun chineseAndCantoneseRespectExplicitScriptsAndRegionalDefaults() {
        val variants = mapOf(
            AppLanguage.SimplifiedChinese to listOf("zh", "zh-Hans-HK", "zh-Hans-TW"),
            AppLanguage.TraditionalChinese to listOf("zh-Hant", "zh-Hant-TW"),
            AppLanguage.HongKongChinese to listOf("zh-HK", "zh-Hant-HK", "zh-MO", "zh-Hant-MO"),
            AppLanguage.SimplifiedCantonese to listOf("yue-CN", "yue-Hans-CN", "yue-Hans-HK"),
            AppLanguage.Cantonese to listOf("yue", "yue-HK", "yue-Hant-HK", "yue-Hant-CN"),
        )
        for ((language, tags) in variants) {
            for (tag in tags) assertEquals(tag, language, AppLanguage.fromTag(tag))
        }
    }

    @Test fun regionalAndLegacyTagsSelectTheRightCatalog() {
        for (tag in listOf("ja-Pseudo-CN", "ja-Pseudo", "zh-CN-fakehan", "ja-CN-pseudo", "ja-CN-PSEUDO")) {
            assertEquals(tag, AppLanguage.System, AppLanguage.fromTag(tag))
        }
        assertEquals(AppLanguage.Japanese, AppLanguage.fromTag("ja-JP"))
        assertEquals(AppLanguage.Japanese, AppLanguage.fromTag("ja-CN"))
        assertEquals(AppLanguage.English, AppLanguage.fromTag("en-GB"))
        assertEquals(AppLanguage.System, AppLanguage.fromTag("und"))
    }

    @Test fun snapshotAndDonationMatchTheOriginalsForEveryAppLanguage() {
        // ONextBox ee2d691, app/src/main/res. Pin the original 72 credits, 21 donation
        // strings and six agreements per locale without requiring the old repo or its history.
        val original = mapOf(
            "values" to "46b9c19d7da036e157d6702ac4777248f0d213892102376758007c95fbf1784b",
            "values-zh-rCN" to "e5c2b1b4302fc896151cde021706c510ae34c347f89ee58b6984ccedcf2af510",
            "values-zh-rTW" to "f642b76e3feb5dfb78477633a45acf2944a6354ecb1bbbf1b80802809ceee342",
            "values-b+yue+Hant" to "22e4453fe93448ae2b3ec56c95bee037d21b8663fde2fd78fe897c9a3f2dab0f",
            "values-ru" to "cd465cc6aa622f576ee685b824393bf0c6c120ade5b102ecbb34824e6a00295c",
            "values-vi" to "2647e39ec8221e8a8bd0d1e732e2120809e7c3483627530fb10dba20dd905d12",
            "values-ja" to "15a3fa2ba53e67be5010ba43c7cbd8feb9093c2b5d09bfd081942d12efdee4f9",
            "values-ko" to "1b0936fe59fedaeccee07cbec07d1df36e4f902e5eedba37ae9b62c47b9240f1",
        )
        fun strings(file: File): Map<String, String> {
            val nodes = parser.parse(file).getElementsByTagName("string")
            return (0 until nodes.length).associate { i ->
                val node = nodes.item(i) as Element
                node.getAttribute("name") to node.textContent
            }
        }
        val base = strings(res.resolve("values/onextbox_snapshot.xml"))
        assertEquals(72, base.size)
        for (folder in directories.values) {
            val source = when (folder) {
                "values-zh-rHK" -> "values-zh-rTW"
                "values-b+yue+Hans" -> "values-b+yue+Hant"
                else -> folder
            }
            val snapshot = base + strings(res.resolve("$folder/onextbox_snapshot.xml"))
            val donation = strings(res.resolve("$folder/donation.xml"))
            assertEquals(folder, base.keys, snapshot.keys)
            assertEquals(folder, 21, donation.size)

            // Canonicalize XML ordering and Git line endings only. Keep whitespace in the text.
            val digest = MessageDigest.getInstance("SHA-256")
            fun include(name: String, text: String) {
                digest.update("$name\u0000$text\u0000".toByteArray())
            }
            (snapshot + donation).toSortedMap().forEach { (name, text) -> include(name, text) }
            val raw = res.resolve(folder.replaceFirst("values", "raw"))
            for (id in listOf("terms", "privacy", "privileged", "esim", "licenses", "authorization")) {
                include(id, raw.resolve("onextbox_agreement_$id.txt").readText().replace("\r\n", "\n"))
            }
            assertEquals("ONextBox snapshot or donation changed in $folder", original.getValue(source),
                digest.digest().toHexString())
        }
    }

    private fun catalog(directory: File) = buildMap<String, Element> {
        for (file in directory.listFiles().orEmpty().filter { it.extension == "xml" }) {
            val nodes = parser.parse(file).documentElement.childNodes
            for (i in 0 until nodes.length) {
                val node = nodes.item(i) as? Element ?: continue
                if (node.tagName !in setOf("string", "string-array", "plurals")) continue
                if (node.getAttribute("translatable") == "false") continue
                val key = node.tagName + "/" + node.getAttribute("name")
                assertNull("Duplicate $file/$key", put(key, node))
            }
        }
    }

    private val format = Regex("""%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[a-zA-Z%]""")
    private fun arguments(text: String) = format.findAll(text).map { it.value }.sorted().toList()
    private fun items(node: Element): List<Element> {
        if (node.tagName == "string") return listOf(node)
        val nodes = node.getElementsByTagName("item")
        return List(nodes.length) { nodes.item(it) as Element }
    }

    @Test fun eachLocaleCoversStringsArraySlotsAndAllPluralArguments() {
        for (root in listOf(res, File("../coui-open-17/src/main/res"))) {
            assertTrue(catalog(root.resolve("values-ja-rCN")).isEmpty())
            val base = catalog(root.resolve("values"))
            assertTrue(base.isNotEmpty())
            for (folder in directories.values) {
                val localized = catalog(root.resolve(folder))
                assertEquals(folder, base.keys, localized.keys)
                for ((key, node) in localized) {
                    val label = "$folder/$key"
                    val source = items(base.getValue(key))
                    val values = items(node)
                    val plural = node.tagName == "plurals"
                    if (plural) assertTrue(label, values.any { it.getAttribute("quantity") == "other" })
                    else assertEquals(label, source.size, values.size)
                    for ((index, value) in values.withIndex()) {
                        val expected = source[if (plural) 0 else index].textContent
                        assertEquals(label, expected.isBlank(), value.textContent.isBlank())
                        assertEquals(label, arguments(expected), arguments(value.textContent))
                    }
                }
            }
        }
    }
}
