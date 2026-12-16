package com.pptupdater.core.document;

import com.pptupdater.core.binding.Binder;
import com.pptupdater.core.binding.BindingReport;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.run.BindingResult;
import com.pptupdater.core.run.RunException;
import java.io.Closeable;
import java.util.List;
import java.util.Map;
import org.apache.poi.ooxml.POIXMLDocument;

/**
 * Geöffnete Vorlage eines Formats. Die Engine ({@code PptUpdater}) führt Parameter, Prüfungen, Abfragen und
 * Protokoll für alle Formate gleich aus; was vom Format abhängt, liefert das Dokument.
 *
 * @param <T> Ziel-Typ des Formats (z. B. ein benanntes Shape)
 */
public interface TemplateDocument<T> extends Closeable {

    DocumentFormat format();

    /** Aktuelle Ziele; nach {@link #prepare} neu aufgebaut, falls sich die Struktur geändert hat. */
    TargetIndex<T> index();

    /** Binder für einen Binding-Typ; {@code null}, wenn das Format den Typ nicht kennt. */
    Binder<T> binder(BindingType type);

    /**
     * Strukturschritte vor dem Befüllen (PowerPoint: Folien je Zeile vervielfältigen, Tabellen auf Folgefolien
     * verteilen).
     *
     * @return Protokolleinträge der Bindings, die damit schon erledigt sind (Index in der Binding-Liste)
     */
    default Map<Integer, BindingResult> prepare(Preparation preparation) {
        return Map.of();
    }

    /**
     * Parameter, die für ein Ziel gelten. Ziele mit demselben (identischen) Objekt bilden eine Gruppe, die ein
     * Binding gemeinsam befüllt; ohne Vervielfältigung ist das {@code base}.
     */
    default Map<String, Object> parameters(T target, Map<String, Object> base) {
        return base;
    }

    /** Vorab ermittelter Zeilenausschnitt eines Ziels (Folgefolien); {@code null}, wenn keiner. */
    default QueryResult preset(int bindingIndex, T target) {
        return null;
    }

    /** Orte der Ziele für das Protokoll (Foliennummern; 0 = ohne Ort). */
    List<Integer> locations(List<T> targets);

    /** Sichert die Ziele, damit ein Fehler mitten im Binding nichts halb verändert zurücklässt. */
    List<Runnable> snapshot(List<T> targets);

    /** Setzt den Alternativtext eines Ziels; {@code false}, wenn das Ziel keinen hat. */
    boolean altText(T target, String text);

    /** Meldung, wenn kein Ziel des Namens existiert. */
    String notFound(String name);

    /** Übernimmt Strukturänderungen eines Bindings (z. B. Folien entfernen) für {@link #finish}. */
    default void collect(BindingReport report) {
    }

    /** Strukturschritte nach dem Befüllen (Folien entfernen, verschieben, anhängen). */
    default void finish() throws RunException {
    }

    /** Das POI-Dokument (Eigenschaften, Schreiben). */
    POIXMLDocument document();
}
