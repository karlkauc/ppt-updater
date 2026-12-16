package com.pptupdater.core.docx;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.document.TemplatePreview;
import com.pptupdater.core.pptx.SlidePreview.ShapeBox;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Dimension2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.xml.namespace.QName;
import org.apache.poi.ooxml.POIXMLDocumentPart;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFPictureData;
import org.apache.xmlbeans.XmlCursor;
import org.apache.xmlbeans.XmlObject;

/**
 * Vereinfachte Vorschau einer Word-Vorlage: Absätze (Schrift, Größe, fett, kursiv, Farbe, Ausrichtung), Tabellen mit
 * Schattierung, Bilder und Chart-Flächen, Kopf- und Fußzeile, umbrochen auf Seiten der Seitengröße des Dokuments. Der
 * Umbruch ist geschätzt und kann von Word abweichen. Ziele (Inhaltssteuerelemente, Textmarken, Tabellen, Bilder, Charts)
 * werden als Kästen geliefert; {@value DocxIndex#DOCUMENT} nicht, weil es das ganze Dokument umfasst.
 */
public final class DocxPreview implements TemplatePreview {

    private static final String WP = "http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing";
    private static final String DECLARE = DocxText.DECLARE + "declare namespace wp='" + WP + "' "
            + "declare namespace a='http://schemas.openxmlformats.org/drawingml/2006/main' "
            + "declare namespace c='http://schemas.openxmlformats.org/drawingml/2006/chart' ";
    private static final String R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final double EMU_PER_POINT = 12700;
    private static final double PAD = 2.5;
    private static final Color BORDER = new Color(0xC8CDD3);
    private static final Graphics2D MEASURE;

    static {
        MEASURE = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics();
        MEASURE.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        MEASURE.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    }

    /** Ziel, zu dem ein Element gehört. */
    private record Tag(String name, String kind) {
    }

    /** Zeichenschritt relativ zum Ursprung eines Blocks. */
    @FunctionalInterface
    private interface Op {
        void draw(Graphics2D g, double x, double y);
    }

    private record Placed(Op op, double x, double y) {
    }

    private record Box(Tag tag, Rectangle2D rect) {
    }

    /** Unteilbarer Abschnitt (Zeile eines Absatzes, Zeile einer Tabelle) mit Zeichenschritten und Zielkästen. */
    private static final class Block {
        final double width;
        double height;
        final List<Placed> ops = new ArrayList<>();
        final List<Box> boxes = new ArrayList<>();

        Block(double width, double height) {
            this.width = width;
            this.height = height;
        }

        void tag(Tag tag) {
            if (tag != null) {
                boxes.add(new Box(tag, new Rectangle2D.Double(0, 0, width, height)));
            }
        }

        void add(Block inner, double x, double y) {
            for (Placed p : inner.ops) {
                ops.add(new Placed(p.op(), p.x() + x, p.y() + y));
            }
            for (Box b : inner.boxes) {
                Rectangle2D r = b.rect();
                boxes.add(new Box(b.tag(), new Rectangle2D.Double(r.getX() + x, r.getY() + y, r.getWidth(),
                        r.getHeight())));
            }
        }
    }

    private static final class Page {
        final Block content;

        Page(double width, double height) {
            content = new Block(width, height);
        }
    }

    private final XWPFDocument document;
    private final Map<XmlObject, Tag> controls = new IdentityHashMap<>();
    private final Map<XmlObject, Tag> tables = new IdentityHashMap<>();
    private final Map<XmlObject, Tag> drawings = new IdentityHashMap<>();
    private final Map<XmlObject, String> chartTitles = new IdentityHashMap<>();
    private final Map<String, Tag> bookmarks = new LinkedHashMap<>();
    private final List<Page> pages = new ArrayList<>();
    private double pageWidth = 595;
    private double pageHeight = 842;

