package com.pptupdater.core.binding;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.SizeConfig;
import com.pptupdater.core.config.StyleRule;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.NamedShape;
import com.pptupdater.core.pptx.TextXml;
import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.OptionalInt;
import org.apache.poi.xslf.usermodel.XSLFGroupShape;
import org.apache.poi.xslf.usermodel.XSLFSimpleShape;

/**
 * Shape binding: changes a shape according to values of the first result row (or the run parameters).
 *
 * <ul>
 *   <li>{@code rules}: fill, outline, font, hide – e.g. traffic light {@code status = 'red': fill=C00000}.</li>
 *   <li>{@code size}: width or height in proportion to the value (progress bar); the template has the full size.</li>
 *   <li>{@code link}: column with an address that a click on the shape opens.</li>
 * </ul>
 */
public final class ShapeBinder implements Binder<NamedShape> {

    @Override
    public void apply(List<NamedShape> targets, BindingConfig binding, BindingData data,
                      ValueFormatter formatter, BindingReport report) throws BindingException {
        if (binding.rules().isEmpty() && binding.size() == null && binding.link() == null) {
            throw new BindingException(tr("Form-Binding braucht 'rules', 'size' oder 'link'"));
        }
        QueryResult result = data.result();
        if (result != null && result.isEmpty()) {
            report.warn(tr("Abfrage lieferte keine Zeilen; Form bleibt wie in der Vorlage"));
            return;
        }
        if (result != null && result.rowCount() > 1) {
            report.warn(tr("Abfrage lieferte %d Zeilen; nur die erste wird verwendet", result.rowCount()));
        }
        // evaluate everything first, then change
        List<StyleRule> matching = ShapeStyles.matching(ShapeStyles.parse(binding.rules(), data.colors()), result,
                data.parameters());
        Double ratio = binding.size() == null ? null : ratio(binding.size(), result, data, report);
        String address = binding.link() == null ? null : text(binding.link(), result, data, formatter);
        for (NamedShape target : targets) {
            if (!(target.shape() instanceof XSLFSimpleShape) && !(target.shape() instanceof XSLFGroupShape)
                    && (ratio != null || !matching.isEmpty())) {
                throw new BindingException(tr("Shape auf Folie %d ist keine Form, sondern %s", target.slideNumber(),
                        com.pptupdater.core.pptx.ShapeIndex.kindLabel(target.kind())));
            }
        }

        for (NamedShape target : targets) {
            matching.forEach(rule -> ShapeStyles.apply(target.shape(), rule));
            if (ratio != null) {
                resize(target.shape(), binding.size().effectiveDirection(), ratio);
            }
            if (address != null) {
                TextXml.linkShape(target.shape(), address);
            }
        }
        if (!binding.rules().isEmpty()) {
            report.info(matching.isEmpty() ? tr("Keine Regel trifft zu") : tr("%d Regel(n) angewendet",
                    matching.size()));
        }
        if (ratio != null) {
            report.info(tr("Größe %s %% der Vorlage", formatter.format(Math.round(ratio * 1000) / 10.0)));
        }
        if (address != null) {
            report.info(tr("Link gesetzt: %s", address));
        } else if (binding.link() != null) {
            report.warn(tr("Link-Spalte '%s' ist leer; kein Link gesetzt", binding.link()));
        }
    }

    /** Share 0…1 from the value; values outside are clamped (with a warning). */
    private static double ratio(SizeConfig size, QueryResult result, BindingData data, BindingReport report)
            throws BindingException {
        Object value = value(size.column(), result, data);
        if (!(value instanceof Number n)) {
            throw new BindingException(tr("'size': Wert der Spalte '%s' ist keine Zahl: %s", size.column(), value));
        }
        double ratio = n.doubleValue() / size.effectiveMax();
        if (ratio < 0 || ratio > 1) {
            report.warn(tr("'size': Wert %s liegt außerhalb von 0 bis %s; begrenzt", n, size.effectiveMax()));
        }
        return Math.max(0, Math.min(1, ratio));
    }

    private static String text(String column, QueryResult result, BindingData data, ValueFormatter formatter)
            throws BindingException {
        Object value = value(column, result, data);
        String text = value == null ? "" : formatter.format(value).strip();
        return text.isEmpty() ? null : text;
    }

    private static Object value(String column, QueryResult result, BindingData data) throws BindingException {
        OptionalInt index = result == null ? OptionalInt.empty() : result.columnIndex(column);
        if (index.isPresent()) {
            return result.rows().getFirst().get(index.getAsInt());
        }
        if (data.parameters().containsKey(column)) {
            return data.parameters().get(column);
        }
        throw new BindingException(tr("Spalte '%s' fehlt im Abfrageergebnis; vorhanden: %s", column,
                result == null ? List.of() : result.columns()));
    }

    /** Width (left edge stays) or height (bottom edge stays) in proportion to the template. */
    private static void resize(org.apache.poi.xslf.usermodel.XSLFShape shape, SizeConfig.Direction direction,
                               double ratio) {
        Rectangle2D a = shape.getAnchor();
        Rectangle2D sized = direction == SizeConfig.Direction.WIDTH
                ? new Rectangle2D.Double(a.getX(), a.getY(), a.getWidth() * ratio, a.getHeight())
                : new Rectangle2D.Double(a.getX(), a.getY() + a.getHeight() * (1 - ratio), a.getWidth(),
                        a.getHeight() * ratio);
        if (shape instanceof XSLFSimpleShape s) {
            s.setAnchor(sized);
        } else if (shape instanceof XSLFGroupShape g) {
            g.setAnchor(sized);
        }
    }
}
