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
 * Abfrage-Dateien einer Präsentation: Pfade relativ zur Konfiguration, Inhalt von der Platte oder bearbeitet und
 * noch nicht gespeichert. {@link #writeAll()} schreibt die Änderungen beim Speichern der Präsentation.
 */
final class QueryFiles {

    private final Supplier<Path> baseDir;
    /** Bearbeitete, noch nicht gespeicherte Dateien (Pfad → Inhalt). */
    private final Map<Path, String> edits = new LinkedHashMap<>();

    /** @param baseDir Ordner der Konfiguration; {@code null}, solange keine Präsentation offen ist */
    QueryFiles(Supplier<Path> baseDir) {
        this.baseDir = baseDir;
    }

    /** Ordner der Konfiguration, falls bekannt. */
    Optional<Path> baseDir() {
        return Optional.ofNullable(baseDir.get()).map(p -> p.toAbsolutePath().normalize());
    }

    /** Pfad zur Angabe {@code queryFile}; leer ohne Angabe oder ohne Präsentation. */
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

    /** Pfad relativ zur Konfiguration mit {@code /}, wenn möglich (bleibt beim Verschieben gültig). */
    String relativize(Path file) {
        Path absolute = file.toAbsolutePath().normalize();
        Optional<Path> base = baseDir();
        if (base.isEmpty()) {
            return absolute.toString();
        }
        try {
            return base.get().relativize(absolute).toString().replace('\\', '/');
        } catch (IllegalArgumentException e) {
            // anderes Laufwerk
            return absolute.toString();
        }
    }

    /** Inhalt: bearbeiteter Stand, sonst von der Platte; leer, wenn die Datei fehlt. */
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

    /** Datei vorhanden oder schon bearbeitet. */
    boolean exists(String queryFile) {
        return text(queryFile).isPresent();
    }

    /** Neuen Inhalt merken (geschrieben beim Speichern). */
    void edit(String queryFile, String text) {
        resolve(queryFile).ifPresent(p -> edits.put(p, text == null ? "" : text));
    }

    boolean hasEdits() {
        return !edits.isEmpty();
    }

    void clear() {
        edits.clear();
    }

    /** Schreibt bearbeitete Dateien (legt fehlende Ordner an). */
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
