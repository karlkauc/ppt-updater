package com.pptupdater.cli;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.ConfigException;
import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.config.PresentationConfig;
import com.pptupdater.core.library.LibraryColumn;
import com.pptupdater.core.library.LibraryParameter;
import com.pptupdater.core.library.LibraryQuery;
import com.pptupdater.core.library.LibraryQueryParser;
import com.pptupdater.core.library.LocalizedText;
import com.pptupdater.core.library.QueryLibrary;
import com.pptupdater.core.workspace.Workspace;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.stream.Stream;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/** View and check the query library. */
@Command(name = "library", mixinStandardHelpOptions = true,
        description = "Abfrage-Bibliothek anzeigen und prüfen.",
        subcommands = {LibraryCommand.ListQueries.class, LibraryCommand.Show.class, LibraryCommand.Check.class,
            LibraryCommand.Usages.class})
final class LibraryCommand implements Runnable {

    @Spec
    CommandSpec spec;

    @Override
    public void run() {
        spec.commandLine().usage(spec.commandLine().getOut());
    }

    /** Shared option: the data sources file next to which {@code libraries.json} or {@code library/} lies. */
    abstract static class Base implements Callable<Integer> {

        @Spec
        CommandSpec spec;

        @Option(names = {"-d", "--datasources"}, required = true, paramLabel = "<datei>",
                description = "Datenquellen (JSON); die Bibliotheken stehen daneben (libraries.json bzw. library/)")
        Path datasources;

        PrintWriter out() {
            return spec.commandLine().getOut();
        }

        PrintWriter err() {
            return spec.commandLine().getErr();
        }

        DataSourcesConfig load() throws ConfigException {
            return new ConfigLoader().loadDataSources(datasources);
        }

        /** A query or {@code null} (error already printed). */
        LibraryQuery find(QueryLibrary library, String ref) {
            var lookup = library.find(ref);
            if (!lookup.found()) {
                lookup.problems().forEach(p -> err().println(p));
                return null;
            }
            return lookup.query();
        }
    }

    @Command(name = "list", mixinStandardHelpOptions = true,
            description = "Alle Abfragen der Bibliotheken mit Titel und Parametern auflisten.",
            footer = {"", "Beispiel:", "  ppt-updater library list -d datasources.json --tag wertentwicklung"})
    static final class ListQueries extends Base {

        @Option(names = "--tag", paramLabel = "<schlagwort>", description = "Nur Abfragen mit diesem Schlagwort")
        String tag;

        @Option(names = "--search", paramLabel = "<text>",
                description = "Nur Abfragen, deren ID, Titel, Beschreibung oder Schlagworte den Text enthalten")
        String search;

        @Override
        public Integer call() {
            QueryLibrary library;
            try {
                library = load().library();
            } catch (ConfigException e) {
                return RunCommand.fail(err(), tr("Konfiguration fehlerhaft (%s)", e.source()), e.problems());
            }
            List<LibraryQuery> queries = library.all().stream().filter(this::matches).toList();
            int width = queries.stream().mapToInt(q -> q.ref().length()).max().orElse(10);
            for (LibraryQuery q : queries) {
                out().printf("%-" + width + "s  %s (%s)%n", q.ref(), q.title().current(),
                        String.join(", ", q.parameters().stream().map(LibraryParameter::name).toList()));
            }
            out().println(tr("%d Abfrage(n)", queries.size()));
            if (!library.problems().isEmpty()) {
                err().println(tr("%d fehlerhafte Datei(en); Details mit 'library check'", library.problems().size()));
            }
            return ExitCodes.OK;
        }

        private boolean matches(LibraryQuery q) {
            if (tag != null && q.tags().stream().noneMatch(t -> t.equalsIgnoreCase(tag.strip()))) {
                return false;
            }
            if (search == null || search.isBlank()) {
                return true;
            }
            String needle = search.strip().toLowerCase(Locale.ROOT);
            return Stream.of(q.ref(), q.title().de(), q.title().en(), q.description().de(), q.description().en(),
                    String.join(" ", q.tags())).anyMatch(t -> t.toLowerCase(Locale.ROOT).contains(needle));
        }
    }

