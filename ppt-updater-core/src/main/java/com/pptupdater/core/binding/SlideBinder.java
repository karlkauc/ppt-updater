package com.pptupdater.core.binding;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.NamedShape;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.apache.poi.xslf.usermodel.XSLFSlide;

/**
 * Folien-Binding: entscheidet über die Folie(n), auf denen das Shape liegt.
 *
 * <p>Die Folie bleibt, wenn die Abfrage mindestens eine Zeile liefert und der erste Wert der ersten
 * Zeile nicht leer, 0, {@code false} oder „nein“ ist. Sonst wird sie entfernt – erst am Ende des Laufs,
 * damit die übrigen Bindings unabhängig davon laufen. Typisch: {@code SELECT COUNT(*) FROM …} oder eine
 * Abfrage, die nur Zeilen liefert, wenn es etwas zu zeigen gibt.
 */
public final class SlideBinder implements Binder<NamedShape> {

    private static final Set<String> FALSE = Set.of("", "0", "false", "nein", "n", "no");

    @Override
    public void apply(List<NamedShape> targets, BindingConfig binding, BindingData data,
                      ValueFormatter formatter, BindingReport report) throws BindingException {
        QueryResult result = data.result();
        if (result == null) {
            throw new BindingException(tr("Folien-Binding braucht eine Abfrage"));
        }
        List<XSLFSlide> slides = new ArrayList<>();
        List<Integer> numbers = new ArrayList<>();
        for (NamedShape target : targets) {
            if (target.shape().getSheet() instanceof XSLFSlide slide && !slides.contains(slide)) {
                slides.add(slide);
                numbers.add(target.slideNumber());
            }
        }
        if (slides.isEmpty()) {
            throw new BindingException(tr("Shape liegt auf keiner Folie (sondern im Folienmaster, einem Layout oder"
                    + " den Notizen)"));
        }
        String which = numbers.size() == 1 ? tr("Folie %d", numbers.getFirst())
                : tr("Folien %s", String.join(", ", numbers.stream().map(String::valueOf).toList()));
        Object first = result.isEmpty() || result.rows().getFirst().isEmpty() ? null : result.rows().getFirst().getFirst();
        switch (binding.effectiveMode()) {
            case HIDE -> {
                boolean hide = result.isEmpty() || !truthy(first);
                for (XSLFSlide slide : slides) {
                    slide.setHidden(hide);
                }
                report.info(hide ? tr("%s ausgeblendet", which) : tr("%s bleibt sichtbar", which));
                return;
            }
            case MOVE -> {
                int position = position(first);
                slides.forEach(slide -> report.moveSlide(slide, position));
                report.info(tr("%s wird an Position %d verschoben", which, position));
                return;
            }
            case REPEAT -> throw new BindingException(tr("Folien vervielfältigen übernimmt der Lauf selbst"));
            default -> {
                // entfernen (unten)
            }
        }
        if (result.isEmpty()) {
            slides.forEach(report::removeSlide);
            report.info(tr("%s entfernt: Abfrage lieferte keine Zeilen", which));
        } else if (!truthy(result.rows().getFirst().isEmpty() ? null : result.rows().getFirst().getFirst())) {
            slides.forEach(report::removeSlide);
            report.info(tr("%s entfernt: erster Wert ist %s", which, shown(result.rows().getFirst().getFirst())));
        } else {
            report.info(tr("%s bleibt", which));
        }
    }

    /** Zielposition (1-basiert) aus dem ersten Wert. */
    private static int position(Object value) throws BindingException {
        try {
            int position = value instanceof Number n ? n.intValue()
                    : Integer.parseInt(value == null ? "" : value.toString().strip());
            if (position < 1) {
                throw new NumberFormatException();
            }
            return position;
        } catch (NumberFormatException e) {
            throw new BindingException(tr("Folienposition muss eine Zahl ab 1 sein, nicht %s", shown(value)));
        }
    }

    static boolean truthy(Object value) {
        return switch (value) {
            case null -> false;
            case Boolean b -> b;
            case BigDecimal bd -> bd.signum() != 0;
            case Number n -> n.doubleValue() != 0;
            default -> !FALSE.contains(value.toString().strip().toLowerCase(Locale.ROOT));
        };
    }

    private static String shown(Object value) {
        return value == null ? tr("leer") : "'" + value + "'";
    }
}
