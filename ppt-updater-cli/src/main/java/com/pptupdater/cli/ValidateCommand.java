package com.pptupdater.cli;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.ConfigException;
import com.pptupdater.core.config.ConfigValidator;
import com.pptupdater.core.config.LoadedPresentation;
import com.pptupdater.core.pptx.ShapeIndex;
import com.pptupdater.core.PptUpdater;
import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.run.RunException;
import com.pptupdater.core.run.RunListener;
import com.pptupdater.core.run.RunRequest;
import com.pptupdater.core.run.RunResult;
import java.io.InputStream;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

@Command(name = "validate", mixinStandardHelpOptions = true,
        description = {"Prüft Konfiguration, Datenquellen und Vorlage, ohne Abfragen auszuführen.",
            "Mit --queries zusätzlich ein Probelauf: alle Abfragen und Bindings, ohne Dateien zu schreiben."},
        footer = {"", "Beispiel:",
            "  ppt-updater validate -c monthly-report.json --queries -p asOfDate=endOfMonth(-1) -p fundId=F001"})
final class ValidateCommand implements Callable<Integer> {

    @Spec
    CommandSpec spec;

    @Mixin
    ConfigOptions options;

    @Option(names = "--queries", description = "Probelauf: Abfragen und Bindings ausführen, nichts schreiben")
    boolean queries;

    @Option(names = {"-p", "--param"}, paramLabel = "<name=wert>",
            description = "Laufparameter für --queries, z. B. asOfDate=31.10.2026 (mehrfach angeben)")
    Map<String, String> parameters = new LinkedHashMap<>();

    private final PptUpdater updater;

    ValidateCommand() {
        this(new PptUpdater());
    }

    ValidateCommand(PptUpdater updater) {
        this.updater = updater;
    }

    @Override
    public Integer call() {
        List<String> problems = new ArrayList<>();
        LoadedPresentation p = null;
        DataSourcesConfig ds = null;
        try {
            p = options.presentation();
            ds = options.dataSources();
            var validator = new ConfigValidator();
            problems.addAll(validator.validate(ds));
            problems.addAll(validator.validate(p.config(), ds));
            problems.addAll(checkTemplate(p));
        } catch (ConfigException e) {
            e.problems().forEach(m -> problems.add(e.source() + ": " + m));
        }
        PrintWriter out = spec.commandLine().getOut();
        if (!problems.isEmpty()) {
            return RunCommand.fail(spec.commandLine().getErr(), tr("Konfiguration fehlerhaft"), problems);
        }
        out.println(tr("Konfiguration gültig: %s", options.config));
        List<String> hints = new ConfigValidator().hints(p.config(), ds);
        if (!hints.isEmpty()) {
            out.println(tr("Hinweise:"));
            hints.forEach(h -> out.println("  - " + h));
        }
        if (!queries) {
            return ExitCodes.OK;
        }
        RunResult result;
        try {
            result = updater.dryRun(new RunRequest(p, ds, parameters, null), RunListener.NONE);
        } catch (RunException e) {
            return RunCommand.fail(spec.commandLine().getErr(), tr("Probelauf nicht möglich"), e.problems());
        }
        out.println(tr("Probelauf (es wurde nichts geschrieben):"));
        out.print(result.report().toText());
        out.flush();
        return RunCommand.exitCode(result.report().status());
    }

    /** Jedes Binding muss ein Shape in der Vorlage finden. */
    private static List<String> checkTemplate(LoadedPresentation p) {
        if (!Files.isRegularFile(p.templatePath())) {
            return List.of(tr("Vorlage nicht gefunden: %s", p.templatePath()));
        }
        try (InputStream in = Files.newInputStream(p.templatePath()); var show = new XMLSlideShow(in)) {
            ShapeIndex index = ShapeIndex.of(show);
            return p.config().bindings().stream()
                    .filter(b -> b.shape() != null && index.find(b.shape()).isEmpty())
                    .map(b -> tr("Binding '%s': Shape nicht in der Vorlage gefunden", b.shape()))
                    .toList();
        } catch (Exception e) {
            return List.of(tr("Vorlage nicht lesbar: %s (%s)", p.templatePath(), e.getMessage()));
        }
    }
}
