package com.pptupdater.core.run;

/** Fortschritt eines Serienlaufs; Aufrufe kommen aus dem Thread des Laufs. */
public interface SeriesListener extends RunListener {

    /** Werte der Serie wurden ermittelt. */
    default void valuesResolved(java.util.List<String> values) {
    }

    /** @param index Position ab 0 */
    default void valueStarted(int index, int total, String value) {
    }

    default void valueFinished(int index, int total, SeriesRunner.Item item) {
    }
}
