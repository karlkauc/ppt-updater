package com.pptupdater.core.config;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.RestSource.RestEndpoint;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Textform der Endpunkte einer HTTP-Schnittstelle zum Bearbeiten in der Oberfläche: je Zeile
 * {@code name = pfad | zeilen}, wobei {@code | zeilen} (Weg zu den Zeilen in der Antwort) entfallen kann. Leere Zeilen
 * und Zeilen mit {@code #} am Anfang werden übergangen.
 *
 * <pre>
 * kpis = /funds/:fundId/kpis?asOf=:stichtag | data.items
 * fonds = /funds
 * </pre>
 */
public final class EndpointText {

    private static final String ROWS = " | ";

    /**
     * Ergebnis des Einlesens.
     *
     * @param endpoints gelesene Endpunkte (auch bei Problemen, soweit lesbar)
     * @param problems  Hinweise in der gewählten Sprache; leer = fehlerfrei
     */
    public record Parsed(Map<String, RestEndpoint> endpoints, List<String> problems) {
    }

    private EndpointText() {
    }

    /** Textform der Endpunkte. */
    public static String format(Map<String, RestEndpoint> endpoints) {
        StringBuilder out = new StringBuilder();
        for (var e : endpoints.entrySet()) {
            RestEndpoint ep = e.getValue();
            out.append(e.getKey()).append(" = ").append(ep == null || ep.path() == null ? "" : ep.path());
            if (ep != null && ep.rowsPath() != null && !ep.rowsPath().isBlank()) {
                out.append(ROWS).append(ep.rowsPath());
            }
            out.append('\n');
        }
        return out.toString();
    }

    /** Liest die Textform; Probleme werden gemeldet, lesbare Zeilen trotzdem übernommen. */
    public static Parsed parse(String text) {
        Map<String, RestEndpoint> endpoints = new LinkedHashMap<>();
        List<String> problems = new ArrayList<>();
        String[] lines = text == null ? new String[0] : text.split("\\R", -1);
        for (int n = 0; n < lines.length; n++) {
            String line = lines[n].strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            int eq = line.indexOf('=');
            if (eq < 0) {
                problems.add(tr("Zeile %d: erwartet name = pfad, z. B. fonds = /funds", n + 1));
                continue;
            }
            String name = line.substring(0, eq).strip();
            String rest = line.substring(eq + 1).strip();
            String rows = null;
            int bar = rest.lastIndexOf(ROWS.strip());
            if (bar >= 0 && (bar == 0 || Character.isWhitespace(rest.charAt(bar - 1)))) {
                rows = rest.substring(bar + 1).strip();
                rest = rest.substring(0, bar).strip();
            }
            if (name.isEmpty()) {
                problems.add(tr("Zeile %d: Name des Endpunkts fehlt", n + 1));
                continue;
            }
            if (endpoints.containsKey(name)) {
                problems.add(tr("Zeile %d: Endpunkt '%s' ist doppelt vorhanden", n + 1, name));
            }
            endpoints.put(name, new RestEndpoint(rest.isEmpty() ? null : rest, rows == null || rows.isEmpty() ? null
                    : rows));
        }
        return new Parsed(endpoints, problems);
    }
}
