package com.pptupdater.core.net;

/**
 * Takes over the proxy setting of the system (on Windows the Internet Options) for HTTP connections.
 *
 * <p>Java reads {@code java.net.useSystemProxies} only once, on the first access to the default proxy. That is why
 * every program start calls {@link #enable()} as early as possible. An explicit setting (e.g.
 * {@code -Djava.net.useSystemProxies=false} or {@code -Dhttps.proxyHost=…}) takes precedence.
 */
public final class SystemProxy {

    static final String PROPERTY = "java.net.useSystemProxies";

    private SystemProxy() {
    }

    /** Switches on the proxy setting of the system unless something else is given. */
    public static void enable() {
        if (System.getProperty(PROPERTY) == null) {
            System.setProperty(PROPERTY, "true");
        }
    }
}
