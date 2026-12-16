package com.pptupdater.core.pptx;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javax.xml.namespace.QName;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.util.AreaReference;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xddf.usermodel.chart.XDDFChart;
import org.apache.xmlbeans.XmlCursor;
import org.apache.xmlbeans.XmlObject;
import org.openxmlformats.schemas.drawingml.x2006.chart.CTAxDataSource;
import org.openxmlformats.schemas.drawingml.x2006.chart.CTNumData;
import org.openxmlformats.schemas.drawingml.x2006.chart.CTNumDataSource;
import org.openxmlformats.schemas.drawingml.x2006.chart.CTNumRef;
import org.openxmlformats.schemas.drawingml.x2006.chart.CTSerTx;
import org.openxmlformats.schemas.drawingml.x2006.chart.CTStrData;
import org.openxmlformats.schemas.drawingml.x2006.chart.CTStrRef;
import org.openxmlformats.schemas.drawingml.x2006.chart.CTUnsignedInt;
import org.openxmlformats.schemas.drawingml.x2006.chart.CTValAx;
import org.openxmlformats.schemas.drawingml.x2006.chart.STTimeUnit;

/**
 * Reads and writes the data series of a chart directly in the chart XML ({@code c:ser}).
 *
 * <p>All series of all chart groups are handled in document order; in
 * combined charts (e.g. bar + line) they are numbered consecutively.
 */
public final class ChartXml {

    static final String NS = "http://schemas.openxmlformats.org/drawingml/2006/chart";

    /** Supported chart groups (F10: bar, line, pie, scatter, plus related types). */
    public static final Set<String> SUPPORTED_GROUPS = Set.of(
            "barChart", "bar3DChart", "lineChart", "line3DChart", "pieChart", "pie3DChart",
            "doughnutChart", "ofPieChart", "areaChart", "area3DChart", "scatterChart", "radarChart",
            "bubbleChart", "stockChart", "surfaceChart", "surface3DChart");

    private ChartXml() {
    }

    /**
     * A data series in the chart XML.
     *
     * @param group  chart group, e.g. {@code lineChart}
     * @param xml    the {@code c:ser} element
     * @param title  {@code c:tx}, may be missing
     * @param cat    categories ({@code c:cat}) or X values ({@code c:xVal} in scatter charts)
     * @param val    values ({@code c:val}) or Y values ({@code c:yVal})
     */
    public record Series(String group, XmlObject xml, CTSerTx title, CTAxDataSource cat, CTNumDataSource val) {

        /** Scatter and bubble charts: X values are numbers. */
        public boolean isScatter() {
            return group.equals("scatterChart") || group.equals("bubbleChart");
        }

        /** Bubble sizes ({@code c:bubbleSize}) in bubble charts, otherwise {@code null}. */
        public CTNumDataSource bubbleSize() {
            return (CTNumDataSource) child(xml, "bubbleSize");
        }

        /** true if the categories of the template are multi-level ({@code c:multiLvlStrRef}). */
        public boolean multiLevelCategories() {
            return cat != null && cat.isSetMultiLvlStrRef();
        }

        /** Name of the series from the cache, otherwise empty. */
        public String name() {
            if (title == null) {
                return "";
            }
            if (title.isSetStrRef() && title.getStrRef().isSetStrCache()
                    && title.getStrRef().getStrCache().sizeOfPtArray() > 0) {
                return title.getStrRef().getStrCache().getPtArray(0).getV();
            }
            return title.isSetV() ? title.getV() : "";
        }

        /** Reference of the series name, e.g. {@code Sheet1!$B$1}, otherwise {@code null}. */
        public String titleFormula() {
            return title != null && title.isSetStrRef() ? title.getStrRef().getF() : null;
        }

        public String catFormula() {
            if (cat == null) {
                return null;
            }
            if (cat.isSetStrRef()) {
                return cat.getStrRef().getF();
            }
            if (cat.isSetNumRef()) {
                return cat.getNumRef().getF();
            }
            return cat.isSetMultiLvlStrRef() ? cat.getMultiLvlStrRef().getF() : null;
        }

