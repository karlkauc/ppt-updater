package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * HTTP-Schnittstelle (JSON) einer Datenquelle vom Typ {@code rest}. Jeder Endpunkt wird eine Tabelle mit seinem Namen.
 *
 * @param baseUrl    Basisadresse, z. B. {@code https://intern.example/api}
 * @param auth       Anmeldung: {@code none} (Standard), {@code basic} (Benutzer und Passwort), {@code bearer} (Token als
 *                   {@code Authorization: Bearer …}) oder {@code header} (Token in der Kopfzeile {@code authHeader});
 *                   Passwort bzw. Token kommen wie bei Datenbanken aus {@code passwordEnv} oder dem Passwortspeicher
 * @param authHeader bei {@code header}: Name der Kopfzeile, z. B. {@code X-API-Key}
 * @param endpoints  Endpunkte, je Tabellenname einer
 * @param proxy      Proxy: ohne Angabe oder {@code system} die Proxy-Einstellung von Windows bzw. des Systems,
 *                   {@code none} ohne Proxy, sonst {@code host:port} (auch {@code http://host:port})
 */
public record RestSource(String baseUrl, Auth auth, String authHeader, Map<String, RestEndpoint> endpoints,
                         String proxy) {

    /** Wert von {@code proxy}: Einstellung des Systems (Standard). */
    public static final String PROXY_SYSTEM = "system";
    /** Wert von {@code proxy}: direkt verbinden, ohne Proxy. */
    public static final String PROXY_NONE = "none";

    /** Art der Anmeldung. */
    public enum Auth {
        @JsonProperty("none")
        NONE,
        @JsonProperty("basic")
        BASIC,
        @JsonProperty("bearer")
        BEARER,
        @JsonProperty("header")
        HEADER
    }

    public RestSource {
        endpoints = endpoints == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(endpoints));
    }

    /** Ohne Proxy-Angabe (Einstellung des Systems). */
    public RestSource(String baseUrl, Auth auth, String authHeader, Map<String, RestEndpoint> endpoints) {
        this(baseUrl, auth, authHeader, endpoints, null);
    }

    /** {@code true}, wenn die Proxy-Einstellung des Systems gilt (keine Angabe oder {@code system}). */
    public boolean systemProxy() {
        return proxy == null || proxy.isBlank() || proxy.strip().equalsIgnoreCase(PROXY_SYSTEM);
    }

    /** {@code true}, wenn ohne Proxy verbunden wird ({@code none}). */
    public boolean noProxy() {
        return proxy != null && proxy.strip().equalsIgnoreCase(PROXY_NONE);
    }

    /**
     * Fest eingetragener Proxy als unaufgelöste Adresse; {@code null} bei {@code system} bzw. {@code none}.
     *
     * @throws IllegalArgumentException wenn {@code proxy} nicht die Form {@code host:port} hat
     */
    public java.net.InetSocketAddress proxyAddress() {
        if (systemProxy() || noProxy()) {
            return null;
        }
        String value = proxy.strip().replaceFirst("(?i)^http://", "").replaceFirst("/$", "");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\[[0-9A-Fa-f:.]+]|[A-Za-z0-9.-]+):(\\d{1,5})")
                .matcher(value);
        int port = m.matches() ? Integer.parseInt(m.group(2)) : 0;
        if (port < 1 || port > 65_535) {
            throw new IllegalArgumentException(com.pptupdater.core.i18n.I18n.tr(
                    "'rest.proxy' muss %s, %s oder Rechner:Port sein, z. B. %s", PROXY_SYSTEM, PROXY_NONE,
                    "proxy.firma.local:8080"));
        }
        return java.net.InetSocketAddress.createUnresolved(m.group(1), port);
    }

    /** Anmeldung, {@link Auth#NONE} ohne Angabe. */
    public Auth effectiveAuth() {
        return auth == null ? Auth.NONE : auth;
    }

    /**
     * Ein Endpunkt.
     *
     * @param path     Pfad relativ zu {@code baseUrl}, mit Parametern als {@code :name}, z. B.
     *                 {@code /funds/:fundId/kpis?asOf=:asOfDate}
     * @param rowsPath Weg zu den Zeilen in der Antwort, durch Punkte getrennt, z. B. {@code data.items}; ohne Angabe
     *                 die ganze Antwort
     */
    public record RestEndpoint(String path, String rowsPath) {
    }
}
