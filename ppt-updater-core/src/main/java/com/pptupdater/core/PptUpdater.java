package com.pptupdater.core;

import static com.pptupdater.core.i18n.I18n.tr;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pptupdater.core.binding.Binder;
import com.pptupdater.core.binding.BindingData;
import com.pptupdater.core.binding.BindingException;
import com.pptupdater.core.binding.BindingReport;
import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.config.CheckConfig;
import com.pptupdater.core.config.ConfigException;
import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.config.ConfigValidator;
import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.config.LoadedPresentation;
import com.pptupdater.core.config.ParameterType;
import com.pptupdater.core.data.DataSources;
import com.pptupdater.core.data.QueryException;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.io.AtomicFiles;
import com.pptupdater.core.library.QueryLibrary;
import com.pptupdater.core.library.ResolvedQuery;
import com.pptupdater.core.document.TemplateDocument;
import com.pptupdater.core.run.BindingResult;
import com.pptupdater.core.run.BindingStatus;
import com.pptupdater.core.run.Cancellation;
import com.pptupdater.core.run.CheckResult;
import com.pptupdater.core.run.RunEnvironment;
import com.pptupdater.core.run.RunException;
import com.pptupdater.core.run.RunListener;
import com.pptupdater.core.run.RunReport;
import com.pptupdater.core.run.RunRequest;
import com.pptupdater.core.run.RunResult;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Update-Engine: führt alle Bindings einer Präsentation aus und schreibt eine neue Datei.
 *
 * <ul>
 *   <li>Die Vorlage wird nur gelesen (F15, Nachvollziehbarkeit); ihre Prüfsumme steht im Protokoll.</li>
 *   <li>Ein Fehler in einem Binding bricht den Lauf nicht ab; das Shape bleibt wie in der Vorlage (F16).</li>
 *   <li>Jedes Binding erhält einen Protokolleintrag mit OK, Warnung oder Fehler (F17).</li>
 * </ul>
 */
public final class PptUpdater {

    /** Version der App aus {@code version.properties} (beim Build aus gradle.properties erzeugt). */
    public static final String VERSION = loadVersion();

    /** Suffix of the run report next to the output. */
    public static final String REPORT_SUFFIX = ".report.json";
    /** Former German suffix of the run report; still listed in the run history. */
    public static final String LEGACY_REPORT_SUFFIX = ".protokoll.json";

    private static final Logger LOG = LoggerFactory.getLogger(PptUpdater.class);

    private final Function<DataSourcesConfig, DataSources> dataSourcesFactory;
    private final Clock clock;
    /** Umgebungsvariablen (Kennwort für den Schutz der Ausgabe); in Tests ersetzbar. */
    private Function<String, String> environment = System::getenv;

    /** Kopie mit eigenen Umgebungsvariablen (Tests). */
    public PptUpdater withEnvironment(Function<String, String> env) {
        PptUpdater copy = new PptUpdater(dataSourcesFactory, clock);
        copy.environment = Objects.requireNonNull(env);
        return copy;
    }
    private final ValueFormatter formatter = new ValueFormatter();
    private final ObjectMapper mapper = new ConfigLoader().mapper();
    /** JDBC-Datenquellen mit Passwörtern aus Umgebungsvariablen. */
    public PptUpdater() {
        this(DataSources::new, Clock.systemDefaultZone());
    }

    /** Mit eigenen Datenquellen (z. B. für Tests) und Uhr. */
    public PptUpdater(Function<DataSourcesConfig, DataSources> dataSourcesFactory, Clock clock) {
        this.dataSourcesFactory = Objects.requireNonNull(dataSourcesFactory);
        this.clock = Objects.requireNonNull(clock);
    }

    /**
     * Führt einen Lauf aus.
     *
     * @throws RunException wenn der Lauf nicht starten oder die Ausgabe nicht geschrieben werden kann
     */
    public RunResult run(RunRequest request) throws RunException {
        return run(request, RunListener.NONE);
    }

    /**
     * Führt einen Lauf aus und meldet den Fortschritt je Binding.
     *
     * @throws RunException wenn der Lauf nicht starten oder die Ausgabe nicht geschrieben werden kann
     */
    public RunResult run(RunRequest request, RunListener listener) throws RunException {
        return run(request, listener, Cancellation.none());
    }

