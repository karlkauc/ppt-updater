package com.pptupdater.core.config;

/**
 * Folien aus einer anderen Präsentation, die am Ende angehängt werden (z. B. Disclaimer oder Anhang).
 *
 * @param file   PowerPoint-Datei, relativ zur Konfiguration oder absolut
 * @param slides Auswahl wie {@code 1-3,5}; leer = alle Folien
 */
public record AppendConfig(String file, String slides) {

    /** Gewählte Foliennummern (1-basiert) bei {@code count} Folien; wirft bei ungültiger Angabe. */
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
