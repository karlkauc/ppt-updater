package com.pptupdater.core.run;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.PptUpdater;
import com.pptupdater.core.config.ConfigException;
import com.pptupdater.core.config.ConfigValidator;
import com.pptupdater.core.config.LoadedPresentation;
import com.pptupdater.core.config.ParameterType;
import com.pptupdater.core.config.SeriesConfig;
import com.pptupdater.core.data.DataSources;
import com.pptupdater.core.data.QueryException;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.sql.NamedParameterSql;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Serienlauf (F20): ein Lauf je Wert des Serienparameters. Ein fehlgeschlagener Wert bricht die Serie
 * nicht ab; jeder Lauf schreibt seine eigene Präsentation und sein eigenes Protokoll.
 */
public final class SeriesRunner {

    /**
     * Ergebnis für einen Wert.
     *
     * @param value    Wert des Serienparameters
     * @param result   Ergebnis des Laufs; {@code null}, wenn der Lauf nicht möglich war
     * @param problems Gründe, warum kein Lauf möglich war
     */
    public record Item(String value, RunResult result, List<String> problems) {

        public Item {
            problems = List.copyOf(problems);
        }

        /** Status: Status des Laufs, oder Fehler, wenn kein Lauf möglich war. */
        public BindingStatus status() {
            return result == null ? BindingStatus.ERROR : result.report().status();
        }
    }

    /**
     * Ergebnis der Serie.
     *
     * @param parameter Serienparameter
     * @param items     ein Eintrag je Wert in Reihenfolge der Werte
     */
    public record Result(String parameter, List<Item> items) {

        public Result {
            items = List.copyOf(items);
        }

        /** Schlechtester Status aller Läufe. */
        public BindingStatus status() {
            if (items.stream().anyMatch(i -> i.status() == BindingStatus.ERROR)) {
                return BindingStatus.ERROR;
            }
            return items.stream().anyMatch(i -> i.status() == BindingStatus.WARNING)
                    ? BindingStatus.WARNING : BindingStatus.OK;
        }

        public long count(BindingStatus status) {
            return items.stream().filter(i -> i.status() == status).count();
        }
    }

    private final PptUpdater updater;
    private final Function<com.pptupdater.core.config.DataSourcesConfig, DataSources> dataSourcesFactory;

    public SeriesRunner(PptUpdater updater,
                        Function<com.pptupdater.core.config.DataSourcesConfig, DataSources> dataSourcesFactory) {
        this.updater = Objects.requireNonNull(updater);
        this.dataSourcesFactory = Objects.requireNonNull(dataSourcesFactory);
    }

    /**
     * Führt die Serie aus.
     *
     * @param request Lauf-Auftrag; der Serienparameter darf fehlen (er wird je Wert gesetzt)
     * @param values  Werte; {@code null} = aus der Konfiguration ({@code values} oder Abfrage)
     * @throws RunException wenn die Serie nicht starten kann (keine Serie konfiguriert, Werte nicht ermittelbar)
     */
    public Result run(RunRequest request, List<String> values, SeriesListener listener) throws RunException {
        return run(request, values, listener, Cancellation.none());
    }

    /**
     * Führt die Serie aus und lässt sich über {@code cancellation} abbrechen. Bereits erzeugte
     * Präsentationen bleiben erhalten; die Serie endet mit {@link Cancellation#message()}.
     *
     * @throws RunException wenn die Serie nicht starten kann oder abgebrochen wurde
     */
    public Result run(RunRequest request, List<String> values, SeriesListener listener, Cancellation cancellation)
            throws RunException {
        LoadedPresentation presentation = request.presentation();
        SeriesConfig series = presentation.config().series();
        if (series == null || series.parameter() == null) {
            throw new RunException(List.of(tr("Für diese Präsentation ist kein Serienlauf eingerichtet")));
        }
        try {
            new ConfigValidator().requireValid(presentation, request.dataSources());
        } catch (ConfigException e) {
            throw new RunException(e.problems());
        }
        // eine Verbindung je Datenquelle für die ganze Serie
        try (DataSources sources = dataSourcesFactory.apply(request.dataSources())) {
            cancellation.register(sources);
            try {
                return runValues(request, values, listener, cancellation, sources);
            } finally {
                cancellation.unregister(sources);
            }
        }
    }

