package com.pptupdater.ui;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.config.ChartMapping;
import com.pptupdater.core.config.CheckConfig;
import com.pptupdater.core.config.ParameterType;
import com.pptupdater.core.config.PresentationConfig;
import com.pptupdater.core.config.SeriesConfig;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/** Editable working copy of a presentation for the editor. */
final class PresentationModel {

    /** A run parameter (name, type, suggested value). */
    static final class Parameter {
        String name;
        ParameterType type;
        String defaultValue;

        Parameter(String name, ParameterType type) {
            this(name, type, null);
        }

        Parameter(String name, ParameterType type, String defaultValue) {
            this.name = name;
            this.type = type;
            this.defaultValue = defaultValue;
        }
    }

    /** A binding; columns and series as a list (one per line in the editor). */
    static final class Binding {
        String shape;
        BindingType type;
        String source;
        String query;
        String category;
        List<String> series = new ArrayList<>();
        List<String> columns = new ArrayList<>();
        Integer headerRows;
        boolean manual;
        List<String> rules = new ArrayList<>();
        String seriesColumn;
        String valueColumn;
        String queryFile;
        /** Query from the query library; takes precedence over {@code query} and {@code queryFile}. */
        String libraryQuery;
        /** Mapping of the parameters of the library query (name → ":parameter" or fixed value). */
        java.util.Map<String, String> arguments = new java.util.LinkedHashMap<>();
        /** Colors per series or category, one line "name = color" per entry. */
        List<String> seriesColors = new ArrayList<>();
        List<String> categoryColors = new ArrayList<>();
        /** Slide mode (slide bindings only); {@code null} = remove. */
        com.pptupdater.core.config.SlideMode mode;
        /** Target of a text binding; {@code null} = shape. */
        com.pptupdater.core.config.TextTarget target;
        com.pptupdater.core.config.TextRows rows;
        /** Links as lines "placeholder = column". */
        List<String> links = new ArrayList<>();
        String link;
        String sizeColumn;
        Double sizeMax;
        com.pptupdater.core.config.SizeConfig.Direction sizeDirection;
        String altText;
        boolean dynamicColumns;
        List<String> mergeColumns = new ArrayList<>();
        Integer footerRows;
        Integer rowsPerSlide;
        String bubbleSize;
        String categoryGroup;
        /** Kind of scaling; {@code null} = as in the template. */
        com.pptupdater.core.config.AxisScale axisScale;
        Double axisMin;
        Double axisMax;
        Double axisMajorUnit;
        String axisFormat;
        /** Padding for scaling from the data as a fraction (0.1 = 10 %); {@code null} = default. */
        Double axisPadding;
        com.pptupdater.core.config.AxisPadding axisPaddingOf;
        boolean axisIncludeZero;
        com.pptupdater.core.config.DataLabels dataLabels;
        String numberFormat;

        static Binding of(BindingConfig b) {
            Binding m = new Binding();
            m.shape = b.shape();
            m.type = b.type();
            m.source = b.source();
            m.query = b.query();
            if (b.mapping() != null) {
                m.category = b.mapping().category();
                m.series = new ArrayList<>(b.mapping().series());
                m.seriesColumn = b.mapping().seriesColumn();
                m.valueColumn = b.mapping().valueColumn();
                m.bubbleSize = b.mapping().size();
                m.categoryGroup = b.mapping().categoryGroup();
            }
            if (b.axis() != null) {
                m.axisScale = b.axis().effectiveScale();
                m.axisPadding = b.axis().padding();
                m.axisPaddingOf = b.axis().paddingOf();
                m.axisIncludeZero = b.axis().includeZero();
                m.axisMin = b.axis().min();
                m.axisMax = b.axis().max();
                m.axisMajorUnit = b.axis().majorUnit();
                m.axisFormat = b.axis().format();
            }
            m.dataLabels = b.dataLabels();
            m.numberFormat = b.numberFormat();
            m.rules = new ArrayList<>(b.rules());
            m.seriesColors = colorLines(b.seriesColors());
            m.categoryColors = colorLines(b.categoryColors());
            m.queryFile = b.queryFile();
            m.libraryQuery = b.libraryQuery();
            m.arguments = new java.util.LinkedHashMap<>(b.arguments());
            m.columns = new ArrayList<>(b.columns());
            m.headerRows = b.headerRows();
            m.manual = b.manual();
            m.mode = b.mode();
            m.target = b.target();
            m.rows = b.rows();
            m.links = colorLines(b.links());
            m.link = b.link();
            if (b.size() != null) {
                m.sizeColumn = b.size().column();
                m.sizeMax = b.size().max();
                m.sizeDirection = b.size().direction();
            }
            m.altText = b.altText();
            m.dynamicColumns = b.dynamicColumns();
            m.mergeColumns = new ArrayList<>(b.mergeColumns());
            m.footerRows = b.footerRows();
            m.rowsPerSlide = b.rowsPerSlide();
            return m;
        }

