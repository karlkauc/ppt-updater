package com.pptupdater.core.secret;

/** Der Passwortspeicher des Betriebssystems ist nicht erreichbar oder meldet einen Fehler. */
public class SecretStoreException extends Exception {

    private static final long serialVersionUID = 1L;

    public SecretStoreException(String message) {
        super(message);
    }
}
