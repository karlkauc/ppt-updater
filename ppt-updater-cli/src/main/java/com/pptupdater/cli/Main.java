package com.pptupdater.cli;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.PptUpdater;
import com.pptupdater.core.data.DataSources;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.charset.Charset;
import java.time.Clock;
import java.util.Arrays;
import com.pptupdater.core.i18n.I18n;
import picocli.CommandLine;
import picocli.CommandLine.Command;

/** Kommandozeile: dieselben Läufe wie in der Oberfläche, ohne Oberfläche. */
@Command(name = "ppt-updater", mixinStandardHelpOptions = true,
        versionProvider = Main.Version.class,
        description = "Aktualisiert PowerPoint-Präsentationen aus Datenbanken.",
        subcommands = {RunCommand.class, ValidateCommand.class, ShapesCommand.class, TestConnectionCommand.class,
            LibraryCommand.class,
            PasswordCommand.class},
        exitCodeOnInvalidInput = ExitCodes.NOT_RUN,
        exitCodeOnExecutionException = ExitCodes.INTERNAL,
        exitCodeListHeading = "%nExit-Codes:%n",
        exitCodeList = {
            "0:Alle Bindings OK",
            "1:Ausgabe erzeugt, mit Warnungen",
            "2:Ausgabe erzeugt, mindestens ein Binding fehlgeschlagen",
            "3:Kein Lauf möglich (Aufruf, Konfiguration, Parameter, Dateien)",
            "4:Interner Fehler"})
public final class Main implements Runnable {

    @CommandLine.Spec
    CommandLine.Model.CommandSpec spec;

    /** Umgebungsvariable für die Sprache, wenn {@code --lang} fehlt. */
    static final String LANGUAGE_ENV = "PPT_UPDATER_LANG";

    @CommandLine.Option(names = "--lang", paramLabel = "<sprache>", scope = CommandLine.ScopeType.INHERIT,
            description = "Sprache der Ausgaben und Meldungen: de oder en (Standard: Umgebungsvariable "
                    + "PPT_UPDATER_LANG, sonst Sprache des Systems).")
    String language;

    /** Version zur Laufzeit (aus gradle.properties erzeugt). */
    static final class Version implements CommandLine.IVersionProvider {
        @Override
        public String[] getVersion() {
            return new String[] {"ppt-updater " + PptUpdater.VERSION};
        }
    }

    public static void main(String[] args) {
        com.pptupdater.core.net.SystemProxy.enable();
        PrintStream console = System.err;
        configureLogging(args);
        String logFile = logFile(args);
        I18n.use(I18n.parse(System.getenv(LANGUAGE_ENV)).orElse(I18n.Language.SYSTEM));
        languageFromArgs(args);
        if (logFile != null) {
            try {
                // Log anhängen statt überschreiben; Meldungen der Befehle bleiben auf der Konsole
                System.setErr(new PrintStream(new FileOutputStream(logFile, true), true, StandardCharsets.UTF_8));
            } catch (IOException e) {
                console.println(tr("Log-Datei kann nicht geöffnet werden: %s (%s)", logFile, e.getMessage()));
                System.exit(ExitCodes.NOT_RUN);
            }
        }
        System.exit(commandLine(new PrintWriter(System.out, true, consoleCharset()),
                new PrintWriter(console, true, consoleCharset())).execute(args));
    }

    /** Mit eigenen Ausgabeströmen, z. B. für Tests und den Dokumentationsgenerator. */
    public static CommandLine commandLine(PrintWriter out, PrintWriter err) {
        return commandLine(out, err, PasswordCommand.Environment.system());
    }

    /** Mit eigenem Passwortspeicher und eigener Eingabe (Tests). */
    static CommandLine commandLine(PrintWriter out, PrintWriter err, PasswordCommand.Environment passwords) {
        return commandLine(out, err, passwords, Clock.systemDefaultZone());
    }

    /** Mit fester Uhr für relative Stichtage wie {@code monatsende(-1)} (Tests). */
    static CommandLine commandLine(PrintWriter out, PrintWriter err, Clock clock) {
        return commandLine(out, err, PasswordCommand.Environment.system(), clock);
    }

