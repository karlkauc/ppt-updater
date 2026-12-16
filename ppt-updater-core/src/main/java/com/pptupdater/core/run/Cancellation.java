package com.pptupdater.core.run;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.data.DataSources;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Cancellation of a run from another thread (e.g. the "Cancel" button of the user interface).
 *
 * <p>{@link #cancel()} cancels running queries of the registered data sources. The run checks before
 * every binding and before every value of a series and then ends with {@link #message()}, without writing
 * any output.
 */
public final class Cancellation {

    /** Message of a cancelled run in the selected language. */
    public static String message() {
        return tr("Lauf abgebrochen");
    }

    private final List<DataSources> active = new CopyOnWriteArrayList<>();
    private volatile boolean cancelled;

    /** A new, not cancelled state. */
    public static Cancellation none() {
        return new Cancellation();
    }

    public void cancel() {
        cancelled = true;
        active.forEach(DataSources::cancel);
    }

    public boolean isCancelled() {
        return cancelled;
    }

    /** Meldet Datenquellen an, deren Abfragen {@link #cancel()} abbrechen soll. */
    public void register(DataSources sources) {
        active.add(sources);
        if (cancelled) {
            sources.cancel();
        }
    }

    public void unregister(DataSources sources) {
        active.remove(sources);
    }

    /** @throws RunException with {@link #message()} and {@link RunException#isCancelled()} if cancelled */
    public void throwIfCancelled() throws RunException {
        if (cancelled) {
            throw RunException.cancelled(message());
        }
    }
}
