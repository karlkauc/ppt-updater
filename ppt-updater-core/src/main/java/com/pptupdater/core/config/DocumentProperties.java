package com.pptupdater.core.config;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Dokumenteigenschaften der Ausgabe (Datei → Informationen in PowerPoint). Alle Texte dürfen Platzhalter wie
 * {@code {asOfDate}} enthalten; leere Angaben übernehmen den Wert der Vorlage.
 *
 * @param title    Titel
 * @param subject  Thema
 * @param author   Autor
 * @param keywords Stichwörter
 * @param category Kategorie
 * @param status   Status, z. B. „Entwurf“ oder „Final“
 * @param custom   benutzerdefinierte Eigenschaften (Name → Text), z. B. {@code "Stichtag": "{asOfDate}"}
 */
public record DocumentProperties(String title, String subject, String author, String keywords, String category,
                                 String status, Map<String, String> custom) {

    public DocumentProperties {
        custom = custom == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(custom));
    }
}
