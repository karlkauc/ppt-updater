package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * HTTP interface (JSON) of a data source of type {@code rest}. Every endpoint becomes a table with its name.
 *
 * @param baseUrl    base address, e.g. {@code https://intern.example/api}
 * @param auth       authentication: {@code none} (default), {@code basic} (user and password), {@code bearer} (token as
 *                   {@code Authorization: Bearer …}) or {@code header} (token in the header {@code authHeader});
 *                   password or token come, as for databases, from {@code passwordEnv} or the password store
 * @param authHeader with {@code header}: name of the header, e.g. {@code X-API-Key}
 * @param endpoints  endpoints, one per table name
 * @param proxy      proxy: if not given or {@code system} the proxy setting of Windows or the system,
 *                   {@code none} without proxy, otherwise {@code host:port} (also {@code http://host:port})
 */
public record RestSource(String baseUrl, Auth auth, String authHeader, Map<String, RestEndpoint> endpoints,
                         String proxy) {

    /** Value of {@code proxy}: setting of the system (default). */
    public static final String PROXY_SYSTEM = "system";
    /** Value of {@code proxy}: connect directly, without proxy. */
    public static final String PROXY_NONE = "none";

    /** Kind of authentication. */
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

    /** Without a proxy setting (setting of the system). */
    public RestSource(String baseUrl, Auth auth, String authHeader, Map<String, RestEndpoint> endpoints) {
        this(baseUrl, auth, authHeader, endpoints, null);
    }

    /** {@code true} if the proxy setting of the system applies (not given or {@code system}). */
    public boolean systemProxy() {
        return proxy == null || proxy.isBlank() || proxy.strip().equalsIgnoreCase(PROXY_SYSTEM);
    }

    /** {@code true} if connecting without proxy ({@code none}). */
    public boolean noProxy() {
        return proxy != null && proxy.strip().equalsIgnoreCase(PROXY_NONE);
    }

    /**
     * Fixed proxy as an unresolved address; {@code null} with {@code system} or {@code none}.
     *
     * @throws IllegalArgumentException if {@code proxy} does not have the form {@code host:port}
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

    /** Authentication, {@link Auth#NONE} if not given. */
    public Auth effectiveAuth() {
        return auth == null ? Auth.NONE : auth;
    }

    /**
     * An endpoint.
     *
     * @param path     path relative to {@code baseUrl}, with parameters as {@code :name}, e.g.
     *                 {@code /funds/:fundId/kpis?asOf=:asOfDate}
     * @param rowsPath path to the rows in the response, separated by dots, e.g. {@code data.items}; if not given
     *                 the whole response
     */
    public record RestEndpoint(String path, String rowsPath) {
    }
}