    /**
     * Führt einen Lauf aus, der sich über {@code cancellation} abbrechen lässt. Ein abgebrochener Lauf
     * schreibt weder Ausgabe noch Protokoll.
     *
     * @throws RunException wenn der Lauf nicht starten kann, abgebrochen wurde oder die Ausgabe nicht
     *                      geschrieben werden kann
     */
    public RunResult run(RunRequest request, RunListener listener, Cancellation cancellation) throws RunException {
        return execute(request, listener, cancellation, null, true);
    }

    /**
     * Wie {@link #run(RunRequest, RunListener, Cancellation)}, nutzt aber offene Datenquellen, die der
     * Aufrufer verwaltet und schließt (z. B. für alle Läufe einer Serie).
     */
    public RunResult run(RunRequest request, RunListener listener, Cancellation cancellation, DataSources shared)
            throws RunException {
        return execute(request, listener, cancellation, Objects.requireNonNull(shared), true);
    }

    /**
     * Probelauf: führt alle Abfragen und Bindings aus wie ein echter Lauf, schreibt aber weder
     * Präsentation noch Protokoll. Das Ergebnis enthält den geplanten Ausgabepfad, aber keine
     * Protokolldatei ({@link RunResult#reportFile()} ist {@code null}).
     *
     * @throws RunException wenn der Lauf nicht starten kann
     */
    public RunResult dryRun(RunRequest request, RunListener listener) throws RunException {
        return execute(request, listener, Cancellation.none(), null, false);
    }

    private RunResult execute(RunRequest request, RunListener listener, Cancellation cancellation,
                              DataSources shared, boolean write) throws RunException {
        Instant started = clock.instant();
        long start = System.nanoTime();
        LoadedPresentation presentation = request.presentation();

        validate(request);
        Map<String, Object> parameters = parseParameters(presentation, request.parameters());

        Path template = presentation.templatePath();
        byte[] templateBytes = readTemplate(template);
        for (var a : presentation.config().append()) {
            Path file = presentation.baseDir().resolve(a.file().strip()).normalize();
            if (!Files.isRegularFile(file)) {
                throw new RunException(List.of(tr("Datei zum Anhängen nicht gefunden: %s", file)));
            }
        }
        Path output = outputPath(request, parameters);
        if (output.equals(template)) {
            throw new RunException(List.of(tr("Ausgabe würde die Vorlage überschreiben: %s", output)));
        }
        var protection = presentation.config().protection();
        String password = null;
        if (protection != null && !request.preview()) {
            password = protection.passwordEnv() == null ? null : environment.apply(protection.passwordEnv().strip());
            if (password == null || password.isEmpty()) {
                throw new RunException(List.of(tr("Kennwortschutz: Umgebungsvariable %s ist nicht gesetzt",
                        protection.passwordEnv())));
            }
        }

        List<BindingResult> results = new ArrayList<>();
        List<CheckResult> checks = new ArrayList<>();
        DataSources own = shared == null ? dataSourcesFactory.apply(request.dataSources()) : null;
        DataSources sources = shared != null ? shared : own;
        try (TemplateDocument<?> document = open(templateBytes, presentation)) {
            fill(document, request, presentation, sources, parameters, cancellation, listener, results, checks);
            if (write) {
                applyDocumentProperties(document.document(), presentation.config(), parameters);
                if (password != null) {
                    var plain = new java.io.ByteArrayOutputStream();
                    document.document().write(plain);
                    String secret = password;
                    writeAtomically(output, out -> com.pptupdater.core.pptx.Encryption.encrypt(plain.toByteArray(),
                            secret, out));
                } else {
                    writeAtomically(output, document.document()::write);
                }
            }
        } catch (IOException e) {
            throw new RunException(tr("Ausgabe konnte nicht geschrieben werden: %s (%s)", output, e.getMessage()), e);
        } finally {
            if (own != null) {
                own.close();
            }
        }

        Map<String, String> shownParameters = new LinkedHashMap<>();
        presentation.config().parameters().forEach((name, type) -> {
            String raw = request.parameters().get(name).strip();
            // relative Datumsangaben mit dem aufgelösten Datum zeigen
            shownParameters.put(name, type == ParameterType.DATE && ParameterType.isRelativeDate(raw)
                    ? raw + " = " + formatter.format(parameters.get(name)) : raw);
        });
        RunEnvironment environment = RunEnvironment.current();
        RunReport report = new RunReport(presentation.config().name(), presentation.configFile().toString(),
                template.toString(), sha256(templateBytes), output.toString(), shownParameters, started,
                (System.nanoTime() - start) / 1_000_000, overall(results, checks), results, VERSION,
                environment.user(), environment.host(), checks);
        if (!write) {
            LOG.info("Probelauf '{}' beendet: {}", report.presentation(), report.status());
            return new RunResult(output, null, report);
        }

        Path reportFile = reportPath(output);
        try {
            writeAtomically(reportFile, out -> mapper.writeValue(out, report));
        } catch (IOException e) {
            throw new RunException(tr("Protokoll konnte nicht geschrieben werden: %s", reportFile), e);
        }
        LOG.info("Lauf '{}' beendet: {} -> {}", report.presentation(), report.status(), output);
        return new RunResult(output, reportFile, report, password == null ? null : protection.passwordEnv().strip());
    }

