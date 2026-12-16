package com.pptupdater.core.secret;

import static com.pptupdater.core.i18n.I18n.tr;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Password store in memory, e.g. for tests. */
public final class InMemorySecretStore implements SecretStore {

    private final Map<String, String> secrets = new ConcurrentHashMap<>();
    private final String description;

    public InMemorySecretStore() {
        this(tr("Testspeicher"));
    }

    /** @param description label in messages, e.g. like the real store for screenshots */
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
