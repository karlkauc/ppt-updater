package com.pptupdater.cli;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.secret.SecretStore;
import com.pptupdater.core.secret.SecretStoreException;
import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Supplier;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/**
 * Passwörter der Datenquellen in der Windows-Anmeldeinformationsverwaltung pflegen. Einträge heißen
 * „PPT Updater/&lt;Datenquelle&gt;“ und gelten für den angemeldeten Windows-Benutzer.
 */
@Command(name = "password", mixinStandardHelpOptions = true,
        description = "Passwörter der Datenquellen in der Windows-Anmeldeinformationsverwaltung pflegen.",
        subcommands = {PasswordCommand.Set.class, PasswordCommand.Delete.class, PasswordCommand.Status.class})
final class PasswordCommand implements Runnable {

    /** Speicher und Standardeingabe; austauschbar für Tests. */
    record Environment(Supplier<SecretStore> store, Supplier<InputStream> stdin, Supplier<Console> console) {

        static Environment system() {
            return new Environment(SecretStore::system, () -> System.in, System::console);
        }
    }

    @Spec
    CommandSpec spec;

    @Override
    public void run() {
        spec.commandLine().usage(spec.commandLine().getOut());
    }

    private static SecretStore availableStore(Environment env, PrintWriter err) {
        SecretStore store = env.store().get();
        if (!store.isAvailable()) {
            err.println(tr("Auf diesem System gibt es keinen unterstützten Passwortspeicher."
                    + " Stattdessen in datasources.json eine Umgebungsvariable angeben (passwordEnv)."));
            return null;
        }
        return store;
    }

    @Command(name = "set", mixinStandardHelpOptions = true,
            description = "Passwort einer Datenquelle speichern (verdeckte Eingabe).")
    static final class Set implements Callable<Integer> {

        @Spec
        CommandSpec spec;

        @Parameters(paramLabel = "<datenquelle>", description = "ID der Datenquelle, z. B. fondsdaten")
        String id;

        @Option(names = "--user", paramLabel = "<benutzer>", description = "Benutzername zur Anzeige im Speicher")
        String user;

        @Option(names = "--stdin", description = "Passwort von der Standardeingabe lesen (für Skripte)")
        boolean stdin;

        private final Environment env;

        Set(Environment env) {
            this.env = env;
        }

        @Override
        public Integer call() throws IOException {
            PrintWriter out = spec.commandLine().getOut();
            PrintWriter err = spec.commandLine().getErr();
            SecretStore store = availableStore(env, err);
            if (store == null) {
                return ExitCodes.NOT_RUN;
            }
            char[] password = read(err);
            if (password == null) {
                return ExitCodes.NOT_RUN;
            }
            try {
                store.write(SecretStore.keyFor(id), user, new String(password));
                out.println(tr("Passwort für Datenquelle '%s' gespeichert (%s, Eintrag %s).", id,
                        store.description(), SecretStore.keyFor(id)));
                return ExitCodes.OK;
            } catch (SecretStoreException e) {
                err.println(e.getMessage());
                return ExitCodes.NOT_RUN;
            } finally {
                Arrays.fill(password, ' ');
            }
        }

        private char[] read(PrintWriter err) throws IOException {
            if (stdin) {
                BufferedReader reader = new BufferedReader(new InputStreamReader(env.stdin().get(),
                        StandardCharsets.UTF_8));
                String line = reader.readLine();
                if (line == null || line.isEmpty()) {
                    err.println(tr("Kein Passwort auf der Standardeingabe."));
                    return null;
                }
                return line.toCharArray();
            }
            Console console = env.console().get();
            if (console == null) {
                err.println(tr("Keine Konsole für die verdeckte Eingabe; Passwort mit --stdin übergeben."));
                return null;
            }
            char[] first = console.readPassword("%s ", tr("Passwort für Datenquelle '%s':", id));
            char[] second = console.readPassword("%s ", tr("Passwort wiederholen:"));
            if (first == null || first.length == 0 || !Arrays.equals(first, second)) {
                err.println(tr("Passwörter leer oder nicht gleich; nichts gespeichert."));
                return null;
            }
            Arrays.fill(second, ' ');
            return first;
        }
    }

    @Command(name = "delete", mixinStandardHelpOptions = true,
            description = "Gespeichertes Passwort einer Datenquelle löschen.")
    static final class Delete implements Callable<Integer> {

        @Spec
        CommandSpec spec;

        @Parameters(paramLabel = "<datenquelle>", description = "ID der Datenquelle")
        String id;

        private final Environment env;

        Delete(Environment env) {
            this.env = env;
        }

        @Override
        public Integer call() {
            SecretStore store = availableStore(env, spec.commandLine().getErr());
            if (store == null) {
                return ExitCodes.NOT_RUN;
            }
            try {
                store.delete(SecretStore.keyFor(id));
                spec.commandLine().getOut().println(tr("Passwort für Datenquelle '%s' gelöscht.", id));
                return ExitCodes.OK;
            } catch (SecretStoreException e) {
                spec.commandLine().getErr().println(e.getMessage());
                return ExitCodes.NOT_RUN;
            }
        }
    }

    @Command(name = "status", mixinStandardHelpOptions = true,
            description = "Zeigt, ob für die Datenquellen ein Passwort gespeichert ist (ohne es anzuzeigen).")
    static final class Status implements Callable<Integer> {

        @Spec
        CommandSpec spec;

        @Parameters(paramLabel = "<datenquelle>", arity = "1..*", description = "IDs der Datenquellen")
        List<String> ids;

        private final Environment env;

        Status(Environment env) {
            this.env = env;
        }

        @Override
        public Integer call() {
            SecretStore store = availableStore(env, spec.commandLine().getErr());
            if (store == null) {
                return ExitCodes.NOT_RUN;
            }
            try {
                for (String id : ids) {
                    boolean stored = store.read(SecretStore.keyFor(id)).isPresent();
                    spec.commandLine().getOut().println(id + ": " + (stored ? tr("gespeichert") : tr("nicht gespeichert")));
                }
                return ExitCodes.OK;
            } catch (SecretStoreException e) {
                spec.commandLine().getErr().println(e.getMessage());
                return ExitCodes.NOT_RUN;
            }
        }
    }
}
