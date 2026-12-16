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
 * Tables and columns per data source for the table browser and auto-completion; loaded once in the background
 * and then served from memory. Call all methods on the JavaFX thread.
 */
final class SchemaCache {

    /** Prepares loading (JavaFX thread) and returns the work for the background. */
    interface Loader {
        Callable<List<TableInfo>> prepare(String sourceId) throws Exception;
    }

    /** State of a data source: loaded, failed or still in progress. */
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

    /** Current state without loading. */
    State state(String sourceId) {
        return sourceId == null ? State.EMPTY : states.getOrDefault(sourceId, State.EMPTY);
    }

    /** Already requested (loaded, failed or in progress). */
    boolean known(String sourceId) {
        return sourceId != null && states.containsKey(sourceId);
    }

    /** Loaded tables or empty (starts loading if needed). */
    List<TableInfo> tables(String sourceId) {
        request(sourceId, null);
        return state(sourceId).tables();
    }

    /**
     * Loads the tables if they are not there yet; {@code done} runs afterwards (also on errors) on the
     * JavaFX thread, immediately if already loaded.
     */
    void request(String sourceId, Runnable done) {
        if (sourceId == null || sourceId.isBlank()) {
            return;
        }
        State state = states.get(sourceId);
        if (state != null && state.error() != null && done != null) {
            // failed: try again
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

    /** Forget everything (e.g. when data sources were changed); running loads are ignored. */
    void clear() {
        states.entrySet().removeIf(e -> !e.getValue().loading());
    }
}
