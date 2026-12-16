package com.pptupdater.core.binding;

/** Access to package-internal logic of the slide binding for tests in other packages. */
public final class SlideBinderAccess {

    private SlideBinderAccess() {
    }

    public static boolean truthy(Object value) {
        return SlideBinder.truthy(value);
    }
}
