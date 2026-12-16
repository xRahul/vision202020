package `in`.rahulja.vision202020

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guards the layered dependency rule without adding an architecture-test dependency. */
class ArchitectureDependencyTest {

    private val sourceRoot = File("src/main/java/in/rahulja/vision202020")

    @Test
    fun domainImportsOnlyKotlinAndDomain() {
        val violations = checkPackage(
            "domain",
            allowed = listOf(
                "in.rahulja.vision202020.domain.",
                "kotlin.",
                "kotlinx.",
                "java.",
                "javax."
            )
        )
        assertTrue("domain layer must stay pure Kotlin/coroutines:\n${violations.joinToString("\n")}", violations.isEmpty())
    }

    @Test
    fun dataImportsOnlyDataDomainAndPlatformLibraries() {
        val violations = checkPackage(
            "data",
            allowed = listOf(
                "in.rahulja.vision202020.data.",
                "in.rahulja.vision202020.domain.",
                "android.",
                "androidx.",
                "kotlin.",
                "kotlinx.",
                "java.",
                "javax."
            )
        )
        assertTrue("data layer must not depend on app/ui/platform/service:\n${violations.joinToString("\n")}", violations.isEmpty())
    }

    @Test
    fun platformAdaptersDependOnlyOnDomainAndAndroid() {
        val violations = checkPackage(
            "platform",
            allowed = listOf(
                "in.rahulja.vision202020.platform.",
                "in.rahulja.vision202020.domain.",
                "in.rahulja.vision202020.R",
                "android.",
                "androidx.",
                "kotlin.",
                "kotlinx.",
                "java.",
                "javax."
            )
        )
        assertTrue(
            "platform adapters must not depend on ui/service/data/other surfaces:\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    @Test
    fun serviceDoesNotImportUiOrSurfaceImplementations() {
        val violations = checkPackage(
            "service",
            allowed = listOf(
                "in.rahulja.vision202020.service.",
                "in.rahulja.vision202020.domain.",
                "in.rahulja.vision202020.platform.",
                "in.rahulja.vision202020.app.",
                "android.",
                "androidx.",
                "kotlin.",
                "kotlinx.",
                "java.",
                "javax."
            )
        )
        assertTrue("service layer must not depend on ui/data/tile/widget:\n${violations.joinToString("\n")}", violations.isEmpty())
        val staticAccess = filesUnder("ui").filter { file ->
            file.readLines().any { line ->
                val trimmed = line.trim()
                !trimmed.startsWith("//") && !trimmed.startsWith("*") && trimmed.contains("VisionTimerService.")
            }
        }.map { "${it.path}: static VisionTimerService access" }
        assertTrue("ui must not use static VisionTimerService access:\n${staticAccess.joinToString("\n")}", staticAccess.isEmpty())
    }

    @Test
    fun uiDoesNotImportServicePlatformOrDataInternals() {
        val violations = checkPackage(
            "ui",
            allowed = listOf(
                "in.rahulja.vision202020.ui.",
                "in.rahulja.vision202020.domain.",
                "in.rahulja.vision202020.app.",
                "in.rahulja.vision202020.R",
                "com.mikepenz.",
                "android.",
                "androidx.",
                "kotlin.",
                "kotlinx.",
                "java.",
                "javax."
            )
        )
        assertTrue("ui must not depend on service/platform/data/overlay internals:\n${violations.joinToString("\n")}", violations.isEmpty())
    }

    @Test
    fun tileAndWidgetSurfacesUsePortsAndPresentationOnly() {
        val violations = checkPackage(
            "tile",
            allowed = listOf(
                "in.rahulja.vision202020.tile.",
                "in.rahulja.vision202020.domain.",
                "in.rahulja.vision202020.app.",
                "in.rahulja.vision202020.R",
                "android.",
                "androidx.",
                "kotlin.",
                "kotlinx.",
                "java.",
                "javax."
            )
        ) + checkPackage(
            "widget",
            allowed = listOf(
                "in.rahulja.vision202020.widget.",
                "in.rahulja.vision202020.domain.",
                "in.rahulja.vision202020.app.",
                "in.rahulja.vision202020.ui.text.",
                "in.rahulja.vision202020.ui.theme.",
                "in.rahulja.vision202020.R",
                "android.",
                "androidx.",
                "kotlin.",
                "kotlinx.",
                "java.",
                "javax."
            )
        )
        assertTrue(
            "tile/widget must not depend on service/data/platform internals:\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    private fun filesUnder(packageName: String): List<File> {
        val files = File(sourceRoot, packageName).walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue("$packageName sources must exist", files.isNotEmpty())
        return files
    }

    private fun checkPackage(packageName: String, allowed: List<String>): List<String> = buildList {
        for (file in filesUnder(packageName)) {
            for (import in importsOf(file)) {
                if (allowed.none { import.startsWith(it) }) add("${file.path}: $import")
            }
        }
    }

    private fun importsOf(file: File): List<String> = file.readLines()
        .map { it.trim() }
        .filter { it.startsWith("import ") }
        .map { it.removePrefix("import ").substringBefore(" as ").trim().replace("`", "") }
}