        public String valFormula() {
            return val != null && val.isSetNumRef() ? val.getNumRef().getF() : null;
        }

        /** true if the categories are stored as numbers (e.g. dates) in the template. */
        public boolean numericCategories() {
            return cat != null && cat.isSetNumRef();
        }

        /** Number format of the category cache, e.g. {@code m/d/yyyy}, otherwise {@code null}. */
        public String categoryFormatCode() {
            return numericCategories() && cat.getNumRef().isSetNumCache()
                    ? cat.getNumRef().getNumCache().getFormatCode() : null;
        }
    }

    /** All chart groups in the plot area, e.g. {@code [lineChart]} or {@code [barChart, lineChart]}. */
    public static List<String> groups(XDDFChart chart) {
        List<String> groups = new ArrayList<>();
        try (XmlCursor c = chart.getCTChart().getPlotArea().newCursor()) {
            if (c.toFirstChild()) {
                do {
                    String name = c.getName().getLocalPart();
                    if (name.endsWith("Chart")) {
                        groups.add(name);
                    }
                } while (c.toNextSibling());
            }
        }
        return groups;
    }

    public static List<Series> series(XDDFChart chart) {
        List<Series> result = new ArrayList<>();
        XmlObject[] sers = chart.getCTChart().getPlotArea().selectPath(
                "declare namespace c='" + NS + "' ./*/c:ser");
        for (XmlObject ser : sers) {
            String group;
            try (XmlCursor c = ser.newCursor()) {
                c.toParent();
                group = c.getName().getLocalPart();
            }
            CTSerTx tx = (CTSerTx) child(ser, "tx");
            CTAxDataSource cat = (CTAxDataSource) firstChild(ser, "cat", "xVal");
            CTNumDataSource val = (CTNumDataSource) firstChild(ser, "val", "yVal");
            result.add(new Series(group, ser, tx, cat, val));
        }
        return result;
    }

    /** Removes a series from the chart. */
    public static void remove(Series series) {
        try (XmlCursor c = series.xml().newCursor()) {
            c.removeXml();
        }
    }

    /**
     * Inserts a copy of the series directly after it (same chart group). The copy gets new
     * numbers ({@code c:idx}, {@code c:order}) and loses its own fill, line and
     * data point colors, so PowerPoint uses automatic colors.
     *
     * @param idx new number, unique in the chart
     */
    public static void insertCopyAfter(Series series, long idx) {
        XmlObject copy;
        try (XmlCursor src = series.xml().newCursor(); XmlCursor dst = series.xml().newCursor()) {
            dst.toEndToken();
            dst.toNextToken();
            src.copyXml(dst);
            dst.toPrevSibling();
            copy = dst.getObject();
        }
        for (String name : List.of("spPr", "dPt")) {
            for (XmlObject child : copy.selectChildren(new QName(NS, name))) {
                try (XmlCursor c = child.newCursor()) {
                    c.removeXml();
                }
            }
        }
        for (XmlObject marker : copy.selectChildren(new QName(NS, "marker"))) {
            for (XmlObject child : marker.selectChildren(new QName(NS, "spPr"))) {
                try (XmlCursor c = child.newCursor()) {
                    c.removeXml();
                }
            }
        }
        for (String name : List.of("idx", "order")) {
            XmlObject number = child(copy, name);
            if (number instanceof CTUnsignedInt n) {
                n.setVal(idx);
            }
        }
    }

    // --- Colors ------------------------------------------------------------------------------

    static final String DRAWING_NS = "http://schemas.openxmlformats.org/drawingml/2006/main";

