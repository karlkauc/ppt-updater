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
 * Replaces placeholders in a text box without losing the formatting.
 *
 * <p>PowerPoint often splits text into several runs, e.g. {@code "{asOf"} and {@code "Date}"},
 * after spell checking or editing. Therefore the text of all connected runs of a paragraph
 * is searched together. The replacement takes over the formatting of the run in which
 * the placeholder starts. Line breaks and fields (e.g. slide number) separate the sections
 * and are never changed.
 *
 * <p>It works on the paragraphs in the XML ({@code a:p}); so the same applies to text boxes,
 * table cells and chart titles.
 */
public final class TextReplacer {

    private TextReplacer() {
    }

    /** Result: placeholders found, replaced and unresolvable. */
    public record Result(int found, int replaced, List<Placeholder> unresolved) {
    }

    /**
     * Finds all placeholders without changing anything.
     */
    public static List<Placeholder> find(XSLFTextShape shape) {
        return find(paragraphs(shape));
    }

    /** Finds all placeholders in the paragraphs without changing anything. */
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
     * Replaces all placeholders for which the resolver returns a value. Placeholders without
     * a value stay unchanged.
     */
    public static Result replace(XSLFTextShape shape, Function<Placeholder, Optional<String>> resolver) {
        return replace(paragraphs(shape), resolver);
    }

    /** Like {@link #replace(XSLFTextShape, Function)}, for any paragraphs (table cells, chart titles). */
    public static Result replace(List<CTTextParagraph> paragraphs, Function<Placeholder, Optional<String>> resolver) {
        return replace(paragraphs, resolver, p -> false, (p, run) -> { });
    }

    /**
     * As above; values of placeholders for which {@code isolate} holds end up in a run of their own, which is
     * passed to {@code isolated} (e.g. to link it).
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
            // run, start and length of inserted values that get a run of their own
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
            // split from the end so the positions before stay valid
            for (int k = marks.size() - 1; k >= 0; k--) {
                Mark mark = marks.get(k);
                isolated.accept(mark.placeholder(), TextXml.isolate(segment.get(mark.run()), mark.start(),
                        mark.length()));
            }
        }
        return new Result(found, replaced, unresolved);
    }

    /** Copies characters into the run they come from. */
    private static void copy(String full, int from, int to, int[] owner, List<StringBuilder> out) {
        for (int i = from; i < to; i++) {
            out.get(owner[i]).append(full.charAt(i));
        }
    }

    /** For every character position the index of the run it belongs to. */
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

    /** Paragraphs of a text box. */
    public static List<CTTextParagraph> paragraphs(XSLFTextShape shape) {
        // directly from the XML: POI's paragraph list does not know inserted paragraphs (bullet per row)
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

    /** All paragraphs ({@code a:p}) below an XML element, e.g. a chart title. */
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

    /** Connected normal runs per paragraph in document order; line breaks and fields separate them. */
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
