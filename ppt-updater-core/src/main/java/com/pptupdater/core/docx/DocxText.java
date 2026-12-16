package com.pptupdater.core.docx;

import com.pptupdater.core.config.StyleRule;
import com.pptupdater.core.pptx.Placeholder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import javax.xml.namespace.QName;
import org.apache.xmlbeans.XmlCursor;
import org.apache.xmlbeans.XmlObject;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTP;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTR;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTText;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STShd;

/**
 * Text in Word-Absätzen ({@code w:p}). Word verteilt einen Platzhalter wie {@code {stichtag}} oft auf mehrere Runs
 * (Rechtschreibprüfung, Bearbeitungsspuren); ersetzt wird deshalb über den zusammengesetzten Text aller Runs eines
 * Absatzes. Der eingesetzte Wert steht im Run, in dem der Platzhalter beginnt, und übernimmt dessen Formatierung.
 */
public final class DocxText {

    static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    static final String DECLARE = "declare namespace w='" + W + "' ";
    private static final QName T = new QName(W, "t");
    private static final QName BR = new QName(W, "br");
    private static final QName R = new QName(W, "r");
    private static final QName XML_SPACE = new QName("http://www.w3.org/XML/1998/namespace", "space");
    /** Elemente, in die beim Sammeln der Texte eines Absatzes nicht abgestiegen wird (eigene Absätze, Felder). */
    private static final Set<String> SKIP = Set.of("p", "txbxContent", "drawing", "pict", "object", "AlternateContent",
            "instrText", "delText", "rPr", "pPr", "sdtPr");

    private DocxText() {
    }

    /** Ergebnis einer Ersetzung. */
    public record Result(int found, int replaced, List<Placeholder> unresolved, List<CTR> runs) {
    }

    /**
     * Absätze unterhalb eines Elements ohne die Inhalte benannter Ziele (Inhaltssteuerelemente mit Tag, Tabellen mit
     * Alternativtext-Titel): die befüllen ihre eigenen Bindings.
     */
    static List<CTP> paragraphsOutsideTargets(XmlObject root) {
        return paragraphs(root).stream().filter(p -> !insideNamedTarget(p)).toList();
    }

