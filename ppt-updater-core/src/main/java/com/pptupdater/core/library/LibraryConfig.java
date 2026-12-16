package com.pptupdater.core.library;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A query library in {@code libraries.json}.
 *
 * @param id          short name, e.g. {@code company}; part of fully qualified references ({@code company:prices})
 * @param path        folder of the library; relative to {@code libraries.json} or absolute (also a UNC path);
 *                    {@code %NAME%} and {@code ${NAME}} are replaced by environment variables
 * @param readOnly    not editable in the user interface (e.g. a central company library)
 * @param description description of the library
 */
public record LibraryConfig(String id, String path,
                            @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean readOnly,
                            String description) {
}
