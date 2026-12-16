package com.pptupdater.core.secret;

import static com.pptupdater.core.i18n.I18n.tr;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Passwortspeicher im Arbeitsspeicher, z. B. für Tests. */
public final class InMemorySecretStore implements SecretStore {

    private final Map<String, String> secrets = new ConcurrentHashMap<>();
    private final String description;

    public InMemorySecretStore() {
        this(tr("Testspeicher"));
    }

    /** @param description Bezeichnung in Meldungen, z. B. wie der echte Speicher für Screenshots */
    public InMemorySecretStore(String description) {
        this.description = description;
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public String description() {
        return description;
    }

    @Override
    public Optional<String> read(String key) {
        return Optional.ofNullable(secrets.get(key));
    }

    @Override
    public void write(String key, String user, String secret) {
        secrets.put(key, secret);
    }

    @Override
    public void delete(String key) {
        secrets.remove(key);
    }
}
