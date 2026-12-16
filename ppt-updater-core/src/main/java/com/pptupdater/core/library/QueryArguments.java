package com.pptupdater.core.library;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.ParameterType;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Maps values to the parameters of a library query ({@code arguments} of a binding).
 *
 * <p>Per library parameter the first match applies:
 * <ol>
 *   <li>entry in {@code arguments}: {@code ":name"} = value of the presentation parameter {@code name}, otherwise a fixed
 *       value in the type of the library parameter (e.g. {@code "5"}, {@code "endOfMonth(-1)"})</li>
 *   <li>presentation parameter of the same name</li>
 *   <li>default value from {@code @param … = value}</li>
 * </ol>
 */
public final class QueryArguments {

    private QueryArguments() {
    }

    /** true if the entry refers to a presentation parameter ({@code ":name"}). */
    public static boolean isReference(String argument) {
        return argument != null && argument.strip().startsWith(":");
    }

    /** Name of the presentation parameter of a reference {@code ":name"}. */
    public static String referenceName(String argument) {
        return argument.strip().substring(1).strip();
    }

    /**
     * The parameters the library query runs with.
     *
     * @param query     library query
     * @param arguments mapping from the binding (may be empty)
     * @param base      run parameters (for repeated slides including the columns of the row)
     * @param today     reference day for relative dates
     * @throws IllegalArgumentException if a parameter has no value or a fixed value does not fit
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
     * Checks a mapping against the parameters of the presentation.
     *
     * @param query       library query
     * @param arguments   mapping from the binding
     * @param parameters  parameters of the presentation
     * @param rowColumns  true if more values are added at run time (columns of repeated slides); unknown names
     *                    are then not reported
     * @return problems; empty = fine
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
