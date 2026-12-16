package com.pptupdater.cli;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.PptUpdater;
import com.pptupdater.core.config.ConfigException;
import com.pptupdater.core.pdf.PdfConverter;
import com.pptupdater.core.pdf.PdfException;
import com.pptupdater.core.report.ExcelReportExporter;
import com.pptupdater.core.run.BindingStatus;
import com.pptupdater.core.run.RunException;
import com.pptupdater.core.run.SeriesListener;
import com.pptupdater.core.run.SeriesRunner;
import com.pptupdater.core.run.RunReport;
import com.pptupdater.core.run.RunRequest;
import com.pptupdater.core.run.RunResult;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;
import picocli.CommandLine.Model.CommandSpec;

@Command(name = "run", mixinStandardHelpOptions = true,
        description = "Erzeugt eine aktualisierte Präsentation und ein Protokoll.",
        footer = {"", "Beispiel:",
            "  ppt-updater run -c monthly-report.json -p asOfDate=31.10.2026 -p fundId=F001"})
final class RunCommand implements Callable<Integer> {

    @Spec
    CommandSpec spec;

    @Mixin
    ConfigOptions options;

    @Option(names = {"-p", "--param"}, paramLabel = "<name=wert>",
            description = "Laufparameter, z. B. asOfDate=31.10.2026 (mehrfach angeben)")
    Map<String, String> parameters = new LinkedHashMap<>();

    @Option(names = {"-o", "--output-dir"}, paramLabel = "<verzeichnis>",
            description = "Zielverzeichnis; Standard: Verzeichnis der Konfiguration")
    Path outputDir;

    @Option(names = "--json", description = "Protokoll als JSON statt als Text ausgeben")
    boolean json;

    @Option(names = "--excel", description = "Protokoll zusätzlich als Excel-Datei neben der Ausgabe speichern")
    boolean excel;

    @Option(names = "--pdf", description = "Zusätzlich eine PDF neben der Präsentation erzeugen (braucht LibreOffice)")
    boolean pdf;

    @Option(names = "--password-env", paramLabel = "<variable>",
            description = "Ausgabe mit Kennwort aus dieser Umgebungsvariable verschlüsseln (übersteuert 'protection')")
    String passwordEnv;

    @Option(names = "--series", description = "Serienlauf: eine Präsentation je Wert des Serienparameters")
    boolean series;

    @Option(names = "--series-values", split = ",", paramLabel = "<wert>",
            description = "Werte für den Serienlauf statt der konfigurierten, z. B. F001,F002")
    List<String> seriesValues;

    private final PptUpdater updater;

    RunCommand() {
        this(new PptUpdater());
    }

    RunCommand(PptUpdater updater) {
        this.updater = updater;
    }

    @Override
    public Integer call() throws Exception {
        PrintWriter out = spec.commandLine().getOut();
        PrintWriter err = spec.commandLine().getErr();
        if (series || seriesValues != null) {
            return runSeries(out, err);
        }
        RunResult result;
        try {
            result = updater.run(new RunRequest(presentation(), options.dataSources(), parameters,
                    outputDir));
        } catch (ConfigException e) {
            return fail(err, tr("Konfiguration fehlerhaft (%s)", e.source()), e.problems());
        } catch (RunException e) {
            return fail(err, tr("Lauf nicht möglich"), e.problems());
        }

        RunReport report = result.report();
        Path excelFile = null;
        if (excel) {
            excelFile = ExcelReportExporter.defaultTarget(result.reportFile());
            try {
                new ExcelReportExporter().export(report, excelFile);
            } catch (java.io.IOException e) {
                err.println(tr("Excel-Protokoll konnte nicht geschrieben werden: %s", e.getMessage()));
                excelFile = null;
            }
        }
        Path pdfFile = null;
        boolean pdfFailed = false;
        if (pdf) {
            try {
                pdfFile = PdfConverter.locate().convert(result.output(), result.password(System::getenv));
            } catch (PdfException e) {
                err.println(tr("PDF nicht erzeugt: %s", e.getMessage()));
                pdfFailed = true;
            }
        }
        if (json) {
            out.println(options.loader.mapper().writeValueAsString(report));
        } else {
            out.print(report.toText());
            out.println(tr("Protokoll: %s", result.reportFile()));
            if (excelFile != null) {
                out.println(tr("Excel-Protokoll: %s", excelFile));
            }
            if (pdfFile != null) {
                out.println("PDF: " + pdfFile);
            }
        }
        out.flush();
        err.flush();
        return withPdfProblem(exitCode(report.status()), pdfFailed);
    }