        BindingConfig toConfig() {
            boolean chart = type == BindingType.CHART;
            boolean table = type == BindingType.TABLE;
            // mapping only for charts, and only if something was entered (otherwise the check reports "missing")
            ChartMapping mapping = chart && (blank(category) != null || !clean(series).isEmpty()
                    || blank(seriesColumn) != null || blank(valueColumn) != null)
                    ? new ChartMapping(blank(category), clean(series), blank(seriesColumn), blank(valueColumn),
                    blank(bubbleSize), blank(categoryGroup)) : null;
            boolean library = blank(libraryQuery) != null;
            return new BindingConfig(blank(shape), type, blank(source),
                    library || blank(queryFile) != null ? null : blank(query), mapping,
                    table ? clean(columns) : List.of(), table ? headerRows : null, manual,
                    table || type == BindingType.TEXT || type == BindingType.SHAPE ? clean(rules) : List.of(),
                    library ? null : blank(queryFile), chart ? colorMap(seriesColors) : null,
                    chart ? colorMap(categoryColors) : null,
                    type == BindingType.SLIDE && mode != com.pptupdater.core.config.SlideMode.REMOVE ? mode : null,
                    type == BindingType.TEXT && target != com.pptupdater.core.config.TextTarget.SHAPE ? target : null,
                    type == BindingType.TEXT && rows == com.pptupdater.core.config.TextRows.PARAGRAPHS ? rows : null,
                    type == BindingType.TEXT ? colorMap(links) : null,
                    type == BindingType.SHAPE ? blank(link) : null,
                    type == BindingType.SHAPE && blank(sizeColumn) != null
                            ? new com.pptupdater.core.config.SizeConfig(blank(sizeColumn), sizeMax,
                            sizeDirection == com.pptupdater.core.config.SizeConfig.Direction.HEIGHT ? sizeDirection
                                    : null) : null,
                    blank(altText),
                    table && dynamicColumns,
                    table ? clean(mergeColumns) : null,
                    table && footerRows != null && footerRows > 0 ? footerRows : null,
                    chart ? axisConfig() : null,
                    chart ? dataLabels : null,
                    chart ? blank(numberFormat) : null,
                    table && rowsPerSlide != null && rowsPerSlide > 0 ? rowsPerSlide : null,
                    library ? blank(libraryQuery) : null, library ? cleanArguments(arguments) : null);
        }

        /** Axis according to the selected scaling; values that do not fit it are dropped. */
        private com.pptupdater.core.config.AxisConfig axisConfig() {
            String format = blank(axisFormat);
            var scale = axisScale == null ? com.pptupdater.core.config.AxisScale.TEMPLATE : axisScale;
            return switch (scale) {
                case TEMPLATE -> format == null ? null
                        : new com.pptupdater.core.config.AxisConfig(null, null, null, format);
                // save fixed values without "scale", as before
                case FIXED -> axisMin != null || axisMax != null || axisMajorUnit != null
                        ? new com.pptupdater.core.config.AxisConfig(axisMin, axisMax, axisMajorUnit, format)
                        : new com.pptupdater.core.config.AxisConfig(scale, null, null, null, format, null, null,
                        false);
                case AUTO -> new com.pptupdater.core.config.AxisConfig(scale, null, null, null, format, null, null,
                        false);
                case DATA -> new com.pptupdater.core.config.AxisConfig(scale, axisMin, axisMax, axisMajorUnit,
                        format, axisPadding,
                        axisPaddingOf == com.pptupdater.core.config.AxisPadding.VALUE ? axisPaddingOf : null,
                        axisIncludeZero);
            };
        }

        Binding copy() {
            return of(toConfig());
        }
    }

    /** Number without superfluous decimals (e.g. 100 instead of 100.0). */
    static String number(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }

    /** Mapping as lines "name = color". */
    static List<String> colorLines(java.util.Map<String, String> map) {
        List<String> lines = new ArrayList<>();
        map.forEach((name, color) -> lines.add(name + " = " + color));
        return lines;
    }

    /** Lines "name = color" as a mapping; lines without "=" or with an empty part are skipped. */
    static java.util.Map<String, String> colorMap(List<String> lines) {
        java.util.Map<String, String> map = new java.util.LinkedHashMap<>();
        for (String line : lines) {
            int eq = line == null ? -1 : line.lastIndexOf('=');
            if (eq > 0) {
                String name = line.substring(0, eq).strip();
                String color = line.substring(eq + 1).strip();
                if (!name.isEmpty() && !color.isEmpty()) {
                    map.put(name, color);
                }
            }
        }
        return map;
    }

    /** Mapping without empty entries (empty = parameter of the same name or default value). */
    static java.util.Map<String, String> cleanArguments(java.util.Map<String, String> arguments) {
        java.util.Map<String, String> clean = new java.util.LinkedHashMap<>();
        arguments.forEach((name, value) -> {
            if (blank(name) != null && blank(value) != null) {
                clean.put(name.strip(), value.strip());
            }
        });
        return clean;
    }

