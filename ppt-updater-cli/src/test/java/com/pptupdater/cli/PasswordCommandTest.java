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
        assertThat(execute(store, "geheim\n", "password", "set", "funddata", "--stdin", "--user", "report"))
                .isEqualTo(ExitCodes.OK);
        assertThat(store.read("PPT Updater/funddata")).contains("geheim");
        assertThat(out.toString()).contains("Passwort für Datenquelle 'funddata' gespeichert")
                .doesNotContain("geheim");

        assertThat(execute(store, "", "password", "status", "funddata", "risk")).isEqualTo(ExitCodes.OK);
        assertThat(out.toString()).contains("funddata: gespeichert", "risk: nicht gespeichert");

        assertThat(execute(store, "", "password", "delete", "funddata")).isEqualTo(ExitCodes.OK);
        assertThat(store.read("PPT Updater/funddata")).isEmpty();
    }

    @Test
    void needsConsoleOrStdin() {
        assertThat(execute(store, "", "password", "set", "funddata")).isEqualTo(ExitCodes.NOT_RUN);
        assertThat(err.toString()).contains("--stdin");
        assertThat(execute(store, "", "password", "set", "funddata", "--stdin")).isEqualTo(ExitCodes.NOT_RUN);
        assertThat(err.toString()).contains("Kein Passwort auf der Standardeingabe");
    }

    @Test
    void explainsMissingStoreOnOtherSystems() {
        assertThat(execute(SecretStore.unavailable(), "x\n", "password", "set", "db", "--stdin"))
                .isEqualTo(ExitCodes.NOT_RUN);
        assertThat(err.toString()).contains("passwordEnv");
    }
}
