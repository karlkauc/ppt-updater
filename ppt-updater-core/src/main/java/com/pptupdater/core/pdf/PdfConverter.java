package com.pptupdater.core.pdf;

import static com.pptupdater.core.i18n.I18n.tr;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Wandelt eine erzeugte Präsentation mit LibreOffice ({@code soffice --headless}) in eine PDF-Datei um.
 * PowerPoint wird dafür nicht gebraucht.
 *
 * <p>LibreOffice wird gesucht über die Umgebungsvariable {@value #ENV}, dann an den üblichen
 * Installationsorten (Windows: {@code C:\Program Files\LibreOffice\program\soffice.exe}) und zuletzt im
 * {@code PATH}. Die Umwandlung nutzt ein eigenes LibreOffice-Profil, damit sie auch funktioniert, während
 * LibreOffice geöffnet ist.
 */
public final class PdfConverter {

    /** Umgebungsvariable mit dem Pfad zu {@code soffice} bzw. {@code soffice.exe}. */
    public static final String ENV = "PPT_UPDATER_SOFFICE";

    /** Höchstdauer einer Umwandlung. */
    static final long TIMEOUT_SECONDS = 180;

    private static final Logger LOG = LoggerFactory.getLogger(PdfConverter.class);

    private final Path soffice;

    public PdfConverter(Path soffice) {
        this.soffice = Objects.requireNonNull(soffice);
    }

    /**
     * Sucht LibreOffice auf diesem Rechner.
     *
     * @throws PdfException mit Hinweis zur Installation, wenn LibreOffice nicht gefunden wird
     */
    public static PdfConverter locate() throws PdfException {
        return new PdfConverter(find(System::getenv).orElseThrow(() -> new PdfException(
                tr("LibreOffice nicht gefunden; für PDF LibreOffice installieren oder den Pfad zu soffice in der"
                        + " Umgebungsvariable %s angeben", ENV))));
    }

    /** Sucht {@code soffice}: Umgebungsvariable, übliche Installationsorte, {@code PATH}. */
    public static Optional<Path> find(Function<String, String> env) {
        List<Path> candidates = new ArrayList<>();
        String configured = env.apply(ENV);
        if (configured != null && !configured.isBlank()) {
            return Optional.of(Path.of(configured.strip()));
        }
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
        if (windows) {
            for (String var : List.of("ProgramFiles", "ProgramFiles(x86)", "ProgramW6432")) {
                String dir = env.apply(var);
                if (dir != null) {
                    candidates.add(Path.of(dir, "LibreOffice", "program", "soffice.exe"));
                }
            }
        } else {
            candidates.add(Path.of("/Applications/LibreOffice.app/Contents/MacOS/soffice"));
            candidates.add(Path.of("/usr/bin/soffice"));
            candidates.add(Path.of("/usr/local/bin/soffice"));
            candidates.add(Path.of("/usr/bin/libreoffice"));
            candidates.add(Path.of("/snap/bin/libreoffice"));
        }
        String path = env.apply("PATH");
        if (path != null) {
            for (String dir : path.split(java.io.File.pathSeparator)) {
                if (!dir.isBlank()) {
                    candidates.add(Path.of(dir, windows ? "soffice.exe" : "soffice"));
                }
            }
        }
        return candidates.stream().filter(Files::isRegularFile).findFirst();
    }

    /**
     * Erzeugt {@code <name>.pdf} neben der Präsentation (eine vorhandene Datei wird ersetzt).
     *
     * @return Pfad der PDF-Datei
     * @throws PdfException wenn LibreOffice nicht startet, scheitert oder zu lange braucht
     */
    public Path convert(Path pptx) throws PdfException {
        return convert(pptx, null);
    }

    /**
     * Wie {@link #convert(Path)}; eine verschlüsselte Präsentation wird mit dem Kennwort in eine temporäre Kopie
     * entschlüsselt (die PDF selbst ist nicht geschützt).
     */
    public Path convert(Path pptx, String password) throws PdfException {
        Path target = pdfPath(pptx);
        Path work = null;
        try {
            work = Files.createTempDirectory("ppt-updater-pdf-");
            if (com.pptupdater.core.pptx.Encryption.isEncrypted(pptx)) {
                if (password == null || password.isEmpty()) {
                    throw new PdfException(tr("Präsentation ist verschlüsselt; ohne Kennwort keine PDF"));
                }
                Path plain = com.pptupdater.core.pptx.Encryption.decryptToTemp(pptx, password);
                Path copy = work.resolve("in").resolve(pptx.getFileName());
                Files.createDirectories(copy.getParent());
                Files.move(plain, copy, StandardCopyOption.REPLACE_EXISTING);
                pptx = copy;
            }
            Path profile = Path.of(System.getProperty("java.io.tmpdir"), "ppt-updater-lo-profile");
            Path log = work.resolve("soffice.log");
            List<String> command = List.of(soffice.toString(), "-env:UserInstallation=" + profile.toUri(),
                    "--headless", "--norestore", "--convert-to", "pdf", "--outdir", work.toString(),
                    pptx.toAbsolutePath().toString());
            LOG.info("PDF: {}", command);
            Process process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile())
                    .start();
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new PdfException(tr("LibreOffice hat die PDF nicht innerhalb von %d Sekunden erzeugt",
                        TIMEOUT_SECONDS));
            }
            Path pdf = work.resolve(target.getFileName());
            if (process.exitValue() != 0 || !Files.isRegularFile(pdf)) {
                throw new PdfException(tr("LibreOffice konnte keine PDF erzeugen (Exit-Code %d): %s",
                        process.exitValue(), Files.readString(log, Charset.defaultCharset()).strip()));
            }
            Files.move(pdf, target, StandardCopyOption.REPLACE_EXISTING);
            return target;
        } catch (IOException e) {
            throw new PdfException(tr("LibreOffice nicht startbar (%s): %s", soffice, e.getMessage()), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PdfException(tr("PDF-Erzeugung unterbrochen"), e);
        } finally {
            deleteQuietly(work);
        }
    }

    /** Pfad der PDF zu einer Ausgabe (PowerPoint, Excel, Word): gleiche Stelle, Endung {@code .pdf}. */
    public static Path pdfPath(Path pptx) {
        String name = pptx.getFileName().toString();
        String base = com.pptupdater.core.document.DocumentFormat.of(name).isPresent() && name.lastIndexOf('.') > 0
                ? name.substring(0, name.lastIndexOf('.')) : name;
        return pptx.resolveSibling(base + ".pdf");
    }

    private static void deleteQuietly(Path dir) {
        if (dir == null) {
            return;
        }
        try (var files = Files.walk(dir)) {
            files.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException e) {
                    LOG.debug("Nicht gelöscht: {}", p);
                }
            });
        } catch (IOException e) {
            LOG.debug("Temporäres Verzeichnis nicht gelöscht: {}", dir);
        }
    }
}
