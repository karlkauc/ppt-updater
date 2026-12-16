package com.pptupdater.core.testsupport;

import com.pptupdater.core.library.LibrariesConfig;
import com.pptupdater.core.library.QueryLibrary;
import java.nio.file.Path;

/** The query library of the examples ({@code examples/library}), for tests with their own data sources. */
public final class ExampleLibrary {

    private ExampleLibrary() {
    }

    public static QueryLibrary of() {
        Path examples = Path.of("..", "examples").toAbsolutePath().normalize();
        return QueryLibrary.of(LibrariesConfig.defaultFor(examples), examples);
    }
}
