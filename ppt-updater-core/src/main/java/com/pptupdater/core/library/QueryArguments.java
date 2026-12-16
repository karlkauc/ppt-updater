package com.pptupdater.core.library;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.ParameterType;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ordnet den Parametern einer Bibliotheks-Abfrage Werte zu ({@code arguments} eines Bindings).
 *
 * <p>Je Bibliotheks-Parameter gilt der erste Treffer:
 * <ol>
 *   <li>Eintrag in {@code arguments}: {@code ":name"} = Wert des Präsentationsparameters {@code name}, sonst ein fester
 *       Wert im Typ des Bibliotheks-Parameters (z. B. {@code "5"}, {@code "monatsende(-1)"})</li>
 *   <li>gleichnamiger Präsentationsparameter</li>
 *   <li>Standardwert aus {@code @param … = wert}</li>
 * </ol>
 */
public final class QueryArguments {

    private QueryArguments() {
    }

    /** true, wenn der Eintrag auf einen Präsentationsparameter verweist ({@code ":name"}). */
    public static boolean isReference(String argument) {
        return argument != null && argument.strip().startsWith(":");
    }

    /** Name des Präsentationsparameters eines Verweises {@code ":name"}. */
    public static String referenceName(String argument) {
        return argument.strip().substring(1).strip();
    }

    /**
     * Die Parameter, mit denen die Bibliotheks-Abfrage läuft.
     *
     * @param query     Bibliotheks-Abfrage
     * @param arguments Zuordnung aus dem Binding (darf leer sein)
     * @param base      Laufparameter (bei vervielfältigten Folien inkl. der Spalten der Zeile)
     * @param today     Bezugstag für relative Datumsangaben
     * @throws IllegalArgumentException wenn ein Parameter keinen Wert hat oder ein fester Wert nicht passt
     */
    public static Map<String, Object> resolve(LibraryQuery query, Map<String, String> arguments,
                                              Map<String, Object> base, LocalDate today) {
        Map<String, Object> resolved = new LinkedHashMap<>();
        List<String> problems = new ArrayList<>();
        for (LibraryParameter p : query.parameters()) {
            String argument = arguments.get(p.name());
            try {
                if (argument != null && isReference(argument)) {
                    String name = referenceName(argument);
                    if (base.containsKey(name)) {
                        resolved.put(p.name(), base.get(name));
                    } else {
                        problems.add(tr("Kein Wert für Parameter :%s (zugeordnet zu :%s der Bibliotheks-Abfrage)",
                                name, p.name()));
                    }
                } else if (argument != null) {
                    resolved.put(p.name(), p.type().parse(argument, today));
                } else if (base.containsKey(p.name())) {
                    resolved.put(p.name(), base.get(p.name()));
                } else if (p.defaultValue() != null) {
                    resolved.put(p.name(), p.type().parse(p.defaultValue(), today));
                } else {
                    problems.add(tr("Parameter :%s der Bibliotheks-Abfrage hat keinen Wert", p.name()));
                }
            } catch (IllegalArgumentException e) {
                problems.add(tr("Parameter :%s der Bibliotheks-Abfrage: %s", p.name(), e.getMessage()));
            }
        }
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException(String.join("; ", problems));
        }
        return resolved;
    }

    /**
     * Prüft eine Zuordnung gegen die Parameter der Präsentation.
     *
     * @param query       Bibliotheks-Abfrage
     * @param arguments   Zuordnung aus dem Binding
     * @param parameters  Parameter der Präsentation
     * @param rowColumns  true, wenn zur Laufzeit weitere Werte dazukommen (Spalten vervielfältigter Folien); dann
     *                    werden unbekannte Namen nicht bemängelt
     * @return Probleme; leer = in Ordnung
     */
    public static List<String> check(LibraryQuery query, Map<String, String> arguments,
                                     Map<String, ParameterType> parameters, boolean rowColumns) {
        List<String> problems = new ArrayList<>();
        for (String name : arguments.keySet()) {
            if (query.parameter(name).isEmpty()) {
                problems.add(tr("'arguments': '%s' ist kein Parameter der Bibliotheks-Abfrage; vorhanden: %s", name,
                        query.parameters().stream().map(LibraryParameter::name).toList()));
            }
        }
        for (LibraryParameter p : query.parameters()) {
            String argument = arguments.get(p.name());
            if (argument != null && isReference(argument)) {
                String name = referenceName(argument);
                ParameterType type = parameters.get(name);
                if (type == null) {
                    if (!rowColumns) {
                        problems.add(tr("'arguments.%s': ':%s' ist kein definierter Parameter", p.name(), name));
                    }
                } else if (type != p.type()) {
                    problems.add(tr("'arguments.%s': Parameter '%s' hat den Typ %s, die Bibliotheks-Abfrage erwartet %s",
                            p.name(), name, LibraryQueryParser.json(type), LibraryQueryParser.json(p.type())));
                }
            } else if (argument != null) {
                if (argument.isBlank()) {
                    problems.add(tr("'arguments.%s' ist leer", p.name()));
                    continue;
                }
                try {
                    p.type().parse(argument);
                } catch (IllegalArgumentException e) {
                    problems.add(tr("'arguments.%s': %s", p.name(), e.getMessage()));
                }
            } else if (parameters.containsKey(p.name())) {
                ParameterType type = parameters.get(p.name());
                if (type != p.type()) {
                    problems.add(tr("Parameter '%s' hat den Typ %s, die Bibliotheks-Abfrage erwartet %s",
                            p.name(), LibraryQueryParser.json(type), LibraryQueryParser.json(p.type())));
                }
            } else if (p.defaultValue() == null && !rowColumns) {
                problems.add(tr("Parameter :%s der Bibliotheks-Abfrage hat keinen Wert: in 'arguments' zuordnen "
                        + "oder einen gleichnamigen Parameter definieren", p.name()));
            }
        }
        return problems;
    }
}
