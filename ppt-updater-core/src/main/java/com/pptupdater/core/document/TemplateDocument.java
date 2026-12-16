package com.pptupdater.core.document;

import com.pptupdater.core.binding.Binder;
import com.pptupdater.core.binding.BindingReport;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.run.BindingResult;
import com.pptupdater.core.run.RunException;
import java.io.Closeable;
import java.util.List;
import java.util.Map;
import org.apache.poi.ooxml.POIXMLDocument;

/**
 * Opened template of a format. The engine ({@code PptUpdater}) handles parameters, checks, queries and
 * report the same way for all formats; whatever depends on the format is provided by the document.
 *
 * @param <T> target type of the format (e.g. a named shape)
 */
public interface TemplateDocument<T> extends Closeable {

    DocumentFormat format();

    /** Current targets; rebuilt after {@link #prepare} if the structure has changed. */
    TargetIndex<T> index();

    /** Binder for a binding type; {@code null} if the format does not know the type. */
    Binder<T> binder(BindingType type);

    /**
     * Structural steps before filling (PowerPoint: repeat slides per row, distribute tables over following
     * slides).
     *
     * @return report entries of the bindings already done by this (index in the binding list)
     */
    default Map<Integer, BindingResult> prepare(Preparation preparation) {
        return Map.of();
    }

    /**
     * Parameters that apply to a target. Targets with the same (identical) object form a group that one
     * binding fills together; without repetition this is {@code base}.
     */
    default Map<String, Object> parameters(T target, Map<String, Object> base) {
        return base;
    }

    /** Row slice of a target determined beforehand (following slides); {@code null} if there is none. */
    default QueryResult preset(int bindingIndex, T target) {
        return null;
    }

    /** Locations of the targets for the report (slide numbers; 0 = without location). */
    List<Integer> locations(List<T> targets);

    /** Backs up the targets so an error in the middle of a binding leaves nothing half changed. */
    List<Runnable> snapshot(List<T> targets);

    /** Sets the alternative text of a target; {@code false} if the target has none. */
    boolean altText(T target, String text);

    /** Message if no target with the name exists. */
    String notFound(String name);

    /** Takes over structural changes of a binding (e.g. removing slides) for {@link #finish}. */
    default void collect(BindingReport report) {
    }

    /** Structural steps after filling (remove, move, append slides). */
    default void finish() throws RunException {
    }

    /** The POI document (properties, writing). */
    POIXMLDocument document();
}