    private static String loadVersion() {
        try (var in = PptUpdater.class.getResourceAsStream("version.properties")) {
            var props = new java.util.Properties();
            if (in != null) {
                props.load(in);
            }
            return props.getProperty("version", "unbekannt");
        } catch (IOException e) {
            return "unbekannt";
        }
    }

    /** Pfad der Protokolldatei zu einer Ausgabe. */
    public static Path reportPath(Path output) {
        String name = output.getFileName().toString();
        String base = com.pptupdater.core.document.DocumentFormat.of(name).isPresent() && name.lastIndexOf('.') > 0
                ? name.substring(0, name.lastIndexOf('.')) : name;
        return output.resolveSibling(base + REPORT_SUFFIX);
    }

    // --- Vorbereitung -------------------------------------------------------------------------

    private static void validate(RunRequest request) throws RunException {
        try {
            new ConfigValidator().requireValid(request.presentation(), request.dataSources());
        } catch (ConfigException e) {
            throw new RunException(e.problems());
        }
    }

    private Map<String, Object> parseParameters(LoadedPresentation p, Map<String, String> raw)
            throws RunException {
        List<String> problems = new ArrayList<>();
        Map<String, Object> parsed = new LinkedHashMap<>();
        for (Map.Entry<String, ParameterType> def : p.config().parameters().entrySet()) {
            String value = raw.get(def.getKey());
            if (value == null || value.isBlank()) {
                problems.add(tr("Parameter '%s' fehlt", def.getKey()));
                continue;
            }
            try {
                parsed.put(def.getKey(), def.getValue().parse(value, java.time.LocalDate.now(clock)));
            } catch (IllegalArgumentException e) {
                problems.add(tr("Parameter '%s': %s", def.getKey(), e.getMessage()));
            }
        }
        for (String name : raw.keySet()) {
            if (!p.config().parameters().containsKey(name)) {
                problems.add(tr("Parameter '%s' ist für diese Präsentation nicht definiert; erlaubt: %s", name,
                        p.config().parameters().keySet()));
            }
        }
        if (!problems.isEmpty()) {
            throw new RunException(problems);
        }
        return parsed;
    }

    private static byte[] readTemplate(Path template) throws RunException {
        if (!Files.isRegularFile(template)) {
            throw new RunException(List.of(tr("Vorlage nicht gefunden: %s", template)));
        }
        try {
            return Files.readAllBytes(template);
        } catch (IOException e) {
            throw new RunException(tr("Vorlage nicht lesbar: %s (%s)", template, e.getMessage()), e);
        }
    }

    private Path outputPath(RunRequest request, Map<String, Object> parameters) throws RunException {
        Path dir = request.outputDir() != null ? request.outputDir() : request.presentation().baseDir();
        String name;
        try {
            name = com.pptupdater.core.run.OutputNames.resolve(
                    request.presentation().config().output(), parameters, formatter);
        } catch (IllegalArgumentException e) {
            throw new RunException(List.of("'output': " + e.getMessage()));
        }
        return dir.resolve(name).toAbsolutePath().normalize();
    }

    // --- Bindings -----------------------------------------------------------------------------

    /** Öffnet die Vorlage im Format ihrer Endung. */
    private static TemplateDocument<?> open(byte[] template, LoadedPresentation presentation) throws IOException {
        return switch (presentation.format()) {
            case PPTX -> com.pptupdater.core.pptx.PptxDocument.open(template, presentation);
            case XLSX -> com.pptupdater.core.xlsx.XlsxDocument.open(template);
            case DOCX -> com.pptupdater.core.docx.DocxDocument.open(template);
        };
    }

