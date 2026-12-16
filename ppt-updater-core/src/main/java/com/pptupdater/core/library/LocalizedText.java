package com.pptupdater.core.library;

import com.pptupdater.core.i18n.I18n;

/**
 * Text auf Deutsch und Englisch, z. B. Titel oder Beschreibung einer Bibliotheks-Abfrage.
 *
 * @param de deutscher Text; leer, wenn nicht angegeben
 * @param en englischer Text; leer, wenn nicht angegeben
 */
public record LocalizedText(String de, String en) {

    public static final LocalizedText EMPTY = new LocalizedText("", "");

    public LocalizedText {
        de = de == null ? "" : de.strip();
        en = en == null ? "" : en.strip();
    }

    /** Text in der eingestellten Sprache; fehlt er, der in der anderen Sprache. */
    public String current() {
        return get(I18n.english());
    }

    /** Text in der gewünschten Sprache; fehlt er, der in der anderen Sprache. */
    public String get(boolean english) {
        String preferred = english ? en : de;
        return preferred.isEmpty() ? (english ? de : en) : preferred;
    }

    /** true, wenn keine Sprache belegt ist. */
    public boolean isEmpty() {
        return de.isEmpty() && en.isEmpty();
    }
}
