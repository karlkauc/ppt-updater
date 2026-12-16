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
 * Alle benannten Shapes einer Präsentation, auch in Gruppen. Die Bindung erfolgt über den
 * Namen aus dem Auswahlbereich von PowerPoint, nicht über die Foliennummer.
 *
 * <p>Ein Name darf auf mehreren Folien vorkommen (z. B. der Stichtag in jeder Fußzeile);
 * das Binding gilt dann für alle Vorkommen.
 *
 * <p>Gibt es den Namen auf keiner Folie, werden auch Folienmaster, Layouts (Foliennummer 0) und
 * Notizenseiten (Nummer der zugehörigen Folie) durchsucht, z. B. für einen Stand-Vermerk im Master.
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
     * Alle Vorkommen des Namens in Folienreihenfolge; ohne Treffer auf Folien die Vorkommen in
     * Notizen, Folienmaster und Layouts; leer, wenn es keins gibt.
     */
    @Override
    public List<NamedShape> find(String name) {
        List<NamedShape> onSlides = byName.get(name);
        return onSlides != null ? onSlides : others.getOrDefault(name, List.of());
    }

    /** Alle Namen auf Folien in Folienreihenfolge (ohne Master, Layouts und Notizen). */
    public Map<String, List<NamedShape>> all() {
        return byName;
    }

    /** Namen auf Folien ({@link #all}). */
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

    /** Art eines Shapes ({@link #kindOf}) in der eingestellten Sprache, für die Anzeige. */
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
