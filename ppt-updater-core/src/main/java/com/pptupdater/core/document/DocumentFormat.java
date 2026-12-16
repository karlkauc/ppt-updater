package com.pptupdater.core.document;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;

/**
 * Dateiformat einer Vorlage und ihrer Ausgabe. Das Format ergibt sich aus der Endung der Vorlage; Vorlagen-Endungen
 * ({@code .potx}, {@code .xltx}, {@code .dotx}) werden als normales Dokument gespeichert.
 */
public enum DocumentFormat {

    /** PowerPoint-Präsentation. */
    PPTX("PowerPoint", ".pptx", ".potx"),
    /** Excel-Arbeitsmappe. */
    XLSX("Excel", ".xlsx", ".xltx"),
    /** Word-Dokument. */
    DOCX("Word", ".docx", ".dotx");

    private final String label;
    private final String extension;
    private final String templateExtension;

    DocumentFormat(String label, String extension, String templateExtension) {
        this.label = label;
        this.extension = extension;
        this.templateExtension = templateExtension;
    }

    /** Name der Anwendung, z. B. „Excel“. */
    public String label() {
        return label;
    }

    /** Endung der Ausgabe, z. B. {@code .xlsx}. */
    public String extension() {
        return extension;
    }

    /** Endung der Office-Vorlage, z. B. {@code .xltx}. */
    public String templateExtension() {
        return templateExtension;
    }

    /** {@code true}, wenn der Dateiname auf die Dokument- oder Vorlagen-Endung dieses Formats endet. */
    public boolean matches(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        return lower.endsWith(extension) || lower.endsWith(templateExtension);
    }

    /** Format zu einem Dateinamen (Dokument oder Vorlage); leer, wenn die Endung keinem Format gehört. */
    public static Optional<DocumentFormat> of(String fileName) {
        if (fileName == null) {
            return Optional.empty();
        }
        for (DocumentFormat f : values()) {
            if (f.matches(fileName.strip())) {
                return Optional.of(f);
            }
        }
        return Optional.empty();
    }

    /** Format zu einer Datei; leer, wenn die Endung keinem Format gehört. */
    public static Optional<DocumentFormat> of(Path file) {
        return file == null || file.getFileName() == null ? Optional.empty() : of(file.getFileName().toString());
    }
}
