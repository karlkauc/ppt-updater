package com.pptupdater.core.secret;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

/** Läuft nur unter Windows (lokal oder im Windows-Lauf von GitHub Actions). */
@EnabledOnOs(OS.WINDOWS)
class WindowsCredentialStoreTest {

    @Test
    void writesReadsAndDeletesCredential() throws Exception {
        SecretStore store = SecretStore.system();
        assertThat(store).isInstanceOf(WindowsCredentialStore.class);
        String key = "PPT Updater Test/" + UUID.randomUUID();
        try {
            assertThat(store.read(key)).isEmpty();
            store.write(key, "report_reader", "Pässwört € 123");
            assertThat(store.read(key)).contains("Pässwört € 123");
            store.write(key, "report_reader", "neu");
            assertThat(store.read(key)).contains("neu");
        } finally {
            store.delete(key);
        }
        assertThat(store.read(key)).isEmpty();
        store.delete(key);
    }
}
