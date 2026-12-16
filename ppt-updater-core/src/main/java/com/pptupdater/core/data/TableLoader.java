package com.pptupdater.core.data;

import java.util.Map;

/**
 * Loads the data of a source without a database of its own as tables into an in-memory H2 database
 * ({@link TabularConnector}).
 */
@FunctionalInterface
public interface TableLoader {

    /**
     * Is called before every query and creates the tables the query needs.
     *
     * @param query      the following query; {@code null} for the connection test and the table list
     * @param parameters values of the run parameters
     * @param writer     writes tables into the database
     */
    void load(String query, Map<String, Object> parameters, H2TableWriter writer) throws QueryException;

    /** Cancels a running load (from another thread). */
    default void cancel() {
    }

    /** Tables that do not depend on parameters. */
    @FunctionalInterface
    interface Tables {
        /** Reads all tables, one per name. */
        Map<String, QueryResult> read() throws QueryException;
    }

    /** Loads the tables on the first call and not again afterwards. */
    static TableLoader once(Tables tables) {
        return new TableLoader() {
            private boolean loaded;

            @Override
            public void load(String query, Map<String, Object> parameters, H2TableWriter writer)
                    throws QueryException {
                if (!loaded) {
                    for (var entry : tables.read().entrySet()) {
                        writer.write(entry.getKey(), entry.getValue());
                    }
                    loaded = true;
                }
            }
        };
    }
}
