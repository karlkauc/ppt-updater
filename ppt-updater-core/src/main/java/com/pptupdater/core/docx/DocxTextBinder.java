package com.pptupdater.core.docx;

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
import com.pptupdater.core.pptx.ShapeIndex;
import com.pptupdater.core.pptx.TextReplacer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.apache.xmlbeans.XmlCursor;
import org.apache.xmlbeans.XmlObject;
import org.openxmlformats.schemas.drawingml.x2006.main.CTTextParagraph;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTBookmark;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTMarkupRange;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTP;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTR;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTText;

/**
 * Text binding for Word. Placeholders such as {@code {asOfDate}} are replaced in the target: in the whole document
 * ({@value DocxIndex#DOCUMENT}: main text, headers and footers, text boxes), in a content control, a
 * bookmark, a table or in the title of a chart. If a content control or bookmark contains no
 * placeholder, its text is replaced by the first value of the query. The whole document leaves out content controls
 * with a tag and tables with an alternative text title; those are filled by their own bindings.
 */
final class DocxTextBinder implements Binder<DocxTarget> {

    @Override
    public void apply(List<DocxTarget> targets, BindingConfig binding, BindingData data, ValueFormatter formatter,
                      BindingReport report) throws BindingException {
        if (binding.effectiveTarget() == TextTarget.NOTES) {
            throw new BindingException(tr("'target: notes' gibt es nur für PowerPoint-Vorlagen"));
        }
        if (binding.effectiveRows() == TextRows.PARAGRAPHS) {
            throw new BindingException(tr("'rows: paragraphs' gibt es nur für PowerPoint-Vorlagen"));
        }
        if (!binding.links().isEmpty()) {
            throw new BindingException(tr("'links' gibt es nur für PowerPoint- und Excel-Vorlagen"));
        }
        for (DocxTarget target : targets) {
            if (target instanceof DocxTarget.Drawn d && d.chart() == null) {
                throw new BindingException(tr("Ziel %s enthält keinen Text, sondern ist %s", target.location(),
                        ShapeIndex.kindLabel(target.kind())));
            }
        }
        List<StyleRule> rules = ShapeStyles.matching(ShapeStyles.parse(binding.rules(), data.colors()),
                data.result(), data.parameters());
        List<Object> first = TextBinder.firstRow(data.result(), report);
        Map<String, String> unresolved = new LinkedHashMap<>();
        Function<Placeholder, Optional<String>> text = p -> {
            try {
                Object v = TextBinder.lookup(p, first, data);
                String formatted = formatter.format(v, p.format());
                report.origin(p.text(), formatted, TextBinder.origin(p, data));
                return Optional.of(formatted);
            } catch (IllegalArgumentException e) {
                unresolved.putIfAbsent(p.text(), e.getMessage());
                return Optional.empty();
            }
        };
        // value for content controls and bookmarks without placeholders: format in advance (error before any change)
        String whole = first == null || first.isEmpty() ? null : formatter.format(first.getFirst(), null);

        int found = 0;
        int replaced = 0;
        List<CTR> changed = new ArrayList<>();
        for (DocxTarget target : targets) {
            switch (target) {
                case DocxTarget.Document d -> {
                    for (DocxTarget.Part part : d.parts()) {
                        DocxText.Result r = DocxText.replace(DocxText.paragraphsOutsideTargets(part.root()), text,
                                true);
                        found += r.found();
                        replaced += r.replaced();
                        changed.addAll(r.runs());
                    }
                }
                case DocxTarget.Table t -> {
                    DocxText.Result r = DocxText.replace(DocxText.paragraphs(t.table()), text);
                    found += r.found();
                    replaced += r.replaced();
                    changed.addAll(r.runs());
                }
                case DocxTarget.Control c -> {
                    List<CTText> texts = new ArrayList<>();
                    DocxText.paragraphs(c.content()).forEach(p -> texts.addAll(DocxText.texts(p)));
                    if (texts.isEmpty()) {
                        texts.addAll(DocxText.texts(c.content())); // content control inside a paragraph
                    }
                    int[] counts = fill(texts, text, whole, changed, () -> emptyControl(c, whole));
                    found += counts[0];
                    replaced += counts[1];
                    unsetPlaceholder(c);
                }
                case DocxTarget.Bookmark b -> {
                    List<CTText> texts = DocxText.textsBetween(b.start(), cursor -> cursor.getObject()
                            instanceof CTMarkupRange end && isEnd(cursor, b.start()));
                    int[] counts = fill(texts, text, whole, changed, () -> DocxText.insertRunAfter(b.start(),
                            DocxText.formatBefore(b.start()), whole));
                    found += counts[0];
                    replaced += counts[1];
                }
                case DocxTarget.Drawn d -> {
                    List<CTTextParagraph> paragraphs = new ArrayList<>();
                    for (XmlObject title : d.chart().getCTChartSpace().selectPath(
                            "declare namespace c='http://schemas.openxmlformats.org/drawingml/2006/chart' .//c:title")) {
                        paragraphs.addAll(TextReplacer.paragraphsIn(title));
                    }
                    TextReplacer.Result r = TextReplacer.replace(paragraphs, text);
                    found += r.found();
                    replaced += r.replaced();
                    for (StyleRule rule : rules) {
                        ShapeStyles.font(paragraphs, rule);
                    }
                }
            }
        }
        for (StyleRule rule : rules) {
            DocxText.style(changed, rule);
        }
        if (found == 0) {
            report.warn(tr("Keine Platzhalter im Text gefunden"));
        }
        unresolved.forEach((t, reason) -> report.warn(tr("Platzhalter %s nicht ersetzt: %s", t, reason)));
        report.info(targets.size() > 1 ? tr("%d Platzhalter ersetzt in %d Zielen", replaced, targets.size())
                : tr("%d Platzhalter ersetzt", replaced));
    }