    private DocxPreview(XWPFDocument document) {
        this.document = document;
        for (DocxTarget target : DocxIndex.of(document).all()) {
            Tag tag = new Tag(target.name(), target.kind());
            switch (target) {
                case DocxTarget.Control c -> controls.putIfAbsent(c.sdt(), tag);
                case DocxTarget.Table t -> tables.putIfAbsent(t.table(), tag);
                case DocxTarget.Drawn d -> {
                    drawings.putIfAbsent(d.drawing(), tag);
                    if (d.chart() != null) {
                        StringBuilder title = new StringBuilder();
                        for (XmlObject t : d.chart().getCTChart().selectPath(DECLARE + "./c:title//a:t")) {
                            try (XmlCursor c = t.newCursor()) {
                                title.append(c.getTextValue());
                            }
                        }
                        chartTitles.putIfAbsent(d.drawing(), title.toString());
                    }
                }
                case DocxTarget.Bookmark b -> bookmarks.putIfAbsent(String.valueOf(b.start().getId()), tag);
                case DocxTarget.Document d -> {
                }
            }
        }
        paginate();
    }

    public static DocxPreview open(Path template) throws IOException {
        try (InputStream in = Files.newInputStream(template)) {
            return new DocxPreview(new XWPFDocument(in));
        }
    }

    // --- Seiten --------------------------------------------------------------------------------

    private void paginate() {
        XmlObject body = document.getDocument().getBody();
        double left = 72;
        double right = 72;
        double top = 72;
        double bottom = 72;
        double headerMargin = 36;
        double footerMargin = 36;
        XmlObject[] size = body.selectPath(DECLARE + "./w:sectPr/w:pgSz");
        if (size.length > 0) {
            pageWidth = twips(size[0], "w", pageWidth);
            pageHeight = twips(size[0], "h", pageHeight);
        }
        XmlObject[] margins = body.selectPath(DECLARE + "./w:sectPr/w:pgMar");
        if (margins.length > 0) {
            left = twips(margins[0], "left", left);
            right = twips(margins[0], "right", right);
            top = twips(margins[0], "top", top);
            bottom = twips(margins[0], "bottom", bottom);
            headerMargin = twips(margins[0], "header", headerMargin);
            footerMargin = twips(margins[0], "footer", footerMargin);
        }
        double width = Math.max(100, pageWidth - left - right);
        Block header = stack(document.getHeaderList().isEmpty() ? List.of()
                : blocks(document.getHeaderList().getFirst()._getHdrFtr(), width,
                        document.getHeaderList().getFirst()), width);
        Block footer = stack(document.getFooterList().isEmpty() ? List.of()
                : blocks(document.getFooterList().getFirst()._getHdrFtr(), width,
                        document.getFooterList().getFirst()), width);
        double bodyTop = Math.max(top, headerMargin + header.height + 6);
        double footerTop = pageHeight - footerMargin - footer.height;
        double bodyBottom = Math.min(pageHeight - bottom, footerTop - 6);

        Page page = newPage(header, footer, left, headerMargin, footerTop);
        double y = bodyTop;
        for (Block block : blocks(body, width, document)) {
            if (y + block.height > bodyBottom && y > bodyTop) {
                page = newPage(header, footer, left, headerMargin, footerTop);
                y = bodyTop;
            }
            page.content.add(block, left, y);
            y += block.height;
        }
    }

    private Page newPage(Block header, Block footer, double left, double headerTop, double footerTop) {
        Page page = new Page(pageWidth, pageHeight);
        page.content.add(header, left, headerTop);
        page.content.add(footer, left, footerTop);
        pages.add(page);
        return page;
    }

    /** Blöcke untereinander als ein Block (Kopf- und Fußzeile). */
    private static Block stack(List<Block> blocks, double width) {
        Block all = new Block(width, 0);
        for (Block b : blocks) {
            all.add(b, 0, all.height);
            all.height += b.height;
        }
        return all;
    }

    // --- Blockelemente -------------------------------------------------------------------------

