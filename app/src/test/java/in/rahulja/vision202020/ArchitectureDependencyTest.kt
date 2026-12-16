package `in`.rahulja.vision202020

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guards the layered dependency rule without adding an architecture-test dependency. */
class ArchitectureDependencyTest {

    private val sourceRoot = File("src/main/java/in/rahulja/vision202020")

    @Test
    fun domainImportsOnlyKotlinAndDomain() {
        val domainFiles = File(sourceRoot, "domain").walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue("domain sources must exist", domainFiles.isNotEmpty())
        val violations = mutableListOf<String>()
        for (file in domainFiles) {
            for (import in importsOf(file)) {
                val allowed = import.startsWith("in.rahulja.vision202020.domain.") ||
                    import.startsWith("kotlin.") ||
                    import.startsWith("kotlinx.") ||
                    import.startsWith("java.") ||
                    import.startsWith("javax.")
                if (!allowed) violations += "${file.path}: $import"
            }
        }
        assertTrue("domain layer must stay pure Kotlin/coroutines:\n${violations.joinToString("\n")}", violations.isEmpty())
    }

    @Test
    fun uiDoesNotImportServiceOrOverlayInternals() {
        val uiFiles = File(sourceRoot, "ui").walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue("ui sources must exist", uiFiles.isNotEmpty())
        val forbidden = listOf(
            "in.rahulja.vision202020.service.",
            "in.rahulja.vision202020.platform.service.",
            "in.rahulja.vision202020.platform.overlay.",
            "in.rahulja.vision202020.platform.notification.NotificationHelper"
        )
        val violations = mutableListOf<String>()
        for (file in uiFiles) {
            for (import in importsOf(file)) {
                if (forbidden.any { import.startsWith(it) }) violations += "${file.path}: $import"
            }
            if (file.readLines().any { it.contains("VisionTimerService.") }) {
                violations += "${file.path}: static VisionTimerService access"
            }
        }
        assertTrue("ui must not depend on service/overlay internals:\n${violations.joinToString("\n")}", violations.isEmpty())
    }

    private fun importsOf(file: File): List<String> = file.readLines()
        .map { it.trim() }
        .filter { it.startsWith("import ") }
        .map { it.removePrefix("import ").substringBefore(" as ").trim().replace("`", "") }
}