    /**
     * Befüllt ein Dokument: Prüfungen, Strukturschritte, alle Abfragen vorab starten, Bindings nacheinander,
     * Strukturschritte danach.
     */
    private <T> void fill(TemplateDocument<T> document, RunRequest request, LoadedPresentation presentation,
                          DataSources sources, Map<String, Object> parameters, Cancellation cancellation,
                          RunListener listener, List<BindingResult> results, List<CheckResult> checks)
            throws RunException {
        cancellation.register(sources);
        var queryPool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor();
        try {
            ValueFormatter valueFormatter = new ValueFormatter(presentation.config().effectiveLocale());
            Queries queries = new Queries(presentation, request.dataSources().library(),
                    java.time.LocalDate.now(clock));
            checks.addAll(runChecks(presentation, sources, parameters, valueFormatter, cancellation, queries));
            List<BindingConfig> bindings = presentation.config().bindings();
            // Strukturschritte (PowerPoint: Folien je Zeile vervielfältigen, Tabellen auf Folgefolien verteilen);
            // Kopien bekommen eigene Parameter
            Map<Integer, BindingResult> prepared = document.prepare(new com.pptupdater.core.document.Preparation() {
                @Override
                public LoadedPresentation presentation() {
                    return presentation;
                }

                @Override
                public Map<String, Object> parameters() {
                    return parameters;
                }

                @Override
                public ResolvedQuery resolve(BindingConfig binding) throws ConfigException {
                    return queries.resolve(binding);
                }

                @Override
                public QueryResult run(ResolvedQuery query, Map<String, Object> params) throws QueryException {
                    return queries.run(sources, query, params);
                }
            });
            // Alle Abfragen vorab gleichzeitig starten (je Datenquelle höchstens maxConnections); die Bindings
            // werden danach wie gewohnt nacheinander geschrieben und holen sich ihr Ergebnis
            Map<QueryKey, java.util.concurrent.CompletableFuture<QueryResult>> prefetched =
                    prefetch(queryPool, document, bindings, sources, parameters, prepared, queries);
            var colors = presentation.config().effectiveColors(request.dataSources());
            for (int i = 0; i < bindings.size(); i++) {
                cancellation.throwIfCancelled();
                listener.bindingStarted(i, bindings.size(), bindings.get(i));
                List<BindingResult> done = prepared.containsKey(i) ? List.of(prepared.get(i))
                        : executeGrouped(document, i, bindings.get(i), presentation, sources, parameters,
                                valueFormatter, colors, prefetched, queries);
                done = queries.withLibrary(bindings.get(i), done);
                cancellation.throwIfCancelled();
                done.forEach(PptUpdater::log);
                results.addAll(done);
                listener.bindingFinished(i, bindings.size(), done.getLast());
            }
            document.finish();
        } finally {
            queryPool.shutdownNow();
            cancellation.unregister(sources);
        }
    }

    /**
     * Führt ein Binding aus; liegen seine Ziele auf vervielfältigten Folien, einmal je Kopie mit deren Parametern
     * (ein Protokolleintrag je Gruppe).
     */
    private <T> List<BindingResult> executeGrouped(TemplateDocument<T> document, int bindingIndex,
                                                   BindingConfig binding, LoadedPresentation presentation,
                                                   DataSources sources, Map<String, Object> parameters,
                                                   ValueFormatter valueFormatter,
                                                   com.pptupdater.core.config.ColorConfig colors,
                                                   Map<QueryKey, java.util.concurrent.CompletableFuture<QueryResult>> prefetched,
                                                   Queries queries) {
        List<T> all = document.index().find(binding.shape());
        List<Map<String, Object>> keys = new ArrayList<>();
        List<List<T>> groups = new ArrayList<>();
        for (T target : all) {
            Map<String, Object> params = document.parameters(target, parameters);
            int at = -1;
            for (int k = 0; k < keys.size(); k++) {
                if (keys.get(k) == params) {
                    at = k;
                }
            }
            if (at < 0) {
                keys.add(params);
                groups.add(new ArrayList<>());
                at = keys.size() - 1;
            }
            groups.get(at).add(target);
        }
        if (groups.size() <= 1) {
            return List.of(execute(document, binding, presentation, all, sources, keys.isEmpty() ? parameters
                    : keys.getFirst(), valueFormatter, colors, preset(document, bindingIndex, groups, 0),
                    prefetched, queries));
        }
        List<BindingResult> results = new ArrayList<>();
        for (int k = 0; k < groups.size(); k++) {
            results.add(execute(document, binding, presentation, groups.get(k), sources, keys.get(k),
                    valueFormatter, colors, preset(document, bindingIndex, groups, k), prefetched, queries));
        }
        return results;
    }

