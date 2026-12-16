package com.pptupdater.ui;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.data.TableInfo;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import javafx.concurrent.Task;

/**
 * Tabellen und Spalten je Datenquelle für Tabellen-Browser und Autovervollständigung; wird einmal im Hintergrund
 * geladen und dann aus dem Speicher geliefert. Alle Methoden auf dem JavaFX-Thread aufrufen.
 */
final class SchemaCache {

    /** Bereitet das Laden vor (JavaFX-Thread) und liefert die Arbeit für den Hintergrund. */
    interface Loader {
        Callable<List<TableInfo>> prepare(String sourceId) throws Exception;
    }

    /** Stand einer Datenquelle: geladen, fehlgeschlagen oder noch im Gange. */
    record State(List<TableInfo> tables, String error, boolean loading) {

        static final State EMPTY = new State(List.of(), null, false);

        boolean loaded() {
            return !loading && error == null;
        }
    }

    private final Loader loader;
    private final Executor executor;
    private final Map<String, State> states = new HashMap<>();
    private final Map<String, List<Runnable>> waiting = new HashMap<>();

    SchemaCache(Loader loader, Executor executor) {
        this.loader = loader;
        this.executor = executor;
    }

    /** Aktueller Stand ohne Laden. */
    State state(String sourceId) {
        return sourceId == null ? State.EMPTY : states.getOrDefault(sourceId, State.EMPTY);
    }

    /** Schon angefragt (geladen, fehlgeschlagen oder im Gange). */
    boolean known(String sourceId) {
        return sourceId != null && states.containsKey(sourceId);
    }

    /** Geladene Tabellen oder leer (startet das Laden, falls nötig). */
    List<TableInfo> tables(String sourceId) {
        request(sourceId, null);
        return state(sourceId).tables();
    }

    /**
     * Lädt die Tabellen, wenn sie noch nicht da sind; {@code done} läuft danach (auch bei Fehlern) auf dem
     * JavaFX-Thread, sofort, wenn schon geladen.
     */
    void request(String sourceId, Runnable done) {
        if (sourceId == null || sourceId.isBlank()) {
            return;
        }
        State state = states.get(sourceId);
        if (state != null && state.error() != null && done != null) {
            // fehlgeschlagen: erneut versuchen
            states.remove(sourceId);
            state = null;
        }
        if (state != null && !state.loading()) {
            if (done != null) {
                done.run();
            }
            return;
        }
        if (done != null) {
            waiting.computeIfAbsent(sourceId, k -> new ArrayList<>()).add(done);
        }
        if (state != null) {
            return;
        }
        Callable<List<TableInfo>> work;
        try {
            work = loader.prepare(sourceId);
        } catch (Exception e) {
            finish(sourceId, new State(List.of(), e.getMessage(), false));
            return;
        }
        states.put(sourceId, new State(List.of(), null, true));
        Task<List<TableInfo>> task = new Task<>() {
            @Override
            protected List<TableInfo> call() throws Exception {
                return work.call();
            }
        };
        task.setOnSucceeded(e -> finish(sourceId, new State(List.copyOf(task.getValue()), null, false)));
        task.setOnFailed(e -> finish(sourceId, new State(List.of(), task.getException() == null
                ? tr("Tabellen nicht lesbar") : String.valueOf(task.getException().getMessage()), false)));
        executor.execute(task);
    }

    private void finish(String sourceId, State state) {
        states.put(sourceId, state);
        List<Runnable> callbacks = waiting.remove(sourceId);
        if (callbacks != null) {
            callbacks.forEach(Runnable::run);
        }
    }

    /** Alles vergessen (z. B. wenn Datenquellen geändert wurden); laufende Ladevorgänge bleiben unbeachtet. */
    void clear() {
        states.entrySet().removeIf(e -> !e.getValue().loading());
    }
}
