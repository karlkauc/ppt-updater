package com.pptupdater.core.binding;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.format.ValueFormatter;
import java.util.List;

/**
 * Schreibt Daten in die Ziele eines Bindings. Eine Implementierung pro Binding-Typ und Format.
 *
 * @param <T> Ziel-Typ des Formats (PowerPoint: {@link com.pptupdater.core.pptx.NamedShape})
 */
public interface Binder<T> {

    /**
     * @param targets alle Ziele mit dem Namen des Bindings (mindestens eins)
     * @throws BindingException wenn das Binding nicht ausgeführt werden kann; die Ziele dürfen
     *                          dann noch nicht verändert sein
     */
    void apply(List<T> targets, BindingConfig binding, BindingData data,
               ValueFormatter formatter, BindingReport report) throws BindingException;
}
