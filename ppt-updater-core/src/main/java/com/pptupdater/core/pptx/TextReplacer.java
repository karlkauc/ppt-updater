package com.pptupdater.core.pptx;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.apache.xmlbeans.XmlCursor;
import org.apache.xmlbeans.XmlObject;
import org.openxmlformats.schemas.drawingml.x2006.main.CTRegularTextRun;
import org.openxmlformats.schemas.drawingml.x2006.main.CTTextParagraph;

/**
 * Ersetzt Platzhalter in einem Textfeld, ohne die Formatierung zu verlieren.
 *
 * <p>PowerPoint teilt Text oft in mehrere Runs auf, z. B. {@code "{stich"} und {@code "tag}"},
 * nach Rechtschreibprüfung oder Bearbeitung. Darum wird der Text aller zusammenhängenden
 * Runs eines Absatzes gemeinsam durchsucht. Der Ersatztext übernimmt die Formatierung des
 * Runs, in dem der Platzhalter beginnt. Zeilenumbrüche und Felder (z. B. Foliennummer)
 * trennen die Abschnitte und werden nie verändert.
 *
 * <p>Gearbeitet wird auf den Absätzen im XML ({@code a:p}); damit gilt dasselbe für Textfelder,
 * Tabellenzellen und Chart-Titel.
 */
public final class TextReplacer {

    private TextReplacer() {
    }

    /** Ergebnis: gefundene Platzhalter, ersetzte und nicht auflösbare. */
    public record Result(int found, int replaced, List<Placeholder> unresolved) {
    }

    /**
     * Sucht alle Platzhalter, ohne etwas zu ändern.
     */
    public static List<Placeholder> find(XSLFTextShape shape) {
        return find(paragraphs(shape));
    }

    /** Sucht alle Platzhalter in den Absätzen, ohne etwas zu ändern. */
    public static List<Placeholder> find(List<CTTextParagraph> paragraphs) {
        List<Placeholder> found = new ArrayList<>();
        for (List<CTRegularTextRun> segment : segments(paragraphs)) {
            Matcher m = Placeholder.PATTERN.matcher(join(segment));
            while (m.find()) {
                found.add(new Placeholder(m.group(1), m.group(2), m.group()));
            }
        }
        return found;
    }

    /**
     * Ersetzt alle Platzhalter, für die der Resolver einen Wert liefert. Platzhalter ohne
     * Wert bleiben unverändert stehen.
     */
    public static Result replace(XSLFTextShape shape, Function<Placeholder, Optional<String>> resolver) {
        return replace(paragraphs(shape), resolver);
    }

    /** Wie {@link #replace(XSLFTextShape, Function)}, für beliebige Absätze (Tabellenzellen, Chart-Titel). */
    public static Result replace(List<CTTextParagraph> paragraphs, Function<Placeholder, Optional<String>> resolver) {
        return replace(paragraphs, resolver, p -> false, (p, run) -> { });
    }

    /**
     * Wie oben; Werte von Platzhaltern, für die {@code isolate} gilt, stehen danach in einem eigenen Lauf, der an
     * {@code isolated} geht (z. B. um ihn zu verlinken).
     */
    public static Result replace(List<CTTextParagraph> paragraphs, Function<Placeholder, Optional<String>> resolver,
                                 java.util.function.Predicate<Placeholder> isolate,
                                 java.util.function.BiConsumer<Placeholder, CTRegularTextRun> isolated) {
        int found = 0;
        int replaced = 0;
        List<Placeholder> unresolved = new ArrayList<>();
        for (List<CTRegularTextRun> segment : segments(paragraphs)) {
            List<String> texts = segment.stream().map(r -> r.getT() == null ? "" : r.getT()).toList();
            String full = String.join("", texts);
            int[] owner = owners(texts, full.length());

            List<StringBuilder> out = new ArrayList<>();
            texts.forEach(t -> out.add(new StringBuilder()));
            // Lauf, Anfang und Länge eingesetzter Werte, die einen eigenen Lauf bekommen
            record Mark(int run, int start, int length, Placeholder placeholder) {
            }
            List<Mark> marks = new ArrayList<>();
            Matcher m = Placeholder.PATTERN.matcher(full);
            int pos = 0;
            while (m.find()) {
                found++;
                copy(full, pos, m.start(), owner, out);
                var placeholder = new Placeholder(m.group(1), m.group(2), m.group());
                Optional<String> value = resolver.apply(placeholder);
                if (value.isPresent()) {
                    StringBuilder target = out.get(owner[m.start()]);
                    if (isolate.test(placeholder) && !value.get().isEmpty()) {
                        marks.add(new Mark(owner[m.start()], target.length(), value.get().length(), placeholder));
                    }
                    target.append(value.get());
                    replaced++;
                } else {
                    copy(full, m.start(), m.end(), owner, out);
                    unresolved.add(placeholder);
                }
                pos = m.end();
            }
            copy(full, pos, full.length(), owner, out);

            for (int i = 0; i < segment.size(); i++) {
                String updated = out.get(i).toString();
                if (!updated.equals(texts.get(i))) {
                    segment.get(i).setT(updated);
                }
            }
            // von hinten teilen, damit die Positionen davor gültig bleiben
            for (int k = marks.size() - 1; k >= 0; k--) {
                Mark mark = marks.get(k);
                isolated.accept(mark.placeholder(), TextXml.isolate(segment.get(mark.run()), mark.start(),
                        mark.length()));
            }
        }
        return new Result(found, replaced, unresolved);
    }

