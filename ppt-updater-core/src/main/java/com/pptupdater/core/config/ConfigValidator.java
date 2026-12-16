package com.pptupdater.core.config;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.sql.NamedParameterSql;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Prüft die Konfiguration auf inhaltliche Fehler. Sammelt alle Probleme, statt beim
 * ersten abzubrechen, damit der Power-User alles auf einmal korrigieren kann.
 */
public final class ConfigValidator {

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([^{}]+)}");
    private static final Pattern ENV_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    /** Prüft die Datenquellen-Datei. Leere Liste = gültig. */
    public List<String> validate(DataSourcesConfig dataSources) {
        List<String> problems = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        int index = 0;
        for (DataSourceConfig ds : dataSources.datasources()) {
            index++;
            String where = isBlank(ds.id()) ? tr("Datenquelle #%d", index) : tr("Datenquelle '%s'", ds.id());
            if (isBlank(ds.id())) {
                problems.add(where + ": " + tr("'id' fehlt"));
            } else if (!ids.add(ds.id())) {
                problems.add(where + ": " + tr("ID ist doppelt vergeben"));
            }
            switch (ds.effectiveType()) {
                case JDBC -> validateJdbc(ds, where, problems);
                case INLINE -> validateInline(ds, where, problems);
                case EXCEL, CSV -> validateFile(ds, where, problems);
                case REST -> validateRest(ds, where, problems);
            }
            if (ds.rest() != null && ds.effectiveType() != SourceType.REST) {
                problems.add(where + ": " + tr("'%s' gilt nur für den Typ '%s'", "rest", "rest"));
            }
            if (ds.passwordEnv() != null && !ENV_NAME.matcher(ds.passwordEnv()).matches()) {
                problems.add(where + ": " + tr("'passwordEnv' ist kein gültiger Name einer Umgebungsvariable"));
            }
            if (ds.queryTimeoutSeconds() != null && ds.queryTimeoutSeconds() <= 0) {
                problems.add(where + ": " + tr("'queryTimeoutSeconds' muss größer als 0 sein"));
            }
            if (ds.maxConnections() != null && (ds.maxConnections() < 1 || ds.maxConnections() > 64)) {
                problems.add(where + ": " + tr("'maxConnections' muss zwischen 1 und 64 liegen"));
            }
            if (ds.maxRows() != null && ds.maxRows() <= 0) {
                problems.add(where + ": " + tr("'maxRows' muss größer als 0 sein"));
            }
        }
        return problems;
    }

    private static void validateJdbc(DataSourceConfig ds, String where, List<String> problems) {
        if (isBlank(ds.jdbcUrl())) {
            problems.add(where + ": " + tr("'jdbcUrl' fehlt"));
        } else if (!ds.jdbcUrl().startsWith("jdbc:")) {
            problems.add(where + ": " + tr("'jdbcUrl' muss mit 'jdbc:' beginnen"));
        } else {
            JdbcUrls.check(ds.jdbcUrl()).ifPresent(p -> problems.add(where + ": " + p));
        }
        if (!ds.tables().isEmpty()) {
            problems.add(where + ": " + tr("'%s' gilt nur für den Typ '%s'", "tables", "inline"));
        }
        if (ds.file() != null) {
            problems.add(where + ": " + tr("'%s' gilt nur für den Typ '%s'", "file", "excel/csv"));
        }
    }

    private static final java.util.Set<String> EXCEL_EXTENSIONS = java.util.Set.of("xlsx", "xlsm", "xls");

    private static void validateFile(DataSourceConfig ds, String where, List<String> problems) {
        if (ds.jdbcUrl() != null) {
            problems.add(where + ": " + tr("'%s' gilt nur für den Typ '%s'", "jdbcUrl", "jdbc"));
        }
        if (!ds.tables().isEmpty()) {
            problems.add(where + ": " + tr("'%s' gilt nur für den Typ '%s'", "tables", "inline"));
        }
        FileSource f = ds.file();
        if (f == null || isBlank(f.path())) {
            problems.add(where + ": " + tr("'file.path' fehlt"));
            return;
        }
        if (f.path().contains("://")) {
            problems.add(where + ": " + tr("'file.path' muss ein Dateipfad sein, keine Adresse"));
        }
        String name = f.path().toLowerCase(java.util.Locale.ROOT);
        String extension = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1) : "";
        if (ds.effectiveType() == SourceType.EXCEL) {
            if (!EXCEL_EXTENSIONS.contains(extension)) {
                problems.add(where + ": " + tr("Excel-Datei muss auf .xlsx, .xlsm oder .xls enden"));
            }
            for (String csvOnly : csvOptions(f)) {
                problems.add(where + ": " + tr("'%s' gilt nur für den Typ '%s'", "file." + csvOnly, "csv"));
            }
            return;
        }
        if (f.delimiter() != null) {
            String d = f.delimiter();
            if (!(d.length() == 1 || d.equals("\\t") || d.equalsIgnoreCase("tab"))) {
                problems.add(where + ": " + tr("'file.delimiter' muss genau ein Zeichen sein (oder \\t für Tabulator)"));
            }
        }
        if (f.charset() != null) {
            try {
                java.nio.charset.Charset.forName(f.charset().strip());
            } catch (IllegalArgumentException e) {
                problems.add(where + ": " + tr("Unbekannter Zeichensatz: %s", f.charset()));
            }
        }
    }

    /** Namen von Adressparametern, die auf Zugangsdaten hindeuten. */
    private static final Pattern SECRET_QUERY = Pattern.compile(
            "[?&](password|passwd|pwd|secret|token|access_token|apikey|api_key|api-key|key)=", Pattern.CASE_INSENSITIVE);

    private static void validateRest(DataSourceConfig ds, String where, List<String> problems) {
        if (ds.jdbcUrl() != null) {
            problems.add(where + ": " + tr("'%s' gilt nur für den Typ '%s'", "jdbcUrl", "jdbc"));
        }
        if (!ds.tables().isEmpty()) {
            problems.add(where + ": " + tr("'%s' gilt nur für den Typ '%s'", "tables", "inline"));
        }
        if (ds.file() != null) {
            problems.add(where + ": " + tr("'%s' gilt nur für den Typ '%s'", "file", "excel/csv"));
        }
        RestSource r = ds.rest();
        if (r == null || isBlank(r.baseUrl())) {
            problems.add(where + ": " + tr("'rest.baseUrl' fehlt"));
            return;
        }
        java.net.URI uri;
        try {
            uri = new java.net.URI(r.baseUrl());
        } catch (java.net.URISyntaxException e) {
            problems.add(where + ": " + tr("'rest.baseUrl' ist keine gültige Adresse: %s", r.baseUrl()));
            return;
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(java.util.Locale.ROOT);
        if (!scheme.equals("https") && !scheme.equals("http") || uri.getHost() == null) {
            problems.add(where + ": " + tr("'rest.baseUrl' muss mit http:// oder https:// beginnen"));
            return;
        }
        if (uri.getUserInfo() != null || SECRET_QUERY.matcher(r.baseUrl()).find()) {
            problems.add(where + ": " + tr("Zugangsdaten nicht in die Adresse schreiben, sondern über 'auth' und den"
                    + " Passwortspeicher bzw. 'passwordEnv' angeben"));
        }
        boolean local = java.util.Set.of("localhost", "127.0.0.1", "[::1]", "::1").contains(
                uri.getHost().toLowerCase(java.util.Locale.ROOT));
        if (r.effectiveAuth() != RestSource.Auth.NONE && scheme.equals("http") && !local) {
            problems.add(where + ": " + tr("Anmeldung nur über https (Passwort bzw. Token würde unverschlüsselt"
                    + " gesendet)"));
        }
        if (r.effectiveAuth() == RestSource.Auth.HEADER
                && (isBlank(r.authHeader()) || !r.authHeader().matches("[A-Za-z0-9-]+"))) {
            problems.add(where + ": " + tr("'rest.authHeader' fehlt oder ist kein gültiger Name einer Kopfzeile"));
        }
        if (r.effectiveAuth() != RestSource.Auth.HEADER && r.authHeader() != null) {
            problems.add(where + ": " + tr("'rest.authHeader' gilt nur für 'auth': 'header'"));
        }
        try {
            r.proxyAddress();
        } catch (IllegalArgumentException e) {
            problems.add(where + ": " + e.getMessage());
        }
        if (r.endpoints().isEmpty()) {
            problems.add(where + ": " + tr("'rest.endpoints' fehlt (mindestens ein Endpunkt)"));
        }
        Set<String> names = new HashSet<>();
        for (var e : r.endpoints().entrySet()) {
            String endpoint = tr("Endpunkt '%s'", e.getKey());
            if (!names.add(com.pptupdater.core.data.H2TableWriter.identifier(e.getKey(), "TABELLE"))) {
                problems.add(where + ", " + endpoint + ": " + tr("Name ist (ohne Groß-/Kleinschreibung und"
                        + " Sonderzeichen) doppelt vergeben"));
            }
            String path = e.getValue() == null ? null : e.getValue().path();
            if (path != null && path.contains("://")) {
                problems.add(where + ", " + endpoint + ": " + tr("'path' ist relativ zu 'rest.baseUrl' anzugeben"));
            }
            if (path != null && SECRET_QUERY.matcher(path).find()) {
                problems.add(where + ", " + endpoint + ": " + tr("Zugangsdaten nicht in die Adresse schreiben, sondern"
                        + " über 'auth' und den Passwortspeicher bzw. 'passwordEnv' angeben"));
            }
        }
    }

    private static List<String> csvOptions(FileSource f) {
        List<String> set = new ArrayList<>();
        if (f.delimiter() != null) {
            set.add("delimiter");
        }
        if (f.charset() != null) {
            set.add("charset");
        }
        if (f.decimalComma() != null) {
            set.add("decimalComma");
        }
        if (f.table() != null) {
            set.add("table");
        }
        return set;
    }

    private static void validateInline(DataSourceConfig ds, String where, List<String> problems) {
        if (ds.jdbcUrl() != null) {
            problems.add(where + ": " + tr("'%s' gilt nur für den Typ '%s'", "jdbcUrl", "jdbc"));
        }
        if (ds.file() != null) {
            problems.add(where + ": " + tr("'%s' gilt nur für den Typ '%s'", "file", "excel/csv"));
        }
        if (ds.tables().isEmpty()) {
            problems.add(where + ": " + tr("'tables' fehlt (mindestens eine Tabelle mit festen Werten)"));
        }
        Set<String> names = new HashSet<>();
        for (var e : ds.tables().entrySet()) {
            String table = tr("Tabelle '%s'", e.getKey());
            if (!names.add(com.pptupdater.core.data.H2TableWriter.identifier(e.getKey(), "TABELLE"))) {
                problems.add(where + ", " + table + ": " + tr("Name ist (ohne Groß-/Kleinschreibung und Sonderzeichen)"
                        + " doppelt vergeben"));
            }
            InlineTable t = e.getValue();
            if (t == null || t.columns().isEmpty()) {
                problems.add(where + ", " + table + ": " + tr("'columns' fehlt"));
                continue;
            }
            for (int i = 0; i < t.rows().size(); i++) {
                int size = t.rows().get(i).size();
                if (size != t.columns().size()) {
                    problems.add(where + ", " + table + ": " + tr("Zeile %d hat %d Werte, erwartet %d", i + 1, size,
                            t.columns().size()));
                }
                for (Object value : t.rows().get(i)) {
                    if (value instanceof java.util.Map || value instanceof java.util.List) {
                        problems.add(where + ", " + table + ": " + tr("Zeile %d: Werte müssen Zahl, Text, true/false"
                                + " oder null sein", i + 1));
                        break;
                    }
                }
            }
        }
    }

    /**
     * Hinweise, die einen Lauf nicht verhindern: Tabellen- und Chart-Bindings, die Spalten nennen, die ihre
     * Bibliotheks-Abfrage in {@code @column} nicht beschreibt (nur, wenn sie Spalten beschreibt). Meist ein
     * Tippfehler oder eine veraltete Beschreibung; Groß-/Kleinschreibung zählt nicht.
     */
    public List<String> hints(PresentationConfig p, DataSourcesConfig dataSources) {
        List<String> hints = new ArrayList<>();
        int index = 0;
        for (BindingConfig b : p.bindings()) {
            index++;
            if (!b.hasLibraryQuery()) {
                continue;
            }
            var lookup = dataSources.library().find(b.libraryQuery());
            if (!lookup.found() || lookup.query().columns().isEmpty()) {
                continue;
            }
            Set<String> known = new HashSet<>();
            lookup.query().columns().forEach(c -> known.add(c.name().toLowerCase(java.util.Locale.ROOT)));
            Set<String> unknown = new java.util.LinkedHashSet<>();
            for (String column : usedColumns(b)) {
                if (!known.contains(column.toLowerCase(java.util.Locale.ROOT))) {
                    unknown.add(column);
                }
            }
            String where = "Binding " + (isBlank(b.shape()) ? "#" + index : "'" + b.shape() + "'");
            for (String column : unknown) {
                hints.add(where + ": " + tr("Spalte '%s' ist in der Bibliotheks-Abfrage '%s' nicht beschrieben "
                        + "(@column: %s)", column, lookup.query().ref(), String.join(", ", lookup.query().columns()
                        .stream().map(com.pptupdater.core.library.LibraryColumn::name).toList())));
            }
        }
        return hints;
    }

    /** Spalten, die ein Tabellen- oder Chart-Binding aus dem Ergebnis liest. */
    private static List<String> usedColumns(BindingConfig b) {
        List<String> used = new ArrayList<>();
        if (b.type() == BindingType.TABLE) {
            b.columns().stream().filter(c -> !isBlank(c)).map(c -> ColumnSpec.parse(c).column())
                    .filter(c -> !c.isEmpty()).forEach(used::add);
            b.mergeColumns().stream().filter(c -> !isBlank(c)).map(String::strip).forEach(used::add);
        } else if (b.type() == BindingType.CHART && b.mapping() != null) {
            ChartMapping m = b.mapping();
            if (!isBlank(m.category())) {
                used.add(ColumnSpec.parse(m.category()).column());
            }
            m.series().stream().filter(c -> !isBlank(c)).map(String::strip).forEach(used::add);
            for (String c : java.util.Arrays.asList(m.seriesColumn(), m.valueColumn(), m.size(), m.categoryGroup())) {
                if (!isBlank(c)) {
                    used.add(c.strip());
                }
            }
        }
        return used;
    }

    /** Prüft eine Präsentation gegen die verfügbaren Datenquellen. Leere Liste = gültig. */
    public List<String> validate(PresentationConfig p, DataSourcesConfig central) {
        List<String> problems = new ArrayList<>();
        // Farben der Präsentation ergänzen die zentralen; Bindings sehen beide
        ColorConfig colors = p.effectiveColors(central);
        DataSourcesConfig dataSources = central.withColors(colors);
        if (p.colors() != null) {
            p.colors().problems(colors).forEach(problem -> problems.add("'colors': " + problem));
        }
        if (isBlank(p.name())) {
            problems.add(tr("'name' fehlt"));
        }
        if (isBlank(p.template())) {
            problems.add(tr("'template' fehlt"));
        } else if (com.pptupdater.core.document.DocumentFormat.of(p.template()).isEmpty()) {
            problems.add(tr("'template' muss eine PowerPoint-, Excel- oder Word-Datei sein"
                    + " (.pptx, .potx, .xlsx, .xltx, .docx, .dotx)"));
        }
        validateParameters(p.parameters(), problems);
        validateDefaults(p, problems);
        validateOutput(p, problems);
        validateSeries(p, dataSources, problems);
        if (p.locale() != null && !p.locale().isBlank()) {
            java.util.Locale locale = java.util.Locale.forLanguageTag(p.locale().strip());
            if (locale.getLanguage().isEmpty() || locale.getCountry().isEmpty()) {
                problems.add(tr("'locale': '%s' ist keine Sprachkennung mit Land wie de-AT oder en-GB", p.locale()));
            }
        }

        Set<String> shapes = new HashSet<>();
        int index = 0;
        for (BindingConfig b : p.bindings()) {
            index++;
            String where = "Binding " + (isBlank(b.shape()) ? "#" + index : "'" + b.shape() + "'");
            if (isBlank(b.shape())) {
                problems.add(where + ": " + tr("'shape' fehlt"));
            } else if (!shapes.add((b.type() == BindingType.SLIDE ? "folie:" : "inhalt:") + b.shape())) {
                // ein Folien-Binding darf zusätzlich zum Inhalts-Binding auf demselben Shape liegen
                problems.add(where + ": " + tr("Shape ist mehrfach gebunden"));
            }
            if (b.type() == null) {
                problems.add(where + ": " + tr("'type' fehlt (text, table oder chart)"));
                continue;
            }
            validateFormat(b, where, p.format(), problems);
            // Mit vervielfältigten Folien sind die Spalten der Zeilen weitere Parameter; prüft dann der Lauf
            validateBinding(b, where, repeats(p) && b.effectiveMode() != SlideMode.REPEAT ? null : p.parameters(),
                    dataSources, problems);
        }
        if (p.format() != com.pptupdater.core.document.DocumentFormat.PPTX && !p.append().isEmpty()) {
            problems.add(tr("'append' gibt es nur für PowerPoint-Vorlagen"));
        }
        validateChecks(p, dataSources, problems);
        return problems;
    }

    /** Folien-Funktionen gibt es nur in PowerPoint. */
    private static void validateFormat(BindingConfig b, String where, com.pptupdater.core.document.DocumentFormat format,
                                       List<String> problems) {
        if (format == com.pptupdater.core.document.DocumentFormat.PPTX) {
            return;
        }
        if (b.type() == BindingType.SLIDE || b.type() == BindingType.SHAPE) {
            problems.add(where + ": " + tr("Binding-Typ '%s' gibt es für %s-Vorlagen nicht",
                    b.type().name().toLowerCase(java.util.Locale.ROOT), format.label()));
        }
        if (b.rowsPerSlide() != null) {
            problems.add(where + ": " + tr("'rowsPerSlide' gibt es nur für PowerPoint-Vorlagen"));
        }
        if (b.type() == BindingType.TEXT && b.effectiveTarget() == TextTarget.NOTES) {
            problems.add(where + ": " + tr("'target: notes' gibt es nur für PowerPoint-Vorlagen"));
        }
        if (format == com.pptupdater.core.document.DocumentFormat.DOCX && !b.links().isEmpty()) {
            problems.add(where + ": " + tr("'links' gibt es nur für PowerPoint- und Excel-Vorlagen"));
        }
        if (format == com.pptupdater.core.document.DocumentFormat.DOCX && b.dynamicColumns()) {
            problems.add(where + ": " + tr("'dynamicColumns' gibt es nur für PowerPoint- und Excel-Vorlagen"));
        }
        if (b.type() == BindingType.TEXT && format != com.pptupdater.core.document.DocumentFormat.PPTX
                && b.effectiveRows() == TextRows.PARAGRAPHS) {
            problems.add(where + ": " + tr("'rows: paragraphs' gibt es nur für PowerPoint-Vorlagen"));
        }
    }

    /** Lädt nichts nach, wirft aber eine {@link ConfigException}, wenn es Probleme gibt. */
    public void requireValid(LoadedPresentation p, DataSourcesConfig dataSources) throws ConfigException {
        List<String> problems = new ArrayList<>(validate(dataSources));
        problems.addAll(validate(p.config(), dataSources));
        validateQueryFiles(p, problems);
        if (!problems.isEmpty()) {
            throw new ConfigException(p.configFile().toString(), problems);
        }
    }

    private static void validateParameters(Map<String, ParameterType> parameters, List<String> problems) {
        parameters.forEach((name, type) -> {
            if (!IDENTIFIER.matcher(name).matches()) {
                problems.add(tr("Parameter '%s': Name darf nur Buchstaben, Ziffern und _ enthalten", name));
            }
            if (type == null) {
                problems.add(tr("Parameter '%s': Typ fehlt (date oder string)", name));
            }
        });
    }

    /** Vorschlagswerte: nur definierte Parameter, Wert muss zum Typ passen. */
    private static void validateDefaults(PresentationConfig p, List<String> problems) {
        p.defaults().forEach((name, value) -> {
            ParameterType type = p.parameters().get(name);
            if (type == null) {
                problems.add(tr("'defaults': Parameter '%s' ist nicht definiert", name));
            } else if (value != null && !value.isBlank()) {
                try {
                    type.parse(value);
                } catch (IllegalArgumentException e) {
                    problems.add(tr("'defaults': Parameter '%s': %s", name, e.getMessage()));
                }
            }
        });
    }

    private static void validateOutput(PresentationConfig p, List<String> problems) {
        if (isBlank(p.output())) {
            problems.add(tr("'output' fehlt"));
            return;
        }
        String extension = p.format().extension();
        if (!p.output().toLowerCase(java.util.Locale.ROOT).endsWith(extension)) {
            problems.add(tr("'output' muss auf %s enden", extension));
        }
        Matcher m = PLACEHOLDER.matcher(p.output());
        while (m.find()) {
            // {name} oder {name:format}
            String name = m.group(1).split(":", 2)[0].strip();
            if (!p.parameters().containsKey(name)) {
                problems.add(tr("'output': Platzhalter {%s} ist kein definierter Parameter", m.group(1)));
            }
        }
        if (p.template() != null && p.output().equals(p.template())) {
            problems.add(tr("'output' darf nicht die Vorlage sein"));
        }
    }

    private static void validateSeries(PresentationConfig p, DataSourcesConfig dataSources, List<String> problems) {
        SeriesConfig s = p.series();
        if (s == null) {
            return;
        }
        String where = tr("Serienlauf");
        if (isBlank(s.parameter())) {
            problems.add(where + ": " + tr("'parameter' fehlt"));
            return;
        }
        if (!p.parameters().containsKey(s.parameter())) {
            problems.add(where + ": " + tr("'%s' ist kein definierter Parameter", s.parameter()));
        }
        if (p.output() != null && !p.output().matches(".*\\{" + java.util.regex.Pattern.quote(s.parameter())
                + "(:[^}]*)?}.*")) {
            problems.add(where + ": " + tr("'output' muss {%s} enthalten, sonst überschreiben sich"
                    + " die Präsentationen der Serie", s.parameter()));
        }
        boolean hasValues = !s.values().isEmpty();
        if (hasValues == s.hasQuery()) {
            problems.add(where + ": " + tr("entweder 'values' oder 'source' und 'query' angeben"));
        }
        if (s.hasLibraryQuery()) {
            if (!isBlank(s.query()) || s.hasQueryFile()) {
                problems.add(where + ": " + tr("'libraryQuery' schließt 'query' und 'queryFile' aus"));
            }
            Map<String, ParameterType> others = new java.util.LinkedHashMap<>(p.parameters());
            others.remove(s.parameter());
            checkLibrary(s.libraryQuery(), s.source(), s.arguments(), where, others, dataSources, problems);
        } else if (!s.arguments().isEmpty()) {
            problems.add(where + ": " + tr("'arguments' gilt nur mit 'libraryQuery'"));
        }
        if (s.hasQuery() && !s.hasLibraryQuery()) {
            if (isBlank(s.source())) {
                problems.add(where + ": " + tr("'source' fehlt"));
            } else if (dataSources.find(s.source()).isEmpty()) {
                problems.add(where + ": " + tr("Datenquelle '%s' ist nicht definiert", s.source()));
            }
            if (s.hasQueryFile() && !isBlank(s.query())) {
                problems.add(where + ": " + tr("'query' oder 'queryFile' angeben, nicht beides"));
            } else if (!s.hasQueryFile()) {
                checkSeriesParameters(p, s.query(), problems);
            }
        }
    }

    private static void checkSeriesParameters(PresentationConfig p, String query, List<String> problems) {
        String where = tr("Serienlauf");
        String parameter = p.series().parameter();
        for (String name : NamedParameterSql.parse(query).parameterNames()) {
            if (name.equals(parameter)) {
                problems.add(where + ": " + tr("Abfrage darf den Serienparameter :%s nicht verwenden", name));
            } else if (!p.parameters().containsKey(name)) {
                problems.add(where + ": " + tr("Abfrage verwendet :%s, das ist kein definierter Parameter", name));
            }
        }
    }

    private static void validateBinding(BindingConfig b, String where, Map<String, ParameterType> parameters,
                                        DataSourcesConfig dataSources, List<String> problems) {
        String librarySource = null;
        if (b.hasLibraryQuery()) {
            if (!isBlank(b.query()) || b.hasQueryFile()) {
                problems.add(where + ": " + tr("'libraryQuery' schließt 'query' und 'queryFile' aus"));
            }
            librarySource = checkLibrary(b.libraryQuery(), b.source(), b.arguments(), where, parameters, dataSources,
                    problems);
        } else if (!b.arguments().isEmpty()) {
            problems.add(where + ": " + tr("'arguments' gilt nur mit 'libraryQuery'"));
        }
        boolean hasSource = !isBlank(b.source()) || librarySource != null;
        boolean hasQuery = b.hasQuery();

        if (b.type() == BindingType.TEXT || b.type() == BindingType.SHAPE) {
            if (hasSource != hasQuery) {
                problems.add(where + ": " + tr("'source' und 'query' nur gemeinsam angeben"
                        + " (oder beide weglassen für reine Parameter-Texte)"));
            }
        } else {
            if (!hasSource) {
                problems.add(where + ": " + tr("'source' fehlt"));
            }
            if (!hasQuery) {
                problems.add(where + ": " + tr("'query' fehlt"));
            }
        }
        if (!isBlank(b.source()) && !b.hasLibraryQuery() && dataSources.find(b.source()).isEmpty()) {
            problems.add(where + ": " + tr("Datenquelle '%s' ist nicht definiert", b.source()));
        }
        if (b.hasQueryFile() && !isBlank(b.query())) {
            problems.add(where + ": " + tr("'query' oder 'queryFile' angeben, nicht beides"));
        }
        if (!isBlank(b.query()) && parameters != null) {
            checkParameters(b.query(), where, parameters, problems);
        }

        if (b.type() == BindingType.CHART) {
            ChartMapping m = b.mapping();
            if (m == null) {
                problems.add(where + ": " + tr("'mapping' fehlt (category und series)"));
            } else {
                if (isBlank(m.category())) {
                    problems.add(where + ": " + tr("'mapping.category' fehlt"));
                }
                if (m.isLong()) {
                    if (!m.series().isEmpty()) {
                        problems.add(where + ": " + tr("'mapping.series' oder 'mapping.seriesColumn'/'valueColumn'"
                                + " angeben, nicht beides"));
                    }
                    if (isBlank(m.seriesColumn()) || isBlank(m.valueColumn())) {
                        problems.add(where + ": " + tr("'mapping.seriesColumn' und 'mapping.valueColumn' nur gemeinsam"
                                + " angeben"));
                    }
                } else if (m.series().isEmpty()) {
                    problems.add(where + ": " + tr("'mapping.series' braucht mindestens eine Spalte"));
                }
                if (m.series().stream().anyMatch(ConfigValidator::isBlank)) {
                    problems.add(where + ": " + tr("'mapping.series' enthält einen leeren Spaltennamen"));
                }
            }
        } else if (b.mapping() != null) {
            problems.add(where + ": " + tr("'mapping' gilt nur für Charts"));
        }

        if (b.type() == BindingType.TABLE) {
            if (b.effectiveHeaderRows() < 0) {
                problems.add(where + ": " + tr("'headerRows' darf nicht negativ sein"));
            }
            if (b.columns().stream().anyMatch(c -> isBlank(c) || ColumnSpec.parse(c).column().isEmpty())) {
                problems.add(where + ": " + tr("'columns' enthält einen leeren Spaltennamen"));
            }
            for (String rule : b.rules()) {
                try {
                    StyleRule.parse(rule).resolve(dataSources.colors());
                } catch (IllegalArgumentException e) {
                    problems.add(where + ": 'rules': " + e.getMessage());
                }
            }
        } else {
            if (!b.rules().isEmpty() && b.type() != BindingType.TEXT && b.type() != BindingType.SHAPE) {
                problems.add(where + ": " + tr("'rules' gilt nur für Tabellen, Texte und Formen"));
            }
            for (String rule : b.rules()) {
                if (b.type() != BindingType.TEXT && b.type() != BindingType.SHAPE) {
                    break;
                }
                try {
                    StyleRule.parse(rule).resolve(dataSources.colors());
                } catch (IllegalArgumentException e) {
                    problems.add(where + ": 'rules': " + e.getMessage());
                }
            }
            if (!b.columns().isEmpty()) {
                problems.add(where + ": " + tr("'columns' gilt nur für Tabellen"));
            }
            if (b.headerRows() != null) {
                problems.add(where + ": " + tr("'headerRows' gilt nur für Tabellen"));
            }
        }
        if ((b.rows() != null || !b.links().isEmpty()) && b.type() != BindingType.TEXT) {
            problems.add(where + ": " + tr("'rows' und 'links' gelten nur für Text-Bindings (text)"));
        }
        if ((b.size() != null || b.link() != null) && b.type() != BindingType.SHAPE) {
            problems.add(where + ": " + tr("'size' und 'link' gelten nur für Form-Bindings (shape)"));
        }
        if (b.type() == BindingType.SHAPE && b.rules().isEmpty() && b.size() == null && b.link() == null) {
            problems.add(where + ": " + tr("Form-Binding braucht 'rules', 'size' oder 'link'"));
        }
        if (b.size() != null && isBlank(b.size().column())) {
            problems.add(where + ": " + tr("'size.column' fehlt"));
        }
        if ((b.dynamicColumns() || !b.mergeColumns().isEmpty() || b.footerRows() != null)
                && b.type() != BindingType.TABLE) {
            problems.add(where + ": " + tr("'dynamicColumns', 'mergeColumns' und 'footerRows' gelten nur für Tabellen"));
        }
        if (b.rowsPerSlide() != null && b.type() != BindingType.TABLE) {
            problems.add(where + ": " + tr("'rowsPerSlide' gilt nur für Tabellen"));
        } else if (b.rowsPerSlide() != null && b.rowsPerSlide() < 1) {
            problems.add(where + ": " + tr("'rowsPerSlide' muss mindestens 1 sein"));
        }
        if (b.effectiveFooterRows() < 0) {
            problems.add(where + ": " + tr("'footerRows' darf nicht negativ sein"));
        }
        if ((b.axis() != null || b.dataLabels() != null || b.numberFormat() != null) && b.type() != BindingType.CHART) {
            problems.add(where + ": " + tr("'axis', 'dataLabels' und 'numberFormat' gelten nur für Charts"));
        }
        if (b.axis() != null && b.axis().min() != null && b.axis().max() != null && b.axis().min() >= b.axis().max()) {
            problems.add(where + ": " + tr("'axis': 'min' muss kleiner als 'max' sein"));
        }
        if (b.axis() != null && b.axis().majorUnit() != null && b.axis().majorUnit() <= 0) {
            problems.add(where + ": " + tr("'axis': 'majorUnit' muss größer als 0 sein"));
        }
        if (b.axis() != null) {
            AxisConfig axis = b.axis();
            AxisScale scale = axis.effectiveScale();
            if (axis.padding() != null && axis.padding() < 0) {
                problems.add(where + ": " + tr("'axis': 'padding' darf nicht negativ sein"));
            }
            if (scale != AxisScale.DATA && (axis.padding() != null || axis.paddingOf() != null
                    || axis.includeZero())) {
                problems.add(where + ": " + tr("'axis': 'padding', 'paddingOf' und 'includeZero' gelten nur für "
                        + "\"scale\": \"data\""));
            }
            if (scale == AxisScale.FIXED && axis.min() == null && axis.max() == null && axis.majorUnit() == null) {
                problems.add(where + ": " + tr("'axis': \"scale\": \"fixed\" braucht 'min', 'max' oder 'majorUnit'"));
            }
            if ((scale == AxisScale.AUTO || scale == AxisScale.TEMPLATE)
                    && (axis.min() != null || axis.max() != null || axis.majorUnit() != null)) {
                problems.add(where + ": " + tr("'axis': 'min', 'max' und 'majorUnit' gelten nicht für \"scale\": \"%s\"",
                        scale == AxisScale.AUTO ? "auto" : "template"));
            }
        }
        if (b.mode() != null && b.type() != BindingType.SLIDE) {
            problems.add(where + ": " + tr("'mode' gilt nur für Folien-Bindings (slide)"));
        }
        if (b.target() != null && b.type() != BindingType.TEXT) {
            problems.add(where + ": " + tr("'target' gilt nur für Text-Bindings (text)"));
        }
        if (b.type() != BindingType.CHART && (!b.seriesColors().isEmpty() || !b.categoryColors().isEmpty())) {
            problems.add(where + ": " + tr("'seriesColors' und 'categoryColors' gelten nur für Charts"));
        }
        for (var colors : List.of(Map.entry("seriesColors", b.seriesColors()),
                Map.entry("categoryColors", b.categoryColors()))) {
            for (String value : colors.getValue().values()) {
                try {
                    dataSources.colors().require(value);
                } catch (IllegalArgumentException e) {
                    problems.add(where + ": '" + colors.getKey() + "': " + e.getMessage());
                }
            }
        }
    }

    private static void validateChecks(PresentationConfig p, DataSourcesConfig dataSources, List<String> problems) {
        Set<String> names = new HashSet<>();
        int index = 0;
        if (p.protection() != null && isBlank(p.protection().passwordEnv())) {
            problems.add(tr("'protection': 'passwordEnv' fehlt (Umgebungsvariable mit dem Kennwort)"));
        }
        for (int i = 0; i < p.append().size(); i++) {
            AppendConfig a = p.append().get(i);
            String where = tr("Anhang #%d", i + 1);
            if (isBlank(a.file())) {
                problems.add(where + ": " + tr("'file' fehlt"));
            }
            if (!isBlank(a.slides()) && !a.slides().matches("\\s*\\d+(\\s*-\\s*\\d+)?(\\s*,\\s*\\d+(\\s*-\\s*\\d+)?)*\\s*")) {
                problems.add(where + ": " + tr("'slides' ungültig: %s (z. B. 1-3,5)", a.slides()));
            }
        }
        for (CheckConfig k : p.checks()) {
            index++;
            String where = isBlank(k.name()) ? tr("Prüfung #%d", index) : tr("Prüfung '%s'", k.name());
            if (isBlank(k.name())) {
                problems.add(where + ": " + tr("'name' fehlt"));
            } else if (!names.add(k.name())) {
                problems.add(where + ": " + tr("Name ist doppelt vergeben"));
            }
            if (k.libraryQuery() != null && !k.libraryQuery().isBlank()) {
                if (!isBlank(k.query()) || !isBlank(k.queryFile())) {
                    problems.add(where + ": " + tr("'libraryQuery' schließt 'query' und 'queryFile' aus"));
                }
                checkLibrary(k.libraryQuery(), k.source(), k.arguments(), where, p.parameters(), dataSources,
                        problems);
                continue;
            }
            if (!k.arguments().isEmpty()) {
                problems.add(where + ": " + tr("'arguments' gilt nur mit 'libraryQuery'"));
            }
            if (isBlank(k.source())) {
                problems.add(where + ": " + tr("'source' fehlt"));
            } else if (dataSources.find(k.source()).isEmpty()) {
                problems.add(where + ": " + tr("Datenquelle '%s' ist nicht definiert", k.source()));
            }
            boolean inline = !isBlank(k.query());
            boolean file = !isBlank(k.queryFile());
            if (inline == file) {
                problems.add(where + ": " + (inline ? tr("'query' oder 'queryFile' angeben, nicht beides")
                        : tr("'query' fehlt")));
            }
            if (inline) {
                checkParameters(k.query(), where, p.parameters(), problems);
            }
        }
    }

    /**
     * Prüft die Bibliotheks-Abfrage eines Bindings, einer Prüfung oder des Serienlaufs: vorhanden, fehlerfrei,
     * Datenquelle bekannt, alle Parameter zugeordnet.
     *
     * @param parameters Parameter der Präsentation; {@code null}, wenn zur Laufzeit Spalten vervielfältigter Folien
     *                   dazukommen (dann prüft der Lauf die Zuordnung)
     * @return wirksame Datenquelle; leer, wenn die Abfrage nicht gefunden wurde oder es keine Datenquelle gibt
     *         (schon gemeldet, Folgefehler unterdrücken)
     */
    private static String checkLibrary(String ref, String source, Map<String, String> arguments, String where,
                                       Map<String, ParameterType> parameters, DataSourcesConfig dataSources,
                                       List<String> problems) {
        var lookup = dataSources.library().find(ref);
        if (!lookup.found()) {
            lookup.problems().forEach(problem -> problems.add(where + ": " + problem));
            return "";
        }
        var query = lookup.query();
        String effective = isBlank(source) ? query.source() : source.strip();
        if (effective == null) {
            problems.add(where + ": " + tr("'source' fehlt (die Bibliotheks-Abfrage '%s' hat kein '@source')", ref));
        } else if (dataSources.find(effective).isEmpty()) {
            problems.add(where + ": " + (isBlank(source)
                    ? tr("Datenquelle '%s' (aus der Bibliotheks-Abfrage '%s') ist nicht definiert", effective, ref)
                    : tr("Datenquelle '%s' ist nicht definiert", effective)));
        }
        com.pptupdater.core.library.QueryArguments.check(query, arguments,
                        parameters == null ? Map.of() : parameters, parameters == null)
                .forEach(problem -> problems.add(where + ": " + problem));
        return effective == null ? "" : effective;
    }

    /** true, wenn ein Folien-Binding Folien je Zeile vervielfältigt (dann gibt es Zeilen-Parameter). */
    private static boolean repeats(PresentationConfig p) {
        return p.bindings().stream().anyMatch(b -> b.type() == BindingType.SLIDE
                && b.effectiveMode() == SlideMode.REPEAT);
    }

    private static void checkParameters(String query, String where, Map<String, ParameterType> parameters,
                                        List<String> problems) {
        for (String name : NamedParameterSql.parse(query).parameterNames()) {
            if (!parameters.containsKey(name)) {
                problems.add(where + ": " + tr("Abfrage verwendet :%s, das ist kein definierter Parameter", name));
            }
        }
    }

    /** Abfrage-Dateien: vorhanden und nur definierte Parameter. */
    private static void validateQueryFiles(LoadedPresentation p, List<String> problems) {
        List<BindingConfig> all = new ArrayList<>(p.config().bindings());
        p.config().checks().forEach(k -> all.add(k.asBinding()));
        for (BindingConfig b : all) {
            if (!b.hasQueryFile() || !isBlank(b.query())) {
                continue;
            }
            String where = "Binding '" + b.shape() + "'";
            try {
                String query = p.query(b);
                // Mit vervielfältigten Folien prüft der Lauf die Parameter; die Datei muss aber vorhanden sein
                if (!repeats(p.config()) || b.effectiveMode() == SlideMode.REPEAT) {
                    checkParameters(query, where, p.config().parameters(), problems);
                }
            } catch (ConfigException e) {
                problems.addAll(e.problems());
            }
        }
        SeriesConfig series = p.config().series();
        if (series != null && !isBlank(series.parameter()) && series.hasQueryFile() && isBlank(series.query())) {
            try {
                checkSeriesParameters(p.config(), p.seriesQuery(), problems);
            } catch (ConfigException e) {
                problems.addAll(e.problems());
            }
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
