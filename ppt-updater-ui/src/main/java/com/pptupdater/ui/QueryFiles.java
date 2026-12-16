package com.pptupdater.ui;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Query files of a presentation: paths relative to the configuration, content from disk or edited and
 * not yet saved. {@link #writeAll()} writes the changes when the presentation is saved.
 */
final class QueryFiles {

    private final Supplier<Path> baseDir;
    /** Edited, not yet saved files (path → content). */
    private final Map<Path, String> edits = new LinkedHashMap<>();

    /** @param baseDir folder of the configuration; {@code null} while no presentation is open */
    QueryFiles(Supplier<Path> baseDir) {
        this.baseDir = baseDir;
    }

    /** Folder of the configuration, if known. */
    Optional<Path> baseDir() {
        return Optional.ofNullable(baseDir.get()).map(p -> p.toAbsolutePath().normalize());
    }

    /** Path for {@code queryFile}; empty without a value or without a presentation. */
    Optional<Path> resolve(String queryFile) {
        Optional<Path> base = baseDir();
        if (base.isEmpty() || queryFile == null || queryFile.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(base.get().resolve(queryFile.strip()).normalize());
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /** Path relative to the configuration with {@code /} if possible (stays valid when moved). */
    String relativize(Path file) {
        Path absolute = file.toAbsolutePath().normalize();
        Optional<Path> base = baseDir();
        if (base.isEmpty()) {
            return absolute.toString();
        }
        try {
            return base.get().relativize(absolute).toString().replace('\\', '/');
        } catch (IllegalArgumentException e) {
            // other drive
            return absolute.toString();
        }
    }

    /** Content: edited state, otherwise from disk; empty if the file is missing. */
    Optional<String> text(String queryFile) {
        Optional<Path> path = resolve(queryFile);
        if (path.isEmpty()) {
            return Optional.empty();
        }
        String edited = edits.get(path.get());
        if (edited != null) {
            return Optional.of(edited);
        }
        try {
            return Optional.of(Files.readString(path.get(), StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    /** File exists or has already been edited. */
    boolean exists(String queryFile) {
        return text(queryFile).isPresent();
    }

    /** Remember new content (written when saving). */
    void edit(String queryFile, String text) {
        resolve(queryFile).ifPresent(p -> edits.put(p, text == null ? "" : text));
    }

    boolean hasEdits() {
        return !edits.isEmpty();
    }

    void clear() {
        edits.clear();
    }

    /** Writes edited files (creates missing folders). */
    void writeAll() throws IOException {
        for (var e : List.copyOf(edits.entrySet())) {
            Path parent = e.getKey().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(e.getKey(), e.getValue(), StandardCharsets.UTF_8);
            edits.remove(e.getKey());
        }
    }
}
