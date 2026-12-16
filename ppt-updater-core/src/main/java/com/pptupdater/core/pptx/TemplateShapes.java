package com.pptupdater.core.pptx;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.BindingType;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.xslf.usermodel.XMLSlideShow;

/** Liest die benannten Shapes einer Vorlage (F2), z. B. für die Auswahl im Binding-Editor. */
public final class TemplateShapes {

    private TemplateShapes() {
    }

    /**
     * Ein benanntes Shape mit Art und allen Folien, auf denen es vorkommt.
     *
     * @param kind     Art wie „Text“, „Tabelle“, „Chart“ (siehe {@link NamedShape#kind()})
     * @param slides   Folien (Excel: Blattnummer, Word: leer)
     * @param location Ort als Text (Excel und Word, z. B. {@code Risiko!B4:D9}); {@code null} bei PowerPoint
     */
    public record ShapeInfo(String name, String kind, List<Integer> slides, String location) {

        public ShapeInfo {
            slides = List.copyOf(slides);
        }

        public ShapeInfo(String name, String kind, List<Integer> slides) {
            this(name, kind, slides, null);
        }

        /** Passender Binding-Typ oder {@code null}, wenn sich das Shape nicht binden lässt. */
        public BindingType suggestedType() {
            return switch (kind) {
                case "Text", "SmartArt", "Textmarke", "Dokument", "Blatt" -> BindingType.TEXT;
                case "Tabelle", "Bereich" -> BindingType.TABLE;
                case "Chart" -> BindingType.CHART;
                case "Bild" -> BindingType.IMAGE;
                case "Form", "Gruppe" -> BindingType.SHAPE;
                default -> null;
            };
        }
    }

    /**
     * Alle benannten Shapes in Folienreihenfolge. Bei Excel-Vorlagen die Ziele (Excel-Tabellen, benannte Bereiche,
     * Objekte, Blätter; {@code slides} enthält dann die Blattnummern), bei Word-Vorlagen die Ziele aus
     * {@link com.pptupdater.core.docx.DocxIndex}.
     */
    public static List<ShapeInfo> read(Path template) throws IOException {
        if (com.pptupdater.core.document.DocumentFormat.of(template)
                .orElse(null) == com.pptupdater.core.document.DocumentFormat.XLSX) {
            try (InputStream in = Files.newInputStream(template);
                 var workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook(in)) {
                List<ShapeInfo> shapes = new ArrayList<>();
                for (var target : com.pptupdater.core.xlsx.XlsxIndex.of(workbook).all()) {
                    shapes.add(new ShapeInfo(target.name(), target.kind(), List.of(target.sheetNumber()),
                            target.location()));
                }
                return shapes;
            } catch (RuntimeException e) {
                throw new IOException(tr("Vorlage nicht lesbar: %s", e.getMessage()), e);
            }
        }
        if (com.pptupdater.core.document.DocumentFormat.of(template)
                .orElse(null) == com.pptupdater.core.document.DocumentFormat.DOCX) {
            try (InputStream in = Files.newInputStream(template);
                 var document = new org.apache.poi.xwpf.usermodel.XWPFDocument(in)) {
                List<ShapeInfo> shapes = new ArrayList<>();
                for (var target : com.pptupdater.core.docx.DocxIndex.of(document).all()) {
                    shapes.add(new ShapeInfo(target.name(), target.kind(), List.of(),
                            target instanceof com.pptupdater.core.docx.DocxTarget.Document ? target.location()
                                    : target.part().label()));
                }
                return shapes;
            } catch (RuntimeException e) {
                throw new IOException(tr("Vorlage nicht lesbar: %s", e.getMessage()), e);
            }
        }
        try (InputStream in = Files.newInputStream(template); XMLSlideShow show = new XMLSlideShow(in)) {
            List<ShapeInfo> shapes = new ArrayList<>();
            ShapeIndex.of(show).all().forEach((name, occurrences) -> shapes.add(new ShapeInfo(name,
                    occurrences.getFirst().kind(),
                    occurrences.stream().map(NamedShape::slideNumber).distinct().toList())));
            return shapes;
        } catch (RuntimeException e) {
            throw new IOException(tr("Vorlage nicht lesbar: %s", e.getMessage()), e);
        }
    }
}
