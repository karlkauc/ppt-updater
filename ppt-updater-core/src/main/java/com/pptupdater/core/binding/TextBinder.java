package com.pptupdater.core.binding;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.NamedShape;
import com.pptupdater.core.pptx.Placeholder;
import com.pptupdater.core.pptx.ShapeIndex;
import com.pptupdater.core.pptx.TextReplacer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.apache.poi.xslf.usermodel.XSLFGraphicFrame;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.apache.xmlbeans.XmlObject;
import org.openxmlformats.schemas.drawingml.x2006.main.CTTextParagraph;

/**
 * Text-Binding (F8): ersetzt Platzhalter wie {@code {asOfDate}} oder {@code {fund_name}}.
 *
 * <p>Werte kommen aus der ersten Zeile des Abfrageergebnisses (Spaltenname, ohne Beachtung
 * der Groß-/Kleinschreibung) und aus den Laufparametern. Gibt es beides, gewinnt die Spalte.
 *
 * <p>Ziel kann ein Textfeld sein, eine Tabelle (Platzhalter in allen Zellen) oder ein Chart
 * (Platzhalter im Diagrammtitel und in Achsentiteln).
 */
public final class TextBinder implements Binder<NamedShape> {

    /** Absätze eines Ziels und das Blatt, auf dem sie liegen (für Links; {@code null} bei Chart-Titeln). */
    private record Unit(List<CTTextParagraph> paragraphs, org.apache.poi.xslf.usermodel.XSLFSheet sheet,
                        org.apache.poi.xslf.usermodel.XSLFShape shape) {
    }

