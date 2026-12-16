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

/** Command line: the same runs as in the user interface, without the user interface. */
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

    /** Environment variable for the language if {@code --lang} is missing. */
    static final String LANGUAGE_ENV = "PPT_UPDATER_LANG";

    @CommandLine.Option(names = "--lang", paramLabel = "<sprache>", scope = CommandLine.ScopeType.INHERIT,
            description = "Sprache der Ausgaben und Meldungen: de oder en (Standard: Umgebungsvariable "
                    + "PPT_UPDATER_LANG, sonst Sprache des Systems).")
    String language;

    /** Version at runtime (generated from gradle.properties). */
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
                // append to the log instead of overwriting; messages of the commands stay on the console
                System.setErr(new PrintStream(new FileOutputStream(logFile, true), true, StandardCharsets.UTF_8));
            } catch (IOException e) {
                console.println(tr("Log-Datei kann nicht geöffnet werden: %s (%s)", logFile, e.getMessage()));
                System.exit(ExitCodes.NOT_RUN);
            }
        }
        System.exit(commandLine(new PrintWriter(System.out, true, consoleCharset()),
                new PrintWriter(console, true, consoleCharset())).execute(args));
    }

    /** With own output streams, e.g. for tests and the documentation generator. */
    public static CommandLine commandLine(PrintWriter out, PrintWriter err) {
        return commandLine(out, err, PasswordCommand.Environment.system());
    }

    /** With own password store and own input (tests). */
    static CommandLine commandLine(PrintWriter out, PrintWriter err, PasswordCommand.Environment passwords) {
        return commandLine(out, err, passwords, Clock.systemDefaultZone());
    }

    /** With a fixed clock for relative reporting dates such as {@code endOfMonth(-1)} (tests). */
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
        // --lang applies from parsing on; help and messages are produced only afterwards
        cli.setExecutionStrategy(parseResult -> {
            applyLanguage(parseResult);
            return new CommandLine.RunLast().execute(parseResult);
        });
        // invocation errors in all subcommands: message, help and exit code 3 (not 2 = binding error)
        cli.setParameterExceptionHandler((e, args) -> {
            PrintWriter errOut = e.getCommandLine().getErr();
            // --lang also applies to invocation errors that occur before execution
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

    /** Takes {@code --lang} from the invocation (main command or subcommand). */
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

    /** {@code --lang} directly from the arguments (invocation errors); unknown values are ignored. */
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
        // without a subcommand: show the help
        throw new CommandLine.ParameterException(spec.commandLine(),
                tr("Unterbefehl fehlt: run, validate, shapes, test-connection oder password"));
    }

    /**
     * Default: only warnings on the console; with -v/--verbose detailed. With --log-file at least level
     * info, with date and time ({@link #main} then redirects the log into the file). Must happen before the
     * first logger.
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

    /** Value of {@code --log-file <datei>} or {@code --log-file=<datei>}; {@code null} if not given. */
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