    /**
     * Löst die Abfragen der Bindings auf (auch aus der Abfrage-Bibliothek) und führt sie mit den zugeordneten
     * Parametern aus.
     *
     * @param presentation Präsentation (relative Abfrage-Dateien)
     * @param library      Abfrage-Bibliotheken
     * @param today        Bezugstag für relative Datumsangaben in festen Werten und Standardwerten
     */
    record Queries(LoadedPresentation presentation, QueryLibrary library, java.time.LocalDate today) {

        ResolvedQuery resolve(BindingConfig binding) throws ConfigException {
            return presentation.resolveQuery(binding, library);
        }

        Map<String, Object> parameters(ResolvedQuery query, Map<String, Object> base) throws QueryException {
            try {
                return query.parameters(base, today);
            } catch (IllegalArgumentException e) {
                throw new QueryException(e.getMessage());
            }
        }

        QueryResult run(DataSources sources, ResolvedQuery query, Map<String, Object> base) throws QueryException {
            return sources.query(query.source(), query.sql(), parameters(query, base));
        }

        /** Protokolleinträge eines Bindings mit Bibliotheks-Abfrage um Referenz und Prüfsumme ergänzen. */
        List<BindingResult> withLibrary(BindingConfig binding, List<BindingResult> results) {
            if (!binding.hasLibraryQuery() || binding.manual()) {
                return results;
            }
            var lookup = library.find(binding.libraryQuery());
            if (!lookup.found()) {
                return results;
            }
            ResolvedQuery q = new ResolvedQuery(null, lookup.query().sql(), lookup.query(), null);
            return results.stream().map(r -> r.withLibrary(q.libraryRef(), q.sha256())).toList();
        }
    }

    /** Abfrage mit Datenquelle und Parametern; gleiche Abfragen eines Laufs werden nur einmal ausgeführt. */
    record QueryKey(String source, String sql, Map<String, Object> parameters) {
    }

