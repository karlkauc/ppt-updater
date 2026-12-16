import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/**
 * Signs the native macOS libraries inside a JAR (macOS only, with a Developer ID certificate).
 *
 * Apple's notarization also checks Mach-O files inside JAR files (JavaFX `.dylib`, JNA `.jnilib`): every one must
 * be signed with the Developer ID, a secure timestamp and the hardened runtime. jpackage signs only the files of the
 * application bundle, not the content of the JARs. This task copies the JAR, signs each Mach-O entry with
 * `codesign` and writes it back; all other entries stay byte for byte the same.
 */
@DisableCachingByDefault(because = "Signatures contain a timestamp and must not come from a cache")
abstract class SignMacNativesTask : DefaultTask() {

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val inputJar: RegularFileProperty

    @get:OutputFile
    abstract val outputJar: RegularFileProperty

    /** Signing identity, e.g. "Developer ID Application: Name (TEAMID)". */
    @get:Input
    abstract val identity: Property<String>

    /** Keychain with the certificate (path); empty = default keychains. */
    @get:Internal
    abstract val keychain: Property<String>

    @TaskAction
    fun sign() {
        val work = Files.createTempDirectory(temporaryDir.toPath(), "natives").toFile()
        try {
            val signed = mutableMapOf<String, ByteArray>()
            ZipFile(inputJar.get().asFile).use { zip ->
                for (entry in zip.entries()) {
                    if (entry.isDirectory || entry.name.endsWith(".class")) continue
                    val bytes = zip.getInputStream(entry).use { it.readBytes() }
                    if (!isMachO(bytes)) continue
                    val file = File(work, entry.name.replace('/', '_'))
                    file.writeBytes(bytes)
                    codesign(file)
                    signed[entry.name] = file.readBytes()
                }
            }
            write(signed)
            logger.lifecycle("Native Bibliotheken signiert: {}", signed.keys.sorted())
        } finally {
            work.deleteRecursively()
        }
    }

    private fun codesign(file: File) {
        val command = mutableListOf("codesign", "--force", "--timestamp", "--options", "runtime",
            "--sign", identity.get())
        if (keychain.getOrElse("").isNotEmpty()) {
            command += listOf("--keychain", keychain.get())
        }
        command += file.absolutePath
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        if (!process.waitFor(5, TimeUnit.MINUTES) || process.exitValue() != 0) {
            throw GradleException("codesign fehlgeschlagen für ${file.name}: $output")
        }
    }

    private fun write(signed: Map<String, ByteArray>) {
        val target = outputJar.get().asFile
        target.parentFile.mkdirs()
        ZipFile(inputJar.get().asFile).use { zip ->
            ZipOutputStream(target.outputStream().buffered()).use { out ->
                for (entry in zip.entries()) {
                    val copy = ZipEntry(entry.name)
                    copy.time = entry.time
                    out.putNextEntry(copy)
                    val replacement = signed[entry.name]
                    if (replacement != null) {
                        out.write(replacement)
                    } else if (!entry.isDirectory) {
                        zip.getInputStream(entry).use { it.copyTo(out) }
                    }
                    out.closeEntry()
                }
            }
        }
    }

    companion object {
        /** Mach-O (32/64 bit, both byte orders) or universal binary ("fat", 0xCAFEBABE outside .class files). */
        fun isMachO(bytes: ByteArray): Boolean {
            if (bytes.size < 4) return false
            val magic = ((bytes[0].toInt() and 0xFF) shl 24) or ((bytes[1].toInt() and 0xFF) shl 16) or
                ((bytes[2].toInt() and 0xFF) shl 8) or (bytes[3].toInt() and 0xFF)
            return magic == 0xFEEDFACE.toInt() || magic == 0xFEEDFACF.toInt() ||
                magic == 0xCEFAEDFE.toInt() || magic == 0xCFFAEDFE.toInt() || magic == 0xCAFEBABE.toInt()
        }
    }
}