    @Command(name = "show", mixinStandardHelpOptions = true,
            description = "Eine Abfrage mit Beschreibung, Parametern, Spalten und SQL anzeigen.",
            footer = {"", "Beispiel:", "  ppt-updater library show -d datasources.json funds/key-figures"})
    static final class Show extends Base {

        @Parameters(paramLabel = "<abfrage>", description = "ID der Abfrage, z. B. funds/key-figures oder firma:funds/key-figures")
        String ref;

        @Override
        public Integer call() {
            LibraryQuery q;
            try {
                q = find(load().library(), ref);
            } catch (ConfigException e) {
                return RunCommand.fail(err(), tr("Konfiguration fehlerhaft (%s)", e.source()), e.problems());
            }
            if (q == null) {
                return ExitCodes.NOT_RUN;
            }
            PrintWriter out = out();
            out.println(q.ref());
            out.println(q.title().current());
            if (!q.description().isEmpty()) {
                out.println();
                out.println(q.description().current());
            }
            out.println();
            // with "/" on every system, like the query IDs
            row(out, tr("Datei"), q.file().toString().replace('\\', '/'));
            row(out, tr("Datenquelle"), q.source() == null ? "-" : q.source());
            if (!q.tags().isEmpty()) {
                row(out, tr("Schlagworte"), String.join(", ", q.tags()));
            }
            if (!q.parameters().isEmpty()) {
                out.println();
                out.println(tr("Parameter:"));
                for (LibraryParameter p : q.parameters()) {
                    String type = LibraryQueryParser.json(p.type())
                            + (p.defaultValue() == null ? "" : " = " + p.defaultValue());
                    item(out, p.name(), type, p.description());
                }
            }
            if (!q.columns().isEmpty()) {
                out.println();
                out.println(tr("Spalten:"));
                for (LibraryColumn c : q.columns()) {
                    item(out, c.name(), LibraryQueryParser.json(c.type()), c.description());
                }
            }
            out.println();
            out.println("SQL:");
            q.sql().lines().forEach(l -> out.println("  " + l));
            return ExitCodes.OK;
        }

        private static void row(PrintWriter out, String label, String value) {
            out.printf("%-14s %s%n", label + ":", value);
        }

        private static void item(PrintWriter out, String name, String type, LocalizedText description) {
            out.printf("  %-14s %-18s %s%n", name, type, description.current());
        }
    }

    @Command(name = "check", mixinStandardHelpOptions = true,
            description = "Alle Abfragen der Bibliotheken prüfen: Kopf, Parameter, Datenquellen, Übersetzungen.",
            footer = {"", "Exit-Code 0 ohne Befund, 1 bei Hinweisen, 3 bei Fehlern.", "",
                "Beispiel:", "  ppt-updater library check -d datasources.json"})
    static final class Check extends Base {