    /** Order of the child elements of {@code c:ser} (all chart types together). */
    private static final List<String> SER_ORDER = List.of("idx", "order", "tx", "spPr", "invertIfNegative",
            "pictureOptions", "marker", "explosion", "dPt", "dLbls", "trendline", "errBars", "cat", "xVal", "val",
            "yVal", "smooth", "shape", "bubbleSize", "bubble3D", "extLst");
    /** Order in {@code c:dPt}. */
    private static final List<String> DPT_ORDER = List.of("idx", "invertIfNegative", "marker", "bubble3D",
            "explosion", "spPr", "pictureOptions", "extLst");
    /** Order in {@code c:marker}. */
    private static final List<String> MARKER_ORDER = List.of("symbol", "size", "spPr", "extLst");
    /** Order in {@code a:spPr}; all fill kinds are at the same position. */
    private static final List<String> SPPR_ORDER = List.of("xfrm", "custGeom", "prstGeom", "noFill", "solidFill",
            "gradFill", "blipFill", "pattFill", "grpFill", "ln", "effectLst", "effectDag", "scene3d", "sp3d", "extLst");
    /** Order in {@code a:ln}. */
    private static final List<String> LN_ORDER = List.of("noFill", "solidFill", "gradFill", "pattFill", "prstDash",
            "custDash", "round", "bevel", "miter", "headEnd", "tailEnd", "extLst");
    private static final List<String> FILLS = List.of("noFill", "solidFill", "gradFill", "blipFill", "pattFill",
            "grpFill");
    /** Chart groups whose series are drawn as lines. */
    private static final Set<String> LINE_GROUPS = Set.of("lineChart", "line3DChart", "scatterChart", "radarChart");
    /** Chart groups whose data points can have their own colors (bar, pie, doughnut). */
    public static final Set<String> POINT_COLOR_GROUPS = Set.of("barChart", "bar3DChart", "pieChart", "pie3DChart",
            "doughnutChart", "ofPieChart");

    /**
     * Colors a series: lines (and markers) in line, scatter and radar charts, otherwise the fill.
     * Line width, dash style and effects of the template stay.
     *
     * @param hex color as RRGGBB
     */
    public static void setSeriesColor(Series s, String hex) {
        XmlObject spPr = ensure(s.xml(), NS, "spPr", SER_ORDER);
        if (LINE_GROUPS.contains(s.group())) {
            setFill(ensure(spPr, DRAWING_NS, "ln", SPPR_ORDER), hex, LN_ORDER);
            XmlObject marker = child(s.xml(), "marker");
            if (marker != null && !hasNoSymbol(marker)) {
                XmlObject markerSpPr = ensure(marker, NS, "spPr", MARKER_ORDER);
                setFill(markerSpPr, hex, SPPR_ORDER);
                setFill(ensure(markerSpPr, DRAWING_NS, "ln", SPPR_ORDER), hex, LN_ORDER);
            }
        } else {
            setFill(spPr, hex, SPPR_ORDER);
        }
    }

    /**
     * Colors a data point ({@code c:dPt}), e.g. a pie slice or a bar.
     *
     * @param point number of the data point (category, from 0)
     */
    public static void setPointColor(Series s, int point, String hex) {
        XmlObject dPt = null;
        for (XmlObject candidate : s.xml().selectChildren(new QName(NS, "dPt"))) {
            if (child(candidate, "idx") instanceof CTUnsignedInt n && n.getVal() == point) {
                dPt = candidate;
                break;
            }
        }
        if (dPt == null) {
            dPt = insert(s.xml(), NS, "dPt", SER_ORDER);
            XmlObject idx = insert(dPt, NS, "idx", DPT_ORDER);
            try (XmlCursor c = idx.newCursor()) {
                c.toNextToken();
                c.insertAttributeWithValue("val", Integer.toString(point));
            }
            if (s.group().startsWith("bar")) {
                XmlObject invert = insert(dPt, NS, "invertIfNegative", DPT_ORDER);
                try (XmlCursor c = invert.newCursor()) {
                    c.toNextToken();
                    c.insertAttributeWithValue("val", "0");
                }
            }
        }
        setFill(ensure(dPt, NS, "spPr", DPT_ORDER), hex, SPPR_ORDER);
    }

