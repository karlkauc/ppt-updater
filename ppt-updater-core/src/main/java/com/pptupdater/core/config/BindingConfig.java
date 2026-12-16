package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * Links a named shape of the template to a query.
 *
 * @param shape      name of the shape in the PowerPoint Selection Pane
 * @param type       text, table or chart
 * @param source     ID of the data source; empty for texts with parameters only
 * @param query      SQL query with parameters as {@code :name}
 * @param mapping    charts only: category and series columns
 * @param columns    tables only: columns in order, optionally with format ({@code "nav:#,##0.0"});
 *                   empty = all columns of the result
 * @param headerRows tables only: number of header rows of the template that are kept (default 1)
 * @param manual     maintained manually: the shape is never overwritten
 * @param rules      tables only: conditional formatting per cell, e.g. {@code "value_month < 0: color=C00000"}
 *                   (see {@link StyleRule})
 * @param queryFile  instead of {@code query}: file with the query, relative to the configuration (e.g. {@code sql/kpi.sql})
 * @param seriesColors   charts only: color per series name (color name from {@code colors.json} or RRGGBB); adds to
 *                       and overrides {@code series} from {@code colors.json}
 * @param categoryColors charts only: color per category (data points of charts with one series)
 * @param mode           slides only: {@code remove} (default), {@code hide}, {@code repeat} or {@code move}
 * @param target         texts only: {@code shape} (default) or {@code notes} (speaker notes of the slide)
 * @param rows           texts only: {@code first} (default) or {@code paragraphs} (one paragraph per row)
 * @param links          texts only: placeholder → column with the link address
 * @param link           shapes only: column with the address for a click on the shape
 * @param size           shapes only: width or height according to a value
 * @param altText        alternative text (accessibility) with placeholders, for all shapes of the binding
 * @param dynamicColumns tables only: add or remove columns according to the result
 * @param mergeColumns   tables only: merge equal values below each other (column names)
 * @param footerRows     tables only: the last rows of the template stay as footer rows (e.g. total)
 * @param axis           charts only: scaling and format of the value axis
 * @param dataLabels     charts only: data labels ({@code value}, {@code percent}, {@code category},
 *                       {@code none}); empty = as in the template
 * @param numberFormat   charts only: number format of the values in Excel format, e.g. {@code 0.0 %}
 * @param rowsPerSlide   tables only: at most this many rows per slide; further rows go to copies of the
 *                       slide right after it (continuation slides, placeholders {@code {page}} and {@code {pages}})
 * @param libraryQuery   instead of {@code query}/{@code queryFile}: query from the query library, e.g.
 *                       {@code performance/since-inception} or {@code company:performance/since-inception}
 * @param arguments      with {@code libraryQuery} only: parameter of the library query → {@code ":parameter"} of the
 *                       presentation or a fixed value; without an entry the parameter of the same name applies
 */
