import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Liste der Drittlizenzen aus der CycloneDX-Stückliste: HTML zum Mitliefern, JSON für die Anzeige in der App.
 *
 * Bricht ab, wenn eine Bibliothek keine Lizenz angibt oder eine Lizenz nicht in der Freigabeliste steht
 * (`config/licenses/allowed-licenses.txt`). Bei mehreren Lizenzen einer Bibliothek müssen alle freigegeben sein.
 */
@CacheableTask
abstract class ThirdPartyLicensesTask : DefaultTask() {

    /** Stückliste (CycloneDX JSON). */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val sbom: RegularFileProperty

    /** Freigegebene Lizenzen: SPDX-Kennung oder Name, eine je Zeile, `#` leitet Kommentare ein. */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val allowedLicenses: RegularFileProperty

    /** Eigene Gruppe (eigene Module), die nicht aufgeführt wird. */
    @get:Input
    abstract val ownGroup: Property<String>

    /** Weitere ausgelieferte Bestandteile außerhalb von Gradle: `Name|Version|Lizenz|URL`. */
    @get:Input
    abstract val additional: ListProperty<String>

    @get:Input
    abstract val title: Property<String>

    @get:OutputFile
    abstract val html: RegularFileProperty

    @get:OutputFile
    abstract val json: RegularFileProperty

    private data class Entry(val name: String, val version: String, val licenses: List<String>, val url: String)

    @TaskAction
    fun generate() {
        val allowed = allowedLicenses.get().asFile.readLines()
            .map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }.toSet()
        @Suppress("UNCHECKED_CAST")
        val bom = JsonSlurper().parse(sbom.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val components = (bom["components"] as? List<Map<String, Any?>>).orEmpty()
        val entries = mutableListOf<Entry>()
        for (c in components) {
            val group = c["group"] as? String ?: ""
            // eigene Module und reine Versionslisten (Maven-BOM, type=pom) enthalten keinen ausgelieferten Code
            if (group == ownGroup.get() || (c["purl"] as? String ?: "").contains("type=pom")) continue
            @Suppress("UNCHECKED_CAST")
            val licenses = (c["licenses"] as? List<Map<String, Any?>>).orEmpty().mapNotNull { l ->
                @Suppress("UNCHECKED_CAST")
                val license = l["license"] as? Map<String, Any?>
                (license?.get("id") ?: license?.get("name") ?: l["expression"]) as? String
            }
            @Suppress("UNCHECKED_CAST")
            val refs = (c["externalReferences"] as? List<Map<String, Any?>>).orEmpty()
            val url = listOf("website", "vcs").firstNotNullOfOrNull { type ->
                refs.firstOrNull { it["type"] == type }?.get("url") as? String
            } ?: ""
            val name = if (group.isEmpty()) c["name"] as String else "$group:${c["name"]}"
            entries += Entry(name, c["version"] as? String ?: "", licenses, url)
        }
        for (line in additional.get()) {
            val parts = line.split('|')
            entries += Entry(parts[0], parts.getOrElse(1) { "" }, listOf(parts.getOrElse(2) { "" }),
                parts.getOrElse(3) { "" })
        }
        entries.sortBy { it.name.lowercase() }

        val problems = entries.flatMap { e ->
            if (e.licenses.isEmpty()) listOf("${e.name} ${e.version}: keine Lizenz angegeben")
            else e.licenses.filter { it !in allowed }.map { "${e.name} ${e.version}: Lizenz „$it“ nicht freigegeben" }
        }
        if (problems.isNotEmpty()) {
            throw GradleException("Drittlizenzen prüfen (Freigabe in config/licenses/allowed-licenses.txt):\n  "
                + problems.joinToString("\n  "))
        }

        json.get().asFile.writeText(JsonOutput.prettyPrint(JsonOutput.toJson(entries.map {
            linkedMapOf("name" to it.name, "version" to it.version, "licenses" to it.licenses, "url" to it.url)
        })) + "\n")
        html.get().asFile.writeText(renderHtml(entries))
    }

    private fun renderHtml(entries: List<Entry>): String {
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        fun licenseLink(id: String) = if (id.matches(Regex("[A-Za-z0-9.+-]+")))
            "<a href=\"https://spdx.org/licenses/${esc(id)}.html\">${esc(id)}</a>" else esc(id)
        val rows = entries.joinToString("\n") { e ->
            val name = if (e.url.isEmpty()) esc(e.name) else "<a href=\"${esc(e.url)}\">${esc(e.name)}</a>"
            "<tr><td>$name</td><td>${esc(e.version)}</td><td>${e.licenses.joinToString(", ") { licenseLink(it) }}</td></tr>"
        }
        return """
            |<!doctype html>
            |<html lang="de">
            |<head>
            |<meta charset="utf-8">
            |<meta name="viewport" content="width=device-width, initial-scale=1">
            |<title>${esc(title.get())} – Drittlizenzen / Third-party licenses</title>
            |<style>
            |body { font-family: "Segoe UI", system-ui, sans-serif; margin: 2rem; color: #222; }
            |h1 { color: #c43e1c; font-weight: 600; }
            |table { border-collapse: collapse; width: 100%; }
            |th, td { text-align: left; padding: .35rem .6rem; border-bottom: 1px solid #ddd; font-size: .92rem; }
            |th { background: #f3f2f1; }
            |a { color: #a4373a; }
            |</style>
            |</head>
            |<body>
            |<h1>${esc(title.get())} – Drittlizenzen / Third-party licenses</h1>
            |<p>${esc(title.get())} enthält die folgenden Bibliotheken anderer Hersteller unter den genannten Lizenzen.
            |Bei mehreren Lizenzen bietet der Hersteller die Wahl an oder sie gelten für verschiedene Teile.<br>
            |${esc(title.get())} includes the following third-party libraries under the licenses listed.
            |Where several licenses are listed, the vendor offers a choice or they apply to different parts.</p>
            |<p>${entries.size} Bestandteile / components. Lizenztexte der eingebauten Java-Laufzeit: Ordner
            |<code>legal</code> unter <code>runtime</code> im Programmverzeichnis / license texts of the built-in
            |Java runtime: folder <code>legal</code> under <code>runtime</code> in the program directory.
            |NOTICE-Dateien der Bibliotheken: <a href="NOTICE.txt">NOTICE.txt</a>, ihre Lizenzdateien im Ordner
            |<code>bibliotheken</code> / NOTICE files of the libraries: <a href="NOTICE.txt">NOTICE.txt</a>, their
            |license files in the folder <code>bibliotheken</code>.
            |Stückliste (CycloneDX) / software bill of materials: <code>ppt-updater-sbom.cdx.json</code>.</p>
            |<table>
            |<tr><th>Bibliothek / Library</th><th>Version</th><th>Lizenz / License</th></tr>
            |$rows
            |</table>
            |</body>
            |</html>
            |""".trimMargin()
    }
}
