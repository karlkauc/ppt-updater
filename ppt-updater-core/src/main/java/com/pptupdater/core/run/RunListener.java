package com.pptupdater.core.run;

import com.pptupdater.core.config.BindingConfig;

/** Fortschritt eines Laufs, z. B. für eine Fortschrittsanzeige. Aufrufe kommen aus dem Thread des Laufs. */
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
