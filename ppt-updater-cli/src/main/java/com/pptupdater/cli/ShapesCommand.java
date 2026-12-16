package com.pptupdater.cli;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.ConfigException;
import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.config.LoadedPresentation;
import com.pptupdater.core.pptx.NamedShape;
import com.pptupdater.core.pptx.ShapeIndex;
import java.io.InputStream;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import picocli.CommandLine.ArgGroup;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

@Command(name = "shapes", mixinStandardHelpOptions = true,
        description = "Listet die benannten Shapes bzw. Ziele einer Vorlage; mit --config auch, welche gebunden sind.")
final class ShapesCommand implements Callable<Integer> {

    @Spec
    CommandSpec spec;

    static final class Source {
        @Option(names = {"-t", "--template"}, paramLabel = "<vorlage>", description = "Vorlage (PPTX, XLSX oder DOCX)")
        Path template;

        @Option(names = {"-c", "--config"}, paramLabel = "<datei>",
                description = "Präsentationskonfiguration; listet die Shapes ihrer Vorlage mit Bindings")
        Path config;
    }

    @ArgGroup(exclusive = true, multiplicity = "1")
    Source source;

    @Override
    public Integer call() throws Exception {
        PrintWriter out = spec.commandLine().getOut();
        Path template = source.template;
        Map<String, BindingConfig> bindings = Map.of();
        if (source.config != null) {
            try {
                LoadedPresentation p = new ConfigLoader().loadPresentation(source.config);
                template = p.templatePath();
                bindings = p.config().bindings().stream().filter(b -> b.shape() != null)
                        .collect(Collectors.toMap(BindingConfig::shape, Function.identity(),
                                (a, b) -> a.type() == com.pptupdater.core.config.BindingType.SLIDE ? b : a));
            } catch (ConfigException e) {
                return RunCommand.fail(spec.commandLine().getErr(), tr("Konfiguration fehlerhaft (%s)", e.source()),
                        e.problems());
            }
        }
        if (!Files.isRegularFile(template)) {
            return RunCommand.fail(spec.commandLine().getErr(), tr("Vorlage nicht gefunden"), List.of(template.toString()));
        }

        var format = com.pptupdater.core.document.DocumentFormat.of(template).orElse(null);
        if (format == com.pptupdater.core.document.DocumentFormat.XLSX
                || format == com.pptupdater.core.document.DocumentFormat.DOCX) {
            return targets(out, template, format, bindings);
        }
        try (InputStream in = Files.newInputStream(template); var show = new XMLSlideShow(in)) {
            ShapeIndex index = ShapeIndex.of(show);
            out.println(tr("Benannte Shapes in %s:", template.getFileName()));
            out.printf("  %-6s %-12s %-26s %s%n", tr("Folie"), tr("Art"), tr("Name"),
                    source.config != null ? tr("Binding") : "");
            for (var entry : index.all().entrySet()) {
                BindingConfig b = bindings.get(entry.getKey());
                String bound = source.config == null ? ""
                        : b == null ? "-" : b.type().name().toLowerCase() + (b.manual() ? " (" + tr("manuell") + ")" : "");
                for (NamedShape shape : entry.getValue()) {
                    out.printf("  %-6d %-12s %-26s %s%n", shape.slideNumber(),
                            ShapeIndex.kindLabel(shape.kind()), entry.getKey(), bound);
                }
            }
            for (String missing : bindings.keySet()) {
                if (index.find(missing).isEmpty()) {
                    out.println("  " + tr("Nicht gefunden: %s (gebunden, aber nicht in der Vorlage)", missing));
                }
            }
        }
        out.flush();
        return ExitCodes.OK;
    }

    /** Targets of an Excel or Word template (name, kind, location). */
    private int targets(PrintWriter out, Path template, com.pptupdater.core.document.DocumentFormat format,
                        Map<String, BindingConfig> bindings) throws Exception {
        List<com.pptupdater.core.pptx.TemplateShapes.ShapeInfo> targets =
                com.pptupdater.core.pptx.TemplateShapes.read(template);
        java.util.Set<String> names = new java.util.HashSet<>();
        targets.forEach(t -> names.add(t.name()));
        {
            out.println(tr("Ziele in %s:", template.getFileName()));
            out.printf("  %-12s %-26s %-28s %s%n", tr("Art"), tr("Name"), tr("Ort"),
                    source.config != null ? tr("Binding") : "");
            for (var target : targets) {
                BindingConfig b = bindings.get(target.name());
                String bound = source.config == null ? ""
                        : b == null ? "-" : b.type().name().toLowerCase() + (b.manual() ? " (" + tr("manuell") + ")" : "");
                out.printf("  %-12s %-26s %-28s %s%n", ShapeIndex.kindLabel(target.kind()), target.name(),
                        target.location(), bound);
            }
            for (String missing : bindings.keySet()) {
                if (!names.contains(missing)) {
                    out.println("  " + tr("Nicht gefunden: %s (gebunden, aber nicht in der Vorlage)", missing));
                }
            }
        }
        out.flush();
        return ExitCodes.OK;
    }
}
