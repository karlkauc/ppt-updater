package com.pptupdater.core.run;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.data.DataSources;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Abbruch eines Laufs aus einem anderen Thread (z. B. Knopf „Abbrechen“ der Oberfläche).
 *
 * <p>{@link #cancel()} bricht laufende Abfragen der angemeldeten Datenquellen ab. Der Lauf prüft vor
 * jedem Binding und vor jedem Wert einer Serie und endet dann mit {@link #message()}, ohne eine
 * Ausgabe zu schreiben.
 */
public final class Cancellation {

    /** Meldung eines abgebrochenen Laufs in der gewählten Sprache. */
    public static String message() {
        return tr("Lauf abgebrochen");
    }

    private final List<DataSources> active = new CopyOnWriteArrayList<>();
    private volatile boolean cancelled;

    /** Ein neuer, nicht abgebrochener Zustand. */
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

    /** @throws RunException mit {@link #message()} und {@link RunException#isCancelled()}, wenn abgebrochen wurde */
    public void throwIfCancelled() throws RunException {
        if (cancelled) {
            throw RunException.cancelled(message());
        }
    }
}
