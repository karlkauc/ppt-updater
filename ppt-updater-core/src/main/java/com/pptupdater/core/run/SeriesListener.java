package com.pptupdater.core.run;

/** Progress of a series run; calls come from the thread of the run. */
public interface SeriesListener extends RunListener {

    /** The values of the series have been determined. */
    default void valuesResolved(java.util.List<String> values) {
    }

    /** @param index Position ab 0 */
    default void valueStarted(int index, int total, String value) {
    }

    default void valueFinished(int index, int total, SeriesRunner.Item item) {
    }
}
