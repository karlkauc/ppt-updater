package com.pptupdater.core.binding;

/** Ein Binding ist fehlgeschlagen; das Shape bleibt wie in der Vorlage. */
public class BindingException extends Exception {

    private static final long serialVersionUID = 1L;

    public BindingException(String message) {
        super(message);
    }

    public BindingException(String message, Throwable cause) {
        super(message, cause);
    }
}
