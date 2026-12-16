package com.pptupdater.core.binding;

/** Zugriff auf paketinterne Logik des Folien-Bindings für Tests in anderen Paketen. */
public final class SlideBinderAccess {

    private SlideBinderAccess() {
    }

    public static boolean truthy(Object value) {
        return SlideBinder.truthy(value);
    }
}
