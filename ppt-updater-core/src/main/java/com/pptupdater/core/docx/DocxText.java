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
 * Text in Word paragraphs ({@code w:p}). Word often splits a placeholder such as {@code {asOfDate}} over several runs
 * (spell checking, tracked changes); replacing therefore works on the combined text of all runs of a
 * paragraph. The inserted value goes into the run in which the placeholder starts and takes over its formatting.
 */
public final class DocxText {

    static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    static final String DECLARE = "declare namespace w='" + W + "' ";
    private static final QName T = new QName(W, "t");
    private static final QName BR = new QName(W, "br");
    private static final QName R = new QName(W, "r");
    private static final QName XML_SPACE = new QName("http://www.w3.org/XML/1998/namespace", "space");
    /** Elements not descended into when collecting the texts of a paragraph (own paragraphs, fields). */
    private static final Set<String> SKIP = Set.of("p", "txbxContent", "drawing", "pict", "object", "AlternateContent",
            "instrText", "delText", "rPr", "pPr", "sdtPr");

    private DocxText() {
    }

    /** Result of a replacement. */
    public record Result(int found, int replaced, List<Placeholder> unresolved, List<CTR> runs) {
    }

    /**
     * Paragraphs below an element without the content of named targets (content controls with a tag, tables with an
     * alternative text title): those are filled by their own bindings.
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

    /** All paragraphs below an element (also in tables, text boxes and content controls). */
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

    /** Texts ({@code w:t}) of a paragraph in reading order, without nested paragraphs (text boxes). */
    static List<CTText> texts(XmlObject paragraph) {
        return texts(paragraph, false);
    }

    /**
     * Texts of a paragraph.
     *
     * @param skipTagged leave out content controls with a tag inside the paragraph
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
                    continue; // content control with its own binding
                } else if (!SKIP.contains(name.getLocalPart())) {
                    collect(child, out, skipTagged);
                }
            } while (c.toNextSibling());
        }
    }

    /** Texts between two elements in document order (e.g. start and end of a bookmark). */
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

    /** Replaces the placeholders of all paragraphs. */
    public static Result replace(List<CTP> paragraphs, Function<Placeholder, Optional<String>> values) {
        return replace(paragraphs, values, false);
    }

    /** Replaces the placeholders of all paragraphs; with {@code skipTagged} without content controls with a tag. */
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

    /** Replaces placeholders in a sequence of texts that are read together. */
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
     * Replaces the whole text (content control, bookmark) with a value: it goes into the first text, all
     * others are emptied. Line breaks become {@code w:br}.
     *
     * @return the run with the value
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
     * Inserts a run with the value after {@code anchor} (empty bookmark, empty content control) and takes over the
     * character formatting of {@code format}, if given.
     */
    static void insertRunAfter(XmlObject anchor, CTRPr format, String value) {
        try (XmlCursor c = anchor.newCursor()) {
            c.toEndToken();
            c.toNextToken();
            writeRun(c, format, value);
        }
    }

    /** Inserts a run with the value as the last child of {@code parent}. */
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

    /** Splits a text with line breaks into texts with {@code w:br} in between (in the same run). */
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

    /** Run a text belongs to. */
    static CTR run(CTText t) {
        try (XmlCursor c = t.newCursor()) {
            c.toParent();
            return c.getObject() instanceof CTR r ? r : null;
        }
    }

    /** Applies font color, highlight (as shading), bold and italic of a rule to runs. */
    static void style(List<CTR> runs, StyleRule rule) {
        style(runs, rule.color(), rule.fill(), rule.bold(), rule.italic());
    }

    /** Font color, shading, bold and italic for runs. */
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

    /** Character format of the last run before an element in the same paragraph; {@code null} if there is none. */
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
