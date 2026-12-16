package com.pptupdater.core.xlsx;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.binding.Binder;
import com.pptupdater.core.binding.BindingData;
import com.pptupdater.core.binding.BindingException;
import com.pptupdater.core.binding.BindingReport;
import com.pptupdater.core.binding.ShapeStyles;
import com.pptupdater.core.binding.TextBinder;
import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.StyleRule;
import com.pptupdater.core.config.TextRows;
import com.pptupdater.core.config.TextTarget;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.Placeholder;
import com.pptupdater.core.pptx.TextReplacer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import org.apache.poi.common.usermodel.HyperlinkType;
import org.apache.poi.ss.usermodel.HeaderFooter;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFSimpleShape;
import org.apache.xmlbeans.XmlObject;
import org.openxmlformats.schemas.drawingml.x2006.main.CTTextParagraph;

/**
 * Text-Binding für Excel: ersetzt Platzhalter wie {@code {asOfDate}} in den Zellen eines Bereichs, einer Tabelle oder
 * eines ganzen Blatts (dort auch in Kopf- und Fußzeilen), in Textfeldern und in Chart-Titeln. Steht in einer Zelle nur
 * ein Platzhalter ohne Format, bekommt sie den Wert mit seinem Typ (Zahl, Datum), damit Formeln weiterrechnen. Eine
 * benannte Einzelzelle ohne Platzhalter erhält den ersten Wert der Abfrage.
 */
final class XlsxTextBinder implements Binder<XlsxTarget> {

    @Override
    public void apply(List<XlsxTarget> targets, BindingConfig binding, BindingData data, ValueFormatter formatter,
                      BindingReport report) throws BindingException {
        if (binding.effectiveTarget() == TextTarget.NOTES) {
            throw new BindingException(tr("'target: notes' gibt es nur für PowerPoint-Vorlagen"));
        }
        if (binding.effectiveRows() == TextRows.PARAGRAPHS) {
            throw new BindingException(tr("'rows: paragraphs' gibt es nur für PowerPoint-Vorlagen"));
        }
        for (XlsxTarget target : targets) {
            if (target instanceof XlsxTarget.Drawn d && d.chart() == null
                    && !(d.shape() instanceof XSSFSimpleShape)) {
                throw new BindingException(tr("Ziel %s enthält keinen Text, sondern ist %s", target.location(),
                        com.pptupdater.core.pptx.ShapeIndex.kindLabel(target.kind())));
            }
        }
        List<StyleRule> rules = ShapeStyles.matching(ShapeStyles.parse(binding.rules(), data.colors()),
                data.result(), data.parameters());
        List<Object> first = TextBinder.firstRow(data.result(), report);
        XlsxCells cells = new XlsxCells(targets.getFirst().sheet().getWorkbook(), formatter);
        Map<String, String> links = new LinkedHashMap<>();
        binding.links().forEach((k, v) -> links.put(k.toLowerCase(Locale.ROOT), v));

        Map<String, String> unresolved = new LinkedHashMap<>();
        Function<Placeholder, Optional<Object>> value = p -> {
            try {
                Object v = TextBinder.lookup(p, first, data);
                report.origin(p.text(), formatter.format(v, p.format()), TextBinder.origin(p, data));
                return Optional.of(new Value(v));
            } catch (IllegalArgumentException e) {
                unresolved.putIfAbsent(p.text(), e.getMessage());
                return Optional.empty();
            }
        };
        Function<Placeholder, Optional<String>> text = p -> value.apply(p).flatMap(v -> {
            try {
                return Optional.of(formatter.format(((Value) v).value(), p.format()));
            } catch (IllegalArgumentException e) {
                unresolved.putIfAbsent(p.text(), e.getMessage());
                return Optional.empty();
            }
        });

        int found = 0;
        int replaced = 0;
        int linked = 0;
        for (XlsxTarget target : targets) {
            switch (target) {
                case XlsxTarget.Range r -> {
                    List<XSSFCell> changed = new ArrayList<>();
                    int[] counts = cellsOf(r, value, text, cells, changed);
                    found += counts[0];
                    replaced += counts[1];
                    if (counts[0] == 0 && r.area().getNumberOfCells() == 1 && first != null) {
                        // benannte Einzelzelle ohne Platzhalter: erster Wert der Abfrage
                        XSSFCell cell = XlsxCells.cell(r.sheet(), r.area().getFirstRow(), r.area().getFirstColumn());
                        cells.write(cell, first.getFirst());
                        changed.add(cell);
                        found++;
                        replaced++;
                        report.info(tr("Wert in %s geschrieben", r.location()));
                    }
                    if (r.wholeSheet()) {
                        int[] hf = headerFooter(r.sheet(), text);
                        found += hf[0];
                        replaced += hf[1];
                    }
                    linked += links(changed, links, first, data, formatter, report);
                    for (StyleRule rule : rules) {
                        changed.forEach(c -> cells.apply(c, rule));
                    }
                }
                case XlsxTarget.Drawn d -> {
                    List<CTTextParagraph> paragraphs = paragraphs(d);
                    TextReplacer.Result result = TextReplacer.replace(paragraphs, text);
                    found += result.found();
                    replaced += result.replaced();
                    for (StyleRule rule : rules) {
                        ShapeStyles.font(paragraphs, rule);
                    }
                }
            }
        }
        if (found == 0) {
            report.warn(tr("Keine Platzhalter im Text gefunden"));
        }
        unresolved.forEach((t, reason) -> report.warn(tr("Platzhalter %s nicht ersetzt: %s", t, reason)));
        report.info(targets.size() > 1 ? tr("%d Platzhalter ersetzt in %d Zielen", replaced, targets.size())
                : tr("%d Platzhalter ersetzt", replaced));
        if (linked > 0) {
            report.info(tr("%d Link(s) gesetzt", linked));
        }
    }

