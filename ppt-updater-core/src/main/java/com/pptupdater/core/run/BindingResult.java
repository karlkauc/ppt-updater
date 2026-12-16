package com.pptupdater.core.run;

import com.pptupdater.core.config.BindingType;
import java.util.List;

/**
 * Protokolleintrag eines Bindings. Über Quelle und Abfrage lässt sich jede Zahl im Ergebnis
 * auf ihre Herkunft zurückführen.
 *
 * @param shape      Name des Shapes
 * @param type       Binding-Typ
 * @param status     Ergebnis
 * @param slides     Folien, auf denen das Shape vorkommt
 * @param source     Datenquelle, falls vorhanden
 * @param query      ausgeführte Abfrage, falls vorhanden
 * @param rows       Anzahl gelieferter Zeilen, falls eine Abfrage lief
 * @param durationMs Dauer des Bindings inklusive Abfrage
 * @param messages   Hinweise, Warnungen bzw. Fehlermeldung
 * @param origins    Herkunft jedes eingesetzten Werts (Text-Bindings)
 * @param dataSha256 Prüfsumme des Abfrageergebnisses; belegt, mit welchem Datenstand gearbeitet wurde
 * @param libraryQuery Bibliotheks-Abfrage ({@code bibliothek:id}), falls die Abfrage aus der Bibliothek kam
 * @param querySha256  Prüfsumme des SQL-Texts der Bibliotheks-Abfrage; belegt, welche Fassung lief
 */
public record BindingResult(
        String shape,
        BindingType type,
        BindingStatus status,
        List<Integer> slides,
        String source,
        String query,
        Integer rows,
        long durationMs,
        List<String> messages,
        List<ValueOrigin> origins,
        String dataSha256,
        String libraryQuery,
        String querySha256) {

    /** Ohne Bibliotheks-Abfrage. */
    public BindingResult(String shape, BindingType type, BindingStatus status, List<Integer> slides, String source,
                         String query, Integer rows, long durationMs, List<String> messages, List<ValueOrigin> origins,
                         String dataSha256) {
        this(shape, type, status, slides, source, query, rows, durationMs, messages, origins, dataSha256, null, null);
    }

    /** Ohne Herkunftsangaben. */
    public BindingResult(String shape, BindingType type, BindingStatus status, List<Integer> slides, String source,
                         String query, Integer rows, long durationMs, List<String> messages) {
        this(shape, type, status, slides, source, query, rows, durationMs, messages, null, null);
    }

    /** Kopie mit Angaben zur Bibliotheks-Abfrage. */
    public BindingResult withLibrary(String ref, String sha256) {
        return new BindingResult(shape, type, status, slides, source, query, rows, durationMs, messages, origins,
                dataSha256, ref, sha256);
    }

    public BindingResult {
        origins = origins == null ? List.of() : List.copyOf(origins);
        // leere Listen fehlen im gespeicherten JSON
        slides = slides == null ? List.of() : List.copyOf(slides);
        messages = messages == null ? List.of() : List.copyOf(messages);
    }
}
