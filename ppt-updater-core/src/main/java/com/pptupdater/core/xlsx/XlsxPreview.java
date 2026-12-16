package com.pptupdater.core.xlsx;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.document.TemplatePreview;
import com.pptupdater.core.pptx.SlidePreview.ShapeBox;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Dimension2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.util.Units;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFClientAnchor;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFPicture;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFShape;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * Vereinfachte Vorschau einer Excel-Vorlage: je Blatt eine Seite mit Zeilen- und Spaltenköpfen, Zellwerten (mit
 * Zahlenformat, Schrift und Füllfarbe), Bildern und Chart-Flächen. Ziele (Excel-Tabellen, benannte Bereiche, Objekte)
 * werden als Kästen geliefert. Gezeigt werden höchstens {@value #MAX_ROWS} Zeilen und {@value #MAX_COLUMNS} Spalten.
 */
public final class XlsxPreview implements TemplatePreview {

    static final int MAX_ROWS = 60;
    static final int MAX_COLUMNS = 26;
    private static final double GUTTER_X = 28;
    private static final double GUTTER_Y = 16;
    private static final Color GRID = new Color(0xE1E4E8);
    private static final Color HEADER = new Color(0xF3F4F6);
    private static final Color HEADER_TEXT = new Color(0x6B7280);
    private static final Color TABLE_HEADER = new Color(0xDCE6F1);
    private static final Color CHART = new Color(0xF5F7FA);
    private static final Color CHART_BORDER = new Color(0xB8C2CC);

    private final XSSFWorkbook workbook;
    private final XlsxIndex index;
    private final List<Layout> layouts = new ArrayList<>();
    private final DataFormatter formatter = new DataFormatter(Locale.getDefault());

    /** Spaltenanfänge und Zeilenanfänge eines Blatts in Punkt (mit Kopfbereich). */
    private record Layout(XSSFSheet sheet, double[] x, double[] y) {

        int columns() {
            return x.length - 1;
        }

        int rows() {
            return y.length - 1;
        }

        double colX(int col) {
            return x[Math.max(0, Math.min(col, columns()))];
        }

        double rowY(int row) {
            return y[Math.max(0, Math.min(row, rows()))];
        }
    }

    private XlsxPreview(XSSFWorkbook workbook) {
        this.workbook = workbook;
        this.index = XlsxIndex.of(workbook);
        formatter.setUseCachedValuesForFormulaCells(true);
        for (int s = 0; s < workbook.getNumberOfSheets(); s++) {
            layouts.add(layout(workbook.getSheetAt(s)));
        }
    }

    public static XlsxPreview open(Path template) throws IOException {
        try (InputStream in = Files.newInputStream(template)) {
            return new XlsxPreview(new XSSFWorkbook(in));
        }
    }

    /** Sichtbarer Ausschnitt: benutzter Bereich, Ziele und Objekte, begrenzt auf MAX_ROWS × MAX_COLUMNS. */
    private Layout layout(XSSFSheet sheet) {
        CellRangeAddress used = XlsxIndex.usedRange(sheet);
        int lastRow = used.getLastRow();
        int lastCol = used.getLastColumn();
        var drawing = sheet.getDrawingPatriarch();
        if (drawing != null) {
            for (XSSFShape shape : drawing.getShapes()) {
                if (shape.getAnchor() instanceof XSSFClientAnchor a) {
                    lastRow = Math.max(lastRow, Math.max(a.getRow1(), a.getRow2()));
                    lastCol = Math.max(lastCol, Math.max(a.getCol1(), a.getCol2()));
                }
            }
        }
        int rows = Math.min(MAX_ROWS, lastRow + 2);
        int cols = Math.min(MAX_COLUMNS, lastCol + 2);
        double[] x = new double[cols + 1];
        x[0] = GUTTER_X;
        for (int c = 0; c < cols; c++) {
            x[c + 1] = x[c] + sheet.getColumnWidthInPixels(c) * 0.75;
        }
        double[] y = new double[rows + 1];
        y[0] = GUTTER_Y;
        for (int r = 0; r < rows; r++) {
            XSSFRow row = sheet.getRow(r);
            y[r + 1] = y[r] + (row != null ? row.getHeightInPoints() : sheet.getDefaultRowHeightInPoints());
        }
        return new Layout(sheet, x, y);
    }

    @Override
    public int pageCount() {
        return layouts.size();
    }

    @Override
    public Dimension2D pageSize(int number) {
        Layout l = layout(number);
        var size = new java.awt.Dimension();
        size.setSize(l.x()[l.columns()] + 1, l.y()[l.rows()] + 1);
        return size;
    }

    @Override
    public String pageLabel(int number) {
        return tr("Blatt %s (%d von %d)", layout(number).sheet().getSheetName(), number, pageCount());
    }

    private Layout layout(int number) {
        if (number < 1 || number > layouts.size()) {
            throw new IllegalArgumentException(tr("Blatt %d gibt es nicht (1 bis %d)", number, layouts.size()));
        }
        return layouts.get(number - 1);
    }

    @Override
    public BufferedImage render(int number, int width) {
        Layout l = layout(number);
        Dimension2D page = pageSize(number);
        double scale = width / page.getWidth();
        int height = (int) Math.round(page.getHeight() * scale);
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
            try {
                draw(g, l);
            } catch (RuntimeException e) {
                // Vorschau ist best effort
            }
        } finally {
            g.dispose();
        }
        return image;
    }

    private void draw(Graphics2D g, Layout l) {
        XSSFSheet sheet = l.sheet();
        double right = l.x()[l.columns()];
        double bottom = l.y()[l.rows()];
        g.setStroke(new BasicStroke(0.5f));
        // Füllfarben und Kopfzeilen von Excel-Tabellen
        for (var table : sheet.getTables()) {
            var start = table.getStartCellReference();
            var end = table.getEndCellReference();
            if (table.getHeaderRowCount() > 0) {
                g.setColor(TABLE_HEADER);
                g.fill(new Rectangle2D.Double(l.colX(start.getCol()), l.rowY(start.getRow()),
                        l.colX(end.getCol() + 1) - l.colX(start.getCol()),
                        l.rowY(start.getRow() + 1) - l.rowY(start.getRow())));
            }
        }
        for (int r = 0; r < l.rows(); r++) {
            XSSFRow row = sheet.getRow(r);
            for (int c = 0; row != null && c < l.columns(); c++) {
                XSSFCell cell = row.getCell(c);
                Color fill = cell == null ? null : fill(cell.getCellStyle());
                if (fill != null) {
                    g.setColor(fill);
                    g.fill(new Rectangle2D.Double(l.colX(c), l.rowY(r), l.colX(c + 1) - l.colX(c),
                            l.rowY(r + 1) - l.rowY(r)));
                }
            }
        }
        // Gitter
        g.setColor(GRID);
        for (int c = 0; c <= l.columns(); c++) {
            g.draw(new Line2D.Double(l.x()[c], GUTTER_Y, l.x()[c], bottom));
        }
        for (int r = 0; r <= l.rows(); r++) {
            g.draw(new Line2D.Double(GUTTER_X, l.y()[r], right, l.y()[r]));
        }
        // Spalten- und Zeilenköpfe
        g.setColor(HEADER);
        g.fill(new Rectangle2D.Double(0, 0, right, GUTTER_Y));
        g.fill(new Rectangle2D.Double(0, 0, GUTTER_X, bottom));
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 8));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(HEADER_TEXT);
        for (int c = 0; c < l.columns(); c++) {
            String name = CellReference.convertNumToColString(c);
            g.drawString(name, (float) ((l.x()[c] + l.x()[c + 1] - fm.stringWidth(name)) / 2),
                    (float) (GUTTER_Y - 4));
        }
        for (int r = 0; r < l.rows(); r++) {
            String name = String.valueOf(r + 1);
            g.drawString(name, (float) (GUTTER_X - 4 - fm.stringWidth(name)),
                    (float) (l.y()[r + 1] - (l.y()[r + 1] - l.y()[r] - fm.getAscent()) / 2 - 1));
        }
        // Zellinhalte
        for (int r = 0; r < l.rows(); r++) {
            XSSFRow row = sheet.getRow(r);
            for (int c = 0; row != null && c < l.columns(); c++) {
                XSSFCell cell = row.getCell(c);
                if (cell != null && cell.getCellType() != CellType.BLANK) {
                    text(g, l, cell, r, c);
                }
            }
        }
        var drawing = sheet.getDrawingPatriarch();
        if (drawing != null) {
            for (XSSFShape shape : drawing.getShapes()) {
                Rectangle2D box = rect(l, shape);
                if (box == null) {
                    continue;
                }
                if (shape instanceof XSSFPicture picture) {
                    picture(g, picture, box);
                } else if (XlsxIndex.chartOf(drawing, shape) != null) {
                    var title = XlsxIndex.chartOf(drawing, shape).getTitleText();
                    chart(g, box, title == null ? null : title.getString());
                } else {
                    g.setColor(CHART_BORDER);
                    g.draw(box);
                }
            }
        }
    }

    private void text(Graphics2D g, Layout l, XSSFCell cell, int r, int c) {
        String text;
        try {
            text = formatter.formatCellValue(cell);
        } catch (RuntimeException e) {
            text = cell.toString();
        }
        if (text == null || text.isEmpty()) {
            return;
        }
        XSSFCellStyle style = cell.getCellStyle();
        XSSFFont font = style.getFont();
        int size = Math.max(6, font.getFontHeightInPoints());
        g.setFont(new Font(Font.SANS_SERIF, (font.getBold() ? Font.BOLD : 0) | (font.getItalic() ? Font.ITALIC : 0),
                size));
        Color color = color(font.getXSSFColor());
        g.setColor(color != null ? color : Color.BLACK);
        FontMetrics fm = g.getFontMetrics();
        double left = l.colX(c);
        double width = l.colX(c + 1) - left;
        // Text läuft wie in Excel in leere Nachbarzellen weiter
        boolean number = cell.getCellType() == CellType.NUMERIC || cell.getCellType() == CellType.FORMULA
                && cell.getCachedFormulaResultType() == CellType.NUMERIC;
        HorizontalAlignment align = style.getAlignment();
        boolean alignRight = align == HorizontalAlignment.RIGHT || align == HorizontalAlignment.GENERAL && number;
        boolean center = align == HorizontalAlignment.CENTER;
        if (!alignRight && !center) {
            for (int next = c + 1; next < l.columns() && fm.stringWidth(text) > width - 4; next++) {
                XSSFCell neighbour = cell.getRow().getCell(next);
                if (neighbour != null && neighbour.getCellType() != CellType.BLANK) {
                    break;
                }
                width = l.colX(next + 1) - left;
            }
        }
        double tx = alignRight ? left + width - 2 - fm.stringWidth(text)
                : center ? left + (width - fm.stringWidth(text)) / 2 : left + 2;
        double top = l.rowY(r);
        double height = l.rowY(r + 1) - top;
        Shape clip = g.getClip();
        g.clip(new Rectangle2D.Double(left, top, width, height));
        g.drawString(text, (float) tx, (float) (top + height - (height - fm.getAscent() + fm.getDescent()) / 2));
        g.setClip(clip);
    }

    private static void picture(Graphics2D g, XSSFPicture picture, Rectangle2D box) {
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(picture.getPictureData().getData()));
            if (img != null) {
                g.drawImage(img, (int) box.getX(), (int) box.getY(), (int) box.getWidth(), (int) box.getHeight(),
                        null);
                return;
            }
        } catch (IOException | RuntimeException e) {
            // Bildformat ohne Vorschau (z. B. EMF): Fläche zeichnen
        }
        chart(g, box, tr("Bild"));
    }

    /** Chart-Fläche mit Titel und angedeuteten Säulen. */
    public static void chart(Graphics2D g, Rectangle2D box, String title) {
        g.setColor(CHART);
        g.fill(box);
        g.setColor(CHART_BORDER);
        g.draw(box);
        double w = box.getWidth();
        double h = box.getHeight();
        double[] bars = {0.45, 0.7, 0.55, 0.85, 0.6};
        double bw = w * 0.6 / (bars.length * 2);
        for (int i = 0; i < bars.length; i++) {
            double bh = (h * 0.55) * bars[i];
            g.fill(new Rectangle2D.Double(box.getX() + w * 0.2 + i * 2 * bw + bw / 2,
                    box.getY() + h * 0.85 - bh, bw, bh));
        }
        if (title != null && !title.isBlank()) {
            g.setColor(new Color(0x374151));
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
            FontMetrics fm = g.getFontMetrics();
            g.drawString(title, (float) (box.getX() + (w - fm.stringWidth(title)) / 2),
                    (float) (box.getY() + fm.getAscent() + 4));
        }
    }

    /** Fläche eines Objekts der Zeichnungsebene in Punkt; {@code null}, wenn der Anker unbekannt ist. */
    private static Rectangle2D rect(Layout l, XSSFShape shape) {
        if (!(shape.getAnchor() instanceof XSSFClientAnchor a)) {
            return null;
        }
        double x1 = l.colX(a.getCol1()) + (double) a.getDx1() / Units.EMU_PER_POINT;
        double y1 = l.rowY(a.getRow1()) + (double) a.getDy1() / Units.EMU_PER_POINT;
        double x2 = l.colX(a.getCol2()) + (double) a.getDx2() / Units.EMU_PER_POINT;
        double y2 = l.rowY(a.getRow2()) + (double) a.getDy2() / Units.EMU_PER_POINT;
        if (x2 <= x1 || y2 <= y1) {
            x2 = x1 + 150;
            y2 = y1 + 90;
        }
        return new Rectangle2D.Double(x1, y1, x2 - x1, y2 - y1);
    }

    private static Color fill(XSSFCellStyle style) {
        if (style == null || style.getFillPattern() != FillPatternType.SOLID_FOREGROUND) {
            return null;
        }
        return color(style.getFillForegroundColorColor());
    }

    private static Color color(XSSFColor color) {
        if (color == null) {
            return null;
        }
        byte[] rgb = color.getRGBWithTint();
        if (rgb == null || rgb.length < 3) {
            return null;
        }
        int o = rgb.length == 4 ? 1 : 0;
        return new Color(rgb[o] & 0xFF, rgb[o + 1] & 0xFF, rgb[o + 2] & 0xFF);
    }

    @Override
    public List<ShapeBox> shapes(int number) {
        Layout l = layout(number);
        List<ShapeBox> boxes = new ArrayList<>();
        for (XlsxTarget target : index.all()) {
            if (target.sheet() != l.sheet()) {
                continue;
            }
            switch (target) {
                case XlsxTarget.Range r when !r.wholeSheet() -> {
                    var area = r.area();
                    if (area.getFirstRow() >= l.rows() || area.getFirstColumn() >= l.columns()) {
                        continue;
                    }
                    double x = l.colX(area.getFirstColumn());
                    double y = l.rowY(area.getFirstRow());
                    boxes.add(new ShapeBox(r.name(), r.kind(), x, y, l.colX(area.getLastColumn() + 1) - x,
                            l.rowY(area.getLastRow() + 1) - y));
                }
                case XlsxTarget.Drawn d -> {
                    Rectangle2D box = rect(l, d.shape());
                    if (box != null) {
                        boxes.add(new ShapeBox(d.name(), d.kind(), box.getX(), box.getY(), box.getWidth(),
                                box.getHeight()));
                    }
                }
                default -> {
                }
            }
        }
        // Bereiche zuerst zeichnen, damit kleinere Kästen darüber anklickbar bleiben
        boxes.sort(java.util.Comparator.comparingDouble((ShapeBox b) -> -b.width() * b.height()));
        return boxes;
    }

    @Override
    public void close() throws IOException {
        workbook.close();
    }
}
