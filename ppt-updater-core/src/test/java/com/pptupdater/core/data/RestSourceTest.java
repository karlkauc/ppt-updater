package com.pptupdater.core.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.RestSource;
import com.pptupdater.core.config.RestSource.RestEndpoint;
import com.pptupdater.core.config.SourceType;
import com.pptupdater.core.secret.PasswordResolver;
import com.sun.net.httpserver.HttpServer;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** HTTP-Schnittstelle (JSON) als Datenquelle gegen einen lokalen Testserver auf 127.0.0.1. */
class RestSourceTest {

    private HttpServer server;
    private String base;
    /** Abgerufene Pfade mit Abfrage und Authorization-Kopfzeile. */
    private final List<String> requests = new CopyOnWriteArrayList<>();

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String uri = exchange.getRequestURI().toString();
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            String key = exchange.getRequestHeaders().getFirst("X-API-Key");
            requests.add(uri + (auth == null ? "" : " " + auth) + (key == null ? "" : " key=" + key));
            int status = 200;
            String body;
            if (uri.startsWith("/api/funds/")) {
                String path = exchange.getRequestURI().getPath();
                String fund = path.substring("/api/funds/".length(), path.indexOf("/kpis"));
                body = """
                        {"meta": {"count": 2}, "data": {"items": [
                          {"name": "Rendite", "value": 5.25, "asOf": "2026-12-31", "fund": "%s",
                           "detail": {"ytd": 1, "tags": ["a"]}},
                          {"name": "Volumen", "value": 1200, "asOf": "2026-12-31", "fund": "%s", "extra": true}
                        ]}}""".formatted(fund, fund);
            } else if (uri.startsWith("/api/funds")) {
                body = "[{\"id\": \"F001\"}, {\"id\": \"F002 neu\"}]";
            } else if (uri.startsWith("/api/codes")) {
                body = "[\"A\", \"B\"]";
            } else if (uri.startsWith("/api/geheim")) {
                status = "Bearer t0ken".equals(auth) ? 200 : 401;
                body = status == 200 ? "{\"ok\": true}" : "{\"error\": \"unauthorized\"}";
            } else if (uri.startsWith("/api/umleitung")) {
                exchange.getResponseHeaders().add("Location", "http://example.invalid/");
                status = 302;
                body = "";
            } else if (uri.startsWith("/api/langsam")) {
                try {
                    Thread.sleep(3_000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                body = "[]";
            } else {
                body = "kein json";
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            if (bytes.length > 0) {
                exchange.getResponseBody().write(bytes);
            }
            exchange.close();
        });
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort() + "/api";
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private DataSourceConfig source(RestSource.Auth auth, String header, Map<String, RestEndpoint> endpoints,
                                    Integer timeout) {
        return new DataSourceConfig("api", null, null, "report", "API_SECRET", timeout, null, null, SourceType.REST,
                null, null, new RestSource(base, auth, header, endpoints));
    }

    private static DataSourceConnector connector(DataSourceConfig ds, String secret) {
        return Connectors.create(ds, PasswordResolver.environmentOnly(Map.of("API_SECRET", secret)::get));
    }

    private static final Map<String, RestEndpoint> ENDPOINTS = Map.of(
            "kpis", new RestEndpoint("/funds/:fundId/kpis?asOf=:stichtag", "data.items"),
            "fonds", new RestEndpoint("funds", null),
            "codes", new RestEndpoint("/codes", "$"));

    @Test
    void loadsReferencedEndpointsWithParametersOnce() throws Exception {
        try (DataSourceConnector c = connector(source(null, null, ENDPOINTS, null), "x")) {
            Map<String, Object> params = Map.of("fundId", "F 1", "stichtag", LocalDate.of(2026, 12, 31));
            QueryResult r = c.query("SELECT name, value, as_of, fund, detail_ytd, detail_tags, extra FROM kpis"
                    + " WHERE fund = :fundId ORDER BY name", params);
            assertThat(r.rows()).hasSize(2);
            assertThat(r.rows().get(0)).containsExactly("Rendite", new BigDecimal("5.25"), LocalDate.of(2026, 12, 31),
                    "F 1", 1L, "[\"a\"]", null);
            assertThat((BigDecimal) r.rows().get(1).get(1)).isEqualByComparingTo("1200");
            assertThat(requests).containsExactly("/api/funds/F%201/kpis?asOf=2026-12-31");

            // gleiche Adresse: kein neuer Abruf; anderer Fonds: neuer Abruf
            c.query("SELECT COUNT(*) FROM kpis", params);
            c.query("SELECT COUNT(*) FROM kpis", Map.of("fundId", "F002", "stichtag", LocalDate.of(2026, 12, 31)));
            assertThat(requests).hasSize(2);

            assertThat(c.query("SELECT value FROM codes ORDER BY value", Map.of()).rows())
                    .containsExactly(List.of("A"), List.of("B"));
            assertThat(c.query("SELECT id FROM fonds ORDER BY id", Map.of()).rows())
                    .containsExactly(List.of("F001"), List.of("F002 neu"));
        }
    }

    @Test
    void connectionTestLoadsEndpointsWithoutParameters() throws Exception {
        try (DataSourceConnector c = connector(source(null, null, ENDPOINTS, null), "x")) {
            assertThat(c.testConnection())
                    .isEqualTo("REST-Schnittstelle: 2 Tabelle(n) geladen, 1 Endpunkt(e) mit Parametern erst beim Lauf");
            assertThat(c.tables(10)).extracting(TableInfo::name).containsExactly("CODES", "FONDS");
            assertThatThrownBy(() -> c.query("SELECT * FROM kpis", Map.of()))
                    .hasMessage("Kein Wert für Parameter :fundId");
        }
    }

    @Test
    void sendsCredentials() throws Exception {
        var endpoints = Map.of("geheim", new RestEndpoint("/geheim", null));
        try (DataSourceConnector c = connector(source(RestSource.Auth.BEARER, null, endpoints, null), "t0ken")) {
            assertThat(c.query("SELECT ok FROM geheim", Map.of()).rows()).containsExactly(List.of(true));
        }
        try (DataSourceConnector c = connector(source(RestSource.Auth.BEARER, null, endpoints, null), "falsch")) {
            assertThatThrownBy(() -> c.query("SELECT ok FROM geheim", Map.of()))
                    .hasMessageStartingWith("Datenquelle 'api', Endpunkt 'geheim': HTTP 401 von " + base + "/geheim"
                            + " Anmeldung prüfen")
                    .hasMessageEndingWith("– {\"error\": \"unauthorized\"}");
        }
        var codes = Map.of("codes", new RestEndpoint("/codes", null));
        try (DataSourceConnector c = connector(source(RestSource.Auth.BASIC, null, codes, null), "pw")) {
            c.testConnection();
        }
        try (DataSourceConnector c = connector(source(RestSource.Auth.HEADER, "X-API-Key", codes, null), "k1")) {
            c.testConnection();
        }
        assertThat(requests).contains("/api/codes Basic cmVwb3J0OnB3", "/api/codes key=k1");
        try (DataSourceConnector c = Connectors.create(source(RestSource.Auth.BEARER, null, codes, null),
                PasswordResolver.environmentOnly(name -> null))) {
            assertThatThrownBy(c::testConnection).hasMessageContaining("API_SECRET").hasMessageContaining("nicht gesetzt");
        }
        try (DataSourceConnector c = Connectors.create(DataSourceConfig.rest("api", null,
                new RestSource(base, RestSource.Auth.BEARER, null, codes), null, null),
                PasswordResolver.environmentOnly(name -> null))) {
            assertThatThrownBy(c::testConnection).hasMessageContaining("kein Passwort bzw. Token gefunden");
        }
    }

    @Test
    void reportsBadResponsesRedirectsAndTimeouts() throws Exception {
        try (DataSourceConnector c = connector(source(null, null,
                Map.of("kaputt", new RestEndpoint("/kaputt", null)), null), "x")) {
            assertThatThrownBy(c::testConnection).hasMessageContaining("Antwort ist kein gültiges JSON");
        }
        try (DataSourceConnector c = connector(source(null, null,
                Map.of("fonds", new RestEndpoint("/funds", "data.items")), null), "x")) {
            assertThatThrownBy(c::testConnection)
                    .hasMessage("Endpunkt 'fonds': 'data.items' nicht in der Antwort gefunden");
        }
        try (DataSourceConnector c = connector(source(null, null,
                Map.of("umleitung", new RestEndpoint("/umleitung", null)), null), "x")) {
            assertThatThrownBy(c::testConnection).hasMessageContaining("HTTP 302")
                    .hasMessageContaining("Weiterleitungen werden nicht verfolgt");
        }
        try (DataSourceConnector c = connector(source(null, null,
                Map.of("langsam", new RestEndpoint("/langsam", null)), 1), "x")) {
            assertThatThrownBy(c::testConnection).hasMessageContaining("Zeitüberschreitung nach 1 Sekunden");
        }
    }

    @Test
    void cancelAbortsRunningRequest() throws Exception {
        DataSourceConnector c = connector(source(null, null,
                Map.of("langsam", new RestEndpoint("/langsam", null)), 30), "x");
        var thread = new Thread(() -> {
            try {
                Thread.sleep(300);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            c.cancel();
        });
        thread.start();
        long start = System.nanoTime();
        assertThatThrownBy(c::testConnection).hasMessage("Abfrage abgebrochen");
        assertThat((System.nanoTime() - start) / 1_000_000).isLessThan(2_500);
        thread.join();
        c.close();
    }

    @Test
    void usesConfiguredProxyAndReportsProxyLogin() throws Exception {
        List<String> proxied = new CopyOnWriteArrayList<>();
        HttpServer proxy = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        proxy.createContext("/", exchange -> {
            String uri = exchange.getRequestURI().toString();
            proxied.add(uri);
            boolean login = uri.contains("/login/");
            byte[] bytes = (login ? "Proxy-Anmeldung erforderlich" : "[{\"id\": \"F001\"}]")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(login ? 407 : 200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        proxy.start();
        try {
            String address = "127.0.0.1:" + proxy.getAddress().getPort();
            for (String target : List.of("http://daten.example.invalid/api", "http://daten.example.invalid/login")) {
                var ds = new DataSourceConfig("api", null, null, null, null, 5, null, null, SourceType.REST, null, null,
                        new RestSource(target, null, null, Map.of("fonds", new RestEndpoint("/funds", null)),
                                "http://" + address + "/"));
                try (DataSourceConnector c = connector(ds, "x")) {
                    if (target.endsWith("/api")) {
                        assertThat(c.query("SELECT id FROM fonds", Map.of()).rows()).containsExactly(List.of("F001"));
                    } else {
                        assertThatThrownBy(() -> c.query("SELECT id FROM fonds", Map.of()))
                                .hasMessageContaining("HTTP 407").hasMessageContaining("rest.proxy");
                    }
                }
            }
            assertThat(proxied).containsExactly("http://daten.example.invalid/api/funds",
                    "http://daten.example.invalid/login/funds");
            assertThat(requests).isEmpty();
        } finally {
            proxy.stop(0);
        }
    }

    @Test
    void connectsDirectlyWithoutProxyAndChoosesProxySelector() throws Exception {
        var ds = new DataSourceConfig("api", null, null, null, null, 5, null, null, SourceType.REST, null, null,
                new RestSource(base, null, null, ENDPOINTS, "none"));
        try (DataSourceConnector c = connector(ds, "x")) {
            assertThat(c.query("SELECT COUNT(*) FROM fonds", Map.of()).rows()).containsExactly(List.of(2L));
        }
        assertThat(RestLoader.proxy(new RestSource(base, null, null, ENDPOINTS, " NONE "))).contains(
                java.net.http.HttpClient.Builder.NO_PROXY);
        assertThat(RestLoader.proxy(new RestSource(base, null, null, ENDPOINTS, null))).isEmpty();
        assertThat(RestLoader.proxy(new RestSource(base, null, null, ENDPOINTS, "system"))).isEmpty();
        assertThat(System.getProperty("java.net.useSystemProxies")).isNotNull();
        var fixed = RestLoader.proxy(new RestSource(base, null, null, ENDPOINTS, "proxy.firma.local:8080"))
                .orElseThrow().select(java.net.URI.create("https://api.example/x"));
        assertThat(fixed.getFirst().address().toString()).contains("proxy.firma.local").contains("8080");
    }

    @Test
    void mentionsMatchesWholeNamesOnly() {
        assertThat(RestLoader.mentions("select * from kpis k", "KPIS")).isTrue();
        assertThat(RestLoader.mentions("select * from kpis_alt", "KPIS")).isFalse();
        assertThat(RestLoader.mentions("select x.kpis from t x", "KPIS")).isTrue();
    }
}
