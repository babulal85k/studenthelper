package com.studenthelper.app.feature.tools

import android.view.View
import com.google.common.truth.Truth.assertThat
import com.studenthelper.app.core.model.SupportedLanguage
import com.studenthelper.app.core.ui.R as CoreUiR
import com.studenthelper.app.core.ui.i18n.localizedFor
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalizationAuditTest {

    private val mojibakeRegex = Regex("(?:à¤|à¥|à¦|à§|à¨|à©|àª|à«|à¬|à­|à®|à¯|à°|à±|à²|à³|à´|àµ|Ã[\\x80-\\xBF]|â€|\uFFFD)")
    private val formatArgRegex = Regex("%\\d+\\$[sd]")

    private fun findRepoRoot(): File {
        var dir: File? = File(".").canonicalFile
        while (dir != null) {
            if (File(dir, "core/ui/src/main/res").isDirectory) return dir
            dir = dir.parentFile
        }
        error("Could not locate project root containing core/ui/src/main/res from ${File(".").canonicalPath}")
    }

    private fun resourceFolderFor(lang: SupportedLanguage): String =
        if (lang == SupportedLanguage.ENGLISH) "values"
        else if (lang == SupportedLanguage.CHHATTISGARHI) "values-b+hne"
        else "values-${lang.code}"

    private fun parseStringsXml(file: File): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val map = LinkedHashMap<String, String>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as org.w3c.dom.Element
            map[el.getAttribute("name")] = el.textContent
        }
        return map
    }

    private fun parsePluralsXml(file: File): Map<String, Map<String, String>> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val plurals = doc.getElementsByTagName("plurals")
        val map = LinkedHashMap<String, Map<String, String>>()
        for (i in 0 until plurals.length) {
            val el = plurals.item(i) as org.w3c.dom.Element
            val items = el.getElementsByTagName("item")
            val qMap = LinkedHashMap<String, String>()
            for (j in 0 until items.length) {
                val itemEl = items.item(j) as org.w3c.dom.Element
                qMap[itemEl.getAttribute("quantity")] = itemEl.textContent
            }
            map[el.getAttribute("name")] = qMap
        }
        return map
    }

    @Test
    fun all14LanguagesHave100PercentStringAndPluralParityWithZeroMojibake() {
        val root = findRepoRoot()
        val resDir = File(root, "core/ui/src/main/res")

        val baseStrings = parseStringsXml(File(resDir, "values/strings.xml"))
        val basePlurals = parsePluralsXml(File(resDir, "values/plurals.xml"))

        assertThat(SupportedLanguage.entries).hasSize(14)
        assertThat(baseStrings.size).isAtLeast(500)
        assertThat(basePlurals.size).isAtLeast(4)

        val coverageLines = mutableListOf<String>()

        for (lang in SupportedLanguage.entries) {
            val folder = resourceFolderFor(lang)
            val stringsFile = File(resDir, "$folder/strings.xml")
            val pluralsFile = File(resDir, "$folder/plurals.xml")
            assertThat(stringsFile.exists()).isTrue()
            assertThat(pluralsFile.exists()).isTrue()

            val stringsXmlRaw = stringsFile.readText(Charsets.UTF_8)
            val pluralsXmlRaw = pluralsFile.readText(Charsets.UTF_8)
            assertThat(mojibakeRegex.containsMatchIn(stringsXmlRaw)).isFalse()
            assertThat(mojibakeRegex.containsMatchIn(pluralsXmlRaw)).isFalse()

            val langStrings = parseStringsXml(stringsFile)
            val missing = baseStrings.keys - langStrings.keys
            assertThat(missing).isEmpty()

            for ((key, enVal) in baseStrings) {
                val localizedVal = langStrings[key].orEmpty()
                assertThat(localizedVal).isNotEmpty()
                assertThat(mojibakeRegex.containsMatchIn(localizedVal)).isFalse()

                val expectedArgs = formatArgRegex.findAll(enVal).map { it.value }.sorted().toList()
                val actualArgs = formatArgRegex.findAll(localizedVal).map { it.value }.sorted().toList()
                assertThat(actualArgs).isEqualTo(expectedArgs)
            }

            val langPlurals = parsePluralsXml(pluralsFile)
            assertThat(langPlurals.keys).containsExactlyElementsIn(basePlurals.keys)
            for ((pKey, qMap) in langPlurals) {
                assertThat(qMap).containsKey("one")
                assertThat(qMap).containsKey("other")
                assertThat(qMap["one"].orEmpty()).isNotEmpty()
                assertThat(qMap["other"].orEmpty()).isNotEmpty()
            }

            coverageLines += "${lang.code} (${lang.englishName}): strings=${langStrings.size}/${baseStrings.size}, plurals=${langPlurals.size}/${basePlurals.size}, missing=0, corrupted=0"
        }

        println("LOCALIZATION_COVERAGE_REPORT:\n" + coverageLines.joinToString("\n"))
    }

    @Test
    fun noMojibakeExistsInKotlinSourceFiles() {
        val root = findRepoRoot()
        val ktDirs = listOf("app/src/main", "core", "feature")
            .map { File(root, it) }
            .filter { it.exists() }

        for (dir in ktDirs) {
            dir.walkTopDown()
                .filter { it.isFile && it.extension == "kt" && !it.path.contains("${File.separator}test${File.separator}") }
                .forEach { file ->
                    val content = file.readText(Charsets.UTF_8)
                    assertThat(mojibakeRegex.containsMatchIn(content)).isFalse()
                }
        }
    }

    @Test
    fun hindiBottomNavigationChhattisgarhiAssameseAndUrduScriptsResolveProperly() {
        val app = RuntimeEnvironment.getApplication()

        // 1. Hindi bottom navigation fix (was corrupted mojibake before repair)
        val hiCtx = app.localizedFor(SupportedLanguage.HINDI)
        val hiHome = hiCtx.getString(CoreUiR.string.nav_home)
        val hiCamera = hiCtx.getString(CoreUiR.string.nav_camera)
        val hiVault = hiCtx.getString(CoreUiR.string.nav_profile)
        assertThat(hiHome).isEqualTo("होम")
        assertThat(hiCamera).isEqualTo("कैमरा")
        assertThat(hiVault).isEqualTo("वॉल्ट")
        assertThat(mojibakeRegex.containsMatchIn(hiHome + hiCamera + hiVault)).isFalse()

        // 2. Chhattisgarhi must use authentic Chhattisgarhi rather than falling back/copying Hindi
        val hneCtx = app.localizedFor(SupportedLanguage.CHHATTISGARHI)
        assertThat(hneCtx.getString(CoreUiR.string.nav_home)).isNotEqualTo(hiHome)
        assertThat(hneCtx.getString(CoreUiR.string.onboarding_continue))
            .isNotEqualTo(hiCtx.getString(CoreUiR.string.onboarding_continue))

        // 3. Assamese must use authentic Assamese (with ৰ/ৱ) and differ from Bengali
        val bnCtx = app.localizedFor(SupportedLanguage.BENGALI)
        val asCtx = app.localizedFor(SupportedLanguage.ASSAMESE)
        assertThat(asCtx.getString(CoreUiR.string.onboarding_continue))
            .isNotEqualTo(bnCtx.getString(CoreUiR.string.onboarding_continue))
        assertThat(asCtx.getString(CoreUiR.string.home_card_scanner_desc)).contains("ৰ")

        // 4. Urdu must resolve Arabic script strings and RTL layoutDirection; other 13 must be LTR
        for (lang in SupportedLanguage.entries) {
            val ctx = app.localizedFor(lang)
            val expectedDir = if (lang == SupportedLanguage.URDU) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            assertThat(ctx.resources.configuration.layoutDirection).isEqualTo(expectedDir)
            assertThat(ctx.getString(CoreUiR.string.nav_home)).isNotEmpty()
            assertThat(ctx.resources.getQuantityString(CoreUiR.plurals.vault_document_count, 1, 1)).isNotEmpty()
            assertThat(ctx.resources.getQuantityString(CoreUiR.plurals.vault_document_count, 5, 5)).isNotEmpty()
        }

        val urHome = app.localizedFor(SupportedLanguage.URDU).getString(CoreUiR.string.nav_home)
        assertThat(urHome.any { it in '\u0600'..'\u06FF' }).isTrue()
    }
}
