package com.pptupdater.cli;

import com.pptupdater.core.i18n.I18n;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import picocli.CommandLine;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Model.UsageMessageSpec;

/**
 * Übersetzt die Hilfe ({@code --help}) beim Anzeigen: Die Texte stehen deutsch in den Annotationen; jede Zeile wird
 * mit {@link I18n#tr} nachgeschlagen (Übersetzungen in {@code cli-en.txt}). Auf Deutsch bleibt alles unverändert.
 */
public final class HelpTranslation {

    private HelpTranslation() {
    }

    /** Hilfe-Fabrik, die vor dem Anzeigen übersetzt (die Sprache steht erst nach dem Einlesen von --lang fest). */
    static CommandLine.IHelpFactory factory() {
        return (spec, colorScheme) -> {
            if (I18n.english()) {
                translate(spec.root());
            }
            return new CommandLine.Help(spec, colorScheme) {
                @Override
                public String synopsis(int synopsisHeadingLength) {
                    // Gruppen wie (-t=<pptx> | -c=<datei>) laufen nicht über parameterLabelRenderer
                    String synopsis = super.synopsis(synopsisHeadingLength);
                    return I18n.english() ? labels(synopsis) : synopsis;
                }

                @Override
                public CommandLine.Help.IOptionRenderer createDefaultOptionRenderer() {
                    CommandLine.Help.IOptionRenderer renderer = super.createDefaultOptionRenderer();
                    return (option, labels, scheme) -> renderer.render(!I18n.english() || option.usageHelp()
                            || option.versionHelp() ? option
                            : option.toBuilder().description(lines(option.description())).build(), labels, scheme);
                }

                @Override
                public CommandLine.Help.IParameterRenderer createDefaultParameterRenderer() {
                    CommandLine.Help.IParameterRenderer renderer = super.createDefaultParameterRenderer();
                    return (param, labels, scheme) -> renderer.render(!I18n.english() ? param
                            : param.toBuilder().description(lines(param.description())).build(), labels, scheme);
                }

                @Override
                public CommandLine.Help.IParamLabelRenderer parameterLabelRenderer() {
                    CommandLine.Help.IParamLabelRenderer renderer = super.parameterLabelRenderer();
                    return new CommandLine.Help.IParamLabelRenderer() {
                        @Override
                        public CommandLine.Help.Ansi.Text renderParameterLabel(CommandLine.Model.ArgSpec arg,
                                CommandLine.Help.Ansi ansi, java.util.List<CommandLine.Help.Ansi.IStyle> styles) {
                            CommandLine.Help.Ansi.Text text = renderer.renderParameterLabel(arg, ansi, styles);
                            if (!I18n.english()) {
                                return text;
                            }
                            String plain = text.plainString();
                            String translated = labels(plain);
                            return plain.equals(translated) ? text : ansi.new Text(translated);
                        }

                        @Override
                        public String separator() {
                            return renderer.separator();
                        }
                    };
                }
            };
        };
    }

    /** Platzhalter wie {@code <datei>} in einer dargestellten Beschriftung übersetzen. */
    static String labels(String text) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("<[^<>]+>").matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(line(m.group())));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /** Beschreibung, Kopf, Fuß, Überschriften und Exit-Codes eines Befehls und seiner Unterbefehle. */
    static void translate(CommandSpec spec) {
        UsageMessageSpec u = spec.usageMessage();
        u.description(lines(u.description()));
        u.header(lines(u.header()));
        u.footer(lines(u.footer()));
        u.exitCodeListHeading(line(u.exitCodeListHeading()));
        Map<String, String> codes = new LinkedHashMap<>();
        u.exitCodeList().forEach((code, text) -> codes.put(code, line(text)));
        u.exitCodeList(codes);
        for (CommandLine sub : spec.subcommands().values()) {
            translate(sub.getCommandSpec());
        }
    }

    private static String[] lines(String[] lines) {
        return Arrays.stream(lines).map(HelpTranslation::line).toArray(String[]::new);
    }

    /** Leere Zeilen und Beispiele (ohne Übersetzung) bleiben, wie sie sind. */
    private static String line(String text) {
        return text == null || text.isBlank() ? text : I18n.table().getOrDefault(text, text);
    }

    /**
     * Alle zu übersetzenden Hilfetexte der Befehle (für {@code I18nTest}); Beispielaufrufe ({@code   ppt-updater …})
     * und leere Zeilen zählen nicht.
     */
    public static java.util.Set<String> texts() {
        java.util.Set<String> result = new java.util.LinkedHashSet<>();
        collect(Main.commandLine(new java.io.PrintWriter(java.io.Writer.nullWriter()),
                new java.io.PrintWriter(java.io.Writer.nullWriter())).getCommandSpec(), result);
        result.removeIf(t -> t == null || t.isBlank() || t.startsWith("  ppt-updater"));
        return result;
    }

    private static void collect(CommandSpec spec, java.util.Set<String> result) {
        UsageMessageSpec u = spec.usageMessage();
        result.addAll(Arrays.asList(u.description()));
        result.addAll(Arrays.asList(u.header()));
        result.addAll(Arrays.asList(u.footer()));
        result.add(u.exitCodeListHeading());
        result.addAll(u.exitCodeList().values());
        // Standardoptionen von picocli (-h, -V) sind bereits englisch
        spec.options().stream().filter(o -> !o.usageHelp() && !o.versionHelp()).forEach(o -> {
            result.addAll(Arrays.asList(o.description()));
            if (o.typeInfo().isBoolean()) {
                return;
            }
            result.add(o.paramLabel());
        });
        spec.positionalParameters().forEach(p -> {
            result.addAll(Arrays.asList(p.description()));
            result.add(p.paramLabel());
        });
        for (CommandLine sub : spec.subcommands().values()) {
            collect(sub.getCommandSpec(), result);
        }
    }
}
