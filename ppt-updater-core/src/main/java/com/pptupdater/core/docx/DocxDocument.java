package com.pptupdater.core.docx;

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
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.xmlbeans.XmlObject;

/**
 * Word-Vorlage ({@code .docx}/{@code .dotx}). Ziele sind Inhaltssteuerelemente (Tag), Textmarken, Tabellen und Bilder
 * bzw. Charts (Alternativtext) und das ganze Dokument ({@value DocxIndex#DOCUMENT}); siehe {@link DocxIndex}.
 */
public final class DocxDocument implements TemplateDocument<DocxTarget> {

    static final String DOTX_CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.template.main+xml";
    static final String DOCX_CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml";

    private final XWPFDocument document;
    private final DocxIndex index;
    private final Map<BindingType, Binder<DocxTarget>> binders = Map.of(
            BindingType.TEXT, new DocxTextBinder(),
            BindingType.TABLE, new DocxTableBinder(),
            BindingType.CHART, new DocxChartBinder(),
            BindingType.IMAGE, new DocxImageBinder());

    private DocxDocument(XWPFDocument document) {
        this.document = document;
        this.index = DocxIndex.of(document);
    }

    /** Öffnet eine Vorlage ({@code .docx} oder {@code .dotx}; Letztere wird als Dokument gespeichert). */
    public static DocxDocument open(byte[] template) throws IOException {
        XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(template));
        document.getPackage().replaceContentType(DOTX_CONTENT_TYPE, DOCX_CONTENT_TYPE);
        return new DocxDocument(document);
    }

    @Override
    public DocumentFormat format() {
        return DocumentFormat.DOCX;
    }

    @Override
    public DocxIndex index() {
        return index;
    }

    @Override
    public Binder<DocxTarget> binder(BindingType type) {
        return binders.get(type);
    }

    /** Word kennt keine festen Seiten; das Protokoll nennt keinen Ort. */
    @Override
    public List<Integer> locations(List<DocxTarget> targets) {
        return List.of();
    }

    /**
     * Sichert Tabellen, Steuerelemente, Zeichnungen und Charts. Texte im ganzen Dokument und in Textmarken sichert
     * das Dokument nicht: der Text-Binder prüft alles, bevor er etwas ändert.
     */
    @Override
    public List<Runnable> snapshot(List<DocxTarget> targets) {
        List<Runnable> restore = new ArrayList<>();
        for (DocxTarget target : targets) {
            XmlObject xml = switch (target) {
                case DocxTarget.Table t -> t.table();
                case DocxTarget.Control c -> c.sdt();
                case DocxTarget.Drawn d -> d.drawing();
                default -> null;
            };
            if (xml != null) {
                XmlObject copy = xml.copy();
                restore.add(() -> xml.set(copy));
            }
            if (target instanceof DocxTarget.Drawn d && d.chart() != null) {
                XmlObject chart = d.chart().getCTChartSpace();
                XmlObject copy = chart.copy();
                restore.add(() -> chart.set(copy));
            }
        }
        return restore;
    }

    @Override
    public boolean altText(DocxTarget target, String text) {
        switch (target) {
            case DocxTarget.Drawn d -> {
                d.props().setDescr(text);
                return true;
            }
            case DocxTarget.Table t -> {
                var pr = t.table().getTblPr() != null ? t.table().getTblPr() : t.table().addNewTblPr();
                (pr.getTblDescription() != null ? pr.getTblDescription() : pr.addNewTblDescription()).setVal(text);
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    @Override
    public String notFound(String name) {
        String hint = index.names().stream()
                .filter(n -> n.equalsIgnoreCase(name) || n.strip().equals(name.strip()))
                .findFirst()
                .map(n -> tr("; gemeint ist vielleicht '%s'", n))
                .orElse("");
        return tr("Ziel '%s' nicht in der Vorlage gefunden (Tag eines Inhaltssteuerelements, Textmarke,"
                + " Alternativtext-Titel einer Tabelle, Name eines Bilds oder Charts, oder '%s')", name,
                DocxIndex.DOCUMENT) + hint;
    }

    @Override
    public POIXMLDocument document() {
        return document;
    }

    @Override
    public void close() throws IOException {
        document.close();
    }
}
