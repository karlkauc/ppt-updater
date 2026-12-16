package com.pptupdater.core.data;

import static com.pptupdater.core.i18n.I18n.tr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.RestSource;
import com.pptupdater.core.secret.PasswordResolver;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.ProxySelector;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lädt die Endpunkte einer HTTP-Schnittstelle (JSON) als Tabellen. Geladen werden nur die Endpunkte, deren
 * Tabellenname in der Abfrage vorkommt, mit den Laufparametern der Abfrage im Pfad; dieselbe Adresse wird je Connector
 * nur einmal abgerufen. Weiterleitungen werden nicht verfolgt, damit Zugangsdaten nicht an fremde Server gehen.
 */
final class RestLoader implements TableLoader {

    /** Parameter im Pfad, z. B. {@code :fundId}. */
    static final Pattern PARAMETER = Pattern.compile(":([A-Za-z_][A-Za-z0-9_]*)");

    private static final ObjectMapper JSON = new ObjectMapper();

    /** Höchstlänge des Antworttexts in Fehlermeldungen. */
    private static final int ERROR_BODY = 200;

    private final DataSourceConfig config;
    private final RestSource rest;
    private final PasswordResolver passwords;
    private final HttpClient client;
    /** Tabellenname (SQL) → zuletzt geladene Adresse. */
    private final Map<String, String> loaded = new HashMap<>();
    private Optional<String> secret;
    private volatile CompletableFuture<HttpResponse<String>> running;
    private volatile boolean cancelled;

    RestLoader(DataSourceConfig config, PasswordResolver passwords) {
        this(config, passwords, client(config));
    }

