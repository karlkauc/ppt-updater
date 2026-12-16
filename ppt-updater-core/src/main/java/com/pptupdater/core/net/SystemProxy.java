package com.pptupdater.core.net;

/**
 * Übernimmt die Proxy-Einstellung des Systems (unter Windows die Internetoptionen) für HTTP-Verbindungen.
 *
 * <p>Java liest {@code java.net.useSystemProxies} nur einmal, beim ersten Zugriff auf den Standard-Proxy. Deshalb
 * ruft jeder Programmstart {@link #enable()} so früh wie möglich auf. Eine ausdrückliche Angabe (z. B.
 * {@code -Djava.net.useSystemProxies=false} oder {@code -Dhttps.proxyHost=…}) hat Vorrang.
 */
public final class SystemProxy {

    static final String PROPERTY = "java.net.useSystemProxies";

    private SystemProxy() {
    }

    /** Schaltet die Proxy-Einstellung des Systems ein, wenn nichts anderes angegeben ist. */
    public static void enable() {
        if (System.getProperty(PROPERTY) == null) {
            System.setProperty(PROPERTY, "true");
        }
    }
}
