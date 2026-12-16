package com.pptupdater.core.library;

import com.pptupdater.core.i18n.I18n;

/**
 * Text in German and English, e.g. title or description of a library query.
 *
 * @param de German text; empty if not given
 * @param en English text; empty if not given
 */
public record LocalizedText(String de, String en) {

    public static final LocalizedText EMPTY = new LocalizedText("", "");

    public LocalizedText {
        de = de == null ? "" : de.strip();
        en = en == null ? "" : en.strip();
    }

    /** Text in the selected language; if missing, the one in the other language. */
    public String current() {
        return get(I18n.english());
    }

    /** Text in the requested language; if missing, the one in the other language. */
    public String get(boolean english) {
        String preferred = english ? en : de;
        return preferred.isEmpty() ? (english ? de : en) : preferred;
    }

    /** true if no language is set. */
    public boolean isEmpty() {
        return de.isEmpty() && en.isEmpty();
    }
}
