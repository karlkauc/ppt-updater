package com.pptupdater.core.run;

import java.net.InetAddress;
import java.util.Map;

/**
 * Wer einen Lauf auf welchem Rechner gestartet hat; steht im Protokoll.
 *
 * <p>Die Systemeigenschaften {@code pptupdater.user} und {@code pptupdater.host} geben feste Werte vor
 * (Tests, Dokumentation).
 *
 * @param user angemeldeter Benutzer, unter Windows mit Domäne ({@code DOMÄNE\benutzer}); {@code null} = unbekannt
 * @param host Rechnername; {@code null} = unbekannt
 */
public record RunEnvironment(String user, String host) {

    /** Systemeigenschaft für einen festen Benutzernamen. */
    public static final String USER_PROPERTY = "pptupdater.user";
    /** Systemeigenschaft für einen festen Rechnernamen. */
    public static final String HOST_PROPERTY = "pptupdater.host";

    /** Benutzer und Rechner des laufenden Prozesses. */
    public static RunEnvironment current() {
        return of(System.getenv(), System.getProperty(USER_PROPERTY), System.getProperty(HOST_PROPERTY),
                System.getProperty("user.name"));
    }

    /** Ermittelt die Werte aus Umgebung und Systemeigenschaften (testbar). */
    static RunEnvironment of(Map<String, String> env, String fixedUser, String fixedHost, String userName) {
        String user = blank(fixedUser) ? user(env, userName) : fixedUser.strip();
        String host = blank(fixedHost) ? host(env) : fixedHost.strip();
        return new RunEnvironment(user, host);
    }

    private static String user(Map<String, String> env, String userName) {
        String name = blank(env.get("USERNAME")) ? userName : env.get("USERNAME");
        if (blank(name)) {
            return null;
        }
        String domain = env.get("USERDOMAIN");
        // ohne Domäne bzw. lokal angemeldet (Domäne = Rechnername) nur der Name
        return blank(domain) || domain.equalsIgnoreCase(env.get("COMPUTERNAME")) ? name.strip()
                : domain.strip() + "\\" + name.strip();
    }

    private static String host(Map<String, String> env) {
        for (String key : new String[] {"COMPUTERNAME", "HOSTNAME"}) {
            if (!blank(env.get(key))) {
                return env.get(key).strip();
            }
        }
        try {
            String name = InetAddress.getLocalHost().getHostName();
            return blank(name) ? null : name.strip();
        } catch (java.io.IOException | RuntimeException e) {
            return null;
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    /** Lesbar, z. B. {@code MUSTER\mmuster @ PC-4711}; leer, wenn beides unbekannt ist. */
    public static String describe(String user, String host) {
        if (blank(user) && blank(host)) {
            return "";
        }
        return (blank(user) ? "?" : user) + " @ " + (blank(host) ? "?" : host);
    }
}