    /** Kopiert Zeichen in den Run, aus dem sie stammen. */
    private static void copy(String full, int from, int to, int[] owner, List<StringBuilder> out) {
        for (int i = from; i < to; i++) {
            out.get(owner[i]).append(full.charAt(i));
        }
    }

    /** Für jede Zeichenposition der Index des Runs, zu dem sie gehört. */
    private static int[] owners(List<String> texts, int length) {
        int[] owner = new int[length];
        int pos = 0;
        for (int run = 0; run < texts.size(); run++) {
            for (int k = 0; k < texts.get(run).length(); k++) {
                owner[pos++] = run;
            }
        }
        return owner;
    }

    /** Absätze eines Textfelds. */
    public static List<CTTextParagraph> paragraphs(XSLFTextShape shape) {
        // direkt aus dem XML: POIs Absatzliste kennt eingefügte Absätze (Aufzählung je Zeile) nicht
        List<CTTextParagraph> result = new ArrayList<>();
        for (XmlObject p : shape.getXmlObject().selectPath(
                "declare namespace p='http://schemas.openxmlformats.org/presentationml/2006/main' "
                + "declare namespace a='http://schemas.openxmlformats.org/drawingml/2006/main' ./p:txBody/a:p")) {
            if (p instanceof CTTextParagraph paragraph) {
                result.add(paragraph);
            }
        }
        return result;
    }

    /** Alle Absätze ({@code a:p}) unterhalb eines XML-Elements, z. B. eines Chart-Titels. */
    public static List<CTTextParagraph> paragraphsIn(XmlObject xml) {
        List<CTTextParagraph> result = new ArrayList<>();
        for (XmlObject p : xml.selectPath("declare namespace a='http://schemas.openxmlformats.org/drawingml/2006/main'"
                + " .//a:p")) {
            if (p instanceof CTTextParagraph paragraph) {
                result.add(paragraph);
            }
        }
        return result;
    }

    /** Zusammenhängende normale Runs je Absatz in Dokumentreihenfolge; Zeilenumbrüche und Felder trennen. */
    private static List<List<CTRegularTextRun>> segments(List<CTTextParagraph> paragraphs) {
        List<List<CTRegularTextRun>> segments = new ArrayList<>();
        for (CTTextParagraph paragraph : paragraphs) {
            List<CTRegularTextRun> current = new ArrayList<>();
            try (XmlCursor c = paragraph.newCursor()) {
                if (c.toFirstChild()) {
                    do {
                        String name = c.getName().getLocalPart();
                        if (name.equals("r") && c.getObject() instanceof CTRegularTextRun run) {
                            current.add(run);
                        } else if (name.equals("br") || name.equals("fld")) {
                            if (!current.isEmpty()) {
                                segments.add(current);
                                current = new ArrayList<>();
                            }
                        }
                    } while (c.toNextSibling());
                }
            }
            if (!current.isEmpty()) {
                segments.add(current);
            }
        }
        return segments;
    }

    private static String join(List<CTRegularTextRun> runs) {
        StringBuilder sb = new StringBuilder();
        runs.forEach(r -> sb.append(r.getT() == null ? "" : r.getT()));
        return sb.toString();
    }
}