    /**
     * Startet die Abfragen aller Bindings (je Parametergruppe, d. h. auch für Folienkopien) im Hintergrund. Bindings
     * ohne Abfrage, manuelle, vervielfältigende (repeat, Folgefolien) und fehlerhafte werden übergangen; sie verhalten
     * sich wie bisher.
     */
    private static <T> Map<QueryKey, java.util.concurrent.CompletableFuture<QueryResult>> prefetch(
            java.util.concurrent.ExecutorService executor, TemplateDocument<T> document,
            List<BindingConfig> bindings, DataSources sources, Map<String, Object> parameters,
            Map<Integer, BindingResult> prepared, Queries queries) {
        Map<QueryKey, java.util.concurrent.CompletableFuture<QueryResult>> futures = new LinkedHashMap<>();
        for (int i = 0; i < bindings.size(); i++) {
            BindingConfig b = bindings.get(i);
            if (prepared.containsKey(i) || b.manual() || !b.hasQuery()
                    || (b.type() == BindingType.TABLE && b.rowsPerSlide() != null)) {
                continue;
            }
            ResolvedQuery resolved;
            try {
                resolved = queries.resolve(b);
            } catch (ConfigException e) {
                continue;
            }
            List<Map<String, Object>> groups = new ArrayList<>();
            for (T target : document.index().find(b.shape())) {
                Map<String, Object> params = document.parameters(target, parameters);
                if (groups.stream().noneMatch(g -> g == params)) {
                    groups.add(params);
                }
            }
            for (Map<String, Object> params : groups) {
                Map<String, Object> effective;
                try {
                    effective = queries.parameters(resolved, params);
                } catch (QueryException e) {
                    continue; // Fehler meldet das Binding selbst
                }
                futures.computeIfAbsent(new QueryKey(resolved.source(), resolved.sql(), effective),
                        key -> java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                            try {
                                return sources.query(key.source(), key.sql(), key.parameters());
                            } catch (QueryException e) {
                                throw new java.util.concurrent.CompletionException(e);
                            }
                        }, executor));
            }
        }
        return futures;
    }

    /** Wartet auf eine vorab gestartete Abfrage; ihr Fehler wird wie eine direkte Abfrage gemeldet. */
    private static QueryResult awaitQuery(java.util.concurrent.CompletableFuture<QueryResult> future)
            throws QueryException {
        try {
            return future.join();
        } catch (java.util.concurrent.CompletionException | java.util.concurrent.CancellationException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            if (cause instanceof QueryException q) {
                throw q;
            }
            throw new QueryException(cause.getMessage() == null ? cause.toString() : cause.getMessage(), cause);
        }
    }

    /** Vorab ermittelter Zeilenausschnitt einer Folgefolie für eine Gruppe; {@code null}, wenn keiner. */
    private static <T> QueryResult preset(TemplateDocument<T> document, int bindingIndex, List<List<T>> groups,
                                          int k) {
        if (groups.isEmpty() || groups.get(k).isEmpty()) {
            return null;
        }
        return document.preset(bindingIndex, groups.get(k).getFirst());
    }

    private <T> BindingResult execute(TemplateDocument<T> document, BindingConfig binding,
                                      LoadedPresentation presentation, List<T> targets, DataSources sources,
                                      Map<String, Object> parameters, ValueFormatter valueFormatter,
                                      com.pptupdater.core.config.ColorConfig colors, QueryResult preset,
                                      Map<QueryKey, java.util.concurrent.CompletableFuture<QueryResult>> prefetched,
                                      Queries queries) {
        Path baseDir = presentation.baseDir();
        long start = System.nanoTime();
        List<Integer> slides = document.locations(targets);
        String source = binding.hasQuery() ? binding.source() : null;
        String query;
        ResolvedQuery resolved = null;
        try {
            if (binding.hasQuery()) {
                resolved = queries.resolve(binding);
                source = resolved.source();
            }
            query = resolved == null ? null : resolved.sql();
        } catch (ConfigException e) {
            return new BindingResult(binding.shape(), binding.type(), BindingStatus.ERROR, List.of(), binding.source(),
                    null, null, elapsed(start), e.problems());
        }

        if (binding.manual()) {
            return new BindingResult(binding.shape(), binding.type(), BindingStatus.SKIPPED, slides, null, null,
                    null, 0, List.of(tr("Manuell gepflegt, nicht überschrieben")));
        }
        if (targets.isEmpty()) {
            return new BindingResult(binding.shape(), binding.type(), BindingStatus.ERROR, slides, source, query,
                    null, elapsed(start), List.of(document.notFound(binding.shape())));
        }

        QueryResult result = preset;
        if (result == null && binding.hasQuery()) {
            try {
                Map<String, Object> effective = queries.parameters(resolved, parameters);
                var ahead = prefetched.get(new QueryKey(resolved.source(), query, effective));
                result = ahead != null ? awaitQuery(ahead) : sources.query(resolved.source(), query, effective);
            } catch (QueryException e) {
                return new BindingResult(binding.shape(), binding.type(), BindingStatus.ERROR, slides, source, query,
                        null, elapsed(start), List.of(tr("Abfrage fehlgeschlagen: %s", e.getMessage())));
            }
        }
        Integer rows = result == null ? null : result.rowCount();

        Binder<T> binder = document.binder(binding.type());
        if (binder == null) {
            return new BindingResult(binding.shape(), binding.type(), BindingStatus.ERROR, slides, source, query,
                    rows, elapsed(start), List.of(tr("Binding-Typ '%s' gibt es für %s-Vorlagen nicht",
                    binding.type().name().toLowerCase(Locale.ROOT), document.format().label())));
        }
        List<Runnable> restore = document.snapshot(targets);
        BindingReport report = new BindingReport();
        try {
            binder.apply(targets, binding, new BindingData(parameters, result, baseDir, colors),
                    valueFormatter,
                    report);
        } catch (BindingException | RuntimeException e) {
            restore.forEach(Runnable::run);
            String message = e instanceof BindingException ? e.getMessage()
                    : tr("Interner Fehler: %s: %s", e.getClass().getSimpleName(), e.getMessage());
            if (!(e instanceof BindingException)) {
                LOG.error("Binding '{}' fehlgeschlagen", binding.shape(), e);
            }
            List<String> messages = new ArrayList<>(report.warnings());
            messages.addFirst(message);
            return new BindingResult(binding.shape(), binding.type(), BindingStatus.ERROR, slides, source, query,
                    rows, elapsed(start), messages);
        }

        document.collect(report);
        if (binding.altText() != null) {
            String alt = fillText(binding.altText(), result, parameters, valueFormatter);
            for (T target : targets) {
                document.altText(target, alt);
            }
            report.info(tr("Alternativtext gesetzt: %s", alt));
        }
        List<String> messages = new ArrayList<>(report.warnings());
        messages.addAll(report.infos());
        BindingStatus status = report.hasWarnings() ? BindingStatus.WARNING : BindingStatus.OK;
        return new BindingResult(binding.shape(), binding.type(), status, slides, source, query, rows,
                elapsed(start), messages, report.origins(), result == null ? null : result.sha256());
    }

    static final String POTX_CONTENT_TYPE = com.pptupdater.core.pptx.PptxDocument.POTX_CONTENT_TYPE;
    static final String PPTX_CONTENT_TYPE = com.pptupdater.core.pptx.PptxDocument.PPTX_CONTENT_TYPE;

    /**
     * Dokumenteigenschaften (Titel, Autor, benutzerdefinierte Eigenschaften mit Platzhaltern) und die Kennzeichnung
     * „abgeschlossen“ setzen.
     */
    private void applyDocumentProperties(org.apache.poi.ooxml.POIXMLDocument show, com.pptupdater.core.config.PresentationConfig config,
                                         Map<String, Object> parameters) {
        var properties = show.getProperties();
        var core = properties.getCoreProperties();
        var p = config.properties();
        if (p != null) {
            // wie die Bindings im Zahlenformat der Präsentation ('locale')
            ValueFormatter local = new ValueFormatter(config.effectiveLocale());
            java.util.function.Function<String, String> fill = text -> fillText(text, null, parameters, local);
            if (p.title() != null) {
                core.setTitle(fill.apply(p.title()));
            }
            if (p.subject() != null) {
                core.setSubjectProperty(fill.apply(p.subject()));
            }
            if (p.author() != null) {
                core.setCreator(fill.apply(p.author()));
            }
            if (p.keywords() != null) {
                core.setKeywords(fill.apply(p.keywords()));
            }
            if (p.category() != null) {
                core.setCategory(fill.apply(p.category()));
            }
            if (p.status() != null) {
                core.setContentStatus(fill.apply(p.status()));
            }
            var custom = properties.getCustomProperties();
            p.custom().forEach((name, value) -> setCustom(custom, name, fill.apply(value)));
        }
        if (config.markFinal()) {
            core.setContentStatus(p != null && p.status() != null ? core.getContentStatus() : "Final");
            var custom = properties.getCustomProperties();
            var list = custom.getUnderlyingProperties();
            for (int i = list.sizeOfPropertyArray() - 1; i >= 0; i--) {
                if ("_MarkAsFinal".equals(list.getPropertyArray(i).getName())) {
                    list.removeProperty(i);
                }
            }
            custom.addProperty("_MarkAsFinal", true);
        }
    }

    private static void setCustom(org.apache.poi.ooxml.POIXMLProperties.CustomProperties custom, String name,
                                  String value) {
        // vorhandene Eigenschaft (evtl. anderen Typs) ersetzen
        var list = custom.getUnderlyingProperties();
        for (int i = list.sizeOfPropertyArray() - 1; i >= 0; i--) {
            if (name.equals(list.getPropertyArray(i).getName())) {
                list.removeProperty(i);
            }
        }
        custom.addProperty(name, value);
    }

    /** Platzhalter in einem Text (z. B. Alternativtext) aus der ersten Zeile und den Laufparametern füllen. */
    private static String fillText(String pattern, QueryResult result, Map<String, Object> parameters,
                                   ValueFormatter formatter) {
        java.util.regex.Matcher m = com.pptupdater.core.pptx.Placeholder.PATTERN.matcher(pattern);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String name = m.group(1);
            java.util.OptionalInt column = result == null ? java.util.OptionalInt.empty() : result.columnIndex(name);
            Object value = column.isPresent() && !result.isEmpty() ? result.rows().getFirst().get(column.getAsInt())
                    : parameters.get(name);
            String text;
            try {
                text = value == null && !parameters.containsKey(name) && column.isEmpty() ? m.group()
                        : formatter.format(value, m.group(2));
            } catch (IllegalArgumentException e) {
                text = m.group();
            }
            m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(text));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static void log(BindingResult r) {
        switch (r.status()) {
            case ERROR -> LOG.warn("{} [{}]: {}", r.shape(), r.status(), r.messages());
            default -> LOG.info("{} [{}]: {}", r.shape(), r.status(), r.messages());
        }
    }

    private static BindingStatus overall(List<BindingResult> results, List<CheckResult> checks) {
        List<BindingStatus> all = new ArrayList<>(results.stream().map(BindingResult::status).toList());
        checks.forEach(k -> all.add(k.status()));
        if (all.contains(BindingStatus.ERROR)) {
            return BindingStatus.ERROR;
        }
        return all.contains(BindingStatus.WARNING) ? BindingStatus.WARNING : BindingStatus.OK;
    }

    /** Höchstzahl Befunde je Prüfung, die im Protokoll einzeln erscheinen. */
    private static final int SHOWN_FINDINGS = 5;

    /**
     * Führt die Prüfregeln aus. Befunde einer blockierenden Prüfung (oder ihr Abfragefehler) beenden den
     * Lauf, bevor ein Binding ausgeführt oder etwas geschrieben wird.
     */
    private static List<CheckResult> runChecks(LoadedPresentation presentation, DataSources sources,
                                               Map<String, Object> parameters, ValueFormatter formatter,
                                               Cancellation cancellation, Queries queries) throws RunException {
        List<CheckResult> results = new ArrayList<>();
        List<String> blocking = new ArrayList<>();
        for (CheckConfig check : presentation.config().checks()) {
            cancellation.throwIfCancelled();
            long start = System.nanoTime();
            String query;
            ResolvedQuery resolved;
            try {
                resolved = queries.resolve(check.asBinding());
                query = resolved.sql();
            } catch (ConfigException e) {
                throw new RunException(e.problems());
            }
            CheckResult result;
            try {
                QueryResult found = queries.run(sources, resolved, parameters);
                List<String> messages = new ArrayList<>();
                if (found.isEmpty()) {
                    messages.add(tr("Bestanden"));
                } else {
                    messages.add(found.rowCount() == 1 ? tr("%d Befund", found.rowCount()) : tr("%d Befunde", found.rowCount()));
                    for (List<Object> row : found.rows().subList(0, Math.min(SHOWN_FINDINGS, found.rowCount()))) {
                        List<String> cells = new ArrayList<>();
                        for (int c = 0; c < row.size(); c++) {
                            cells.add(found.columns().get(c) + " = " + formatter.format(row.get(c)));
                        }
                        messages.add(String.join(", ", cells));
                    }
                    if (found.rowCount() > SHOWN_FINDINGS) {
                        messages.add(tr("… und %d weitere", found.rowCount() - SHOWN_FINDINGS));
                    }
                }
                BindingStatus status = found.isEmpty() ? BindingStatus.OK
                        : check.blocking() ? BindingStatus.ERROR : BindingStatus.WARNING;
                result = new CheckResult(check.name(), status, check.blocking(), resolved.source(), query,
                        found.rowCount(), elapsed(start), messages);
            } catch (QueryException e) {
                cancellation.throwIfCancelled();
                result = new CheckResult(check.name(), BindingStatus.ERROR, check.blocking(), resolved.source(), query,
                        null, elapsed(start), List.of(tr("Abfrage fehlgeschlagen: %s", e.getMessage())));
            }
            if (resolved.library() != null) {
                result = result.withLibrary(resolved.libraryRef(), resolved.sha256());
            }
            LOG.info("Prüfung '{}' [{}]: {}", result.name(), result.status(), result.messages());
            results.add(result);
            if (check.blocking() && result.status() == BindingStatus.ERROR) {
                blocking.add(tr("Prüfung '%s' verhindert den Lauf: %s", check.name(), String.join("; ",
                        result.messages())));
            }
        }
        if (!blocking.isEmpty()) {
            throw new RunException(blocking);
        }
        return results;
    }

    private static long elapsed(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }

    // --- Dateien ------------------------------------------------------------------------------

    @FunctionalInterface
    private interface Writer {
        void write(OutputStream out) throws IOException;
    }

    /** Schreibt erst in eine temporäre Datei und benennt dann um, damit nie eine halbe Datei entsteht. */
    private static void writeAtomically(Path target, Writer writer) throws IOException {
        AtomicFiles.write(target, writer::write);
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