    /**
     * Replaces placeholders; without placeholders replaces the whole text with the value (without text: {@code insert}).
     *
     * @return {found, replaced}
     */
    private static int[] fill(List<CTText> texts, Function<Placeholder, Optional<String>> text, String whole,
                              List<CTR> changed, Runnable insert) {
        DocxText.Result r = DocxText.replaceTexts(texts, text);
        if (r.found() > 0) {
            changed.addAll(r.runs());
            return new int[] {r.found(), r.replaced()};
        }
        if (whole == null) {
            return new int[] {0, 0};
        }
        if (texts.isEmpty()) {
            insert.run();
        } else {
            changed.add(DocxText.setAll(texts, whole));
        }
        return new int[] {1, 1};
    }

    private static boolean isEnd(XmlCursor cursor, CTBookmark start) {
        return "bookmarkEnd".equals(cursor.getName().getLocalPart())
                && ((CTMarkupRange) cursor.getObject()).getId().equals(start.getId());
    }

    /** Empty content control: run into the first paragraph or directly into the content. */
    private static void emptyControl(DocxTarget.Control c, String value) {
        List<CTP> paragraphs = DocxText.paragraphs(c.content());
        DocxText.appendRun(paragraphs.isEmpty() ? c.content() : paragraphs.getFirst(), null, value);
    }

    /** Das Steuerelement zeigt danach Inhalt statt seines Platzhaltertexts (grau). */
    private static void unsetPlaceholder(DocxTarget.Control c) {
        if (c.sdt().selectPath(DocxText.DECLARE + "./w:sdtPr/w:showingPlcHdr").length > 0) {
            // remove the "Placeholder Text" style of the runs, otherwise the value stays gray
            for (XmlObject o : c.content().selectPath(DocxText.DECLARE + ".//w:r/w:rPr/w:rStyle")) {
                try (XmlCursor cursor = o.newCursor()) {
                    if ("PlaceholderText".equals(cursor.getAttributeText(
                            new javax.xml.namespace.QName(DocxText.W, "val")))) {
                        cursor.removeXml();
                    }
                }
            }
        }
        for (XmlObject o : c.sdt().selectPath(DocxText.DECLARE + "./w:sdtPr/w:showingPlcHdr")) {
            try (XmlCursor cursor = o.newCursor()) {
                cursor.removeXml();
            }
        }
    }
}
