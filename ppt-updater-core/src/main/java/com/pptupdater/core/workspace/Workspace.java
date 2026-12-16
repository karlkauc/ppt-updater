package com.pptupdater.core.workspace;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.ConfigException;
import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.config.LoadedPresentation;
import com.pptupdater.core.config.ParameterType;
import com.pptupdater.core.config.PresentationConfig;
import com.pptupdater.core.config.SeriesConfig;
import com.pptupdater.core.io.AtomicFiles;
import com.pptupdater.core.io.LegacyNames;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Workspace of the app: all presentations, their templates and the shared data sources.
 *
 * <pre>
 * &lt;root&gt;/
 *   datasources.json            shared data sources (F6)
 *   presentations/&lt;id&gt;.json    one file per presentation (F1)
 *   templates/                  copies of the templates
 *   output/                     default target of runs
 *   library/                    query library (default; more in libraries.json)
 *   colors.json                 corporate colors
 * </pre>
 *
 * <p>Older workspaces with the German names ({@code praesentationen/}, {@code vorlagen/}, {@code ausgabe/},
 * {@code bibliothek/}, {@code farben.json}, {@code bibliotheken.json}) keep working: an existing German entry is used
 * as long as there is no English one ({@link LegacyNames}).
 *
 * <p>Everything is ordinary files: the folder can be put under version control, placed on a network drive
 * and passed on without credentials. Files are written atomically.
 */
public final class Workspace {

    public static final String DATASOURCES_FILE = "datasources.json";
    public static final String PRESENTATIONS_DIR = "presentations";
    public static final String TEMPLATES_DIR = "templates";
    public static final String OUTPUT_DIR = "output";
    public static final String LIBRARY_DIR = com.pptupdater.core.library.LibrariesConfig.DEFAULT_DIR;
    /** Former German folder names, used when only they exist. */
    public static final String LEGACY_PRESENTATIONS_DIR = "praesentationen";
    public static final String LEGACY_TEMPLATES_DIR = "vorlagen";
    public static final String LEGACY_OUTPUT_DIR = "ausgabe";
    public static final String LEGACY_LIBRARY_DIR = com.pptupdater.core.library.LibrariesConfig.LEGACY_DIR;

    private final Path root;
    private final ConfigLoader loader = new ConfigLoader();

    private Workspace(Path root) {
        this.root = root;
    }

    /** Opens a workspace and creates missing subfolders. */
    public static Workspace open(Path root) throws IOException {
        Path dir = root.toAbsolutePath().normalize();
        Workspace workspace = new Workspace(dir);
        Files.createDirectories(workspace.presentationsDir());
        Files.createDirectories(workspace.templatesDir());
        Files.createDirectories(workspace.outputDir());
        Files.createDirectories(workspace.libraryDir());
        return workspace;
    }

    public Path root() {
        return root;
    }

    public Path dataSourcesFile() {
        return root.resolve(DATASOURCES_FILE);
    }

    /** Corporate colors ({@code colors.json}) next to {@code datasources.json}. */
    public Path colorsFile() {
        return ConfigLoader.colorsFile(dataSourcesFile());
    }

    /** List of query libraries ({@code libraries.json}) next to {@code datasources.json}. */
    public Path librariesFile() {
        return ConfigLoader.librariesFile(dataSourcesFile());
    }

    public Path presentationsDir() {
        return LegacyNames.resolve(root, PRESENTATIONS_DIR, LEGACY_PRESENTATIONS_DIR);
    }

    public Path templatesDir() {
        return LegacyNames.resolve(root, TEMPLATES_DIR, LEGACY_TEMPLATES_DIR);
    }

    public Path outputDir() {
        return LegacyNames.resolve(root, OUTPUT_DIR, LEGACY_OUTPUT_DIR);
    }

    /** Folder of the default query library ({@code library/}, or {@code bibliothek/} in older workspaces). */
    public Path libraryDir() {
        return LegacyNames.resolve(root, LIBRARY_DIR, LEGACY_LIBRARY_DIR);
    }

    // --- Data sources ----------------------------------------------------------------------------

    /** Shared data sources; if the file is missing, the list is empty. */
    public DataSourcesConfig loadDataSources() throws ConfigException {
        return Files.exists(dataSourcesFile()) ? loader.loadDataSources(dataSourcesFile())
                : new DataSourcesConfig(List.of()).withColors(loader.loadColors(colorsFile())).withBaseDir(root)
                        .withLibrary(loader.loadLibrary(librariesFile()));
    }

    // --- Query library ---------------------------------------------------------------------------

    /** List of libraries; without {@code libraries.json} the default library {@code library/}. */
    public com.pptupdater.core.library.LibrariesConfig loadLibraries() throws ConfigException {
        return loader.loadLibraries(librariesFile());
    }

