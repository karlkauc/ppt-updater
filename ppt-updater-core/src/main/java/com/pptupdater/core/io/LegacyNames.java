package com.pptupdater.core.io;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Resolves file and folder names that used to be German. New files and folders get the English name; an existing
 * German one is still used as long as there is no English one next to it, so older workspaces keep working.
 */
public final class LegacyNames {

    private LegacyNames() {
    }

    /**
     * The English entry {@code name} in {@code dir}, or the German {@code legacyName} if only that one exists.
     *
     * @param dir        parent folder; {@code null} resolves against the current directory
     * @param name       English name (default)
     * @param legacyName former German name
     */
    public static Path resolve(Path dir, String name, String legacyName) {
        Path english = dir == null ? Path.of(name) : dir.resolve(name);
        Path german = dir == null ? Path.of(legacyName) : dir.resolve(legacyName);
        return !Files.exists(english) && Files.exists(german) ? german : english;
    }
}