        @Override
        public Integer call() {
            DataSourcesConfig config;
            try {
                config = load();
            } catch (ConfigException e) {
                return RunCommand.fail(err(), tr("Konfiguration fehlerhaft (%s)", e.source()), e.problems());
            }
            QueryLibrary library = config.library();
            List<String> errors = new ArrayList<>(library.problems());
            List<String> warnings = new ArrayList<>();
            for (LibraryQuery q : library.all()) {
                if (q.source() != null && config.find(q.source()).isEmpty()) {
                    errors.add(q.ref() + ": " + tr("Datenquelle '%s' ist nicht definiert", q.source()));
                }
                LibraryQueryParser.warnings(q).forEach(w -> warnings.add(q.ref() + ": " + w));
                var lookup = library.find(q.id());
                if (lookup.found() && !lookup.query().ref().equals(q.ref())) {
                    warnings.add(tr("%s wird von %s verdeckt (kurze Referenz '%s')", q.ref(),
                            lookup.query().ref(), q.id()));
                }
            }
            PrintWriter out = out();
            for (var l : library.libraries()) {
                out.printf("%-12s %s%s%n", l.id(), l.dir(), l.readOnly() ? " " + tr("(schreibgeschützt)") : "");
            }
            errors.forEach(e -> out.println("  [" + tr("Fehler") + "] " + e));
            warnings.forEach(w -> out.println("  [" + tr("Hinweis") + "] " + w));
            out.println(tr("%d Abfrage(n), %d Fehler, %d Hinweis(e)", library.all().size(), errors.size(),
                    warnings.size()));
            return !errors.isEmpty() ? ExitCodes.NOT_RUN : warnings.isEmpty() ? ExitCodes.OK : ExitCodes.WARNINGS;
        }
    }

    @Command(name = "usages", mixinStandardHelpOptions = true,
            description = "Zeigt, welche Präsentationen eine Abfrage verwenden.",
            footer = {"", "Beispiel:", "  ppt-updater library usages -d datasources.json funds/key-figures"})
    static final class Usages extends Base {

        @Parameters(paramLabel = "<abfrage>", description = "ID der Abfrage")
        String ref;

        @Option(names = "--presentations", paramLabel = "<ordner>",
                description = "Ordner mit den Präsentationskonfigurationen; Standard: presentations neben der"
                        + " Datenquellen-Datei")
        Path presentations;

        @Override
        public Integer call() {
            QueryLibrary library;
            try {
                library = load().library();
            } catch (ConfigException e) {
                return RunCommand.fail(err(), tr("Konfiguration fehlerhaft (%s)", e.source()), e.problems());
            }
            LibraryQuery q = find(library, ref);
            if (q == null) {
                return ExitCodes.NOT_RUN;
            }
            Path dir = presentations != null ? presentations
                    : datasources.toAbsolutePath().getParent().resolve(Workspace.PRESENTATIONS_DIR);
            if (!Files.isDirectory(dir)) {
                err().println(tr("Ordner nicht gefunden: %s", dir));
                return ExitCodes.NOT_RUN;
            }
            List<Path> files;
            try (Stream<Path> list = Files.list(dir)) {
                files = list.filter(f -> f.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                        .sorted().toList();
            } catch (IOException e) {
                err().println(tr("Ordner nicht lesbar: %s", e.getMessage()));
                return ExitCodes.NOT_RUN;
            }
            int count = 0;
            ConfigLoader loader = new ConfigLoader();
            for (Path file : files) {
                PresentationConfig c;
                try {
                    c = loader.loadPresentation(file).config();
                } catch (ConfigException e) {
                    continue; // not a presentation or invalid: not relevant here
                }
                List<String> where = new ArrayList<>();
                for (BindingConfig b : c.bindings()) {
                    if (uses(library, b.libraryQuery(), q)) {
                        where.add("Binding '" + b.shape() + "'");
                    }
                }
                c.checks().stream().filter(k -> uses(library, k.libraryQuery(), q))
                        .forEach(k -> where.add(tr("Prüfung '%s'", k.name())));
                if (c.series() != null && uses(library, c.series().libraryQuery(), q)) {
                    where.add(tr("Serienlauf"));
                }
                for (String w : where) {
                    out().printf("%-30s %s%n", file.getFileName(), w);
                }
                count += where.size();
            }
            out().println(tr("%s: %d Verwendung(en)", q.ref(), count));
            return ExitCodes.OK;
        }

        private static boolean uses(QueryLibrary library, String ref, LibraryQuery query) {
            if (ref == null || ref.isBlank()) {
                return false;
            }
            var lookup = library.find(ref);
            return lookup.found() && lookup.query().ref().equals(query.ref());
        }
    }
}
