package com.pptupdater.core.xlsx;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.binding.Binder;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.document.DocumentFormat;
import com.pptupdater.core.document.TemplateDocument;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.poi.ooxml.POIXMLDocument;
import org.apache.poi.xssf.usermodel.XSSFConnector;
import org.apache.poi.xssf.usermodel.XSSFGraphicFrame;
import org.apache.poi.xssf.usermodel.XSSFPicture;
import org.apache.poi.xssf.usermodel.XSSFShapeGroup;
import org.apache.poi.xssf.usermodel.XSSFSimpleShape;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.xmlbeans.XmlObject;
import org.openxmlformats.schemas.drawingml.x2006.main.CTNonVisualDrawingProps;

/**
 * Excel template: targets are Excel tables, named ranges, objects of the drawing layer (charts, images, shapes)
 * and whole sheets ({@link XlsxIndex}). After filling, Excel recalculates all formulas when the file is opened.
 */
public final class XlsxDocument implements TemplateDocument<XlsxTarget> {

    static final String XLTX_CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.template.main+xml";
    static final String XLSX_CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml";

    private final XSSFWorkbook workbook;
    private final Map<BindingType, Binder<XlsxTarget>> binders;
    private XlsxIndex index;

    private XlsxDocument(XSSFWorkbook workbook) {
        this.workbook = workbook;
        this.index = XlsxIndex.of(workbook);
        Runnable reindex = () -> index = XlsxIndex.of(workbook);
        this.binders = Map.of(
                BindingType.TEXT, new XlsxTextBinder(),
                BindingType.TABLE, new XlsxTableBinder(reindex),
                BindingType.CHART, new XlsxChartBinder(),
                BindingType.IMAGE, new XlsxImageBinder());
    }

    /** Opens a template ({@code .xlsx} or {@code .xltx}; the latter is saved as a workbook). */
    public static XlsxDocument open(byte[] template) throws IOException {
        XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(template));
        workbook.getPackage().replaceContentType(XLTX_CONTENT_TYPE, XLSX_CONTENT_TYPE);
        return new XlsxDocument(workbook);
    }

    @Override
    public DocumentFormat format() {
        return DocumentFormat.XLSX;
    }

    @Override
    public XlsxIndex index() {
        return index;
    }

    @Override
    public Binder<XlsxTarget> binder(BindingType type) {
        return binders.get(type);
    }

    /** Blattnummern (ab 1). */
    @Override
    public List<Integer> locations(List<XlsxTarget> targets) {
        return targets.stream().map(XlsxTarget::sheetNumber).distinct().toList();
    }

    /**
     * Backs up objects of the drawing layer (shape and chart). Cells are not backed up by the document: the binders
     * check everything before they change a cell.
     */
    @Override
    public List<Runnable> snapshot(List<XlsxTarget> targets) {
        List<Runnable> restore = new ArrayList<>();
        for (XlsxTarget target : targets) {
            if (target instanceof XlsxTarget.Drawn d) {
                XmlObject xml = xml(d);
                if (xml != null) {
                    XmlObject copy = xml.copy();
                    restore.add(() -> xml.set(copy));
                }
                if (d.chart() != null) {
                    XmlObject chart = d.chart().getCTChartSpace();
                    XmlObject copy = chart.copy();
                    restore.add(() -> chart.set(copy));
                }
            }
        }
        return restore;
    }

    @Override
    public boolean altText(XlsxTarget target, String text) {
        if (!(target instanceof XlsxTarget.Drawn d)) {
            return false;
        }
        CTNonVisualDrawingProps props = cNvPr(d);
        if (props == null) {
            return false;
        }
        props.setDescr(text);
        return true;
    }

    @Override
    public String notFound(String name) {
        String hint = index.names().stream()
                .filter(n -> n.equalsIgnoreCase(name) || n.strip().equals(name.strip()))
                .findFirst()
                .map(n -> tr("; gemeint ist vielleicht '%s'", n))
                .orElse("");
        return tr("Ziel '%s' nicht in der Vorlage gefunden (Excel-Tabelle, benannter Bereich, Objektname oder"
                + " Blattname)", name) + hint;
    }

    @Override
    public void finish() {
        workbook.setForceFormulaRecalculation(true);
    }

    @Override
    public POIXMLDocument document() {
        return workbook;
    }

    @Override
    public void close() throws IOException {
        workbook.close();
    }

    private static XmlObject xml(XlsxTarget.Drawn d) {
        return switch (d.shape()) {
            case XSSFSimpleShape s -> s.getCTShape();
            case XSSFPicture p -> p.getCTPicture();
            case XSSFGraphicFrame f -> f.getCTGraphicalObjectFrame();
            case XSSFConnector c -> c.getCTConnector();
            case XSSFShapeGroup g -> g.getCTGroupShape();
            default -> null;
        };
    }

    static CTNonVisualDrawingProps cNvPr(XlsxTarget.Drawn d) {
        return switch (d.shape()) {
            case XSSFSimpleShape s -> s.getCTShape().getNvSpPr().getCNvPr();
            case XSSFPicture p -> p.getCTPicture().getNvPicPr().getCNvPr();
            case XSSFGraphicFrame f -> f.getCTGraphicalObjectFrame().getNvGraphicFramePr().getCNvPr();
            case XSSFConnector c -> c.getCTConnector().getNvCxnSpPr().getCNvPr();
            case XSSFShapeGroup g -> g.getCTGroupShape().getNvGrpSpPr().getCNvPr();
            default -> null;
        };
    }
}