    private static boolean hasNoSymbol(XmlObject marker) {
        XmlObject symbol = child(marker, "symbol");
        if (symbol == null) {
            return false;
        }
        try (XmlCursor c = symbol.newCursor()) {
            return "none".equals(c.getAttributeText(new QName("val")));
        }
    }

    /** Replaces every fill in the element with a solid color. */
    private static void setFill(XmlObject parent, String hex, List<String> order) {
        for (String fill : FILLS) {
            for (XmlObject old : parent.selectChildren(new QName(DRAWING_NS, fill))) {
                try (XmlCursor c = old.newCursor()) {
                    c.removeXml();
                }
            }
        }
        XmlObject solid = insert(parent, DRAWING_NS, "solidFill", order);
        try (XmlCursor c = solid.newCursor()) {
            c.toEndToken();
            c.beginElement(new QName(DRAWING_NS, "srgbClr"));
            c.insertAttributeWithValue("val", hex);
        }
    }

    /** Existing child element or a new one at the right position. */
    private static XmlObject ensure(XmlObject parent, String ns, String name, List<String> order) {
        XmlObject[] existing = parent.selectChildren(new QName(ns, name));
        return existing.length > 0 ? existing[0] : insert(parent, ns, name, order);
    }

    /**
     * Creates a child element: before the first existing element that comes later according to {@code order},
     * otherwise at the end (elements with the same name stay before it, e.g. more {@code c:dPt}).
     */
    private static XmlObject insert(XmlObject parent, String ns, String name, List<String> order) {
        int position = order.indexOf(name);
        try (XmlCursor c = parent.newCursor()) {
            boolean placed = false;
            if (c.toFirstChild()) {
                do {
                    if (order.indexOf(c.getName().getLocalPart()) > position) {
                        placed = true;
                        break;
                    }
                } while (c.toNextSibling());
            }
            if (!placed) {
                try (XmlCursor start = parent.newCursor()) {
                    c.toCursor(start);
                }
                c.toEndToken();
            }
            c.beginElement(new QName(ns, name));
            c.toParent();
            return c.getObject();
        }
    }

    /** Largest series number ({@code c:idx}) in the chart, -1 without series. */
    public static long maxIndex(XDDFChart chart) {
        long max = -1;
        for (Series s : series(chart)) {
            for (String name : List.of("idx", "order")) {
                if (child(s.xml(), name) instanceof CTUnsignedInt n) {
                    max = Math.max(max, n.getVal());
                }
            }
        }
        return max;
    }

    /** Sets the name of the series with a reference to the cell in the workbook ({@code c:tx/c:strRef}). */
    public static void setName(Series s, String formula, String name) {
        CTSerTx tx = s.title();
        if (tx == null) {
            XmlObject anchor = firstChild(s.xml(), "order", "idx");
            try (XmlCursor c = anchor.newCursor()) {
                c.toEndToken();
                c.toNextToken();
                c.beginElement(new QName(NS, "tx"));
            }
            tx = (CTSerTx) child(s.xml(), "tx");
        }
        if (tx.isSetV()) {
            tx.unsetV();
        }
        CTStrRef ref = tx.isSetStrRef() ? tx.getStrRef() : tx.addNewStrRef();
        setFormula(ref, formula);
        CTStrData cache = ref.isSetStrCache() ? ref.getStrCache() : ref.addNewStrCache();
        while (cache.sizeOfPtArray() > 0) {
            cache.removePt(0);
        }
        (cache.isSetPtCount() ? cache.getPtCount() : cache.addNewPtCount()).setVal(1);
        var pt = cache.addNewPt();
        pt.setIdx(0);
        pt.setV(name);
    }