    private Result runValues(RunRequest request, List<String> values, SeriesListener listener,
                             Cancellation cancellation, DataSources sources) throws RunException {
        LoadedPresentation presentation = request.presentation();
        SeriesConfig series = presentation.config().series();
        List<String> list = values != null ? clean(values) : resolveValues(request, cancellation, sources);
        if (list.isEmpty()) {
            throw new RunException(List.of(tr("Serienlauf: keine Werte für '%s'", series.parameter())));
        }
        listener.valuesResolved(list);

        List<Item> items = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            cancellation.throwIfCancelled();
            String value = list.get(i);
            listener.valueStarted(i, list.size(), value);
            Map<String, String> params = new LinkedHashMap<>(request.parameters());
            params.put(series.parameter(), value);
            Item item;
            try {
                RunResult result = updater.run(new RunRequest(presentation, request.dataSources(), params,
                        request.outputDir()), listener, cancellation, sources);
                item = new Item(value, result, List.of());
            } catch (RunException e) {
                cancellation.throwIfCancelled();
                item = new Item(value, null, e.problems());
            }
            items.add(item);
            listener.valueFinished(i, list.size(), item);
        }
        return new Result(series.parameter(), items);
    }

    /** Werte aus der Konfiguration: feste Liste oder erste Spalte der Abfrage (ohne Duplikate, Reihenfolge bleibt). */
    public List<String> resolveValues(RunRequest request) throws RunException {
        try (DataSources sources = dataSourcesFactory.apply(request.dataSources())) {
            return resolveValues(request, Cancellation.none(), sources);
        }
    }

    /** Werte aus einer Bibliotheks-Abfrage; ihre Parameter kommen aus den übrigen Laufparametern. */
    private List<String> resolveLibraryValues(RunRequest request, DataSources sources, SeriesConfig series)
            throws RunException {
        com.pptupdater.core.library.ResolvedQuery query;
        try {
            query = request.presentation().resolveQuery(series.asBinding(), request.dataSources().library());
        } catch (com.pptupdater.core.config.ConfigException e) {
            throw new RunException(e.problems().stream().map(p -> tr("Serienlauf: %s", p)).toList());
        }
        Map<String, Object> base = new LinkedHashMap<>();
        java.time.LocalDate today = java.time.LocalDate.now();
        request.presentation().config().parameters().forEach((name, type) -> {
            String raw = request.parameters().get(name);
            if (raw == null || raw.isBlank()) {
                raw = request.presentation().config().defaults().get(name);
            }
            if (raw != null && !raw.isBlank() && !name.equals(series.parameter())) {
                try {
                    base.put(name, type.parse(raw, today));
                } catch (IllegalArgumentException e) {
                    // wird beim Lauf je Wert gemeldet
                }
            }
        });
        try {
            return values(sources.query(query.source(), query.sql(), query.parameters(base, today)));
        } catch (IllegalArgumentException e) {
            throw new RunException(List.of(tr("Serienlauf: %s", e.getMessage())));
        } catch (QueryException e) {
            throw new RunException(List.of(tr("Serienlauf: Werte-Abfrage fehlgeschlagen: %s", e.getMessage())));
        }
    }

    private List<String> resolveValues(RunRequest request, Cancellation cancellation, DataSources sources)
            throws RunException {
        SeriesConfig series = request.presentation().config().series();
        if (!series.values().isEmpty()) {
            return clean(series.values());
        }
        if (series.hasLibraryQuery()) {
            return resolveLibraryValues(request, sources, series);
        }
        String query;
        try {
            query = request.presentation().seriesQuery();
        } catch (com.pptupdater.core.config.ConfigException e) {
            throw new RunException(e.problems());
        }
        Map<String, Object> params = new LinkedHashMap<>();
        Map<String, ParameterType> types = request.presentation().config().parameters();
        for (String name : NamedParameterSql.parse(query).parameterNames()) {
            String raw = request.parameters().get(name);
            ParameterType type = types.get(name);
            if (raw == null || raw.isBlank() || type == null) {
                throw new RunException(List.of(tr("Serienlauf: Parameter '%s' fehlt für die Werte-Abfrage", name)));
            }
            try {
                params.put(name, type.parse(raw));
            } catch (IllegalArgumentException e) {
                throw new RunException(List.of(tr("Parameter '%s': %s", name, e.getMessage())));
            }
        }
        try {
            return values(sources.query(series.source(), query, params));
        } catch (QueryException e) {
            cancellation.throwIfCancelled();
            throw new RunException(List.of(tr("Serienlauf: Werte-Abfrage fehlgeschlagen: %s", e.getMessage())));
        }
    }

    /** Erste Spalte des Ergebnisses als Werte der Serie. */
    private static List<String> values(QueryResult result) {
        if (result.columns().isEmpty()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (List<Object> row : result.rows()) {
            Object v = row.getFirst();
            if (v != null) {
                values.add(text(v));
            }
        }
        return clean(values);
    }

    private static String text(Object v) {
        return switch (v) {
            case BigDecimal bd -> bd.stripTrailingZeros().scale() <= 0 ? bd.toBigInteger().toString()
                    : bd.toPlainString();
            case LocalDate d -> DateTimeFormatter.ofPattern("dd.MM.yyyy").format(d);
            default -> v.toString().strip();
        };
    }

    private static List<String> clean(List<String> values) {
        return List.copyOf(new LinkedHashSet<>(values.stream().filter(Objects::nonNull).map(String::strip)
                .filter(s -> !s.isEmpty()).toList()));
    }

}
