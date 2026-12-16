package com.pptupdater.core.data;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.DriverPropertyInfo;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.ServiceLoader;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Lädt zusätzliche JDBC-Treiber (JAR-Dateien) aus einem Ordner, z. B. für DB2 oder Sybase.
 * Der Ordner heißt {@value #NAME} und liegt neben der {@code datasources.json}.
 *
 * <p>Jeder Ordner wird höchstens einmal je Programmlauf geladen. Die Treiber werden über eine
 * Hülle beim {@link DriverManager} angemeldet, weil dieser Treiber aus fremden Klassenladern sonst
 * nicht verwendet.
 */
public final class DriverFolder {

    /** Name of the folder next to the data sources file. */
    public static final String NAME = "drivers";
    /** Former German folder name, still used when there is no {@value #NAME}. */
    public static final String LEGACY_NAME = "treiber";

    private static final Logger LOG = LoggerFactory.getLogger(DriverFolder.class);
    private static final Set<Path> LOADED = new HashSet<>();
    private static final Object LOCK = new Object();

    private DriverFolder() {
    }

    /** Ordner für eine Datenquellen-Datei. */
    public static Path besides(Path dataSourcesFile) {
        return com.pptupdater.core.io.LegacyNames.resolve(dataSourcesFile.toAbsolutePath().getParent(), NAME,
                LEGACY_NAME);
    }

    /**
     * Lädt alle Treiber aus den JAR-Dateien des Ordners; ein fehlender Ordner ist kein Fehler.
     *
     * @return Klassennamen der neu angemeldeten Treiber
     */
    public static List<String> load(Path folder) {
        Path dir = folder.toAbsolutePath().normalize();
        synchronized (LOCK) {
            if (!Files.isDirectory(dir) || !LOADED.add(dir)) {
                return List.of();
            }
        }
        List<URL> jars = new ArrayList<>();
        try (var files = Files.list(dir)) {
            for (Path jar : files.filter(f -> f.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar"))
                    .sorted().toList()) {
                jars.add(jar.toUri().toURL());
            }
        } catch (IOException e) {
            LOG.warn("Treiber-Ordner {} nicht lesbar: {}", dir, e.getMessage());
            return List.of();
        }
        if (jars.isEmpty()) {
            return List.of();
        }
        URLClassLoader loader = new URLClassLoader(jars.toArray(URL[]::new), DriverFolder.class.getClassLoader());
        List<String> names = new ArrayList<>();
        for (Driver driver : ServiceLoader.load(Driver.class, loader)) {
            if (driver.getClass().getClassLoader() != loader) {
                continue; // bereits mitgelieferter Treiber
            }
            try {
                DriverManager.registerDriver(new Shim(driver));
                names.add(driver.getClass().getName());
            } catch (SQLException e) {
                LOG.warn("Treiber {} nicht angemeldet: {}", driver.getClass().getName(), e.getMessage());
            }
        }
        LOG.info("Treiber aus {} geladen: {}", dir, names);
        return names;
    }

    /** Leitet alle Aufrufe an den eigentlichen Treiber weiter. */
    private record Shim(Driver driver) implements Driver {

        @Override
        public Connection connect(String url, Properties info) throws SQLException {
            return driver.connect(url, info);
        }

        @Override
        public boolean acceptsURL(String url) throws SQLException {
            return driver.acceptsURL(url);
        }

        @Override
        public DriverPropertyInfo[] getPropertyInfo(String url, Properties info) throws SQLException {
            return driver.getPropertyInfo(url, info);
        }

        @Override
        public int getMajorVersion() {
            return driver.getMajorVersion();
        }

        @Override
        public int getMinorVersion() {
            return driver.getMinorVersion();
        }

        @Override
        public boolean jdbcCompliant() {
            return driver.jdbcCompliant();
        }

        @Override
        public java.util.logging.Logger getParentLogger() throws SQLFeatureNotSupportedException {
            return driver.getParentLogger();
        }
    }
}
