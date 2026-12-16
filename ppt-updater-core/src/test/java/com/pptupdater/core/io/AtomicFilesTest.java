package com.pptupdater.core.io;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AtomicFilesTest {

    @TempDir
    Path dir;

    @Test
    void writesContentAndCreatesFolders() throws IOException {
        Path target = dir.resolve("a/b/ausgabe.txt");
        AtomicFiles.write(target, out -> out.write("Inhalt".getBytes(StandardCharsets.UTF_8)));

        assertThat(target).hasContent("Inhalt");
        try (var files = Files.list(target.getParent())) {
            assertThat(files).containsExactly(target);   // keine temporäre Datei übrig
        }
    }

    @Test
    void newFileGetsPermissionsOfANormalNewFileNotOwnerOnly() throws IOException {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));
        Path reference = Files.createFile(dir.resolve("referenz.txt"));   // umask wie bei jeder neuen Datei
        Path target = dir.resolve("ausgabe.pptx");

        AtomicFiles.write(target, out -> out.write(1));

        assertThat(Files.getPosixFilePermissions(target)).isEqualTo(Files.getPosixFilePermissions(reference));
    }

    @Test
    void replacedFileKeepsItsPermissions() throws IOException {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));
        Path target = Files.writeString(dir.resolve("ausgabe.json"), "alt");
        var permissions = PosixFilePermissions.fromString("rw-r-----");
        Files.setPosixFilePermissions(target, permissions);

        AtomicFiles.write(target, out -> out.write("neu".getBytes(StandardCharsets.UTF_8)));

        assertThat(target).hasContent("neu");
        assertThat(Files.getPosixFilePermissions(target)).isEqualTo(permissions);
    }
}
