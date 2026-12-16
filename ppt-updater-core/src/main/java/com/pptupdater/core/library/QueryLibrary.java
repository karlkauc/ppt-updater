package com.pptupdater.core.library;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.ConfigException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The query libraries: all {@code .sql} files (recursively) in the folders from {@code libraries.json}.
 *
 * <p>References are {@code library:folder/name} or short {@code folder/name}; the short form takes the first
 * library of the list that contains the query. Faulty files do not prevent loading; they appear in
 * {@link #problems()} and only a binding that uses them fails.
 */
public final class QueryLibrary {

    /** Keine Bibliothek. */
    public static final QueryLibrary EMPTY = new QueryLibrary(List.of());

    /** A library with its resolved folder. */
    public record Library(LibraryConfig config, Path dir) {

        public String id() {
            return config.id();
        }

        public boolean readOnly() {
            return config.readOnly();
        }

        /** File of a query id in this library. */
        public Path file(String queryId) {
            return dir.resolve(queryId + ".sql").normalize();
        }
    }

    /** Result of a lookup: the query or the reason why it does not exist. */
    public record Lookup(LibraryQuery query, List<String> problems, List<LibraryQuery> shadowed) {

        public boolean found() {
            return query != null;
        }
    }

    private static final Pattern ENV = Pattern.compile("%([A-Za-z_][\\w]*)%|\\$\\{([A-Za-z_][\\w]*)}");
    private static final Pattern REF = Pattern.compile("(?:([A-Za-z][\\w-]*):)?([\\w./-]+)");

    private final List<Library> libraries;
    private final Object lock = new Object();
    private Map<String, Map<String, Entry>> loaded;

    private record Entry(LibraryQuery query, ConfigException error) {
    }

    public QueryLibrary(List<Library> libraries) {
        this.libraries = List.copyOf(libraries);
    }

    /**
     * Libraries from the configuration; relative paths are relative to {@code baseDir}.
     */
    public static QueryLibrary of(LibrariesConfig config, Path baseDir) {
        List<Library> list = new ArrayList<>();
        for (LibraryConfig c : config.libraries()) {
            if (c.id() != null && c.path() != null && !c.path().isBlank()) {
                Path path = Path.of(expand(c.path().strip(), System.getenv()));
                list.add(new Library(c, baseDir == null ? path : baseDir.resolve(path).normalize()));
            }
        }
        return new QueryLibrary(list);
    }

    /** Replaces {@code %NAME%} and {@code ${NAME}} by environment variables (unknown ones stay). */
    static String expand(String path, Map<String, String> env) {
        Matcher m = ENV.matcher(path);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String name = m.group(1) != null ? m.group(1) : m.group(2);
            String value = env.get(name);
            m.appendReplacement(sb, Matcher.quoteReplacement(value == null ? m.group() : value));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    public List<Library> libraries() {
        return libraries;
    }

    /** Library with this id. */
    public Optional<Library> library(String id) {
        return libraries.stream().filter(l -> l.id().equals(id)).findFirst();
    }

    /** All readable queries, sorted by id per library. */
    public List<LibraryQuery> all() {
        List<LibraryQuery> all = new ArrayList<>();
        load().values().forEach(m -> m.values().stream().filter(e -> e.query() != null)
                .forEach(e -> all.add(e.query())));
        return all;
    }

    /** Faulty files and missing folders (one message with the file per entry). */
    public List<String> problems() {
        List<String> problems = new ArrayList<>();
        for (Library l : libraries) {
            // the default library without libraries.json is optional
            if (!Files.isDirectory(l.dir()) && !LibrariesConfig.isDefault(l.config())) {
                problems.add(tr("Bibliothek '%s': Ordner nicht gefunden: %s", l.id(), l.dir()));
            }
        }
        load().forEach((lib, m) -> m.forEach((id, e) -> {
            if (e.error() != null) {
                e.error().problems().forEach(p -> problems.add(lib + ":" + id + ": " + p));
            }
        }));
        return problems;
    }

    /** true if the reference is syntactically valid ({@code [library:]folder/name}). */
    public static boolean isValidRef(String ref) {
        return ref != null && REF.matcher(ref.strip()).matches() && !ref.contains("..");
    }

    /** Looks up a query; with a short reference in the first library that contains it. */
    public Lookup find(String ref) {
        if (!isValidRef(ref)) {
            return new Lookup(null, List.of(tr("Ungültige Bibliotheks-Referenz '%s'", ref)), List.of());
        }
        Matcher m = REF.matcher(ref.strip());
        if (!m.matches()) {
            throw new IllegalStateException(ref);
        }
        String libraryId = legacyAlias(m.group(1));
        String id = m.group(2);
        if (libraryId != null && library(libraryId).isEmpty()) {
            return new Lookup(null, List.of(tr("Bibliothek '%s' ist nicht definiert; vorhanden: %s", libraryId,
                    libraries.stream().map(Library::id).toList())), List.of());
        }
        List<Entry> hits = new ArrayList<>();
        for (Map.Entry<String, Map<String, Entry>> lib : load().entrySet()) {
            if (libraryId == null || libraryId.equals(lib.getKey())) {
                Entry e = lib.getValue().get(id);
                if (e != null) {
                    hits.add(e);
                }
            }
        }
        if (hits.isEmpty()) {
            return new Lookup(null, List.of(tr("Abfrage '%s' nicht in der Bibliothek gefunden", ref)), List.of());
        }
        Entry first = hits.getFirst();
        if (first.error() != null) {
            List<String> problems = new ArrayList<>();
            first.error().problems().forEach(p -> problems.add(tr("Bibliotheks-Abfrage '%s': %s", ref, p)));
            return new Lookup(null, problems, List.of());
        }
        List<LibraryQuery> shadowed = hits.subList(1, hits.size()).stream().filter(e -> e.query() != null)
                .map(Entry::query).toList();
        return new Lookup(first.query(), List.of(), shadowed);
    }

    /** The former German ID of the default library ({@code bibliothek:…}) still refers to it. */
    private String legacyAlias(String libraryId) {
        if (LibrariesConfig.LEGACY_DIR.equals(libraryId) && library(libraryId).isEmpty()
                && library(LibrariesConfig.DEFAULT_ID).isPresent()) {
            return LibrariesConfig.DEFAULT_ID;
        }
        return libraryId;
    }

    /** Equal if the same libraries (id, folder, settings) are meant. */
    @Override
    public boolean equals(Object o) {
        return o instanceof QueryLibrary other && libraries.equals(other.libraries);
    }

    @Override
    public int hashCode() {
        return libraries.hashCode();
    }

    @Override
    public String toString() {
        return "QueryLibrary" + libraries;
    }

    /** Forces reading again on the next access (e.g. after saving a query). */
    public void invalidate() {
        synchronized (lock) {
            loaded = null;
        }
    }

    private Map<String, Map<String, Entry>> load() {
        synchronized (lock) {
            if (loaded == null) {
                loaded = read();
            }
            return loaded;
        }
    }

    /** Reads all libraries (immutable result). */
    private Map<String, Map<String, Entry>> read() {
        Map<String, Map<String, Entry>> all = new LinkedHashMap<>();
        for (Library l : libraries) {
            Map<String, Entry> entries = new java.util.TreeMap<>();
            if (Files.isDirectory(l.dir())) {
                try (Stream<Path> files = Files.walk(l.dir())) {
                    for (Path file : files.filter(f -> Files.isRegularFile(f)
                            && f.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".sql")).toList()) {
                        String id = id(l.dir(), file);
                        entries.put(id, read(l.id(), id, file));
                    }
                } catch (IOException | UncheckedIOException e) {
                    entries.put("", new Entry(null, new ConfigException(l.dir().toString(),
                            List.of(tr("Ordner nicht lesbar: %s", e.getMessage())))));
                }
            }
            all.put(l.id(), entries);
        }
        return Collections.unmodifiableMap(all);
    }

    /** Id of a file: path relative to the library, without {@code .sql}, with {@code /}. */
    public static String id(Path dir, Path file) {
        String relative = dir.relativize(file).toString().replace('\\', '/');
        return relative.substring(0, relative.length() - 4);
    }

    private static Entry read(String library, String id, Path file) {
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            return new Entry(LibraryQueryParser.parse(library, id, file, text), null);
        } catch (ConfigException e) {
            return new Entry(null, e);
        } catch (IOException | UncheckedIOException e) {
            return new Entry(null, new ConfigException(file.toString(),
                    List.of(tr("Datei nicht lesbar: %s", e.getMessage()))));
        }
    }
}
