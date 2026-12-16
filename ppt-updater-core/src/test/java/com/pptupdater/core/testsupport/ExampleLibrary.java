package com.pptupdater.core.testsupport;

import com.pptupdater.core.library.LibrariesConfig;
import com.pptupdater.core.library.QueryLibrary;
import java.nio.file.Path;

/** Die Abfrage-Bibliothek der Beispiele ({@code examples/bibliothek}), für Tests mit eigenen Datenquellen. */
public final class ExampleLibrary {

    private ExampleLibrary() {
    }

    public static QueryLibrary of() {
        return QueryLibrary.of(LibrariesConfig.DEFAULT, Path.of("..", "examples").toAbsolutePath().normalize());
    }
}
