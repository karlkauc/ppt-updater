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
 * Liest und schreibt die Datenreihen eines Charts direkt im Chart-XML ({@code c:ser}).
 *
 * <p>Alle Reihen aller Diagrammgruppen werden in Dokumentreihenfolge behandelt; bei
 * kombinierten Charts (z. B. Balken + Linie) zählen sie fortlaufend.
 */
public final class ChartXml {

    static final String NS = "http://schemas.openxmlformats.org/drawingml/2006/chart";

    /** Unterstützte Diagrammgruppen (F10: Balken, Linie, Torte, Punkt, dazu verwandte Typen). */
    public static final Set<String> SUPPORTED_GROUPS = Set.of(
            "barChart", "bar3DChart", "lineChart", "line3DChart", "pieChart", "pie3DChart",
            "doughnutChart", "ofPieChart", "areaChart", "area3DChart", "scatterChart", "radarChart",
            "bubbleChart", "stockChart", "surfaceChart", "surface3DChart");

    private ChartXml() {
    }

    /**
     * Eine Datenreihe im Chart-XML.
     *
     * @param group  Diagrammgruppe, z. B. {@code lineChart}
     * @param xml    das {@code c:ser}-Element
     * @param title  {@code c:tx}, kann fehlen
     * @param cat    Kategorien ({@code c:cat}) bzw. X-Werte ({@code c:xVal} bei Punktdiagrammen)
     * @param val    Werte ({@code c:val}) bzw. Y-Werte ({@code c:yVal})
     */
    public record Series(String group, XmlObject xml, CTSerTx title, CTAxDataSource cat, CTNumDataSource val) {

        /** Punkt- und Blasendiagramme: X-Werte sind Zahlen. */
        public boolean isScatter() {
            return group.equals("scatterChart") || group.equals("bubbleChart");
        }

        /** Blasengrößen ({@code c:bubbleSize}) bei Blasendiagrammen, sonst {@code null}. */
        public CTNumDataSource bubbleSize() {
            return (CTNumDataSource) child(xml, "bubbleSize");
        }

        /** true, wenn die Kategorien der Vorlage mehrstufig sind ({@code c:multiLvlStrRef}). */
        public boolean multiLevelCategories() {
            return cat != null && cat.isSetMultiLvlStrRef();
        }

        /** Name der Reihe aus dem Cache, sonst leer. */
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

        /** Bezug des Reihennamens, z. B. {@code Tabelle1!$B$1}, sonst {@code null}. */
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

        /** true, wenn die Kategorien in der Vorlage als Zahlen (z. B. Datumswerte) gespeichert sind. */
        public boolean numericCategories() {
            return cat != null && cat.isSetNumRef();
        }

        /** Zahlenformat des Kategorie-Caches, z. B. {@code m/d/yyyy}, sonst {@code null}. */
        public String categoryFormatCode() {
            return numericCategories() && cat.getNumRef().isSetNumCache()
                    ? cat.getNumRef().getNumCache().getFormatCode() : null;
        }
    }

    /** Alle Diagrammgruppen im Zeichnungsbereich, z. B. {@code [lineChart]} oder {@code [barChart, lineChart]}. */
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

    /** Entfernt eine Reihe aus dem Chart. */
    public static void remove(Series series) {
        try (XmlCursor c = series.xml().newCursor()) {
            c.removeXml();
        }
    }

