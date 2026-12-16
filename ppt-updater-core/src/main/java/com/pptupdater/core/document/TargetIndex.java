package com.pptupdater.core.document;

import java.util.List;
import java.util.Set;

/**
 * Benannte Ziele einer Vorlage (Shapes einer Präsentation, Bereiche einer Arbeitsmappe, Steuerelemente eines
 * Word-Dokuments).
 *
 * @param <T> Ziel-Typ des Formats
 */
public interface TargetIndex<T> {

    /** Alle Ziele mit diesem Namen, in Dokumentreihenfolge; leer, wenn keines. */
    List<T> find(String name);

    /** Namen aller Ziele. */
    Set<String> names();
}
