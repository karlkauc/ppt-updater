package com.pptupdater.core.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DriverFolderTest {

    @TempDir
    Path dir;

    @Test
    void folderLiesBesidesDataSourcesFile() {
        assertThat(DriverFolder.besides(dir.resolve("datasources.json"))).isEqualTo(dir.resolve("drivers"));
    }

    @Test
    void formerGermanFolderIsUsedWhenThereIsNoEnglishOne() throws Exception {
        Files.createDirectories(dir.resolve("treiber"));
        assertThat(DriverFolder.besides(dir.resolve("datasources.json"))).isEqualTo(dir.resolve("treiber"));
        Files.createDirectories(dir.resolve("drivers"));
        assertThat(DriverFolder.besides(dir.resolve("datasources.json"))).isEqualTo(dir.resolve("drivers"));
    }

    @Test
    void missingOrEmptyFolderLoadsNothing() throws Exception {
        assertThat(DriverFolder.load(dir.resolve("treiber"))).isEmpty();
        Files.createDirectories(dir.resolve("leer"));
        Files.writeString(dir.resolve("leer/liesmich.txt"), "kein Treiber");
        assertThat(DriverFolder.load(dir.resolve("leer"))).isEmpty();
    }

    @Test
    void bundledDriversAreNotRegisteredTwice() throws Exception {
        Path folder = Files.createDirectories(dir.resolve("treiber"));
        Path h2 = Path.of(org.h2.Driver.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Files.copy(h2, folder.resolve("h2.jar"));
        assertThat(DriverFolder.load(folder)).isEmpty();
    }
}