    /**
     * Fügt eine Kopie der Reihe direkt dahinter ein (gleiche Diagrammgruppe). Die Kopie erhält neue
     * Nummern ({@code c:idx}, {@code c:order}) und verliert ihre eigene Füllung, Linie und
     * Datenpunkt-Farben, damit PowerPoint automatische Farben verwendet.
     *
     * @param idx neue, im Chart eindeutige Nummer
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

    // --- Farben ------------------------------------------------------------------------------

    static final String DRAWING_NS = "http://schemas.openxmlformats.org/drawingml/2006/main";

    /** Reihenfolge der Kindelemente von {@code c:ser} (alle Charttypen zusammen). */
    private static final List<String> SER_ORDER = List.of("idx", "order", "tx", "spPr", "invertIfNegative",
            "pictureOptions", "marker", "explosion", "dPt", "dLbls", "trendline", "errBars", "cat", "xVal", "val",
            "yVal", "smooth", "shape", "bubbleSize", "bubble3D", "extLst");
    /** Reihenfolge in {@code c:dPt}. */
    private static final List<String> DPT_ORDER = List.of("idx", "invertIfNegative", "marker", "bubble3D",
            "explosion", "spPr", "pictureOptions", "extLst");
    /** Reihenfolge in {@code c:marker}. */
    private static final List<String> MARKER_ORDER = List.of("symbol", "size", "spPr", "extLst");
    /** Reihenfolge in {@code a:spPr}; alle Füllarten stehen an derselben Stelle. */
    private static final List<String> SPPR_ORDER = List.of("xfrm", "custGeom", "prstGeom", "noFill", "solidFill",
            "gradFill", "blipFill", "pattFill", "grpFill", "ln", "effectLst", "effectDag", "scene3d", "sp3d", "extLst");
    /** Reihenfolge in {@code a:ln}. */
    private static final List<String> LN_ORDER = List.of("noFill", "solidFill", "gradFill", "pattFill", "prstDash",
            "custDash", "round", "bevel", "miter", "headEnd", "tailEnd", "extLst");
    private static final List<String> FILLS = List.of("noFill", "solidFill", "gradFill", "blipFill", "pattFill",
            "grpFill");
    /** Diagrammgruppen, deren Reihen als Linie gezeichnet werden. */
    private static final Set<String> LINE_GROUPS = Set.of("lineChart", "line3DChart", "scatterChart", "radarChart");
    /** Diagrammgruppen, deren Datenpunkte eigene Farben haben können (Balken, Torte, Ring). */
    public static final Set<String> POINT_COLOR_GROUPS = Set.of("barChart", "bar3DChart", "pieChart", "pie3DChart",
            "doughnutChart", "ofPieChart");

    /**
     * Färbt eine Reihe ein: Linien (und Markierungen) bei Linien-, Punkt- und Netzdiagrammen, sonst die Füllung.
     * Linienstärke, Strichart und Effekte der Vorlage bleiben.
     *
     * @param hex Farbe als RRGGBB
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
     * Färbt einen Datenpunkt ({@code c:dPt}) ein, z. B. ein Tortenstück oder einen Balken.
     *
     * @param point Nummer des Datenpunkts (Kategorie, ab 0)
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

    /** Ersetzt jede Füllung im Element durch eine Volltonfarbe. */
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

    /** Vorhandenes Kindelement oder ein neues an der richtigen Stelle. */
    private static XmlObject ensure(XmlObject parent, String ns, String name, List<String> order) {
        XmlObject[] existing = parent.selectChildren(new QName(ns, name));
        return existing.length > 0 ? existing[0] : insert(parent, ns, name, order);
    }

    /**
     * Legt ein Kindelement an: vor dem ersten vorhandenen Element, das laut {@code order} später kommt, sonst am
     * Ende (gleichnamige Elemente bleiben davor, z. B. weitere {@code c:dPt}).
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

    /** Größte Reihennummer ({@code c:idx}) im Chart, -1 ohne Reihen. */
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

    /** Setzt den Namen der Reihe mit Bezug auf die Zelle in der Arbeitsmappe ({@code c:tx/c:strRef}). */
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

    /** Legt die Kategorien als Texte ab ({@code c:strRef}). */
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

    /** Legt die Kategorien bzw. X-Werte als Zahlen ab ({@code c:numRef}); Format der Vorlage bleibt. */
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

    /** Schreibt die Blasengrößen einer Reihe (Bezug und Cache). */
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
     * Mehrstufige Kategorien: innere Ebene (z. B. Monat) und äußere (z. B. Jahr, nur beim ersten Auftreten
     * eingetragen, wie Excel es speichert).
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