    private static boolean insideNamedTarget(XmlObject paragraph) {
        try (XmlCursor c = paragraph.newCursor()) {
            while (c.toParent()) {
                XmlObject o = c.getObject();
                if (o instanceof org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSdtBlock
                        || o instanceof org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSdtCell
                        || o instanceof org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSdtRow) {
                    if (o.selectPath(DECLARE + "./w:sdtPr/w:tag").length > 0) {
                        return true;
                    }
                } else if (o instanceof org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTbl tbl
                        && tbl.getTblPr() != null && tbl.getTblPr().getTblCaption() != null) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Alle Absätze unterhalb eines Elements (auch in Tabellen, Textfeldern und Inhaltssteuerelementen). */
    static List<CTP> paragraphs(XmlObject root) {
        List<CTP> paragraphs = new ArrayList<>();
        if (root instanceof CTP p) {
            paragraphs.add(p);
        }
        for (XmlObject o : root.selectPath(DECLARE + ".//w:p")) {
            paragraphs.add((CTP) o);
        }
        return paragraphs;
    }

    /** Texte ({@code w:t}) eines Absatzes in Lesereihenfolge, ohne verschachtelte Absätze (Textfelder). */
    static List<CTText> texts(XmlObject paragraph) {
        return texts(paragraph, false);
    }

    /**
     * Texte eines Absatzes.
     *
     * @param skipTagged Inhaltssteuerelemente mit Tag innerhalb des Absatzes auslassen
     */
    static List<CTText> texts(XmlObject paragraph, boolean skipTagged) {
        List<CTText> texts = new ArrayList<>();
        collect(paragraph, texts, skipTagged);
        return texts;
    }

    private static void collect(XmlObject parent, List<CTText> out, boolean skipTagged) {
        try (XmlCursor c = parent.newCursor()) {
            if (!c.toFirstChild()) {
                return;
            }
            do {
                QName name = c.getName();
                XmlObject child = c.getObject();
                if (W.equals(name.getNamespaceURI()) && "t".equals(name.getLocalPart()) && child instanceof CTText t) {
                    out.add(t);
                } else if ("sdt".equals(name.getLocalPart()) && skipTagged
                        && child.selectPath(DECLARE + "./w:sdtPr/w:tag").length > 0) {
                    continue; // Inhaltssteuerelement mit eigenem Binding
                } else if (!SKIP.contains(name.getLocalPart())) {
                    collect(child, out, skipTagged);
                }
            } while (c.toNextSibling());
        }
    }

    /** Texte zwischen zwei Elementen in Dokumentreihenfolge (z. B. Anfang und Ende einer Textmarke). */
    static List<CTText> textsBetween(XmlObject start, java.util.function.Predicate<XmlCursor> isEnd) {
        List<CTText> texts = new ArrayList<>();
        try (XmlCursor c = start.newCursor()) {
            c.toEndToken();
            while (c.toNextToken() != XmlCursor.TokenType.ENDDOC) {
                if (!c.isStart()) {
                    continue;
                }
                if (isEnd.test(c)) {
                    break;
                }
                QName name = c.getName();
                if (T.equals(name) && c.getObject() instanceof CTText t && !insideSkipped(t)) {
                    texts.add(t);
                }
            }
        }
        return texts;
    }

    private static boolean insideSkipped(XmlObject t) {
        try (XmlCursor c = t.newCursor()) {
            c.toParent();
            if (!R.equals(c.getName())) {
                return true;
            }
        }
        return false;
    }

    /** Ersetzt die Platzhalter aller Absätze. */
    public static Result replace(List<CTP> paragraphs, Function<Placeholder, Optional<String>> values) {
        return replace(paragraphs, values, false);
    }

    /** Ersetzt die Platzhalter aller Absätze; mit {@code skipTagged} ohne Inhaltssteuerelemente mit Tag. */
    static Result replace(List<CTP> paragraphs, Function<Placeholder, Optional<String>> values, boolean skipTagged) {
        int found = 0;
        int replaced = 0;
        List<Placeholder> unresolved = new ArrayList<>();
        List<CTR> runs = new ArrayList<>();
        for (CTP p : paragraphs) {
            List<CTText> texts = texts(p, skipTagged);
            Result r = replaceTexts(texts, values);
            found += r.found();
            replaced += r.replaced();
            unresolved.addAll(r.unresolved());
            runs.addAll(r.runs());
        }
        return new Result(found, replaced, unresolved, runs);
    }

    /** Ersetzt Platzhalter in einer Folge von Texten, die zusammen gelesen werden. */
    static Result replaceTexts(List<CTText> texts, Function<Placeholder, Optional<String>> values) {
        if (texts.isEmpty()) {
            return new Result(0, 0, List.of(), List.of());
        }
        StringBuilder all = new StringBuilder();
        int[] starts = new int[texts.size()];
        for (int i = 0; i < texts.size(); i++) {
            starts[i] = all.length();
            all.append(texts.get(i).getStringValue());
        }
        if (all.indexOf("{") < 0) {
            return new Result(0, 0, List.of(), List.of());
        }
        record Match(int start, int end, Placeholder placeholder) {
        }
        List<Match> matches = new ArrayList<>();
        Matcher m = Placeholder.PATTERN.matcher(all);
        while (m.find()) {
            matches.add(new Match(m.start(), m.end(), new Placeholder(m.group(1), m.group(2), m.group())));
        }
        int replaced = 0;
        List<Placeholder> unresolved = new ArrayList<>();
        List<CTR> runs = new ArrayList<>();
        for (int k = matches.size() - 1; k >= 0; k--) {
            Match match = matches.get(k);
            Optional<String> value = values.apply(match.placeholder());
            if (value.isEmpty()) {
                unresolved.addFirst(match.placeholder());
                continue;
            }
            int first = segment(starts, match.start());
            int last = segment(starts, match.end() - 1);
            for (int i = last; i >= first; i--) {
                CTText t = texts.get(i);
                String s = t.getStringValue();
                int from = i == first ? match.start() - starts[i] : 0;
                int to = i == last ? match.end() - starts[i] : s.length();
                String insert = i == first ? value.get() : "";
                set(t, s.substring(0, from) + insert + s.substring(to));
            }
            runs.add(run(texts.get(first)));
            replaced++;
        }
        for (CTText t : texts) {
            if (t.getStringValue().indexOf('\n') >= 0) {
                breakLines(t);
            }
        }
        return new Result(matches.size(), replaced, unresolved, runs.stream().distinct().toList());
    }

    private static int segment(int[] starts, int position) {
        int i = starts.length - 1;
        while (i > 0 && starts[i] > position) {
            i--;
        }
        return i;
    }

    /**
     * Ersetzt den ganzen Text (Inhaltssteuerelement, Textmarke) durch einen Wert: er steht im ersten Text, alle
     * weiteren werden geleert. Zeilenumbrüche werden zu {@code w:br}.
     *
     * @return der Run mit dem Wert
     */
    static CTR setAll(List<CTText> texts, String value) {
        for (int i = 0; i < texts.size(); i++) {
            set(texts.get(i), i == 0 ? value : "");
        }
        if (value.indexOf('\n') >= 0) {
            breakLines(texts.getFirst());
        }
        return run(texts.getFirst());
    }

    /**
     * Fügt hinter {@code anchor} einen Run mit dem Wert ein (leere Textmarke, leeres Steuerelement) und übernimmt die
     * Zeichenformatierung von {@code format}, falls angegeben.
     */
    static void insertRunAfter(XmlObject anchor, CTRPr format, String value) {
        try (XmlCursor c = anchor.newCursor()) {
            c.toEndToken();
            c.toNextToken();
            writeRun(c, format, value);
        }
    }

    /** Fügt als letztes Kind von {@code parent} einen Run mit dem Wert ein. */
    static void appendRun(XmlObject parent, CTRPr format, String value) {
        try (XmlCursor c = parent.newCursor()) {
            c.toEndToken();
            writeRun(c, format, value);
        }
    }

    private static void writeRun(XmlCursor c, CTRPr format, String value) {
        c.beginElement(R);
        if (format != null) {
            try (XmlCursor src = format.newCursor()) {
                src.copyXml(c);
            }
        }
        String[] lines = value.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                c.insertElement(BR);
            }
            c.beginElement(T);
            c.insertAttributeWithValue(XML_SPACE, "preserve");
            c.insertChars(lines[i]);
            c.toNextToken();
        }
    }

    private static void set(CTText t, String value) {
        t.setStringValue(value);
        try (XmlCursor c = t.newCursor()) {
            c.setAttributeText(XML_SPACE, "preserve");
        }
    }

    /** Teilt einen Text mit Zeilenumbrüchen in Texte mit {@code w:br} dazwischen (im selben Run). */
    private static void breakLines(CTText t) {
        String[] lines = t.getStringValue().split("\n", -1);
        set(t, lines[0]);
        try (XmlCursor c = t.newCursor()) {
            c.toEndToken();
            c.toNextToken();
            for (int i = 1; i < lines.length; i++) {
                c.insertElement(BR);
                c.beginElement(T);
                c.insertAttributeWithValue(XML_SPACE, "preserve");
                c.insertChars(lines[i]);
                c.toNextToken();
            }
        }
    }

    /** Run, zu dem ein Text gehört. */
    static CTR run(CTText t) {
        try (XmlCursor c = t.newCursor()) {
            c.toParent();
            return c.getObject() instanceof CTR r ? r : null;
        }
    }

    /** Wendet Schriftfarbe, Hervorhebung (als Schattierung), fett und kursiv einer Regel auf Runs an. */
    static void style(List<CTR> runs, StyleRule rule) {
        style(runs, rule.color(), rule.fill(), rule.bold(), rule.italic());
    }

    /** Schriftfarbe, Schattierung, fett und kursiv für Runs. */
    static void style(List<CTR> runs, String color, String fill, boolean bold, boolean italic) {
        for (CTR r : runs) {
            if (r == null) {
                continue;
            }
            CTRPr pr = r.isSetRPr() ? r.getRPr() : r.addNewRPr();
            if (color != null) {
                while (pr.sizeOfColorArray() > 0) {
                    pr.removeColor(0);
                }
                pr.addNewColor().setVal(color);
            }
            if (fill != null) {
                while (pr.sizeOfShdArray() > 0) {
                    pr.removeShd(0);
                }
                var shd = pr.addNewShd();
                shd.setVal(STShd.CLEAR);
                shd.setColor("auto");
                shd.setFill(fill);
            }
            if (bold) {
                while (pr.sizeOfBArray() > 0) {
                    pr.removeB(0);
                }
                pr.addNewB();
            }
            if (italic) {
                while (pr.sizeOfIArray() > 0) {
                    pr.removeI(0);
                }
                pr.addNewI();
            }
        }
    }

    /** Zeichenformat des letzten Runs vor einem Element im selben Absatz; {@code null}, wenn keiner. */
    static CTRPr formatBefore(XmlObject element) {
        try (XmlCursor c = element.newCursor()) {
            while (c.toPrevSibling()) {
                if (c.getObject() instanceof CTR r && r.isSetRPr()) {
                    return r.getRPr();
                }
            }
        }
        return null;
    }
}