    /** Stores the categories as texts ({@code c:strRef}). */
    public static void setCategories(Series s, String formula, List<String> values) {
        CTAxDataSource cat = s.cat();
        clearCategory(cat, false);
        CTStrRef ref = cat.isSetStrRef() ? cat.getStrRef() : cat.addNewStrRef();
        setFormula(ref, formula);
        CTStrData cache = ref.isSetStrCache() ? ref.getStrCache() : ref.addNewStrCache();
        while (cache.sizeOfPtArray() > 0) {
            cache.removePt(0);
        }
        (cache.isSetPtCount() ? cache.getPtCount() : cache.addNewPtCount()).setVal(values.size());
        for (int i = 0; i < values.size(); i++) {
            var pt = cache.addNewPt();
            pt.setIdx(i);
            pt.setV(values.get(i));
        }
    }

    /** Stores the categories or X values as numbers ({@code c:numRef}); the format of the template stays. */
    public static void setNumericCategories(Series s, String formula, List<Double> values) {
        CTAxDataSource cat = s.cat();
        clearCategory(cat, true);
        CTNumRef ref = cat.isSetNumRef() ? cat.getNumRef() : cat.addNewNumRef();
        setFormula(ref, formula);
        fill(ref.isSetNumCache() ? ref.getNumCache() : ref.addNewNumCache(), values);
    }

    public static void setValues(Series s, String formula, List<Double> values) {
        CTNumDataSource val = s.val();
        if (val.isSetNumLit()) {
            val.unsetNumLit();
        }
        CTNumRef ref = val.isSetNumRef() ? val.getNumRef() : val.addNewNumRef();
        setFormula(ref, formula);
        fill(ref.isSetNumCache() ? ref.getNumCache() : ref.addNewNumCache(), values);
    }

    /** Writes the bubble sizes of a series (reference and cache). */
    public static void setBubbleSizes(Series s, String formula, List<Double> values) {
        CTNumDataSource size = s.bubbleSize();
        if (size == null) {
            return;
        }
        if (size.isSetNumLit()) {
            size.unsetNumLit();
        }
        CTNumRef ref = size.isSetNumRef() ? size.getNumRef() : size.addNewNumRef();
        setFormula(ref, formula);
        fill(ref.isSetNumCache() ? ref.getNumCache() : ref.addNewNumCache(), values);
    }

    /**
     * Multi-level categories: inner level (e.g. month) and outer level (e.g. year, entered only at its first
     * occurrence, as Excel stores it).
     */
    public static void setMultiLevelCategories(Series s, String formula, List<String> inner, List<String> outer) {
        CTAxDataSource cat = s.cat();
        var ref = cat.getMultiLvlStrRef();
        setFormula(ref, formula);
        var cache = ref.isSetMultiLvlStrCache() ? ref.getMultiLvlStrCache() : ref.addNewMultiLvlStrCache();
        while (cache.sizeOfLvlArray() > 0) {
            cache.removeLvl(0);
        }
        (cache.isSetPtCount() ? cache.getPtCount() : cache.addNewPtCount()).setVal(inner.size());
        var innerLevel = cache.addNewLvl();
        for (int i = 0; i < inner.size(); i++) {
            var pt = innerLevel.addNewPt();
            pt.setIdx(i);
            pt.setV(inner.get(i));
        }
        var outerLevel = cache.addNewLvl();
        for (int i = 0; i < outer.size(); i++) {
            if (i == 0 || !outer.get(i).equals(outer.get(i - 1))) {
                var pt = outerLevel.addNewPt();
                pt.setIdx(i);
                pt.setV(outer.get(i));
            }
        }
    }

    private static void setFormula(org.openxmlformats.schemas.drawingml.x2006.chart.CTMultiLvlStrRef ref,
                                   String formula) {
        if (formula != null) {
            ref.setF(formula);
        }
    }

    /** Number format (Excel format) in the value cache of a series; labels without their own format use it. */
    public static void setNumberFormat(Series s, String format) {
        if (s.val() != null && s.val().isSetNumRef()) {
            var ref = s.val().getNumRef();
            (ref.isSetNumCache() ? ref.getNumCache() : ref.addNewNumCache()).setFormatCode(format);
        }
    }

