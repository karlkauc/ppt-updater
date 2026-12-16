package com.pptupdater.core.data;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.InlineTable;
import com.pptupdater.core.secret.PasswordResolver;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/** Erzeugt den passenden Connector je Art der Datenquelle ({@link DataSourceConfig#effectiveType()}). */
public final class Connectors {

    private Connectors() {
    }

    /** Connector für die Datenquelle; Passwörter über {@code passwords}. */
    public static DataSourceConnector create(DataSourceConfig config, PasswordResolver passwords) {
        return switch (config.effectiveType()) {
            case JDBC -> new JdbcConnector(config, passwords);
            case EXCEL -> new TabularConnector(config, TableLoader.once(() -> new ExcelLoader().read(path(config))));
            case CSV -> new TabularConnector(config, TableLoader.once(() -> new CsvLoader().read(config.file())));
            case INLINE -> new TabularConnector(config, TableLoader.once(() -> inlineTables(config)));
            case REST -> new TabularConnector(config, new RestLoader(config, passwords));
        };
    }

    /** Fabrik für {@link DataSources}. */
    public static Function<DataSourceConfig, DataSourceConnector> factory(PasswordResolver passwords) {
        return config -> create(config, passwords);
    }

    private static java.nio.file.Path path(DataSourceConfig config) throws QueryException {
        if (config.file() == null || config.file().path() == null) {
            throw new QueryException(tr("Datenquelle '%s': ungültiger Dateipfad", config.id()));
        }
        try {
            return java.nio.file.Path.of(config.file().path());
        } catch (java.nio.file.InvalidPathException e) {
            throw new QueryException(tr("Datenquelle '%s': ungültiger Dateipfad", config.id()), e);
        }
    }

    /** Feste Werte als Tabellen; jede Zeile muss so viele Werte haben wie die Tabelle Spalten. */
    static Map<String, QueryResult> inlineTables(DataSourceConfig config) throws QueryException {
        Map<String, QueryResult> result = new LinkedHashMap<>();
        for (Map.Entry<String, InlineTable> e : config.tables().entrySet()) {
            InlineTable table = e.getValue();
            for (int i = 0; i < table.rows().size(); i++) {
                if (table.rows().get(i).size() != table.columns().size()) {
                    throw new QueryException(tr("Datenquelle '%s', Tabelle '%s', Zeile %d: %d Werte, erwartet %d",
                            config.id(), e.getKey(), i + 1, table.rows().get(i).size(), table.columns().size()));
                }
            }
            result.put(e.getKey(), new QueryResult(table.columns(), table.rows()));
        }
        return result;
    }
}