    /** A check; query files are only kept, not edited. */
    static final class Check {
        String name;
        String source;
        String query;
        String queryFile;
        String libraryQuery;
        java.util.Map<String, String> arguments = new java.util.LinkedHashMap<>();
        boolean blocking;

        static Check of(CheckConfig c) {
            Check m = new Check();
            m.name = c.name();
            m.source = c.source();
            m.query = c.query();
            m.queryFile = c.queryFile();
            m.libraryQuery = c.libraryQuery();
            m.arguments = new java.util.LinkedHashMap<>(c.arguments());
            m.blocking = c.blocking();
            return m;
        }

        CheckConfig toConfig() {
            boolean library = blank(libraryQuery) != null;
            return new CheckConfig(blank(name), blank(source),
                    library || blank(queryFile) != null ? null : blank(query), library ? null : blank(queryFile),
                    blocking, library ? blank(libraryQuery) : null, library ? cleanArguments(arguments) : null);
        }
    }

    String name;
    String template;
    String output;
    /** Locale for formats, e.g. {@code en-GB}; {@code null} = German (Germany). */
    String locale;
    /** Series run (F20); {@code null} = none. */
    SeriesConfig series;
    final ObservableList<Parameter> parameters = FXCollections.observableArrayList();
    final ObservableList<Binding> bindings = FXCollections.observableArrayList();
    final ObservableList<Check> checks = FXCollections.observableArrayList();
    /** Appended slides from other files. */
    final ObservableList<com.pptupdater.core.config.AppendConfig> append = FXCollections.observableArrayList();
    /** Document properties; custom ones as lines "name = value". */
    String title;
    String subject;
    String author;
    String keywords;
    String category;
    String status;
    List<String> customProperties = new ArrayList<>();
    boolean markFinal;
    String passwordEnv;
    /** Own corporate colors (in addition to the central colors.json); {@code null} = none. */
    com.pptupdater.core.config.ColorConfig colors;

    static PresentationModel of(PresentationConfig c) {
        PresentationModel m = new PresentationModel();
        m.name = c.name();
        m.template = c.template();
        m.output = c.output();
        m.locale = c.locale();
        m.series = c.series();
        c.parameters().forEach((k, v) -> m.parameters.add(new Parameter(k, v, c.defaults().get(k))));
        c.bindings().forEach(b -> m.bindings.add(Binding.of(b)));
        c.checks().forEach(k -> m.checks.add(Check.of(k)));
        m.append.addAll(c.append());
        if (c.properties() != null) {
            m.title = c.properties().title();
            m.subject = c.properties().subject();
            m.author = c.properties().author();
            m.keywords = c.properties().keywords();
            m.category = c.properties().category();
            m.status = c.properties().status();
            m.customProperties = colorLines(c.properties().custom());
        }
        m.markFinal = c.markFinal();
        m.colors = c.colors();
        m.passwordEnv = c.protection() == null ? null : c.protection().passwordEnv();
        return m;
    }

    PresentationConfig toConfig() {
        Map<String, ParameterType> params = new LinkedHashMap<>();
        Map<String, String> defaults = new LinkedHashMap<>();
        for (Parameter p : parameters) {
            if (blank(p.name) != null) {
                params.put(p.name.strip(), p.type);
                if (blank(p.defaultValue) != null) {
                    defaults.put(p.name.strip(), blank(p.defaultValue));
                }
            }
        }
        return new PresentationConfig(blank(name), blank(template), blank(output), params,
                bindings.stream().map(Binding::toConfig).toList(), series, blank(locale),
                checks.stream().map(Check::toConfig).toList(),
                append.stream().filter(a -> blank(a.file()) != null).toList(), properties(), markFinal,
                blank(passwordEnv) == null ? null : new com.pptupdater.core.config.ProtectionConfig(blank(passwordEnv)),
                colors == null || colors.isEmpty() ? null : colors, defaults);
    }

    /** Document properties; {@code null} if nothing was entered. */
    private com.pptupdater.core.config.DocumentProperties properties() {
        var custom = colorMap(customProperties);
        if (blank(title) == null && blank(subject) == null && blank(author) == null && blank(keywords) == null
                && blank(category) == null && blank(status) == null && custom.isEmpty()) {
            return null;
        }
        return new com.pptupdater.core.config.DocumentProperties(blank(title), blank(subject), blank(author),
                blank(keywords), blank(category), blank(status), custom);
    }

    static String blank(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    /** Remove empty lines, trim whitespace. */
    static List<String> clean(List<String> lines) {
        return lines.stream().map(String::strip).filter(s -> !s.isEmpty()).toList();
    }

    /** Text with one entry per line as a list. */
    static List<String> lines(String text) {
        return text == null ? List.of() : clean(Arrays.asList(text.split("\\R")));
    }
}