    /** Zahlenformat (Excel-Format) im Werte-Cache einer Reihe; Beschriftungen ohne eigenes Format übernehmen es. */
    public static void setNumberFormat(Series s, String format) {
        if (s.val() != null && s.val().isSetNumRef()) {
            var ref = s.val().getNumRef();
            (ref.isSetNumCache() ? ref.getNumCache() : ref.addNewNumCache()).setFormatCode(format);
        }
    }

    /**
     * Die Werteachse, auf die sich {@code axis} bezieht: bei mehreren Werteachsen (Punktdiagramm, Sekundärachse)
     * die senkrechte bzw. erste. {@code null}, wenn der Chart keine Werteachse hat (Torte, Ring).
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
     * Setzt Skalierung und Format der Werteachse ({@link #valueAxis}); {@code null} lässt die Angabe der Vorlage.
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

    /** Angestrebte Zahl der Abschnitte einer Datumsachse. */
    private static final int DATE_TARGET_STEPS = 6;

    /** Höchstens so viele Abschnitte auf einer Datumsachse. */
    private static final int DATE_MAX_STEPS = 10;

    /** Mindestens so viele Abschnitte, bevor auf mehr als {@value #DATE_MAX_STEPS} ausgewichen wird. */
    private static final int DATE_MIN_STEPS = 3;

    /** Höchstens so viele Abschnitte, wenn bis {@value #DATE_MAX_STEPS} keine passende Teilung existiert. */
    private static final int DATE_FALLBACK_MAX_STEPS = 20;

    /**
     * Datumsachse vom ersten bis zum letzten Datum: Grenzen auf die beiden Daten, Hauptstriche so, dass beide
     * beschriftet sind (gleiche Abstände, die die Spanne genau teilen). Die Zeiteinheit der Vorlage bleibt
     * (Tage, Monate oder Jahre); ohne Angabe gelten Tage.
     *
     * @param chart der Chart
     * @param first erstes Datum
     * @param last  letztes Datum
     * @return Zahl der Abschnitte, oder {@code 0}, wenn der Chart keine Datumsachse hat oder die Spanne leer ist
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
                // z. B. zwei Daten im selben Monat bei Monatseinheit: auf Tage ausweichen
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
     * Zahl der Abschnitte, die {@code span} ganzzahlig teilt: möglichst nah an {@value #DATE_TARGET_STEPS}
     * (bei Gleichstand mehr), höchstens {@value #DATE_MAX_STEPS}. Ergibt das weniger als {@value #DATE_MIN_STEPS},
     * die kleinste Teilung bis {@value #DATE_FALLBACK_MAX_STEPS} (z. B. 289 Tage: 17 Abschnitte zu 17 Tagen);
     * notfalls 1 (nur erstes und letztes Datum). Bruchteile als Abstand verfehlen das letzte Datum.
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

    /** Entfernt feste Grenzen und Intervall der Werteachse: PowerPoint skaliert dann selbst. */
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

    /** true, wenn die Diagrammgruppe der Reihe an der Achse {@code axId} hängt. */
    public static boolean onAxis(Series s, long axId) {
        for (XmlObject id : group(s).selectChildren(new QName(NS, "axId"))) {
            if (id instanceof CTUnsignedInt u && u.getVal() == axId) {
                return true;
            }
        }
        return false;
    }

    /**
     * Stapelung der Diagrammgruppe der Reihe ({@code c:grouping}): {@code standard}, {@code clustered},
     * {@code stacked}, {@code percentStacked}; leer, wenn die Gruppe keine Stapelung kennt.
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

    /** Datenbeschriftungen einer Reihe setzen (ersetzt die der Vorlage). */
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
        // Gruppierte Balken/Säulen: Beschriftung außen am Balkenende, nicht der Standard des Programms
        // (PowerPoint setzt sie sonst je nach Chart z. B. an die Achse)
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

    /** Baut einen Bereichsbezug wie {@code Tabelle1!$B$2:$B$7}. */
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
