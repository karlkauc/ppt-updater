package com.pptupdater.core.config;

/**
 * Slides from another presentation that are appended at the end (e.g. disclaimer or appendix).
 *
 * @param file   PowerPoint file, relative to the configuration or absolute
 * @param slides selection such as {@code 1-3,5}; empty = all slides
 */
public record AppendConfig(String file, String slides) {

    /** Selected slide numbers (1-based) for {@code count} slides; throws for an invalid selection. */
    public java.util.List<Integer> selection(int count) {
        java.util.List<Integer> result = new java.util.ArrayList<>();
        if (slides == null || slides.isBlank()) {
            for (int i = 1; i <= count; i++) {
                result.add(i);
            }
            return result;
        }
        for (String part : slides.split(",")) {
            String p = part.strip();
            String[] range = p.split("-", -1);
            try {
                int from = Integer.parseInt(range[0].strip());
                int to = range.length > 1 ? Integer.parseInt(range[1].strip()) : from;
                if (range.length > 2 || from < 1 || to < from || to > count) {
                    throw new NumberFormatException();
                }
                for (int i = from; i <= to; i++) {
                    result.add(i);
                }
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException(com.pptupdater.core.i18n.I18n.tr(
                        "Folienauswahl '%s' ungültig (z. B. 1-3,5; die Datei hat %d Folien)", slides, count));
            }
        }
        return result;
    }
}
