package com.pptupdater.core.library;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Eine Abfrage-Bibliothek in {@code bibliotheken.json}.
 *
 * @param id          Kurzname, z. B. {@code firma}; Teil voll qualifizierter Referenzen ({@code firma:kurse})
 * @param path        Ordner der Bibliothek; relativ zur {@code bibliotheken.json} oder absolut (auch UNC-Pfad);
 *                    {@code %NAME%} und {@code ${NAME}} werden durch Umgebungsvariablen ersetzt
 * @param readOnly    in der Oberfläche nicht bearbeitbar (z. B. zentrale Firmen-Bibliothek)
 * @param description Beschreibung der Bibliothek
 */
public record LibraryConfig(String id, String path,
                            @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean readOnly,
                            String description) {
}