    /** Wert eines Platzhalters (auch {@code null}). */
    private record Value(Object value) {
    }

    /** Ersetzt die Platzhalter in den Textzellen eines Bereichs; liefert {gefunden, ersetzt}. */
    private static int[] cellsOf(XlsxTarget.Range range, Function<Placeholder, Optional<Object>> value,
                                 Function<Placeholder, Optional<String>> text, XlsxCells cells,
                                 List<XSSFCell> changed) {
        int found = 0;
        int replaced = 0;
        var area = range.area();
        for (int r = area.getFirstRow(); r <= area.getLastRow(); r++) {
            XSSFRow row = range.sheet().getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = area.getFirstColumn(); c <= area.getLastColumn(); c++) {
                XSSFCell cell = row.getCell(c);
                String content = XlsxCells.text(cell);
                if (content == null || content.indexOf('{') < 0) {
                    continue;
                }
                Matcher m = Placeholder.PATTERN.matcher(content);
                if (m.matches() && m.group(2) == null) {
                    // nur ein Platzhalter ohne Format: Wert mit Typ
                    found++;
                    Optional<Object> v = value.apply(new Placeholder(m.group(1), null, m.group()));
                    if (v.isPresent()) {
                        cells.write(cell, ((Value) v.get()).value());
                        changed.add(cell);
                        replaced++;
                    }
                    continue;
                }
                StringBuilder sb = new StringBuilder();
                int[] counts = {0, 0};
                m.reset();
                while (m.find()) {
                    counts[0]++;
                    Optional<String> t = text.apply(new Placeholder(m.group(1), m.group(2), m.group()));
                    if (t.isPresent()) {
                        counts[1]++;
                    }
                    m.appendReplacement(sb, Matcher.quoteReplacement(t.orElse(m.group())));
                }
                m.appendTail(sb);
                found += counts[0];
                replaced += counts[1];
                if (counts[1] > 0) {
                    cell.setCellValue(sb.toString());
                    changed.add(cell);
                }
            }
        }
        return new int[] {found, replaced};
    }

    /** Platzhalter in Kopf- und Fußzeilen eines Blatts (erste, gerade und ungerade Seiten). */
    private static int[] headerFooter(XSSFSheet sheet, Function<Placeholder, Optional<String>> text) {
        int found = 0;
        int replaced = 0;
        for (HeaderFooter hf : List.of(sheet.getOddHeader(), sheet.getOddFooter(), sheet.getEvenHeader(),
                sheet.getEvenFooter(), sheet.getFirstHeader(), sheet.getFirstFooter())) {
            String[] parts = {hf.getLeft(), hf.getCenter(), hf.getRight()};
            for (int i = 0; i < parts.length; i++) {
                if (parts[i] == null || parts[i].indexOf('{') < 0) {
                    continue;
                }
                Matcher m = Placeholder.PATTERN.matcher(parts[i]);
                StringBuilder sb = new StringBuilder();
                boolean any = false;
                while (m.find()) {
                    found++;
                    Optional<String> t = text.apply(new Placeholder(m.group(1), m.group(2), m.group()));
                    if (t.isPresent()) {
                        replaced++;
                        any = true;
                    }
                    // & leitet in Kopf- und Fußzeilen Steuercodes ein
                    m.appendReplacement(sb, Matcher.quoteReplacement(t.map(s -> s.replace("&", "&&"))
                            .orElse(m.group())));
                }
                m.appendTail(sb);
                if (any) {
                    switch (i) {
                        case 0 -> hf.setLeft(sb.toString());
                        case 1 -> hf.setCenter(sb.toString());
                        default -> hf.setRight(sb.toString());
                    }
                }
            }
        }
        return new int[] {found, replaced};
    }

    /** Links aus {@code links}: Zellen, deren Vorlagentext den Platzhalter enthielt, erhalten die Adresse. */
    private static int links(List<XSSFCell> changed, Map<String, String> links, List<Object> row, BindingData data,
                             ValueFormatter formatter, BindingReport report) {
        if (links.isEmpty() || changed.isEmpty()) {
            return 0;
        }
        if (links.size() > 1) {
            report.warn(tr("In Excel erhält eine Zelle höchstens einen Link; es gilt '%s'",
                    links.keySet().iterator().next()));
        }
        String column = links.values().iterator().next();
        String address = TextBinder.address(column, row, data, formatter, report);
        if (address == null) {
            return 0;
        }
        var helper = changed.getFirst().getSheet().getWorkbook().getCreationHelper();
        for (XSSFCell cell : changed) {
            var link = helper.createHyperlink(address.startsWith("#") ? HyperlinkType.DOCUMENT : HyperlinkType.URL);
            link.setAddress(address.startsWith("#") ? address.substring(1) : address);
            cell.setHyperlink(link);
        }
        return changed.size();
    }

    /** Absätze eines Textfelds bzw. der Titel eines Charts. */
    private static List<CTTextParagraph> paragraphs(XlsxTarget.Drawn d) {
        if (d.chart() != null) {
            List<CTTextParagraph> all = new ArrayList<>();
            for (XmlObject title : d.chart().getCTChartSpace().selectPath(
                    "declare namespace c='http://schemas.openxmlformats.org/drawingml/2006/chart' .//c:title")) {
                all.addAll(TextReplacer.paragraphsIn(title));
            }
            return all;
        }
        var shape = ((XSSFSimpleShape) d.shape()).getCTShape();
        return shape.isSetTxBody() ? shape.getTxBody().getPList() : List.of();
    }
}