    private Integer runSeries(PrintWriter out, PrintWriter err) throws Exception {
        SeriesRunner.Result result;
        try {
            result = new SeriesRunner(updater, com.pptupdater.core.data.DataSources::new).run(
                    new RunRequest(presentation(), options.dataSources(), parameters, outputDir),
                    seriesValues, new SeriesListener() {
                        @Override
                        public void valueStarted(int index, int total, String value) {
                            err.println(tr("Lauf %d von %d: %s …", index + 1, total, value));
                            err.flush();
                        }
                    });
        } catch (ConfigException e) {
            return fail(err, tr("Konfiguration fehlerhaft (%s)", e.source()), e.problems());
        } catch (RunException e) {
            return fail(err, tr("Serienlauf nicht möglich"), e.problems());
        }
        List<RunReport> reports = new java.util.ArrayList<>();
        PdfConverter converter = null;
        boolean pdfFailed = false;
        if (pdf) {
            try {
                converter = PdfConverter.locate();
            } catch (PdfException e) {
                err.println(tr("PDF nicht erzeugt: %s", e.getMessage()));
                pdfFailed = true;
            }
        }
        out.println(tr("Serienlauf über %s: %d Wert(e) – %s", result.parameter(), result.items().size(),
                result.status().label()));
        for (SeriesRunner.Item item : result.items()) {
            if (item.result() == null) {
                out.printf("  %-15s %-12s %s%n", "[" + BindingStatus.ERROR.label() + "]", item.value(),
                        String.join("; ", item.problems()));
                continue;
            }
            reports.add(item.result().report());
            out.printf("  %-15s %-12s %s%n", "[" + item.status().label() + "]", item.value(),
                    item.result().output().getFileName());
            if (converter != null) {
                try {
                    converter.convert(item.result().output(), item.result().password(System::getenv));
                } catch (PdfException e) {
                    err.println(tr("PDF für %s nicht erzeugt: %s", item.value(), e.getMessage()));
                    pdfFailed = true;
                }
            }
            if (excel) {
                try {
                    new ExcelReportExporter().export(item.result().report(),
                            ExcelReportExporter.defaultTarget(item.result().reportFile()));
                } catch (java.io.IOException e) {
                    err.println(tr("Excel-Protokoll für %s nicht geschrieben: %s", item.value(), e.getMessage()));
                }
            }
        }
        out.println(tr("Gesamt: %d OK, %d Warnung, %d Fehler", result.count(BindingStatus.OK),
                result.count(BindingStatus.WARNING), result.count(BindingStatus.ERROR)));
        if (json) {
            out.println(options.loader.mapper().writeValueAsString(reports));
        }
        out.flush();
        err.flush();
        return withPdfProblem(exitCode(result.status()), pdfFailed);
    }

    /** Eine fehlgeschlagene PDF zählt mindestens als Warnung. */
    static int withPdfProblem(int exitCode, boolean pdfFailed) {
        return pdfFailed ? Math.max(exitCode, ExitCodes.WARNINGS) : exitCode;
    }

    /** Exit-Code zum Gesamtstatus eines Laufs. */
    static int exitCode(BindingStatus status) {
        return switch (status) {
            case OK, SKIPPED -> ExitCodes.OK;
            case WARNING -> ExitCodes.WARNINGS;
            case ERROR -> ExitCodes.BINDING_ERRORS;
        };
    }

    static int fail(PrintWriter err, String title, List<String> problems) {
        err.println(title + ":");
        problems.forEach(p -> err.println("  - " + p));
        err.flush();
        return ExitCodes.NOT_RUN;
    }

    /** Präsentation; mit {@code --password-env} wird die Ausgabe verschlüsselt. */
    private com.pptupdater.core.config.LoadedPresentation presentation()
            throws com.pptupdater.core.config.ConfigException {
        var loaded = options.presentation();
        if (passwordEnv == null || passwordEnv.isBlank()) {
            return loaded;
        }
        return new com.pptupdater.core.config.LoadedPresentation(loaded.config().withProtection(
                new com.pptupdater.core.config.ProtectionConfig(passwordEnv.strip())), loaded.configFile());
    }
}
