package com.pptupdater.core.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.config.RestSource.RestEndpoint;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EndpointTextTest {

    @Test
    void parsesAndFormats() {
        EndpointText.Parsed p = EndpointText.parse("""
                # Kennzahlen
                kpis = /funds/:fundId/kpis?asOf=:stichtag&x=a|b | data.items
                fonds=/funds

                kaputt
                 = /x
                fonds = /y
                """);
        assertThat(p.problems()).containsExactly(
                "Zeile 5: erwartet name = pfad, z. B. fonds = /funds",
                "Zeile 6: Name des Endpunkts fehlt",
                "Zeile 7: Endpunkt 'fonds' ist doppelt vorhanden");
        assertThat(p.endpoints().get("kpis"))
                .isEqualTo(new RestEndpoint("/funds/:fundId/kpis?asOf=:stichtag&x=a|b", "data.items"));
        assertThat(p.endpoints().get("fonds")).isEqualTo(new RestEndpoint("/y", null));

        Map<String, RestEndpoint> endpoints = new LinkedHashMap<>();
        endpoints.put("kpis", new RestEndpoint("/kpis", "data"));
        endpoints.put("codes", new RestEndpoint("/codes", null));
        String text = EndpointText.format(endpoints);
        assertThat(text).isEqualTo("kpis = /kpis | data\ncodes = /codes\n");
        assertThat(EndpointText.parse(text).endpoints()).isEqualTo(endpoints);
    }
}
