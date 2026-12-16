package com.pptupdater.core.binding;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.ColorConfig;
import com.pptupdater.core.config.StyleRule;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.pptx.TableXml;
import com.pptupdater.core.pptx.TextXml;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import org.apache.poi.xslf.usermodel.XSLFGroupShape;
import org.apache.poi.xslf.usermodel.XSLFShape;
import org.apache.poi.xslf.usermodel.XSLFSimpleShape;
import org.openxmlformats.schemas.drawingml.x2006.main.CTRegularTextRun;
import org.openxmlformats.schemas.drawingml.x2006.main.CTTextParagraph;

/** Regeln ({@link StyleRule}) auf ganze Shapes anwenden: Schrift, Füllung, Rahmen, ausblenden. */
public final class ShapeStyles {

    private ShapeStyles() {
    }

    /** Gelesene und aufgelöste Regeln; ungültige Regeln oder Farben sind ein Fehler. */
    public static List<StyleRule> parse(List<String> rules, ColorConfig colors) throws BindingException {
        List<StyleRule> result = new ArrayList<>();
        for (String text : rules) {
            try {
                result.add(StyleRule.parse(text).resolve(colors));
            } catch (IllegalArgumentException e) {
                throw new BindingException(e.getMessage(), e);
            }
        }
        return result;
    }

    /** Regeln, die für die erste Zeile (bzw. die Laufparameter) zutreffen. */
    public static List<StyleRule> matching(List<StyleRule> rules, QueryResult result, Map<String, Object> parameters)
            throws BindingException {
        List<StyleRule> matching = new ArrayList<>();
        List<Object> row = result == null || result.isEmpty() ? null : result.rows().getFirst();
        for (StyleRule rule : rules) {
            Object value;
            OptionalInt column = result == null ? OptionalInt.empty() : result.columnIndex(rule.column());
            if (column.isPresent()) {
                value = row == null ? null : row.get(column.getAsInt());
            } else if (parameters.containsKey(rule.column())) {
                value = parameters.get(rule.column());
            } else {
                throw new BindingException(tr("Regel für '%s': weder Spalte der Abfrage noch Laufparameter",
                        rule.column()));
            }
            if (rule.matches(value)) {
                matching.add(rule);
            }
        }
        return matching;
    }

    /** Wendet eine Regel auf ein Shape an (Gruppen: auf alle enthaltenen Formen). */
    static void apply(XSLFShape shape, StyleRule rule) {
        if (rule.hidden()) {
            var props = TextXml.cNvPr(shape);
            if (props != null) {
                props.setHidden(true);
            }
        }
        if (shape instanceof XSLFGroupShape group) {
            for (XSLFShape child : group.getShapes()) {
                apply(child, new StyleRule(rule.column(), rule.op(), rule.value(), rule.color(), rule.fill(),
                        rule.bold(), rule.italic(), rule.row(), rule.line(), false));
            }
            return;
        }
        if (shape instanceof XSLFSimpleShape simple) {
            if (rule.fill() != null) {
                simple.setFillColor(color(rule.fill()));
            }
            if (rule.line() != null) {
                simple.setLineColor(color(rule.line()));
            }
        }
        if (shape instanceof org.apache.poi.xslf.usermodel.XSLFTextShape text) {
            font(com.pptupdater.core.pptx.TextReplacer.paragraphs(text), rule);
        }
    }

    /** Schriftfarbe, fett und kursiv auf alle Läufe der Absätze. */
    public static void font(List<CTTextParagraph> paragraphs, StyleRule rule) {
        if (rule.color() == null && !rule.bold() && !rule.italic()) {
            return;
        }
        for (CTTextParagraph p : paragraphs) {
            for (CTRegularTextRun r : p.getRList()) {
                TableXml.style(r.isSetRPr() ? r.getRPr() : r.addNewRPr(), rule.color(), rule.bold(), rule.italic());
            }
            if (p.isSetEndParaRPr()) {
                TableXml.style(p.getEndParaRPr(), rule.color(), rule.bold(), rule.italic());
            }
        }
    }

    static java.awt.Color color(String hex) {
        return new java.awt.Color(Integer.parseInt(hex, 16));
    }
}