    /**
     * The value axis that {@code axis} refers to: with several value axes (scatter chart, secondary axis)
     * the vertical or first one. {@code null} if the chart has no value axis (pie, doughnut).
     */
    public static CTValAx valueAxis(XDDFChart chart) {
        var plot = chart.getCTChart().getPlotArea();
        if (plot.sizeOfValAxArray() == 0) {
            return null;
        }
        for (var candidate : plot.getValAxList()) {
            if (candidate.getAxPos() != null && candidate.getAxPos().getVal().toString().equals("l")) {
                return candidate;
            }
        }
        return plot.getValAxArray(0);
    }

    /**
     * Sets scaling and format of the value axis ({@link #valueAxis}); {@code null} keeps the setting of the template.
     */
    public static void setValueAxis(XDDFChart chart, Double min, Double max, Double majorUnit, String format) {
        CTValAx target = valueAxis(chart);
        if (target == null) {
            return;
        }
        var scaling = target.getScaling();
        if (max != null) {
            (scaling.isSetMax() ? scaling.getMax() : scaling.addNewMax()).setVal(max);
        }
        if (min != null) {
            (scaling.isSetMin() ? scaling.getMin() : scaling.addNewMin()).setVal(min);
        }
        if (majorUnit != null) {
            (target.isSetMajorUnit() ? target.getMajorUnit() : target.addNewMajorUnit()).setVal(majorUnit);
        }
        if (format != null && !format.isBlank()) {
            var numFmt = target.isSetNumFmt() ? target.getNumFmt() : target.addNewNumFmt();
            numFmt.setFormatCode(format);
            numFmt.setSourceLinked(false);
        }
    }

    /** Desired number of steps of a date axis. */
    private static final int DATE_TARGET_STEPS = 6;

    /** At most this many steps on a date axis. */
    private static final int DATE_MAX_STEPS = 10;

    /** At least this many steps before falling back to more than {@value #DATE_MAX_STEPS}. */
    private static final int DATE_MIN_STEPS = 3;

    /** At most this many steps if there is no matching division up to {@value #DATE_MAX_STEPS}. */
    private static final int DATE_FALLBACK_MAX_STEPS = 20;

    /**
     * Date axis from the first to the last date: bounds on both dates, major tick marks so that both
     * are labeled (equal distances that divide the span exactly). The time unit of the template stays
     * (days, months or years); without a setting days apply.
     *
     * @param chart the chart
     * @param first first date
     * @param last  last date
     * @return number of steps, or {@code 0} if the chart has no date axis or the span is empty
     */
    public static int setDateAxisEnds(XDDFChart chart, java.time.LocalDate first, java.time.LocalDate last) {
        var plot = chart.getCTChart().getPlotArea();
        if (plot.sizeOfDateAxArray() == 0 || !last.isAfter(first)) {
            return 0;
        }
        int steps = 0;
        for (var ax : plot.getDateAxList()) {
            var base = ax.isSetBaseTimeUnit() ? ax.getBaseTimeUnit().getVal() : STTimeUnit.DAYS;
            java.time.temporal.ChronoUnit unit = base == STTimeUnit.YEARS ? java.time.temporal.ChronoUnit.YEARS
                    : base == STTimeUnit.MONTHS ? java.time.temporal.ChronoUnit.MONTHS
                    : java.time.temporal.ChronoUnit.DAYS;
            long span = unit.between(first, last);
            if (span <= 0) {
                // e.g. two dates in the same month with month unit: fall back to days
                base = STTimeUnit.DAYS;
                span = java.time.temporal.ChronoUnit.DAYS.between(first, last);
            }
            int n = dateSteps(span);
            var scaling = ax.getScaling();
            (scaling.isSetMin() ? scaling.getMin() : scaling.addNewMin())
                    .setVal(org.apache.poi.ss.usermodel.DateUtil.getExcelDate(first));
            (scaling.isSetMax() ? scaling.getMax() : scaling.addNewMax())
                    .setVal(org.apache.poi.ss.usermodel.DateUtil.getExcelDate(last));
            (ax.isSetBaseTimeUnit() ? ax.getBaseTimeUnit() : ax.addNewBaseTimeUnit()).setVal(base);
            (ax.isSetMajorUnit() ? ax.getMajorUnit() : ax.addNewMajorUnit()).setVal((double) span / n);
            (ax.isSetMajorTimeUnit() ? ax.getMajorTimeUnit() : ax.addNewMajorTimeUnit()).setVal(base);
            if (ax.isSetMinorUnit()) {
                ax.unsetMinorUnit();
            }
            if (ax.isSetMinorTimeUnit()) {
                ax.unsetMinorTimeUnit();
            }
            steps = n;
        }
        return steps;
    }

