package com.pptupdater.core.document;

import java.util.List;
import java.util.Set;

/**
 * Named targets of a template (shapes of a presentation, ranges of a workbook, controls of a
 * Word document).
 *
 * @param <T> target type of the format
 */
public interface TargetIndex<T> {

    /** All targets with this name, in document order; empty if there is none. */
    List<T> find(String name);

    /** Names of all targets. */
    Set<String> names();
}
