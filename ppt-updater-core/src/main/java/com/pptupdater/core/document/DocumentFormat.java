package com.pptupdater.core.document;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;

/**
 * File format of a template and its output. The format follows from the extension of the template; template
 * extensions ({@code .potx}, {@code .xltx}, {@code .dotx}) are saved as a normal document.
 */
public enum DocumentFormat {

    /** PowerPoint presentation. */
    PPTX("PowerPoint", ".pptx", ".potx"),
    /** Excel workbook. */
    XLSX("Excel", ".xlsx", ".xltx"),
    /** Word document. */
    DOCX("Word", ".docx", ".dotx");

    private final String label;
    private final String extension;
    private final String templateExtension;

    DocumentFormat(String label, String extension, String templateExtension) {
        this.label = label;
        this.extension = extension;
        this.templateExtension = templateExtension;
    }

    /** Name of the application, e.g. "Excel". */
    public String label() {
        return label;
    }

    /** Extension of the output, e.g. {@code .xlsx}. */
    public String extension() {
        return extension;
    }

    /** Extension of the Office template, e.g. {@code .xltx}. */
    public String templateExtension() {
        return templateExtension;
    }

    /** {@code true} if the file name ends with the document or template extension of this format. */
    public boolean matches(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        return lower.endsWith(extension) || lower.endsWith(templateExtension);
    }

    /** Format of a file name (document or template); empty if the extension belongs to no format. */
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

    /** Format of a file; empty if the extension belongs to no format. */
    public static Optional<DocumentFormat> of(Path file) {
        return file == null || file.getFileName() == null ? Optional.empty() : of(file.getFileName().toString());
    }
}