public record BindingConfig(
        String shape,
        BindingType type,
        String source,
        String query,
        ChartMapping mapping,
        List<String> columns,
        Integer headerRows,
        @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean manual,
        List<String> rules,
        String queryFile,
        java.util.Map<String, String> seriesColors,
        java.util.Map<String, String> categoryColors,
        SlideMode mode,
        TextTarget target,
        TextRows rows,
        java.util.Map<String, String> links,
        String link,
        SizeConfig size,
        String altText,
        @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean dynamicColumns,
        List<String> mergeColumns,
        Integer footerRows,
        AxisConfig axis,
        DataLabels dataLabels,
        String numberFormat,
        Integer rowsPerSlide,
        String libraryQuery,
        java.util.Map<String, String> arguments) {

    public BindingConfig {
        arguments = arguments == null ? java.util.Map.of()
                : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(arguments));
        columns = columns == null ? List.of() : List.copyOf(columns);
        rules = rules == null ? List.of() : List.copyOf(rules);
        seriesColors = seriesColors == null ? java.util.Map.of()
                : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(seriesColors));
        categoryColors = categoryColors == null ? java.util.Map.of()
                : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(categoryColors));
        links = links == null ? java.util.Map.of()
                : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(links));
        mergeColumns = mergeColumns == null ? List.of() : List.copyOf(mergeColumns);
    }

    /** Without query library. */
    public BindingConfig(String shape, BindingType type, String source, String query, ChartMapping mapping,
                         List<String> columns, Integer headerRows, boolean manual, List<String> rules,
                         String queryFile, java.util.Map<String, String> seriesColors,
                         java.util.Map<String, String> categoryColors, SlideMode mode, TextTarget target,
                         TextRows rows, java.util.Map<String, String> links, String link, SizeConfig size,
                         String altText, boolean dynamicColumns, List<String> mergeColumns, Integer footerRows,
                         AxisConfig axis, DataLabels dataLabels, String numberFormat, Integer rowsPerSlide) {
        this(shape, type, source, query, mapping, columns, headerRows, manual, rules, queryFile, seriesColors,
                categoryColors, mode, target, rows, links, link, size, altText, dynamicColumns, mergeColumns,
                footerRows, axis, dataLabels, numberFormat, rowsPerSlide, null, null);
    }

    /** Without continuation slides. */
    public BindingConfig(String shape, BindingType type, String source, String query, ChartMapping mapping,
                         List<String> columns, Integer headerRows, boolean manual, List<String> rules,
                         String queryFile, java.util.Map<String, String> seriesColors,
                         java.util.Map<String, String> categoryColors, SlideMode mode, TextTarget target,
                         TextRows rows, java.util.Map<String, String> links, String link, SizeConfig size,
                         String altText, boolean dynamicColumns, List<String> mergeColumns, Integer footerRows,
                         AxisConfig axis, DataLabels dataLabels, String numberFormat) {
        this(shape, type, source, query, mapping, columns, headerRows, manual, rules, queryFile, seriesColors,
                categoryColors, mode, target, rows, links, link, size, altText, dynamicColumns, mergeColumns,
                footerRows, axis, dataLabels, numberFormat, null);
    }

    /** Without the settings for text rows, links, shapes and extended tables. */
    public BindingConfig(String shape, BindingType type, String source, String query, ChartMapping mapping,
                         List<String> columns, Integer headerRows, boolean manual, List<String> rules,
                         String queryFile, java.util.Map<String, String> seriesColors,
                         java.util.Map<String, String> categoryColors, SlideMode mode, TextTarget target) {
        this(shape, type, source, query, mapping, columns, headerRows, manual, rules, queryFile, seriesColors,
                categoryColors, mode, target, null, null, null, null, null, false, null, null, null, null, null);
    }

    /** Without axis, data labels and number format. */
    public BindingConfig(String shape, BindingType type, String source, String query, ChartMapping mapping,
                         List<String> columns, Integer headerRows, boolean manual, List<String> rules,
                         String queryFile, java.util.Map<String, String> seriesColors,
                         java.util.Map<String, String> categoryColors, SlideMode mode, TextTarget target,
                         TextRows rows, java.util.Map<String, String> links, String link, SizeConfig size,
                         String altText, boolean dynamicColumns, List<String> mergeColumns, Integer footerRows) {
        this(shape, type, source, query, mapping, columns, headerRows, manual, rules, queryFile, seriesColors,
                categoryColors, mode, target, rows, links, link, size, altText, dynamicColumns, mergeColumns,
                footerRows, null, null, null);
    }

    /** Without colors per series and category. */
    public BindingConfig(String shape, BindingType type, String source, String query, ChartMapping mapping,
                         List<String> columns, Integer headerRows, boolean manual, List<String> rules,
                         String queryFile) {
        this(shape, type, source, query, mapping, columns, headerRows, manual, rules, queryFile, null, null, null,
                null);
    }

    /** Without slide mode and text target. */
    public BindingConfig(String shape, BindingType type, String source, String query, ChartMapping mapping,
                         List<String> columns, Integer headerRows, boolean manual, List<String> rules,
                         String queryFile, java.util.Map<String, String> seriesColors,
                         java.util.Map<String, String> categoryColors) {
        this(shape, type, source, query, mapping, columns, headerRows, manual, rules, queryFile, seriesColors,
                categoryColors, null, null);
    }

    /** Without formatting rules. */
    public BindingConfig(String shape, BindingType type, String source, String query, ChartMapping mapping,
                         List<String> columns, Integer headerRows, boolean manual) {
        this(shape, type, source, query, mapping, columns, headerRows, manual, null, null, null, null, null, null);
    }

    /** Without query file. */
    public BindingConfig(String shape, BindingType type, String source, String query, ChartMapping mapping,
                         List<String> columns, Integer headerRows, boolean manual, List<String> rules) {
        this(shape, type, source, query, mapping, columns, headerRows, manual, rules, null, null, null, null, null);
    }

    /** Copy with another data source; everything else stays. */
    public BindingConfig withSource(String newSource) {
        return new BindingConfig(shape, type, newSource, query, mapping, columns, headerRows, manual, rules, queryFile,
                seriesColors, categoryColors, mode, target, rows, links, link, size, altText, dynamicColumns,
                mergeColumns, footerRows, axis, dataLabels, numberFormat, rowsPerSlide, libraryQuery, arguments);
    }

    /** Copy with another shape name (renamed shape); everything else stays. */
    public BindingConfig withShape(String newShape) {
        return new BindingConfig(newShape, type, source, query, mapping, columns, headerRows, manual, rules, queryFile,
                seriesColors, categoryColors, mode, target, rows, links, link, size, altText, dynamicColumns,
                mergeColumns, footerRows, axis, dataLabels, numberFormat, rowsPerSlide, libraryQuery, arguments);
    }

    /** Copy with another query: exactly one of {@code query}, {@code queryFile}, {@code libraryQuery} is set. */
    public BindingConfig withQuery(String newQuery, String newQueryFile, String newLibraryQuery,
                                   java.util.Map<String, String> newArguments) {
        return new BindingConfig(shape, type, source, newQuery, mapping, columns, headerRows, manual, rules,
                newQueryFile, seriesColors, categoryColors, mode, target, rows, links, link, size, altText,
                dynamicColumns, mergeColumns, footerRows, axis, dataLabels, numberFormat, rowsPerSlide,
                newLibraryQuery, newArguments);
    }

    /** Slide mode; default {@link SlideMode#REMOVE}. */
    public SlideMode effectiveMode() {
        return mode == null ? SlideMode.REMOVE : mode;
    }

    /** Target of a text binding; default {@link TextTarget#SHAPE}. */
    public TextTarget effectiveTarget() {
        return target == null ? TextTarget.SHAPE : target;
    }

    /** Rows of a text binding; default {@link TextRows#FIRST}. */
    public TextRows effectiveRows() {
        return rows == null ? TextRows.FIRST : rows;
    }

    /** Footer rows of a table; default 0. */
    public int effectiveFooterRows() {
        return footerRows == null ? 0 : footerRows;
    }

    /** true if the query is in a file of its own. */
    public boolean hasQueryFile() {
        return queryFile != null && !queryFile.isBlank();
    }

    /** Header rows of the table; default 1. */
    public int effectiveHeaderRows() {
        return headerRows == null ? 1 : headerRows;
    }

    /** true if the query comes from the query library. */
    public boolean hasLibraryQuery() {
        return libraryQuery != null && !libraryQuery.isBlank();
    }

    /** true if the binding runs a query. */
    public boolean hasQuery() {
        return query != null && !query.isBlank() || hasQueryFile() || hasLibraryQuery();
    }
}