    /**
     * Number of steps that divides {@code span} exactly: as close as possible to {@value #DATE_TARGET_STEPS}
     * (on a tie more), at most {@value #DATE_MAX_STEPS}. If that gives fewer than {@value #DATE_MIN_STEPS},
     * the smallest division up to {@value #DATE_FALLBACK_MAX_STEPS} (e.g. 289 days: 17 steps of 17 days);
     * if need be 1 (only first and last date). Fractional distances would miss the last date.
     */
    static int dateSteps(long span) {
        int best = 1;
        for (int n = 2; n <= DATE_MAX_STEPS && n <= span; n++) {
            if (span % n == 0 && Math.abs(n - DATE_TARGET_STEPS) <= Math.abs(best - DATE_TARGET_STEPS)) {
                best = n;
            }
        }
        if (best < DATE_MIN_STEPS) {
            for (int n = DATE_MAX_STEPS + 1; n <= DATE_FALLBACK_MAX_STEPS && n <= span; n++) {
                if (span % n == 0) {
                    return n;
                }
            }
        }
        return best;
    }

    /** Removes fixed bounds and interval of the value axis: PowerPoint then scales by itself. */
    public static void clearValueAxisScaling(XDDFChart chart) {
        CTValAx target = valueAxis(chart);
        if (target == null) {
            return;
        }
        var scaling = target.getScaling();
        if (scaling.isSetMin()) {
            scaling.unsetMin();
        }
        if (scaling.isSetMax()) {
            scaling.unsetMax();
        }
        if (target.isSetMajorUnit()) {
            target.unsetMajorUnit();
        }
    }

    /** true if the chart group of the series is attached to the axis {@code axId}. */
    public static boolean onAxis(Series s, long axId) {
        for (XmlObject id : group(s).selectChildren(new QName(NS, "axId"))) {
            if (id instanceof CTUnsignedInt u && u.getVal() == axId) {
                return true;
            }
        }
        return false;
    }

    /**
     * Stacking of the chart group of the series ({@code c:grouping}): {@code standard}, {@code clustered},
     * {@code stacked}, {@code percentStacked}; empty if the group has no stacking.
     */
    public static String grouping(Series s) {
        XmlObject grouping = child(group(s), "grouping");
        if (grouping == null) {
            return "";
        }
        try (XmlCursor c = grouping.newCursor()) {
            String val = c.getAttributeText(new QName("val"));
            return val == null ? "" : val;
        }
    }

    private static XmlObject group(Series s) {
        try (XmlCursor c = s.xml().newCursor()) {
            c.toParent();
            return c.getObject();
        }
    }

