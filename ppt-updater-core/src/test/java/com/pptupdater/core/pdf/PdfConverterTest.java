package com.pptupdater.core.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PdfConverterTest {

    @TempDir
    Path dir;

    @Test
    void environmentVariableWins() {
        assertThat(PdfConverter.find(Map.of(PdfConverter.ENV, "/opt/lo/soffice")::get))
                .contains(Path.of("/opt/lo/soffice"));
    }

    @Test
    void findsSofficeOnPath() throws Exception {
        Path bin = Files.createDirectories(dir.resolve("bin"));
        Path exe = Files.createFile(bin.resolve(System.getProperty("os.name").startsWith("Windows")
                ? "soffice.exe" : "soffice"));
        var found = PdfConverter.find(Map.of("PATH", bin.toString())::get);
        assertThat(found).isPresent();
        if (found.get().getParent().equals(bin)) {
            assertThat(found).contains(exe);
        }
    }

    @Test
    void pdfPathReplacesExtension() {
        assertThat(PdfConverter.pdfPath(Path.of("a", "Report_2026.pptx"))).isEqualTo(Path.of("a", "Report_2026.pdf"));
    }

    @Test
    void reportsMissingProgram() {
        var converter = new PdfConverter(dir.resolve("gibt-es-nicht"));
        assertThatThrownBy(() -> converter.convert(dir.resolve("x.pptx")))
                .isInstanceOf(PdfException.class)
                .hasMessageStartingWith("LibreOffice nicht startbar");
    }

    @Test
    void convertsExampleTemplateWhenLibreOfficeIsInstalled() throws Exception {
        var soffice = PdfConverter.find(System::getenv);
        assumeTrue(soffice.isPresent(), "LibreOffice nicht installiert");
        Path pptx = Files.copy(Path.of("..", "examples", "MonthlyReport_Template.pptx"), dir.resolve("Vorlage.pptx"));

        Path pdf = new PdfConverter(soffice.get()).convert(pptx);

        assertThat(pdf).isEqualTo(dir.resolve("Vorlage.pdf"));
        assertThat(Files.readAllBytes(pdf)).startsWith("%PDF".getBytes());
    }
}