    /** HTTP-Client mit Zeitlimit, ohne Weiterleitungen und mit dem Proxy aus {@code rest.proxy}. */
    static HttpClient client(DataSourceConfig config) {
        HttpClient.Builder builder = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(config.effectiveQueryTimeoutSeconds()))
                .followRedirects(HttpClient.Redirect.NEVER);
        proxy(config.rest()).ifPresent(builder::proxy);
        return builder.build();
    }

    /**
     * Proxy für {@code rest.proxy}: leer bei {@code system} (Standard-Proxy von Java, mit
     * {@link com.pptupdater.core.net.SystemProxy} die Einstellung des Systems), sonst ohne bzw. mit festem Proxy.
     */
    static Optional<ProxySelector> proxy(RestSource rest) {
        if (rest == null || rest.systemProxy()) {
            com.pptupdater.core.net.SystemProxy.enable();
            return Optional.empty();
        }
        if (rest.noProxy()) {
            return Optional.of(HttpClient.Builder.NO_PROXY);
        }
        return Optional.of(ProxySelector.of(rest.proxyAddress()));
    }

    RestLoader(DataSourceConfig config, PasswordResolver passwords, HttpClient client) {
        this.config = config;
        this.rest = config.rest() == null ? new RestSource(null, null, null, null) : config.rest();
        this.passwords = passwords;
        this.client = client;
    }

    @Override
    public void load(String query, Map<String, Object> parameters, H2TableWriter writer) throws QueryException {
        for (var e : rest.endpoints().entrySet()) {
            String table = H2TableWriter.identifier(e.getKey(), "TABELLE");
            String path = e.getValue() == null ? null : e.getValue().path();
            boolean needsParameters = path != null && PARAMETER.matcher(path).find();
            boolean wanted = query == null ? !needsParameters : mentions(query, table);
            if (!wanted) {
                continue;
            }
            String url = url(path, parameters);
            if (url.equals(loaded.get(table))) {
                continue;
            }
            QueryResult data = rows(fetch(e.getKey(), url), e.getValue().rowsPath(), e.getKey());
            writer.write(e.getKey(), data);
            loaded.put(table, url);
        }
    }

    @Override
    public void cancel() {
        cancelled = true;
        CompletableFuture<HttpResponse<String>> current = running;
        if (current != null) {
            current.cancel(true);
        }
    }

    /** Endpunkte, die erst mit Laufparametern abrufbar sind (für den Verbindungstest). */
    int parameterizedEndpoints() {
        int count = 0;
        for (RestSource.RestEndpoint endpoint : rest.endpoints().values()) {
            if (endpoint != null && endpoint.path() != null && PARAMETER.matcher(endpoint.path()).find()) {
                count++;
            }
        }
        return count;
    }

    /** {@code true}, wenn der Tabellenname als eigenes Wort in der Abfrage vorkommt. */
    static boolean mentions(String query, String table) {
        return Pattern.compile("(?<![A-Z0-9_])" + Pattern.quote(table) + "(?![A-Z0-9_])")
                .matcher(query.toUpperCase(Locale.ROOT)).find();
    }

    /** Vollständige Adresse mit eingesetzten (URL-kodierten) Parametern. */
    String url(String path, Map<String, Object> parameters) throws QueryException {
        String base = rest.baseUrl() == null ? "" : rest.baseUrl();
        String p = path == null ? "" : path;
        if (!base.isEmpty() && !p.isEmpty() && !p.startsWith("/") && !p.startsWith("?") && !base.endsWith("/")) {
            base += "/";
        } else if (base.endsWith("/") && p.startsWith("/")) {
            p = p.substring(1);
        }
        Matcher m = PARAMETER.matcher(p);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            Object value = parameters.get(m.group(1));
            if (value == null) {
                throw new QueryException(tr("Kein Wert für Parameter :%s", m.group(1)));
            }
            m.appendReplacement(out, Matcher.quoteReplacement(encode(value)));
        }
        m.appendTail(out);
        return base + out;
    }

    private static String encode(Object value) {
        String text = value instanceof BigDecimal d ? d.toPlainString() : value.toString();
        return URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private JsonNode fetch(String endpoint, String url) throws QueryException {
        if (cancelled) {
            throw new QueryException(JdbcConnector.cancelledMessage());
        }
        HttpRequest.Builder request;
        try {
            request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(config.effectiveQueryTimeoutSeconds()))
                    .header("Accept", "application/json")
                    .GET();
        } catch (IllegalArgumentException e) {
            throw new QueryException(tr("Datenquelle '%s', Endpunkt '%s': ungültige Adresse %s", config.id(), endpoint,
                    url), e);
        }
        authenticate(request);
        HttpResponse<String> response;
        try {
            running = client.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            response = running.get();
        } catch (CancellationException e) {
            throw new QueryException(JdbcConnector.cancelledMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new QueryException(JdbcConnector.cancelledMessage(), e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            if (cancelled || cause instanceof CancellationException) {
                throw new QueryException(JdbcConnector.cancelledMessage(), cause);
            }
            String reason = cause instanceof java.net.http.HttpTimeoutException
                    ? tr("Zeitüberschreitung nach %d Sekunden", config.effectiveQueryTimeoutSeconds())
                    : cause.getClass().getSimpleName() + (cause.getMessage() == null ? "" : ": " + cause.getMessage());
            throw new QueryException(tr("Datenquelle '%s', Endpunkt '%s': %s nicht erreichbar (%s)", config.id(),
                    endpoint, url, reason), cause);
        } finally {
            running = null;
        }
        if (cancelled) {
            throw new QueryException(JdbcConnector.cancelledMessage());
        }
        int status = response.statusCode();
        if (status < 200 || status >= 300) {
            String body = response.body() == null ? "" : response.body().strip().replaceAll("\\s+", " ");
            if (body.length() > ERROR_BODY) {
                body = body.substring(0, ERROR_BODY) + " …";
            }
            String hint = status == 401 || status == 403 ? " " + tr("Anmeldung prüfen (Benutzer, Passwort bzw. Token).")
                    : status == 407 ? " " + tr("Der Proxy verlangt eine Anmeldung; das wird nicht unterstützt. In"
                            + " 'rest.proxy' einen Proxy ohne Anmeldung oder 'none' eintragen.")
                    : status >= 300 && status < 400 ? " " + tr("Weiterleitungen werden nicht verfolgt; die Zieladresse"
                            + " direkt eintragen.") : "";
            throw new QueryException(tr("Datenquelle '%s', Endpunkt '%s': HTTP %d von %s%s", config.id(), endpoint,
                    status, url, hint) + (body.isEmpty() ? "" : " – " + body));
        }
        try {
            return JSON.readTree(response.body());
        } catch (IOException e) {
            throw new QueryException(tr("Datenquelle '%s', Endpunkt '%s': Antwort ist kein gültiges JSON (%s)",
                    config.id(), endpoint, e.getMessage()), e);
        }
    }

    private void authenticate(HttpRequest.Builder request) throws QueryException {
        RestSource.Auth auth = rest.effectiveAuth();
        if (auth == RestSource.Auth.NONE) {
            return;
        }
        if (secret == null) {
            secret = passwords.password(config);
        }
        if (secret.isEmpty()) {
            throw new QueryException(tr("Datenquelle '%s': kein Passwort bzw. Token gefunden (Passwortspeicher oder"
                    + " 'passwordEnv')", config.id()));
        }
        switch (auth) {
            case BASIC -> request.header("Authorization", "Basic " + Base64.getEncoder().encodeToString(
                    ((config.user() == null ? "" : config.user()) + ":" + secret.get())
                            .getBytes(StandardCharsets.UTF_8)));
            case BEARER -> request.header("Authorization", "Bearer " + secret.get());
            case HEADER -> request.header(rest.authHeader(), secret.get());
            default -> {
                // NONE oben behandelt
            }
        }
    }

    /** Zeilen aus der Antwort: Liste von Objekten, Liste von Werten oder ein einzelnes Objekt. */
    static QueryResult rows(JsonNode root, String rowsPath, String endpoint) throws QueryException {
        JsonNode node = root;
        String path = rowsPath == null ? "" : rowsPath.strip();
        if (path.startsWith("$")) {
            path = path.substring(1);
        }
        for (String key : path.split("\\.")) {
            if (key.isEmpty()) {
                continue;
            }
            node = node == null ? null : node.get(key);
            if (node == null || node.isNull()) {
                throw new QueryException(tr("Endpunkt '%s': '%s' nicht in der Antwort gefunden", endpoint, rowsPath));
            }
        }
        List<JsonNode> items = new ArrayList<>();
        if (node.isArray()) {
            node.forEach(items::add);
        } else {
            items.add(node);
        }
        Set<String> columns = new LinkedHashSet<>();
        List<Map<String, Object>> flat = new ArrayList<>();
        for (JsonNode item : items) {
            Map<String, Object> row = new LinkedHashMap<>();
            if (item.isObject()) {
                flatten("", item, row);
            } else {
                row.put("value", scalar(item));
            }
            columns.addAll(row.keySet());
            flat.add(row);
        }
        List<String> names = new ArrayList<>(columns);
        List<List<Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : flat) {
            List<Object> values = new ArrayList<>(names.size());
            for (String name : names) {
                values.add(row.get(name));
            }
            rows.add(values);
        }
        return new QueryResult(names, rows);
    }

    /** Verschachtelte Objekte werden zu Spalten {@code a.b}; Listen bleiben als JSON-Text. */
    private static void flatten(String prefix, JsonNode node, Map<String, Object> row) {
        for (var it = node.properties().iterator(); it.hasNext(); ) {
            var field = it.next();
            String name = prefix + field.getKey();
            JsonNode value = field.getValue();
            if (value.isObject()) {
                flatten(name + ".", value, row);
            } else {
                row.put(name, scalar(value));
            }
        }
    }

    private static Object scalar(JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return null;
        }
        if (value.isIntegralNumber() && value.canConvertToLong()) {
            return value.longValue();
        }
        if (value.isNumber()) {
            return value.decimalValue();
        }
        if (value.isBoolean()) {
            return value.booleanValue();
        }
        if (value.isTextual()) {
            return value.textValue();
        }
        return value.toString();
    }
}