    /** Sets the data labels of a series (replaces those of the template). */
    public static void setDataLabels(Series s, com.pptupdater.core.config.DataLabels labels, String format) {
        for (XmlObject old : s.xml().selectChildren(new QName(NS, "dLbls"))) {
            try (XmlCursor c = old.newCursor()) {
                c.removeXml();
            }
        }
        XmlObject dLbls = insert(s.xml(), NS, "dLbls", SER_ORDER);
        if (labels == com.pptupdater.core.config.DataLabels.NONE) {
            flag(dLbls, "delete", true);
            return;
        }
        if (format != null && !format.isBlank()) {
            try (XmlCursor c = dLbls.newCursor()) {
                c.toEndToken();
                c.beginElement(new QName(NS, "numFmt"));
                c.insertAttributeWithValue("formatCode", format);
                c.insertAttributeWithValue("sourceLinked", "0");
            }
        }
        // clustered bars/columns: label outside at the end of the bar, not the program's default
        // (otherwise PowerPoint places it e.g. at the axis depending on the chart)
        if (group(s).getDomNode().getLocalName().equals("barChart")
                && (grouping(s).isEmpty() || grouping(s).equals("clustered"))) {
            try (XmlCursor c = dLbls.newCursor()) {
                c.toEndToken();
                c.beginElement(new QName(NS, "dLblPos"));
                c.insertAttributeWithValue("val", "outEnd");
            }
        }
        flag(dLbls, "showLegendKey", false);
        flag(dLbls, "showVal", labels == com.pptupdater.core.config.DataLabels.VALUE
                || labels == com.pptupdater.core.config.DataLabels.CATEGORY);
        flag(dLbls, "showCatName", labels == com.pptupdater.core.config.DataLabels.CATEGORY);
        flag(dLbls, "showSerName", false);
        flag(dLbls, "showPercent", labels == com.pptupdater.core.config.DataLabels.PERCENT);
        flag(dLbls, "showBubbleSize", false);
    }

    private static void flag(XmlObject parent, String name, boolean value) {
        try (XmlCursor c = parent.newCursor()) {
            c.toEndToken();
            c.beginElement(new QName(NS, name));
            c.insertAttributeWithValue("val", value ? "1" : "0");
        }
    }

    /** Builds a range reference like {@code Sheet1!$B$2:$B$7}. */
    public static String formula(String sheet, int col, int firstRow, int lastRow) {
        var first = new CellReference(sheet, firstRow, col, true, true);
        var last = new CellReference(sheet, lastRow, col, true, true);
        return new AreaReference(first, last, SpreadsheetVersion.EXCEL2007).formatAsString();
    }

    public static AreaReference parse(String formula) {
        return new AreaReference(formula, SpreadsheetVersion.EXCEL2007);
    }

    private static void fill(CTNumData cache, List<Double> values) {
        if (!cache.isSetFormatCode()) {
            cache.setFormatCode("General");
        }
        while (cache.sizeOfPtArray() > 0) {
            cache.removePt(0);
        }
        (cache.isSetPtCount() ? cache.getPtCount() : cache.addNewPtCount()).setVal(values.size());
        for (int i = 0; i < values.size(); i++) {
            Double v = values.get(i);
            if (v != null) {
                var pt = cache.addNewPt();
                pt.setIdx(i);
                pt.setV(BigDecimal.valueOf(v).stripTrailingZeros().toPlainString());
            }
        }
    }

    private static void clearCategory(CTAxDataSource cat, boolean keepNumRef) {
        if (!keepNumRef && cat.isSetNumRef()) {
            cat.unsetNumRef();
        }
        if (keepNumRef && cat.isSetStrRef()) {
            cat.unsetStrRef();
        }
        if (cat.isSetStrLit()) {
            cat.unsetStrLit();
        }
        if (cat.isSetNumLit()) {
            cat.unsetNumLit();
        }
        if (cat.isSetMultiLvlStrRef()) {
            cat.unsetMultiLvlStrRef();
        }
    }

    private static void setFormula(CTStrRef ref, String formula) {
        if (formula != null) {
            ref.setF(formula);
        }
    }

    private static void setFormula(CTNumRef ref, String formula) {
        if (formula != null) {
            ref.setF(formula);
        }
    }

    private static XmlObject child(XmlObject parent, String name) {
        XmlObject[] children = parent.selectChildren(new QName(NS, name));
        return children.length == 0 ? null : children[0];
    }

    private static XmlObject firstChild(XmlObject parent, String... names) {
        for (String name : names) {
            XmlObject found = child(parent, name);
            if (found != null) {
                return found;
            }
        }
        return null;
    }
}
