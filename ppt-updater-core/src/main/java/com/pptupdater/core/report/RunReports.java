package com.pptupdater.core.report;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectReader;
import com.pptupdater.core.PptUpdater;
import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.run.RunReport;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads stored run reports ({@code *.report.json}, older ones {@code *.protokoll.json}), e.g. for the run history.
 */
public final class RunReports {

    private static final Logger LOG = LoggerFactory.getLogger(RunReports.class);

    /**
     * A saved report.
     *
     * @param file   the JSON file
     * @param report its content
     */
    public record Stored(Path file, RunReport report) {
    }

    private static final ObjectReader READER = new ConfigLoader().mapper().readerFor(RunReport.class)
            .without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    private RunReports() {
    }

    /**
     * Reads a report. Unknown fields are skipped, so that reports of newer versions stay in the
     * history.
     */
    public static RunReport read(Path file) throws IOException {
        return READER.readValue(file.toFile());
    }

    /**
     * All readable reports of a folder, newest first. Unreadable files are skipped.
     *
     * @param presentationName only runs of this presentation; {@code null} = all
     */
    public static List<Stored> list(Path dir, String presentationName) throws IOException {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        List<Stored> result = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.filter(RunReports::isReport).toList()) {
                try {
                    RunReport report = read(file);
                    if (presentationName == null || presentationName.equals(report.presentation())) {
                        result.add(new Stored(file, report));
                    }
                } catch (IOException | RuntimeException e) {
                    LOG.debug("Protokoll nicht lesbar: {}", file, e);
                }
            }
        }
        result.sort(Comparator.comparing((Stored s) -> s.report().startedAt()).reversed());
        return result;
    }

    /** {@code true} for a run report file, also with the former German suffix. */
    static boolean isReport(Path file) {
        String name = file.getFileName().toString();
        return name.endsWith(PptUpdater.REPORT_SUFFIX) || name.endsWith(PptUpdater.LEGACY_REPORT_SUFFIX);
    }
}
