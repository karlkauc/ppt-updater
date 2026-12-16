package com.pptupdater.cli;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.ConfigException;
import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.config.ConfigValidator;
import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.data.Connectors;
import com.pptupdater.core.data.DataSourceConnector;
import com.pptupdater.core.data.QueryException;
import com.pptupdater.core.secret.PasswordResolver;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

@Command(name = "test-connection", mixinStandardHelpOptions = true,
        description = "Prüft die Verbindung zu Datenquellen (alle oder die angegebenen).",
        footer = {"", "Beispiel:", "  ppt-updater test-connection -d datasources.json fondsdaten"})
final class TestConnectionCommand implements Callable<Integer> {

    @Spec
    CommandSpec spec;

    @Option(names = {"-d", "--datasources"}, required = true, paramLabel = "<datei>",
            description = "Datenquellen (JSON)")
    Path datasources;

    @Parameters(paramLabel = "<id>", arity = "0..*", description = "IDs der Datenquellen; Standard: alle")
    List<String> ids = new ArrayList<>();

    @Option(names = {"-v", "--verbose"}, description = "Ausführliche Log-Ausgabe")
    boolean verbose;

    @Option(names = "--log-file", paramLabel = "<datei>",
            description = "Log in diese Datei schreiben statt auf die Konsole")
    Path logFile;

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        PrintWriter err = spec.commandLine().getErr();
        DataSourcesConfig config;
        try {
            config = new ConfigLoader().loadDataSources(datasources);
        } catch (ConfigException e) {
            return RunCommand.fail(err, tr("Konfiguration fehlerhaft (%s)", e.source()), e.problems());
        }
        List<String> problems = new ArrayList<>(new ConfigValidator().validate(config));
        List<DataSourceConfig> selected = new ArrayList<>();
        if (ids.isEmpty()) {
            selected.addAll(config.datasources());
        } else {
            for (String id : ids) {
                config.find(id).ifPresentOrElse(selected::add, () -> problems.add(tr("Datenquelle '%s' ist nicht definiert; vorhanden: %s", id,
                        config.datasources().stream().map(DataSourceConfig::id).toList())));
            }
        }
        if (!problems.isEmpty()) {
            return RunCommand.fail(err, tr("Konfiguration fehlerhaft"), problems);
        }
        int failed = 0;
        for (DataSourceConfig ds : selected) {
            try (DataSourceConnector connector = Connectors.create(ds.resolvedAgainst(config.baseDir()),
                    PasswordResolver.system())) {
                out.printf("  %-15s %-15s %s%n", "[OK]", ds.id(), tr("Verbunden: %s", connector.testConnection()));
            } catch (QueryException e) {
                failed++;
                out.printf("  %-15s %-15s %s%n", "[" + tr("Fehler") + "]", ds.id(), e.getMessage());
            }
        }
        out.println(tr("%d von %d Datenquelle(n) erreichbar", selected.size() - failed, selected.size()));
        out.flush();
        return failed == 0 ? ExitCodes.OK : ExitCodes.NOT_RUN;
    }
}
