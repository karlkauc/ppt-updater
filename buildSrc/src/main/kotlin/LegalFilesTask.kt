import java.io.File
import java.util.zip.ZipFile
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileTreeElement
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

/**
 * Sammelt die Lizenz- und NOTICE-Dateien aller Bibliotheken, die in ein zusammengeführtes JAR (shadowJar) gehen.
 *
 * Im zusammengeführten JAR tragen viele Bibliotheken denselben Namen (`META-INF/LICENSE`, `META-INF/NOTICE`), so
 * dass nur eine Fassung lesbar bliebe. Die Apache License 2.0 (Abschnitt 4d) verlangt aber, die NOTICE-Datei jeder
 * Bibliothek mitzugeben. Diese Aufgabe legt deshalb je Bibliothek einen Ordner `bibliotheken/<jar-name>/` mit ihren
 * Dateien an und fasst alle NOTICE-Dateien in `NOTICE.txt` zusammen. Die Originale werden aus dem JAR
 * ausgeschlossen ([isMergedLegalFile]) und die gesammelten Dateien stattdessen unter `META-INF/third-party/` und im
 * Ordner `lizenzen` des Pakets ausgeliefert.
 */
@CacheableTask
abstract class LegalFilesTask : DefaultTask() {

    /** JAR-Dateien der Bibliotheken (Laufzeit-Klassenpfad). */
    @get:Classpath
    abstract val classpath: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun collect() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        val libraries = File(out, "bibliotheken")
        libraries.mkdirs()
        val notices = StringBuilder()
        var count = 0
        for (jar in classpath.files.filter { it.isFile && it.name.endsWith(".jar") }.sortedBy { it.name }) {
            val library = jar.name.removeSuffix(".jar")
            ZipFile(jar).use { zip ->
                val entries = zip.entries().asSequence()
                    .filter { !it.isDirectory && isLegalFile(it.name) }
                    .sortedBy { it.name }
                    .toList()
                for (entry in entries) {
                    val bytes = zip.getInputStream(entry).use { it.readBytes() }
                    val target = File(libraries, library + "/" + entry.name.removePrefix("META-INF/"))
                    // Einträge wie „../x“ dürfen nicht aus dem Zielordner hinausführen
                    check(target.canonicalPath.startsWith(libraries.canonicalPath + File.separator)) {
                        "Ungültiger Eintrag ${entry.name} in ${jar.name}"
                    }
                    target.parentFile.mkdirs()
                    target.writeBytes(bytes)
                    count++
                    if (isNotice(entry.name)) {
                        val rule = "=".repeat(78)
                        notices.append(rule).append('\n').append(library).append(" (").append(entry.name)
                            .append(")\n").append(rule).append("\n\n")
                            .append(String(bytes, Charsets.UTF_8).replace("\r\n", "\n").trim()).append("\n\n")
                    }
                }
            }
        }
        File(out, "NOTICE.txt").writeText(
            """
            |NOTICE-Dateien der mitgelieferten Bibliotheken / NOTICE files of the bundled libraries
            |(Apache License 2.0, Abschnitt/section 4d). Lizenztexte je Bibliothek / license texts per library:
            |bibliotheken/<Bibliothek>/
            |
            |""".trimMargin() + notices
        )
        logger.lifecycle("Lizenz- und NOTICE-Dateien: $count aus ${classpath.files.size} Bibliotheken")
    }

    companion object {
        private val LEGAL_NAME = Regex("(?i)(license|licence|notice|copyright|dependencies)([._-].*)?")

        /**
         * Lizenz-, NOTICE- und Copyright-Dateien, die im zusammengeführten JAR kollidieren: direkt im Wurzelordner
         * oder in `META-INF/` (z. B. `META-INF/NOTICE`, `META-INF/LICENSE.txt`, `META-INF/DEPENDENCIES`, `LICENSE`)
         * sowie alles in einem Ordner `license/` bzw. `licenses/` im Wurzelordner (z. B. Batik, xml-apis).
         */
        fun isMergedLegalFile(path: String): Boolean {
            val parts = path.split('/')
            val name = parts.last()
            if (name.endsWith(".class")) {
                return false
            }
            if (parts.size >= 2 && parts[0].lowercase() in ROOT_LEGAL_DIRS) {
                return true
            }
            return LEGAL_NAME.matches(name) && (parts.size == 1 || (parts.size == 2 && parts[0] == "META-INF"))
        }

        private val ROOT_LEGAL_DIRS = setOf("license", "licenses")

        /**
         * Auszuschließen im zusammengeführten JAR: kollidierende Rechtstexte der Bibliotheken ([isMergedLegalFile]),
         * aber nicht die eigenen `LICENSE`/`NOTICE` des Projekts ([own]), die unter `META-INF/` mitgehen.
         */
        fun isExcludedLegalFile(element: FileTreeElement, own: Collection<File>): Boolean =
            isMergedLegalFile(element.relativePath.pathString) && element.file.absoluteFile !in own

        /** Alle Rechtstexte eines JARs: die kollidierenden und eigene Ordner wie `META-INF/licenses/…`. */
        fun isLegalFile(path: String): Boolean =
            isMergedLegalFile(path) || path.lowercase().let {
                (it.startsWith("meta-inf/licenses/") || it.startsWith("meta-inf/license/")) && !it.endsWith(".class")
            }

        private fun isNotice(path: String) = path.substringAfterLast('/').lowercase().startsWith("notice")
    }
}