    @Override
    public void apply(List<NamedShape> targets, BindingConfig binding, BindingData data,
                      ValueFormatter formatter, BindingReport report) throws BindingException {
        List<Unit> units = new ArrayList<>();
        List<com.pptupdater.core.pptx.SmartArtText.Parts> smartArt = new ArrayList<>();
        if (binding.effectiveTarget() == com.pptupdater.core.config.TextTarget.NOTES) {
            units.addAll(notes(targets, report));
        } else {
            for (NamedShape target : targets) {
                if (target.shape() instanceof org.apache.poi.xslf.usermodel.XSLFDiagram diagram) {
                    try {
                        var parts = com.pptupdater.core.pptx.SmartArtText.open(diagram);
                        smartArt.add(parts);
                        units.add(new Unit(parts.paragraphs(), null, target.shape()));
                    } catch (java.io.IOException e) {
                        throw new BindingException(tr("SmartArt auf Folie %d nicht lesbar: %s", target.slideNumber(),
                                e.getMessage()), e);
                    }
                    continue;
                }
                boolean chart = target.shape() instanceof XSLFGraphicFrame f && f.hasChart();
                units.add(new Unit(paragraphs(target), chart ? null : target.shape().getSheet(), target.shape()));
            }
        }
        List<com.pptupdater.core.config.StyleRule> rules = ShapeStyles.parse(binding.rules(), data.colors());
        QueryResult result = data.result();
        boolean perRow = binding.effectiveRows() == com.pptupdater.core.config.TextRows.PARAGRAPHS && result != null;
        List<Object> first = perRow ? null : firstRow(result, report);

        // Absätze mit Spalten-Platzhaltern je Zeile wiederholen (Aufzählung)
        Map<CTTextParagraph, Integer> rowOf = new java.util.IdentityHashMap<>();
        if (perRow) {
            int copies = 0;
            for (int u = 0; u < units.size(); u++) {
                List<CTTextParagraph> expanded = new ArrayList<>();
                for (CTTextParagraph p : units.get(u).paragraphs()) {
                    if (!usesColumn(p, result)) {
                        expanded.add(p);
                        continue;
                    }
                    if (result.isEmpty()) {
                        com.pptupdater.core.pptx.TextXml.remove(p);
                        continue;
                    }
                    expanded.add(p);
                    rowOf.put(p, 0);
                    CTTextParagraph previous = p;
                    for (int r = 1; r < result.rowCount(); r++) {
                        previous = com.pptupdater.core.pptx.TextXml.copyAfter(previous);
                        expanded.add(previous);
                        rowOf.put(previous, r);
                        copies++;
                    }
                }
                units.set(u, new Unit(expanded, units.get(u).sheet(), units.get(u).shape()));
            }
            report.info(result.isEmpty() ? tr("Abfrage lieferte keine Zeilen; Absätze mit Spalten entfernt")
                    : tr("%d Zeile(n) als Absätze geschrieben", result.rowCount()));
            if (copies == 0 && !result.isEmpty() && result.rowCount() > 1) {
                report.warn(tr("Kein Absatz enthält einen Platzhalter mit einer Spalte der Abfrage"));
            }
        }

        // Grund je nicht ersetztem Platzhalter; jeder wird nur einmal gemeldet
        Map<String, String> unresolved = new LinkedHashMap<>();
        Map<String, String> links = new LinkedHashMap<>();
        binding.links().forEach((k, v) -> links.put(k.toLowerCase(java.util.Locale.ROOT), v));
        int found = 0;
        int replaced = 0;
        int linked = 0;
        for (Unit unit : units) {
            for (CTTextParagraph paragraph : unit.paragraphs()) {
                List<Object> row = perRow ? (rowOf.containsKey(paragraph) ? result.rows().get(rowOf.get(paragraph))
                        : (result.isEmpty() ? null : result.rows().getFirst())) : first;
                int[] linkCount = {0};
                TextReplacer.Result r = TextReplacer.replace(List.of(paragraph), p -> {
                    try {
                        String text = formatter.format(lookup(p, row, data), p.format());
                        report.origin(p.text(), text, origin(p, data));
                        return Optional.of(text);
                    } catch (IllegalArgumentException e) {
                        unresolved.putIfAbsent(p.text(), e.getMessage());
                        return Optional.empty();
                    }
                }, p -> unit.sheet() != null && links.containsKey(p.name().toLowerCase(java.util.Locale.ROOT)),
                        (p, run) -> {
                            String address = address(links.get(p.name().toLowerCase(java.util.Locale.ROOT)), row, data,
                                    formatter, report);
                            if (address != null) {
                                com.pptupdater.core.pptx.TextXml.link(unit.sheet(), run, address);
                                linkCount[0]++;
                            }
                        });
                found += r.found();
                replaced += r.replaced();
                linked += linkCount[0];
            }
            com.pptupdater.core.pptx.TextXml.splitLineBreaks(unit.paragraphs());
        }

        for (var rule : ShapeStyles.matching(rules, result, data.parameters())) {
            for (Unit unit : units) {
                if (unit.shape() instanceof org.apache.poi.xslf.usermodel.XSLFTextShape) {
                    ShapeStyles.apply(unit.shape(), rule);
                } else {
                    ShapeStyles.font(unit.paragraphs(), rule);
                }
            }
        }

        for (var parts : smartArt) {
            try {
                parts.commit();
            } catch (java.io.IOException e) {
                throw new BindingException(tr("SmartArt nicht gespeichert: %s", e.getMessage()), e);
            }
        }
        if (found == 0) {
            report.warn(tr("Keine Platzhalter im Text gefunden"));
        }
        unresolved.forEach((text, reason) -> report.warn(tr("Platzhalter %s nicht ersetzt: %s", text, reason)));
        report.info(units.size() > 1 ? tr("%d Platzhalter ersetzt in %d Shapes", replaced, units.size())
                : tr("%d Platzhalter ersetzt", replaced));
        if (linked > 0) {
            report.info(tr("%d Link(s) gesetzt", linked));
        }
    }

    /** true, wenn ein Platzhalter des Absatzes eine Spalte des Ergebnisses nennt. */
    private static boolean usesColumn(CTTextParagraph paragraph, QueryResult result) {
        return TextReplacer.find(List.of(paragraph)).stream().anyMatch(p -> result.columnIndex(p.name()).isPresent());
    }

    /** Link-Adresse aus der Spalte der Zeile; {@code null} (mit Warnung), wenn es keine gibt. */
    public static String address(String column, List<Object> row, BindingData data, ValueFormatter formatter,
                                  BindingReport report) {
        OptionalInt index = data.result() == null ? OptionalInt.empty() : data.result().columnIndex(column);
        Object value = index.isPresent() && row != null ? row.get(index.getAsInt()) : data.parameters().get(column);
        if (index.isEmpty() && !data.parameters().containsKey(column)) {
            report.warn(tr("Link-Spalte '%s' fehlt im Abfrageergebnis", column));
            return null;
        }
        String text = value == null ? "" : formatter.format(value).strip();
        return text.isEmpty() ? null : text;
    }