    /** Blöcke der Absätze, Tabellen und Inhaltssteuerelemente eines Containers (Body, Zelle, Kopfzeile). */
    private List<Block> blocks(XmlObject container, double width, POIXMLDocumentPart part) {
        List<Block> blocks = new ArrayList<>();
        try (XmlCursor c = container.newCursor()) {
            if (!c.toFirstChild()) {
                return blocks;
            }
            do {
                XmlObject child = c.getObject();
                switch (c.getName().getLocalPart()) {
                    case "p" -> blocks.addAll(paragraph(child, width, part));
                    case "tbl" -> blocks.addAll(table(child, width, part));
                    case "sdt" -> {
                        XmlObject[] content = child.selectPath(DECLARE + "./w:sdtContent");
                        if (content.length > 0) {
                            List<Block> inner = blocks(content[0], width, part);
                            Tag tag = controls.get(child);
                            inner.forEach(b -> b.tag(tag));
                            blocks.addAll(inner);
                        }
                    }
                    case "customXml" -> blocks.addAll(blocks(child, width, part));
                    default -> {
                    }
                }
            } while (c.toNextSibling());
        }
        return blocks;
    }

    private List<Block> table(XmlObject tbl, double width, POIXMLDocumentPart part) {
        List<Double> grid = new ArrayList<>();
        for (XmlObject col : tbl.selectPath(DECLARE + "./w:tblGrid/w:gridCol")) {
            grid.add(twips(col, "w", 0));
        }
        XmlObject[] rows = tbl.selectPath(DECLARE + "./w:tr");
        int columns = grid.size();
        for (XmlObject row : rows) {
            int count = 0;
            for (XmlObject tc : row.selectPath(DECLARE + "./w:tc")) {
                count += span(tc);
            }
            columns = Math.max(columns, count);
        }
        while (grid.size() < columns) {
            grid.add(0.0);
        }
        double sum = grid.stream().mapToDouble(Double::doubleValue).sum();
        if (sum <= 0 || grid.contains(0.0)) {
            grid.replaceAll(w -> width / Math.max(1, grid.size()));
            sum = width;
        }
        double scale = sum > width || percentWidth(tbl) ? width / sum : 1;
        double[] x = new double[grid.size() + 1];
        for (int i = 0; i < grid.size(); i++) {
            x[i + 1] = x[i] + grid.get(i) * scale;
        }
        Tag tag = tables.get(tbl);
        List<Block> blocks = new ArrayList<>();
        for (XmlObject row : rows) {
            List<Block> cells = new ArrayList<>();
            List<double[]> spans = new ArrayList<>();
            List<Color> fills = new ArrayList<>();
            double height = 12;
            int col = 0;
            for (XmlObject tc : row.selectPath(DECLARE + "./w:tc")) {
                int span = span(tc);
                double from = x[Math.min(col, grid.size())];
                double to = x[Math.min(col + span, grid.size())];
                col += span;
                boolean continued = attribute(tc, "./w:tcPr/w:vMerge", "val") == null
                        && tc.selectPath(DECLARE + "./w:tcPr/w:vMerge").length > 0;
                Block cell = continued ? new Block(to - from, 0) : stack(blocks(tc, to - from - 2 * PAD, part),
                        to - from - 2 * PAD);
                cells.add(cell);
                spans.add(new double[] {from, to});
                fills.add(color(attribute(tc, "./w:tcPr/w:shd", "fill")));
                height = Math.max(height, cell.height + 2 * PAD);
            }
            Block block = new Block(x[x.length - 1], height);
            double h = height;
            for (int i = 0; i < cells.size(); i++) {
                double[] s = spans.get(i);
                Color fill = fills.get(i);
                block.ops.add(new Placed((g, ox, oy) -> {
                    Rectangle2D r = new Rectangle2D.Double(ox + s[0], oy, s[1] - s[0], h);
                    if (fill != null) {
                        g.setColor(fill);
                        g.fill(r);
                    }
                }, 0, 0));
            }
            for (int i = 0; i < cells.size(); i++) {
                block.add(cells.get(i), spans.get(i)[0] + PAD, PAD);
            }
            for (double[] s : spans) {
                block.ops.add(new Placed((g, ox, oy) -> {
                    g.setColor(BORDER);
                    g.setStroke(new BasicStroke(0.5f));
                    g.draw(new Rectangle2D.Double(ox + s[0], oy, s[1] - s[0], h));
                }, 0, 0));
            }
            block.tag(tag);
            blocks.add(block);
        }
        return blocks;
    }

