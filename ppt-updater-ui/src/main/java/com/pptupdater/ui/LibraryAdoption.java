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
 * Proposal for "Add to library": the query of a binding becomes a library query.
 *
 * @param draft     proposal (library, ID, SQL, parameters from {@code :name} with the types of the presentation)
 * @param libraries writable libraries (IDs) the query can be added to
 * @param library   all libraries (file paths, existing queries)
 */
record LibraryAdoption(LibraryQuery draft, List<String> libraries, QueryLibrary library) {

    /** ID within the library: folder and name of letters, digits, {@code _} and {@code -}. */
    private static final Pattern ID = Pattern.compile("[\\p{L}\\p{N}_-]+(/[\\p{L}\\p{N}_-]+)*");

    /** true if {@code id} is a valid ID within a library (e.g. {@code funds/master-data}). */
    static boolean validId(String id) {
        return id != null && ID.matcher(id).matches();
    }

    /** Message about an invalid ID. */
    static String invalidId(String id) {
        return tr("Ungültige ID '%s': Ordner und Name aus Buchstaben, Ziffern, _ und -, getrennt mit /, "
                + "z. B. funds/master-data", id);
    }

    LibraryAdoption {
        libraries = List.copyOf(libraries);
    }

    /** Query with the file that belongs to library and ID. */
    LibraryQuery locate(LibraryQuery query) {
        var lib = library.library(query.library());
        if (lib.isEmpty() || !ID.matcher(query.id()).matches()) {
            return query;
        }
        return query.withLocation(query.library(), query.id(), lib.get().file(query.id()));
    }

    /** What speaks against creating it; empty = fine. */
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
     * Reference with which the binding uses the new query: short if that finds it unambiguously,
     * otherwise fully qualified.
     */
    String reference(LibraryQuery saved) {
        var lookup = library.find(saved.id());
        return lookup.found() && lookup.query().ref().equals(saved.ref()) ? saved.id() : saved.ref();
    }
}
