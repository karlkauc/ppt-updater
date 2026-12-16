package com.pptupdater.core.secret;

/** The password store of the operating system cannot be reached or reports an error. */
public class SecretStoreException extends Exception {

    private static final long serialVersionUID = 1L;

    public SecretStoreException(String message) {
        super(message);
    }
}