    private static CommandLine commandLine(PrintWriter out, PrintWriter err, PasswordCommand.Environment passwords,
                                           Clock clock) {
        CommandLine.IFactory defaults = CommandLine.defaultFactory();
        CommandLine.IFactory factory = new CommandLine.IFactory() {
            @Override
            @SuppressWarnings("unchecked")
            public <K> K create(Class<K> cls) throws Exception {
                if (cls == RunCommand.class) {
                    return (K) new RunCommand(new PptUpdater(DataSources::new, clock));
                }
                if (cls == ValidateCommand.class) {
                    return (K) new ValidateCommand(new PptUpdater(DataSources::new, clock));
                }
                if (cls == PasswordCommand.Set.class) {
                    return (K) new PasswordCommand.Set(passwords);
                }
                if (cls == PasswordCommand.Delete.class) {
                    return (K) new PasswordCommand.Delete(passwords);
                }
                if (cls == PasswordCommand.Status.class) {
                    return (K) new PasswordCommand.Status(passwords);
                }
                return defaults.create(cls);
            }
        };
        CommandLine cli = new CommandLine(new Main(), factory);
        cli.setOut(out);
        cli.setErr(err);
        cli.setHelpFactory(HelpTranslation.factory());
        // --lang gilt ab dem Einlesen; Hilfe und Meldungen entstehen erst danach
        cli.setExecutionStrategy(parseResult -> {
            applyLanguage(parseResult);
            return new CommandLine.RunLast().execute(parseResult);
        });
        // Aufruffehler in allen Unterbefehlen: Meldung, Hilfe und Exit-Code 3 (nicht 2 = Binding-Fehler)
        cli.setParameterExceptionHandler((e, args) -> {
            PrintWriter errOut = e.getCommandLine().getErr();
            // --lang gilt auch für Aufruffehler, die vor der Ausführung auftreten
            languageFromArgs(args);
            errOut.println(I18n.english() ? HelpTranslation.labels(e.getMessage()) : e.getMessage());
            e.getCommandLine().usage(errOut);
            return ExitCodes.NOT_RUN;
        });
        cli.setExecutionExceptionHandler((e, commandLine, parseResult) -> {
            commandLine.getErr().println(tr("Interner Fehler: %s", e));
            return ExitCodes.INTERNAL;
        });
        return cli;
    }

    /** Übernimmt {@code --lang} aus dem Aufruf (bei Haupt- oder Unterbefehl). */
    private static void applyLanguage(CommandLine.ParseResult parseResult) {
        for (CommandLine.ParseResult pr = parseResult; pr != null;
                pr = pr.hasSubcommand() ? pr.subcommand() : null) {
            String value = pr.matchedOptionValue("--lang", null);
            if (value != null) {
                I18n.force(I18n.parse(value).orElseThrow(() -> new CommandLine.ParameterException(
                        parseResult.commandSpec().commandLine(), tr("Unbekannte Sprache: %s (erlaubt: de, en)",
                                value))));
            }
        }
    }

    /** {@code --lang} direkt aus den Argumenten (Aufruffehler); unbekannte Werte werden übergangen. */
    private static void languageFromArgs(String[] args) {
        for (int i = 0; i < args.length; i++) {
            String value = args[i].equals("--lang") && i + 1 < args.length ? args[i + 1]
                    : args[i].startsWith("--lang=") ? args[i].substring("--lang=".length()) : null;
            if (value != null) {
                I18n.parse(value).ifPresent(I18n::force);
            }
        }
    }

    @Override
    public void run() {
        // Ohne Unterbefehl: Hilfe anzeigen
        throw new CommandLine.ParameterException(spec.commandLine(),
                tr("Unterbefehl fehlt: run, validate, shapes, test-connection oder password"));
    }

    /**
     * Standard: nur Warnungen auf die Konsole; mit -v/--verbose ausführlich. Mit --log-file mindestens Stufe
     * Info, mit Datum und Uhrzeit ({@link #main} leitet das Log dann in die Datei um). Muss vor dem ersten
     * Logger passieren.
     */
    static void configureLogging(String[] args) {
        boolean verbose = Arrays.stream(args).anyMatch(a -> a.equals("-v") || a.equals("--verbose"));
        String logFile = logFile(args);
        boolean info = verbose || logFile != null;
        System.setProperty("org.slf4j.simpleLogger.defaultLogLevel", info ? "info" : "warn");
        System.setProperty("org.slf4j.simpleLogger.log.org.apache.poi", info ? "info" : "error");
        System.setProperty("org.slf4j.simpleLogger.showDateTime", "true");
        System.setProperty("org.slf4j.simpleLogger.dateTimeFormat", logFile != null ? "yyyy-MM-dd HH:mm:ss" : "HH:mm:ss");
    }

    /** Wert von {@code --log-file <datei>} oder {@code --log-file=<datei>}; {@code null}, wenn nicht angegeben. */
    static String logFile(String[] args) {
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--log-file") && i + 1 < args.length) {
                return args[i + 1];
            }
            if (args[i].startsWith("--log-file=")) {
                return args[i].substring("--log-file=".length());
            }
        }
        return null;
    }

    private static Charset consoleCharset() {
        String enc = System.getProperty("stdout.encoding");
        return enc != null ? Charset.forName(enc) : Charset.defaultCharset();
    }
}
