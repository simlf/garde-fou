package dev.xscrollguard.engine

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules, the detector table and the model decoding must stay free of Android types, so they run on a bare JVM. */
class EngineIsolationTest {
    @Test
    fun `engine, detect and vision packages import nothing from Android`() {
        val root = File("src/main/kotlin/dev/xscrollguard")
        val sources = listOf("engine", "detect", "vision").flatMap { File(root, it).walk().filter { f -> f.extension == "kt" }.toList() }
        assertTrue("no sources found under ${root.absolutePath}", sources.isNotEmpty())
        val offenders = sources.filter { f -> f.readLines().any { it.startsWith("import android") || it.startsWith("import androidx") } }
        assertTrue("Android imports in: $offenders", offenders.isEmpty())
    }
}
