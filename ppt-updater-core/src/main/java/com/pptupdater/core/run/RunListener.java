package com.pptupdater.core.run;

import com.pptupdater.core.config.BindingConfig;

/** Progress of a run, e.g. for a progress bar. Calls come from the thread of the run. */
public interface RunListener {

    RunListener NONE = new RunListener() {
    };

    /**
     * @param index Position ab 0
     * @param total Anzahl aller Bindings
     */
    default void bindingStarted(int index, int total, BindingConfig binding) {
    }

    default void bindingFinished(int index, int total, BindingResult result) {
    }
}
