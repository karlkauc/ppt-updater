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

/** Reads the named shapes of a template (F2), e.g. for the selection in the binding editor. */
public final class TemplateShapes {

    private TemplateShapes() {
    }

    /**
     * A named shape with its kind and all slides it appears on.
     *
     * @param kind     kind such as "Text", "Table", "Chart" (see {@link NamedShape#kind()})
     * @param slides   slides (Excel: sheet number, Word: empty)
     * @param location location as text (Excel and Word, e.g. {@code Risk!B4:D9}); {@code null} for PowerPoint
     */
    public record ShapeInfo(String name, String kind, List<Integer> slides, String location) {

        public ShapeInfo {
            slides = List.copyOf(slides);
        }

        public ShapeInfo(String name, String kind, List<Integer> slides) {
            this(name, kind, slides, null);
        }

        /** Matching binding type or {@code null} if the shape cannot be bound. */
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
     * All named shapes in slide order. For Excel templates the targets (Excel tables, named ranges,
     * objects, sheets; {@code slides} then holds the sheet numbers), for Word templates the targets from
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
