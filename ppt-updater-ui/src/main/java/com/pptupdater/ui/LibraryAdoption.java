package com.pptupdater.ui;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.ConfigException;
import com.pptupdater.core.library.LibraryQuery;
import com.pptupdater.core.library.LibraryQueryParser;
import com.pptupdater.core.library.QueryLibrary;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Vorschlag für „In Bibliothek übernehmen“: eine Abfrage eines Bindings wird zur Bibliotheks-Abfrage.
 *
 * @param draft     Vorschlag (Bibliothek, ID, SQL, Parameter aus {@code :name} mit den Typen der Präsentation)
 * @param libraries beschreibbare Bibliotheken (IDs), in die übernommen werden kann
 * @param library   alle Bibliotheken (Dateipfade, vorhandene Abfragen)
 */
record LibraryAdoption(LibraryQuery draft, List<String> libraries, QueryLibrary library) {

    /** ID innerhalb der Bibliothek: Ordner und Name aus Buchstaben, Ziffern, {@code _} und {@code -}. */
    private static final Pattern ID = Pattern.compile("[\\p{L}\\p{N}_-]+(/[\\p{L}\\p{N}_-]+)*");

    /** true, wenn {@code id} eine gültige ID innerhalb einer Bibliothek ist (z. B. {@code funds/master-data}). */
    static boolean validId(String id) {
        return id != null && ID.matcher(id).matches();
    }

    /** Meldung zu einer ungültigen ID. */
    static String invalidId(String id) {
        return tr("Ungültige ID '%s': Ordner und Name aus Buchstaben, Ziffern, _ und -, getrennt mit /, "
                + "z. B. funds/master-data", id);
    }

    LibraryAdoption {
        libraries = List.copyOf(libraries);
    }

    /** Abfrage mit der Datei, die zu Bibliothek und ID gehört. */
    LibraryQuery locate(LibraryQuery query) {
        var lib = library.library(query.library());
        if (lib.isEmpty() || !ID.matcher(query.id()).matches()) {
            return query;
        }
        return query.withLocation(query.library(), query.id(), lib.get().file(query.id()));
    }

    /** Was gegen das Anlegen spricht; leer = in Ordnung. */
    List<String> problems(LibraryQuery query) {
        List<String> problems = new ArrayList<>();
        if (!libraries.contains(query.library())) {
            problems.add(tr("Bibliothek '%s' ist nicht beschreibbar", query.library()));
            return problems;
        }
        if (!ID.matcher(query.id()).matches()) {
            problems.add(invalidId(query.id()));
            return problems;
        }
        LibraryQuery located = locate(query);
        if (Files.exists(located.file())) {
            problems.add(tr("Die Abfrage %s gibt es schon", located.ref()));
        }
        try {
            LibraryQueryParser.parse(located.library(), located.id(), located.file(),
                    LibraryQueryParser.format(located));
        } catch (ConfigException e) {
            problems.addAll(e.problems());
        } catch (IllegalArgumentException e) {
            problems.add(String.valueOf(e.getMessage()));
        }
        return problems;
    }

    /**
     * Referenz, mit der das Binding die neue Abfrage verwendet: kurz, wenn sie damit eindeutig gefunden wird,
     * sonst voll qualifiziert.
     */
    String reference(LibraryQuery saved) {
        var lookup = library.find(saved.id());
        return lookup.found() && lookup.query().ref().equals(saved.ref()) ? saved.id() : saved.ref();
    }
}