    /** Absätze der Sprechernotizen aller Folien, auf denen das Shape liegt (jede Folie einmal). */
    private static List<Unit> notes(List<NamedShape> targets, BindingReport report)
            throws BindingException {
        List<org.apache.poi.xslf.usermodel.XSLFSlide> slides = new ArrayList<>();
        for (NamedShape target : targets) {
            if (target.shape().getSheet() instanceof org.apache.poi.xslf.usermodel.XSLFSlide slide
                    && !slides.contains(slide)) {
                slides.add(slide);
            }
        }
        if (slides.isEmpty()) {
            throw new BindingException(tr("Shape liegt auf keiner Folie (sondern im Folienmaster, einem Layout oder"
                    + " den Notizen)"));
        }
        List<Unit> result = new ArrayList<>();
        for (var slide : slides) {
            if (slide.getNotes() == null) {
                continue;
            }
            // eine Einheit je Folie (für die Meldung „in n Shapes“)
            List<CTTextParagraph> all = new ArrayList<>();
            for (var shape : slide.getNotes().getShapes()) {
                if (shape instanceof XSLFTextShape text) {
                    all.addAll(TextReplacer.paragraphs(text));
                }
            }
            result.add(new Unit(all, slide.getNotes(), null));
        }
        if (result.isEmpty()) {
            report.warn(tr("Folie hat keine Sprechernotizen"));
        }
        return result;
    }

    /** Absätze des Ziels: Textfeld, alle Tabellenzellen oder Titel eines Charts. */
    private static List<CTTextParagraph> paragraphs(NamedShape target) throws BindingException {
        return switch (target.shape()) {
            case XSLFTable table -> {
                List<CTTextParagraph> all = new ArrayList<>();
                for (var row : table.getCTTable().getTrList()) {
                    for (var cell : row.getTcList()) {
                        if (cell.isSetTxBody()) {
                            all.addAll(cell.getTxBody().getPList());
                        }
                    }
                }
                yield all;
            }
            case XSLFTextShape text -> TextReplacer.paragraphs(text);
            case XSLFGraphicFrame frame when frame.hasChart() -> {
                List<CTTextParagraph> all = new ArrayList<>();
                for (XmlObject title : frame.getChart().getCTChartSpace().selectPath(
                        "declare namespace c='http://schemas.openxmlformats.org/drawingml/2006/chart' .//c:title")) {
                    all.addAll(TextReplacer.paragraphsIn(title));
                }
                yield all;
            }
            default -> throw new BindingException(tr("Shape auf Folie %d enthält keinen Text, sondern ist %s",
                    target.slideNumber(), ShapeIndex.kindLabel(target.kind())));
        };
    }

    /** Erste Zeile des Ergebnisses; {@code null}, wenn es keine Abfrage oder keine Zeilen gibt. */
    public static List<Object> firstRow(QueryResult result, BindingReport report) {
        if (result == null) {
            return null;
        }
        if (result.isEmpty()) {
            report.warn(tr("Abfrage lieferte keine Zeilen"));
            return null;
        }
        if (result.rowCount() > 1) {
            report.warn(tr("Abfrage lieferte %d Zeilen; nur die erste wird verwendet", result.rowCount()));
        }
        return result.rows().getFirst();
    }

    /** Beschreibung der Herkunft, passend zu {@link #lookup}. */
    public static String origin(Placeholder p, BindingData data) {
        OptionalInt column = data.result() == null ? OptionalInt.empty() : data.result().columnIndex(p.name());
        return column.isPresent() ? tr("Spalte %s, Zeile 1", data.result().columns().get(column.getAsInt()))
                : tr("Parameter %s", p.name());
    }

    /**
     * Wert eines Platzhalters: zuerst Spalte der Abfrage, dann Laufparameter.
     *
     * @throws IllegalArgumentException mit Begründung, wenn es keinen Wert gibt
     */
    public static Object lookup(Placeholder p, List<Object> row, BindingData data) {
        OptionalInt column = data.result() == null ? OptionalInt.empty() : data.result().columnIndex(p.name());
        if (column.isPresent()) {
            if (row == null) {
                throw new IllegalArgumentException(tr("Abfrage lieferte keine Zeilen"));
            }
            return row.get(column.getAsInt());
        }
        if (data.parameters().containsKey(p.name())) {
            return data.parameters().get(p.name());
        }
        throw new IllegalArgumentException(tr("weder Laufparameter noch Spalte der Abfrage"));
    }
}