    /** Writes {@code libraries.json}. */
    public void saveLibraries(com.pptupdater.core.library.LibrariesConfig libraries) throws IOException {
        writeJson(librariesFile(), libraries);
    }

    /** Writes a library query (with header) into its file; missing folders are created. */
    public static void saveLibraryQuery(com.pptupdater.core.library.LibraryQuery query) throws IOException {
        Files.createDirectories(query.file().getParent());
        byte[] text = com.pptupdater.core.library.LibraryQueryParser.format(query)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8);
        AtomicFiles.write(query.file(), out -> out.write(text));
    }

    /**
     * Place where a library query is used.
     *
     * @param presentationId ID of the presentation
     * @param presentation   display name of the presentation
     * @param element        binding (shape name), check or series run
     * @param shape          shape of the binding; {@code null} for a check and a series run
     */
    public record LibraryUsage(String presentationId, String presentation, String element, String shape) {
    }

    /** All places in the presentations that use the library query (also via the short reference). */
    public List<LibraryUsage> libraryUsages(com.pptupdater.core.library.QueryLibrary library,
                                            com.pptupdater.core.library.LibraryQuery query) throws IOException {
        List<LibraryUsage> usages = new ArrayList<>();
        java.util.function.Predicate<String> matches = ref -> ref != null && !ref.isBlank()
                && library.find(ref).found() && library.find(ref).query().ref().equals(query.ref());
        for (PresentationEntry e : presentations()) {
            PresentationConfig c = e.isValid() ? e.presentation().config() : null;
            if (c == null) {
                continue;
            }
            for (BindingConfig b : c.bindings()) {
                if (matches.test(b.libraryQuery())) {
                    usages.add(new LibraryUsage(e.id(), e.displayName(), "Binding '" + b.shape() + "'",
                            b.shape()));
                }
            }
            for (var k : c.checks()) {
                if (matches.test(k.libraryQuery())) {
                    usages.add(new LibraryUsage(e.id(), e.displayName(), tr("Prüfung '%s'", k.name()), null));
                }
            }
            if (c.series() != null && matches.test(c.series().libraryQuery())) {
                usages.add(new LibraryUsage(e.id(), e.displayName(), tr("Serienlauf"), null));
            }
        }
        return usages;
    }

    /**
     * Changes the references to a library query (also short references) in all presentations to
     * {@code newRef}, e.g. before renaming or moving the query. Must be called while the
     * query can still be found under its old ID.
     *
     * @return number of changed presentations
     */
    public int renameLibraryReferences(com.pptupdater.core.library.QueryLibrary library,
                                       com.pptupdater.core.library.LibraryQuery query, String newRef)
            throws IOException {
        java.util.function.Predicate<String> matches = ref -> ref != null && !ref.isBlank()
                && library.find(ref).found() && library.find(ref).query().ref().equals(query.ref());
        int changed = 0;
        for (PresentationEntry e : presentations()) {
            if (!e.isValid()) {
                continue;
            }
            PresentationConfig c = e.presentation().config();
            boolean seriesUses = c.series() != null && matches.test(c.series().libraryQuery());
            if (!seriesUses && c.bindings().stream().noneMatch(b -> matches.test(b.libraryQuery()))
                    && c.checks().stream().noneMatch(k -> matches.test(k.libraryQuery()))) {
                continue;
            }
            List<BindingConfig> bindings = c.bindings().stream()
                    .map(b -> matches.test(b.libraryQuery()) ? b.withQuery(b.query(), b.queryFile(), newRef,
                            b.arguments()) : b)
                    .toList();
            SeriesConfig s = c.series();
            SeriesConfig series = seriesUses ? new SeriesConfig(s.parameter(), s.values(), s.source(), s.query(),
                    s.queryFile(), newRef, s.arguments()) : s;
            var checks = c.checks().stream().map(k -> matches.test(k.libraryQuery())
                    ? new com.pptupdater.core.config.CheckConfig(k.name(), k.source(), k.query(), k.queryFile(),
                            k.blocking(), newRef, k.arguments()) : k).toList();
            savePresentation(e.id(), new PresentationConfig(c.name(), c.template(), c.output(), c.parameters(),
                    bindings, series, c.locale(), checks, c.append(), c.properties(), c.markFinal(), c.protection(),
                    c.colors(), c.defaults()));
            changed++;
        }
        return changed;
    }

    /** Deletes the file of a library query and then subfolders of the library that became empty. */
    public static void deleteLibraryQuery(com.pptupdater.core.library.QueryLibrary.Library library,
                                          com.pptupdater.core.library.LibraryQuery query) throws IOException {
        Files.deleteIfExists(query.file());
        Path dir = query.file().getParent();
        while (dir != null && dir.startsWith(library.dir()) && !dir.equals(library.dir())) {
            try (Stream<Path> rest = Files.list(dir)) {
                if (rest.findAny().isPresent()) {
                    break;
                }
            }
            Files.delete(dir);
            dir = dir.getParent();
        }
    }

    public void saveDataSources(DataSourcesConfig config) throws IOException {
        writeJson(dataSourcesFile(), config);
    }

    /** Writes the corporate colors ({@code colors.json}). */
    public void saveColors(com.pptupdater.core.config.ColorConfig colors) throws IOException {
        writeJson(colorsFile(), colors);
    }

    /** Display names of the presentations whose bindings use the data source. */
    public List<String> usages(String dataSourceId) throws IOException {
        List<String> names = new ArrayList<>();
        for (PresentationEntry e : presentations()) {
            PresentationConfig c = e.isValid() ? e.presentation().config() : null;
            if (c != null && (c.bindings().stream().anyMatch(b -> dataSourceId.equals(b.source()))
                    || c.series() != null && dataSourceId.equals(c.series().source())
                    || c.checks().stream().anyMatch(k -> dataSourceId.equals(k.source())))) {
                names.add(e.displayName());
            }
        }
        return names;
    }

    /**
     * Changes the reference {@code source} from {@code oldId} to {@code newId} in all presentations, so that
     * a renamed data source is still found.
     *
     * @return number of changed presentations
     */
    public int renameDataSourceReferences(String oldId, String newId) throws IOException {
        int changed = 0;
        for (PresentationEntry e : presentations()) {
            if (!e.isValid()) {
                continue;
            }
            PresentationConfig c = e.presentation().config();
            boolean seriesUses = c.series() != null && oldId.equals(c.series().source());
            if (!seriesUses && c.bindings().stream().noneMatch(b -> oldId.equals(b.source()))
                    && c.checks().stream().noneMatch(k -> oldId.equals(k.source()))) {
                continue;
            }
            List<BindingConfig> bindings = c.bindings().stream()
                    .map(b -> oldId.equals(b.source()) ? b.withSource(newId) : b)
                    .toList();
            SeriesConfig series = seriesUses ? c.series().withSource(newId) : c.series();
            savePresentation(e.id(), new PresentationConfig(c.name(), c.template(), c.output(), c.parameters(),
                    bindings, series, c.locale(), c.checks().stream()
                    .map(k -> oldId.equals(k.source()) ? k.withSource(newId) : k).toList(), c.append(), c.properties(), c.markFinal(), c.protection(), c.colors(), c.defaults()));
            changed++;
        }
        return changed;
    }

    /** Presentations (display name) whose bindings fill the shape {@code shape} of the template {@code template}. */
    public List<String> shapeUsages(Path template, String shape) throws IOException {
        List<String> names = new ArrayList<>();
        for (PresentationEntry e : presentations()) {
            if (usesShape(e, template, shape)) {
                names.add(e.displayName());
            }
        }
        return names;
    }

    /**
     * After renaming a shape, changes the bindings from {@code oldName} to {@code newName} in all presentations
     * with this template.
     *
     * @return number of changed presentations
     */
    public int renameShapeReferences(Path template, String oldName, String newName) throws IOException {
        int changed = 0;
        for (PresentationEntry e : presentations()) {
            if (!usesShape(e, template, oldName)) {
                continue;
            }
            PresentationConfig c = e.presentation().config();
            savePresentation(e.id(), c.withBindings(c.bindings().stream()
                    .map(b -> oldName.equals(b.shape()) ? b.withShape(newName) : b).toList()));
            changed++;
        }
        return changed;
    }

    private static boolean usesShape(PresentationEntry e, Path template, String shape) {
        if (!e.isValid() || e.presentation().config().template() == null
                || e.presentation().config().bindings().stream().noneMatch(b -> shape.equals(b.shape()))) {
            return false;
        }
        Path own = e.presentation().templatePath();
        try {
            return Files.exists(own) && Files.exists(template) ? Files.isSameFile(own, template)
                    : own.toAbsolutePath().normalize().equals(template.toAbsolutePath().normalize());
        } catch (IOException ex) {
            return false;
        }
    }

    // --- Presentations ---------------------------------------------------------------------------

    /** All presentations, sorted by display name; faulty files with an error message. */
    public List<PresentationEntry> presentations() throws IOException {
        List<PresentationEntry> entries = new ArrayList<>();
        try (Stream<Path> files = Files.list(presentationsDir())) {
            for (Path file : files.filter(f -> f.getFileName().toString().endsWith(".json")).toList()) {
                String id = idOf(file);
                try {
                    entries.add(new PresentationEntry(id, file, loader.loadPresentation(file), null));
                } catch (ConfigException e) {
                    entries.add(new PresentationEntry(id, file, null, String.join("; ", e.problems())));
                }
            }
        }
        entries.sort(Comparator.comparing((PresentationEntry e) -> e.displayName().toLowerCase(Locale.ROOT))
                .thenComparing(PresentationEntry::id));
        return entries;
    }

    public LoadedPresentation loadPresentation(String id) throws ConfigException {
        return loader.loadPresentation(presentationFile(id));
    }

    public void savePresentation(String id, PresentationConfig config) throws IOException {
        writeJson(presentationFile(id), config);
    }

    public Path presentationFile(String id) {
        if (!id.matches("[a-z0-9][a-z0-9-]*")) {
            throw new IllegalArgumentException(tr("Ungültige ID: %s", id));
        }
        return presentationsDir().resolve(id + ".json");
    }

    /**
     * Creates a new presentation: copies the template to {@code templates/} and writes a configuration with the
     * parameter {@code asOfDate} and the output pattern {@code <Name>_{asOfDate}.pptx}.
     *
     * @return ID of the new presentation
     */
    public String createPresentation(String name, Path template) throws IOException {
        Objects.requireNonNull(name);
        if (name.isBlank()) {
            throw new IllegalArgumentException(tr("Name fehlt"));
        }
        if (!Files.isRegularFile(template)) {
            throw new IOException(tr("Vorlage nicht gefunden: %s", template));
        }
        String id = uniqueId(slug(name));
        Path copy = importTemplate(template);
        Map<String, ParameterType> parameters = new LinkedHashMap<>();
        parameters.put("asOfDate", ParameterType.DATE);
        String fileBase = name.strip().replaceAll("[\\\\/:*?\"<>|\\s]+", "_");
        var config = new PresentationConfig(name.strip(), relativeTemplate(copy),
                fileBase + "_{asOfDate}.pptx", parameters, List.of());
        savePresentation(id, config);
        return id;
    }

    /**
     * Copies a template to {@code templates/}. If it is already there, it stays where it is; a
     * different content with the same name gets a new name.
     *
     * @return path of the template in the workspace
     */
    public Path importTemplate(Path template) throws IOException {
        Path source = template.toAbsolutePath().normalize();
        if (source.getParent() != null && source.getParent().equals(templatesDir())) {
            return source;
        }
        String file = source.getFileName().toString();
        String base = file.replaceFirst("(?i)\\.pptx$", "");
        Path target = templatesDir().resolve(file);
        for (int i = 2; Files.exists(target) && Files.mismatch(target, source) != -1; i++) {
            target = templatesDir().resolve(base + "_" + i + ".pptx");
        }
        if (!Files.exists(target)) {
            Files.copy(source, target);
        }
        return target;
    }

    /** Path as it is written in the configuration: relative to the folder of the presentations. */
    public String relativeTemplate(Path template) {
        return presentationsDir().relativize(template.toAbsolutePath().normalize()).toString().replace('\\', '/');
    }

    /** Deletes the configuration; the template is kept, because other presentations may use it. */
    public void deletePresentation(String id) throws IOException {
        Files.deleteIfExists(presentationFile(id));
    }

    /** Copies a presentation under a new name. */
    public String duplicatePresentation(String id, String newName) throws IOException, ConfigException {
        PresentationConfig c = loadPresentation(id).config();
        String newId = uniqueId(slug(newName));
        savePresentation(newId, new PresentationConfig(newName.strip(), c.template(), c.output(), c.parameters(),
                c.bindings(), c.series(), c.locale(), c.checks(), c.append(), c.properties(), c.markFinal(),
                c.protection(), c.colors(), c.defaults()));
        return newId;
    }

    // --- Helpers ---------------------------------------------------------------------------------

    /** File name from a display name: lower case, umlauts transliterated, otherwise hyphens. */
    static String slug(String name) {
        String s = name.strip().toLowerCase(Locale.GERMAN)
                .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss");
        s = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        s = s.replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return s.isEmpty() ? "praesentation" : s;
    }

    private String uniqueId(String base) {
        String id = base;
        for (int i = 2; Files.exists(presentationFile(id)); i++) {
            id = base + "-" + i;
        }
        return id;
    }

    private static String idOf(Path file) {
        String name = file.getFileName().toString();
        return name.substring(0, name.length() - ".json".length());
    }

    private void writeJson(Path target, Object value) throws IOException {
        AtomicFiles.write(target, out -> loader.mapper().writeValue(out, loader.toJson(value)));
    }
}
