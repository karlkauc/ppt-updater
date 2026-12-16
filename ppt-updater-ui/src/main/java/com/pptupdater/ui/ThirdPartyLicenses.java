package com.pptupdater.ui;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * Mitgelieferte Bibliotheken anderer Hersteller und ihre Lizenzen. Die Liste ({@code licenses.json}) erzeugt der Build
 * aus der Stückliste (Task {@code thirdPartyLicenses}).
 */
final class ThirdPartyLicenses {

    /**
     * Eine Bibliothek.
     *
     * @param name     Gruppe und Name, z. B. {@code org.apache.poi:poi}
     * @param version  Version
     * @param licenses Lizenzen (SPDX-Kennung oder Name)
     * @param url      Webseite oder Quellcode; leer, wenn unbekannt
     */
    record Entry(String name, String version, List<String> licenses, String url) {
        Entry {
            licenses = licenses == null ? List.of() : List.copyOf(licenses);
            url = url == null ? "" : url;
        }
    }

    private ThirdPartyLicenses() {
    }

    /** Die Liste aus dem JAR; leer, wenn sie fehlt (z. B. beim Start aus der IDE ohne Gradle). */
    static List<Entry> load() {
        try (InputStream in = ThirdPartyLicenses.class.getResourceAsStream("licenses.json")) {
            if (in == null) {
                return List.of();
            }
            return List.copyOf(JsonMapper.builder().build().readValue(in, new TypeReference<List<Entry>>() { }));
        } catch (IOException e) {
            return List.of();
        }
    }
}