    private static boolean percentWidth(XmlObject tbl) {
        return "pct".equals(attribute(tbl, "./w:tblPr/w:tblW", "type"));
    }

    private static int span(XmlObject tc) {
        String span = attribute(tc, "./w:tcPr/w:gridSpan", "val");
        try {
            return span == null ? 1 : Math.max(1, Integer.parseInt(span));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    // --- Absätze ---------------------------------------------------------------------------------

    /** Zeichenformat eines Runs. */
    private record Style(Font font, Color color) {
    }

    /** Teil einer Zeile: Text oder Zeichnung. */
    private sealed interface Item {
    }

    private record Text(String text, Style style) implements Item {
    }

    private record LineBreak() implements Item {
    }

    private record Drawing(XmlObject drawing, double width, double height) implements Item {
    }

    /** Anfang oder Ende eines Ziels im Fließtext (Textmarke, Inhaltssteuerelement im Absatz). */
    private record Mark(Object key, Tag tag, boolean start) implements Item {
    }

    private static final class Line {
        final List<Placed> ops = new ArrayList<>();
        final List<Box> boxes = new ArrayList<>();
        double x;
        double ascent;
        double height;
    }

    private List<Block> paragraph(XmlObject p, double width, POIXMLDocumentPart part) {
        String styleId = attribute(p, "./w:pPr/w:pStyle", "val");
        boolean title = styleId != null && styleId.matches("(?i).*(title|titel).*");
        boolean heading = styleId != null && styleId.matches("(?i).*(heading|berschrift).*");
        Style base = new Style(new Font(Font.SANS_SERIF, heading || title ? Font.BOLD : Font.PLAIN,
                title ? 20 : heading ? 14 : 11), Color.BLACK);
        List<Item> items = new ArrayList<>();
        items(p, base, part, items);

        double indent = twips(p, "./w:pPr/w:ind", "left", 0);
        double available = Math.max(20, width - indent);
        List<Line> lines = new ArrayList<>();
        Line line = new Line();
        lines.add(line);
        Map<Object, double[]> open = new LinkedHashMap<>();
        for (Item item : items) {
            switch (item) {
                case Text t -> {
                    FontMetrics fm = MEASURE.getFontMetrics(t.style().font());
                    for (String token : t.text().split("(?<= )")) {
                        double w = fm.getStringBounds(token, MEASURE).getWidth();
                        if (line.x + w > available && line.x > 0 && !token.isBlank()) {
                            line = new Line();
                            lines.add(line);
                        }
                        double tx = line.x;
                        Style s = t.style();
                        line.ops.add(new Placed((g, ox, oy) -> {
                            g.setFont(s.font());
                            g.setColor(s.color());
                            g.drawString(token, (float) ox, (float) oy);
                        }, tx, 0));
                        line.x += w;
                        line.ascent = Math.max(line.ascent, fm.getAscent());
                        line.height = Math.max(line.height, fm.getHeight() * 1.1);
                    }
                }
                case LineBreak b -> {
                    if (line.height == 0) {
                        line.height = MEASURE.getFontMetrics(base.font()).getHeight() * 1.1;
                    }
                    line = new Line();
                    lines.add(line);
                }
                case Drawing d -> {
                    double scale = Math.min(1, available / d.width());
                    double w = d.width() * scale;
                    double h = d.height() * scale;
                    if (line.x > 0 && line.x + w > available) {
                        line = new Line();
                        lines.add(line);
                    }
                    double dx = line.x;
                    XmlObject drawing = d.drawing();
                    line.ops.add(new Placed((g, ox, oy) -> drawing(g, drawing, part, ox, oy - h, w, h), dx, 0));
                    Tag tag = drawings.get(drawing);
                    if (tag != null) {
                        line.boxes.add(new Box(tag, new Rectangle2D.Double(dx, -h, w, h)));
                    }
                    line.x += w;
                    line.ascent = Math.max(line.ascent, h);
                    line.height = Math.max(line.height, h + 2);
                }
                case Mark m -> {
                    if (m.start()) {
                        open.put(m.key(), new double[] {lines.size() - 1, line.x});
                    } else if (open.containsKey(m.key())) {
                        double[] from = open.remove(m.key());
                        markBoxes(lines, m.tag(), (int) from[0], from[1], lines.size() - 1, line.x);
                    }
                }
            }
        }
        // Textmarke ohne Ende im selben Absatz: bis zum Absatzende
        for (var entry : open.entrySet()) {
            Tag tag = items.stream().filter(i -> i instanceof Mark m && m.key().equals(entry.getKey()))
                    .map(i -> ((Mark) i).tag()).findFirst().orElse(null);
            markBoxes(lines, tag, (int) entry.getValue()[0], entry.getValue()[1], lines.size() - 1, line.x);
        }
        String jc = attribute(p, "./w:pPr/w:jc", "val");
        double before = twips(p, "./w:pPr/w:spacing", "before", 0);
        double after = twips(p, "./w:pPr/w:spacing", "after", 4);
        List<Block> blocks = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            if (l.height == 0) {
                FontMetrics fm = MEASURE.getFontMetrics(base.font());
                l.height = fm.getHeight() * 1.1;
                l.ascent = fm.getAscent();
            }
            double shift = indent + ("center".equals(jc) ? (available - l.x) / 2
                    : "right".equals(jc) || "end".equals(jc) ? available - l.x : 0);
            double extra = (i == 0 ? before : 0) + (i == lines.size() - 1 ? after : 0);
            Block block = new Block(width, l.height + extra);
            double baseline = (i == 0 ? before : 0) + l.ascent + (l.height - l.ascent) * 0.2;
            for (Placed op : l.ops) {
                block.ops.add(new Placed(op.op(), op.x() + shift, op.y() + baseline));
            }
            for (Box b : l.boxes) {
                Rectangle2D r = b.rect();
                double y = r.getY() < 0 ? baseline + r.getY() : (i == 0 ? before : 0);
                double h = r.getY() < 0 ? r.getHeight() : l.height;
                block.boxes.add(new Box(b.tag(), new Rectangle2D.Double(r.getX() + shift, y,
                        Math.max(4, r.getWidth()), h)));
            }
            blocks.add(block);
        }
        return blocks;
    }

    /** Kästen eines Ziels im Fließtext, je Zeile vom Anfang bis zum Ende. */
    private static void markBoxes(List<Line> lines, Tag tag, int fromLine, double fromX, int toLine, double toX) {
        if (tag == null) {
            return;
        }
        for (int i = fromLine; i <= toLine; i++) {
            Line l = lines.get(i);
            double x1 = i == fromLine ? fromX : 0;
            double x2 = i == toLine ? toX : l.x;
            l.boxes.add(new Box(tag, new Rectangle2D.Double(x1, 0, Math.max(0, x2 - x1), 0)));
        }
    }

    /** Sammelt Texte, Umbrüche, Zeichnungen und Zielmarken eines Absatzes in Lesereihenfolge. */
    private void items(XmlObject parent, Style base, POIXMLDocumentPart part, List<Item> out) {
        try (XmlCursor c = parent.newCursor()) {
            if (!c.toFirstChild()) {
                return;
            }
            do {
                XmlObject child = c.getObject();
                switch (c.getName().getLocalPart()) {
                    case "r" -> run(child, base, part, out);
                    case "hyperlink", "smartTag", "ins", "fldSimple", "customXml" -> items(child, base, part, out);
                    case "sdt" -> {
                        Tag tag = controls.get(child);
                        if (tag != null) {
                            out.add(new Mark(child, tag, true));
                        }
                        for (XmlObject content : child.selectPath(DECLARE + "./w:sdtContent")) {
                            items(content, base, part, out);
                        }
                        if (tag != null) {
                            out.add(new Mark(child, tag, false));
                        }
                    }
                    case "bookmarkStart" -> {
                        String id = c.getAttributeText(new QName(DocxText.W, "id"));
                        Tag tag = bookmarks.get(id);
                        if (tag != null) {
                            out.add(new Mark("bm" + id, tag, true));
                        }
                    }
                    case "bookmarkEnd" -> {
                        String id = c.getAttributeText(new QName(DocxText.W, "id"));
                        Tag tag = bookmarks.get(id);
                        if (tag != null) {
                            out.add(new Mark("bm" + id, tag, false));
                        }
                    }
                    default -> {
                    }
                }
            } while (c.toNextSibling());
        }
    }

    private void run(XmlObject r, Style base, POIXMLDocumentPart part, List<Item> out) {
        Style style = style(r, base);
        try (XmlCursor c = r.newCursor()) {
            if (!c.toFirstChild()) {
                return;
            }
            do {
                switch (c.getName().getLocalPart()) {
                    case "t" -> out.add(new Text(c.getTextValue(), style));
                    case "tab" -> out.add(new Text("    ", style));
                    case "br", "cr" -> out.add(new LineBreak());
                    case "drawing" -> {
                        for (String kind : new String[] {"inline", "anchor"}) {
                            for (XmlObject d : c.getObject().selectPath(DECLARE + "./wp:" + kind)) {
                                XmlObject[] extent = d.selectPath(DECLARE + "./wp:extent");
                                double w = extent.length == 0 ? 150 : emu(extent[0], "cx", 150);
                                double h = extent.length == 0 ? 90 : emu(extent[0], "cy", 90);
                                out.add(new Drawing(d, Math.max(4, w), Math.max(4, h)));
                            }
                        }
                    }
                    default -> {
                    }
                }
            } while (c.toNextSibling());
        }
    }

    private static Style style(XmlObject r, Style base) {
        XmlObject[] pr = r.selectPath(DECLARE + "./w:rPr");
        if (pr.length == 0) {
            return base;
        }
        Font font = base.font();
        int bits = font.getStyle();
        bits = apply(bits, onOff(pr[0], "b"), Font.BOLD);
        bits = apply(bits, onOff(pr[0], "i"), Font.ITALIC);
        float size = font.getSize2D();
        String sz = attribute(pr[0], "./w:sz", "val");
        if (sz != null) {
            try {
                size = Float.parseFloat(sz) / 2;
            } catch (NumberFormatException e) {
                // Standardgröße
            }
        }
        Color color = color(attribute(pr[0], "./w:color", "val"));
        return new Style(font.deriveFont(bits, size), color != null ? color : base.color());
    }

    private static int apply(int bits, java.util.Optional<Boolean> on, int flag) {
        return on.map(b -> b ? bits | flag : bits & ~flag).orElse(bits);
    }

    /** Schalter wie {@code w:b}, {@code w:i}; leer, wenn nicht gesetzt. */
    private static java.util.Optional<Boolean> onOff(XmlObject rPr, String name) {
        XmlObject[] found = rPr.selectPath(DECLARE + "./w:" + name);
        if (found.length == 0) {
            return java.util.Optional.empty();
        }
        try (XmlCursor c = found[0].newCursor()) {
            String val = c.getAttributeText(new QName(DocxText.W, "val"));
            return java.util.Optional.of(val == null || !(val.equals("0") || val.equals("false") || val.equals("off")));
        }
    }

    // --- Zeichnungen -----------------------------------------------------------------------------

    private void drawing(Graphics2D g, XmlObject drawing, POIXMLDocumentPart part, double x, double y, double w,
                         double h) {
        Rectangle2D box = new Rectangle2D.Double(x, y, w, h);
        if (drawing.selectPath(DECLARE + ".//c:chart").length > 0) {
            com.pptupdater.core.xlsx.XlsxPreview.chart(g, box, chartTitles.getOrDefault(drawing, tr("Chart")));
            return;
        }
        for (XmlObject blip : drawing.selectPath(DECLARE + ".//a:blip")) {
            try (XmlCursor c = blip.newCursor()) {
                String id = c.getAttributeText(new QName(R, "embed"));
                if (id != null && part.getRelationById(id) instanceof XWPFPictureData data) {
                    BufferedImage image = ImageIO.read(new ByteArrayInputStream(data.getData()));
                    if (image != null) {
                        g.drawImage(image, (int) Math.round(x), (int) Math.round(y), (int) Math.round(w),
                                (int) Math.round(h), null);
                        return;
                    }
                }
            } catch (IOException | RuntimeException e) {
                // Bildformat ohne Vorschau: Fläche zeichnen
            }
        }
        com.pptupdater.core.xlsx.XlsxPreview.chart(g, box, tr("Bild"));
    }

    // --- Hilfen ----------------------------------------------------------------------------------

    private static String attribute(XmlObject parent, String path, String name) {
        XmlObject[] found = parent.selectPath(DECLARE + path);
        if (found.length == 0) {
            return null;
        }
        try (XmlCursor c = found[0].newCursor()) {
            return c.getAttributeText(new QName(DocxText.W, name));
        }
    }

    private static double twips(XmlObject parent, String path, String name, double fallback) {
        return parse(attribute(parent, path, name), 20, fallback);
    }

    private static double twips(XmlObject element, String name, double fallback) {
        try (XmlCursor c = element.newCursor()) {
            return parse(c.getAttributeText(new QName(DocxText.W, name)), 20, fallback);
        }
    }

    private static double emu(XmlObject element, String name, double fallback) {
        try (XmlCursor c = element.newCursor()) {
            return parse(c.getAttributeText(new QName("", name)), EMU_PER_POINT, fallback);
        }
    }

    private static double parse(String value, double divisor, double fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Double.parseDouble(value) / divisor;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static Color color(String hex) {
        if (hex == null || !hex.matches("[0-9A-Fa-f]{6}")) {
            return null;
        }
        return new Color(Integer.parseInt(hex, 16));
    }

    // --- TemplatePreview -------------------------------------------------------------------------

    @Override
    public int pageCount() {
        return pages.size();
    }

    @Override
    public Dimension2D pageSize(int number) {
        var size = new java.awt.Dimension();
        size.setSize(pageWidth, pageHeight);
        return size;
    }

    @Override
    public String pageLabel(int number) {
        return tr("Seite %d von %d", number, pageCount());
    }

    private Page page(int number) {
        if (number < 1 || number > pages.size()) {
            throw new IllegalArgumentException(tr("Seite %d gibt es nicht (1 bis %d)", number, pages.size()));
        }
        return pages.get(number - 1);
    }

    @Override
    public BufferedImage render(int number, int width) {
        Page page = page(number);
        double scale = width / pageWidth;
        int height = (int) Math.round(pageHeight * scale);
        BufferedImage image = new BufferedImage(width, Math.max(1, height), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, width, height);
            g.scale(scale, scale);
            for (Placed p : page.content.ops) {
                try {
                    p.op().draw(g, p.x(), p.y());
                } catch (RuntimeException e) {
                    // Vorschau ist best effort
                }
            }
        } finally {
            g.dispose();
        }
        return image;
    }

    /** Zielkästen einer Seite; mehrere Teile eines Ziels (Zeilen, Tabellenzeilen) werden zu einem Kasten. */
    @Override
    public List<ShapeBox> shapes(int number) {
        Map<String, Rectangle2D> union = new LinkedHashMap<>();
        Map<String, String> kinds = new LinkedHashMap<>();
        for (Box b : page(number).content.boxes) {
            union.merge(b.tag().name(), b.rect(), (a, c) -> a.createUnion(c));
            kinds.putIfAbsent(b.tag().name(), b.tag().kind());
        }
        List<ShapeBox> boxes = new ArrayList<>();
        union.forEach((name, r) -> boxes.add(new ShapeBox(name, kinds.get(name), r.getX(), r.getY(), r.getWidth(),
                r.getHeight())));
        boxes.sort(java.util.Comparator.comparingDouble((ShapeBox b) -> -b.width() * b.height()));
        return boxes;
    }

    @Override
    public void close() throws IOException {
        document.close();
    }
}
