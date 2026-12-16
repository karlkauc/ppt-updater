package com.pptupdater.core.workspace;

import com.pptupdater.core.config.LoadedPresentation;
import java.nio.file.Path;

/**
 * A presentation in the workspace. If the file is faulty, {@code presentation} is
 * {@code null} and {@code error} describes the problem; the list still shows it.
 *
 * @param id           file name without {@code .json}
 * @param file         configuration file
 * @param presentation loaded configuration or {@code null}
 * @param error        error message or {@code null}
 */
public record PresentationEntry(String id, Path file, LoadedPresentation presentation, String error) {

    public boolean isValid() {
        return presentation != null;
    }

    /** Display name: name from the configuration, otherwise the ID. */
    public String displayName() {
        return presentation != null && presentation.config().name() != null
                && !presentation.config().name().isBlank() ? presentation.config().name() : id;
    }
}
