package com.pptupdater.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.secret.InMemorySecretStore;
import com.pptupdater.core.secret.SecretStore;
import java.io.ByteArrayInputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class PasswordCommandTest {

    private final InMemorySecretStore store = new InMemorySecretStore();
    private final StringWriter out = new StringWriter();
    private final StringWriter err = new StringWriter();

    private int execute(SecretStore secrets, String stdin, String... args) {
        var env = new PasswordCommand.Environment(() -> secrets,
                () -> new ByteArrayInputStream(stdin.getBytes(StandardCharsets.UTF_8)), () -> null);
        return Main.commandLine(new PrintWriter(out, true), new PrintWriter(err, true), env).execute(args);
    }

    @Test
    void setsShowsAndDeletesPassword() throws Exception {
        assertThat(execute(store, "geheim\n", "password", "set", "fondsdaten", "--stdin", "--user", "report"))
                .isEqualTo(ExitCodes.OK);
        assertThat(store.read("PPT Updater/fondsdaten")).contains("geheim");
        assertThat(out.toString()).contains("Passwort für Datenquelle 'fondsdaten' gespeichert")
                .doesNotContain("geheim");

        assertThat(execute(store, "", "password", "status", "fondsdaten", "risiko")).isEqualTo(ExitCodes.OK);
        assertThat(out.toString()).contains("fondsdaten: gespeichert", "risiko: nicht gespeichert");

        assertThat(execute(store, "", "password", "delete", "fondsdaten")).isEqualTo(ExitCodes.OK);
        assertThat(store.read("PPT Updater/fondsdaten")).isEmpty();
    }

    @Test
    void needsConsoleOrStdin() {
        assertThat(execute(store, "", "password", "set", "fondsdaten")).isEqualTo(ExitCodes.NOT_RUN);
        assertThat(err.toString()).contains("--stdin");
        assertThat(execute(store, "", "password", "set", "fondsdaten", "--stdin")).isEqualTo(ExitCodes.NOT_RUN);
        assertThat(err.toString()).contains("Kein Passwort auf der Standardeingabe");
    }

    @Test
    void explainsMissingStoreOnOtherSystems() {
        assertThat(execute(SecretStore.unavailable(), "x\n", "password", "set", "db", "--stdin"))
                .isEqualTo(ExitCodes.NOT_RUN);
        assertThat(err.toString()).contains("passwordEnv");
    }
}
