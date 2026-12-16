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
 * Collects the license and NOTICE files of all libraries that go into a merged JAR (shadowJar).
 *
 * In the merged JAR many libraries use the same names (`META-INF/LICENSE`, `META-INF/NOTICE`), so that only
 * one version would remain readable. The Apache License 2.0 (section 4d), however, requires passing on the NOTICE
 * file of every library. This task therefore creates a folder `libraries/<jar-name>/` per library with its
 * files and combines all NOTICE files in `NOTICE.txt`. The originals are excluded from the JAR
 * ([isMergedLegalFile]) and the collected files are shipped instead under `META-INF/third-party/` and in the
 * folder `licenses` of the package.
 */
@CacheableTask
abstract class LegalFilesTask : DefaultTask() {

    /** JAR files of the libraries (runtime classpath). */
    @get:Classpath
    abstract val classpath: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun collect() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        val libraries = File(out, "libraries")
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
                    // entries such as "../x" must not lead out of the target folder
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
            |NOTICE files of the bundled libraries / NOTICE-Dateien der mitgelieferten Bibliotheken
            |(Apache License 2.0, section/Abschnitt 4d). License texts per library / Lizenztexte je Bibliothek:
            |libraries/<library>/
            |
            |""".trimMargin() + notices
        )
        logger.lifecycle("Lizenz- und NOTICE-Dateien: $count aus ${classpath.files.size} Bibliotheken")
    }

    companion object {
        private val LEGAL_NAME = Regex("(?i)(license|licence|notice|copyright|dependencies)([._-].*)?")

        /**
         * License, NOTICE and copyright files that collide in the merged JAR: directly in the root folder
         * or in `META-INF/` (e.g. `META-INF/NOTICE`, `META-INF/LICENSE.txt`, `META-INF/DEPENDENCIES`, `LICENSE`)
         * plus everything in a folder `license/` or `licenses/` in the root folder (e.g. Batik, xml-apis).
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
         * To exclude from the merged JAR: colliding legal texts of the libraries ([isMergedLegalFile]),
         * but not the project's own `LICENSE`/`NOTICE` ([own]), which go along under `META-INF/`.
         */
        fun isExcludedLegalFile(element: FileTreeElement, own: Collection<File>): Boolean =
            isMergedLegalFile(element.relativePath.pathString) && element.file.absoluteFile !in own

        /** All legal texts of a JAR: the colliding ones and own folders such as `META-INF/licenses/…`. */
        fun isLegalFile(path: String): Boolean =
            isMergedLegalFile(path) || path.lowercase().let {
                (it.startsWith("meta-inf/licenses/") || it.startsWith("meta-inf/license/")) && !it.endsWith(".class")
            }

        private fun isNotice(path: String) = path.substringAfterLast('/').lowercase().startsWith("notice")
    }
}
