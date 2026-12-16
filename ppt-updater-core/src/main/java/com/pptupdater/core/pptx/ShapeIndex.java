package com.pptupdater.core.pptx;

import static com.pptupdater.core.i18n.I18n.tr;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFGraphicFrame;
import org.apache.poi.xslf.usermodel.XSLFGroupShape;
import org.apache.poi.xslf.usermodel.XSLFPictureShape;
import org.apache.poi.xslf.usermodel.XSLFShape;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.apache.poi.xslf.usermodel.XSLFTextShape;

/**
 * All named shapes of a presentation, also in groups. Binding works through the name from
 * PowerPoint's Selection Pane, not through the slide number.
 *
 * <p>A name may appear on several slides (e.g. the reporting date in every footer);
 * the binding then applies to all occurrences.
 *
 * <p>If the name is on no slide, slide masters, layouts (slide number 0) and notes pages
 * (number of the slide they belong to) are searched too, e.g. for an "as of" note in the master.
 */
public final class ShapeIndex implements com.pptupdater.core.document.TargetIndex<NamedShape> {

    private final Map<String, List<NamedShape>> byName;
    private final Map<String, List<NamedShape>> others;

    private ShapeIndex(Map<String, List<NamedShape>> byName, Map<String, List<NamedShape>> others) {
        this.byName = byName;
        this.others = others;
    }

    public static ShapeIndex of(XMLSlideShow show) {
        Map<String, List<NamedShape>> map = new LinkedHashMap<>();
        Map<String, List<NamedShape>> others = new LinkedHashMap<>();
        int number = 0;
        for (XSLFSlide slide : show.getSlides()) {
            number++;
            collect(slide.getShapes(), number, map);
            if (slide.getNotes() != null) {
                collect(slide.getNotes().getShapes(), number, others);
            }
        }
        for (var master : show.getSlideMasters()) {
            collect(master.getShapes(), 0, others);
            for (var layout : master.getSlideLayouts()) {
                collect(layout.getShapes(), 0, others);
            }
        }
        map.replaceAll((name, list) -> Collections.unmodifiableList(list));
        others.replaceAll((name, list) -> Collections.unmodifiableList(list));
        return new ShapeIndex(Collections.unmodifiableMap(map), Collections.unmodifiableMap(others));
    }

    private static void collect(List<XSLFShape> shapes, int slide, Map<String, List<NamedShape>> map) {
        for (XSLFShape shape : shapes) {
            String name = shape.getShapeName();
            if (name != null && !name.isBlank()) {
                map.computeIfAbsent(name, k -> new ArrayList<>()).add(new NamedShape(slide, shape));
            }
            if (shape instanceof XSLFGroupShape group) {
                collect(group.getShapes(), slide, map);
            }
        }
    }

    /**
     * All occurrences of the name in slide order; without a hit on slides the occurrences in
     * notes, slide masters and layouts; empty if there is none.
     */
    @Override
    public List<NamedShape> find(String name) {
        List<NamedShape> onSlides = byName.get(name);
        return onSlides != null ? onSlides : others.getOrDefault(name, List.of());
    }

    /** All names on slides in slide order (without masters, layouts and notes). */
    public Map<String, List<NamedShape>> all() {
        return byName;
    }

    /** Names on slides ({@link #all}). */
    @Override
    public java.util.Set<String> names() {
        return byName.keySet();
    }

    static String kindOf(XSLFShape shape) {
        return switch (shape) {
            case XSLFTable t -> "Tabelle";
            case XSLFGraphicFrame f when f.hasChart() -> "Chart";
            case org.apache.poi.xslf.usermodel.XSLFDiagram d -> "SmartArt";
            case XSLFGroupShape g -> "Gruppe";
            case XSLFPictureShape p -> "Bild";
            case XSLFTextShape t -> "Text";
            case XSLFGraphicFrame f -> "Grafikrahmen";
            default -> "Form";
        };
    }

    /** Kind of a shape ({@link #kindOf}) in the current language, for display. */
    public static String kindLabel(String kind) {
        return switch (kind) {
            case "Tabelle" -> tr("Tabelle");
            case "Chart" -> tr("Chart");
            case "Gruppe" -> tr("Gruppe");
            case "Bild" -> tr("Bild");
            case "Text" -> tr("Text");
            case "Grafikrahmen" -> tr("Grafikrahmen");
            case "SmartArt" -> tr("SmartArt");
            case "Form" -> tr("Form");
            case "Bereich" -> tr("Bereich");
            case "Blatt" -> tr("Blatt");
            case "Textmarke" -> tr("Textmarke");
            case "Dokument" -> tr("Dokument");
            case null -> null;
            default -> kind;
        };
    }
}
