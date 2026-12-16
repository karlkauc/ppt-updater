package com.pptupdater.core.binding;

/** A binding failed; the shape stays as in the template. */
public class BindingException extends Exception {

    private static final long serialVersionUID = 1L;

    public BindingException(String message) {
        super(message);
    }

    public BindingException(String message, Throwable cause) {
        super(message, cause);
    }
}
