package com.pptupdater.core.binding;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.format.ValueFormatter;
import java.util.List;

/**
 * Writes data into the targets of a binding. One implementation per binding type and format.
 *
 * @param <T> target type of the format (PowerPoint: {@link com.pptupdater.core.pptx.NamedShape})
 */
public interface Binder<T> {

    /**
     * @param targets all targets with the name of the binding (at least one)
     * @throws BindingException if the binding cannot be executed; the targets must not
     *                          have been changed yet
     */
    void apply(List<T> targets, BindingConfig binding, BindingData data,
               ValueFormatter formatter, BindingReport report) throws BindingException;
}
