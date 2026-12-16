package com.pptupdater.core.run;

import java.net.InetAddress;
import java.util.Map;

/**
 * Who started a run on which computer; part of the report.
 *
 * <p>The system properties {@code pptupdater.user} and {@code pptupdater.host} set fixed values
 * (tests, documentation).
 *
 * @param user signed-in user, on Windows with domain ({@code DOMAIN\jdoe}); {@code null} = unknown
 * @param host computer name; {@code null} = unknown
 */
public record RunEnvironment(String user, String host) {

    /** System property for a fixed user name. */
    public static final String USER_PROPERTY = "pptupdater.user";
    /** System property for a fixed computer name. */
    public static final String HOST_PROPERTY = "pptupdater.host";

    /** User and computer of the running process. */
    public static RunEnvironment current() {
        return of(System.getenv(), System.getProperty(USER_PROPERTY), System.getProperty(HOST_PROPERTY),
                System.getProperty("user.name"));
    }

    /** Determines the values from the environment and system properties (testable). */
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
        // without a domain or signed in locally (domain = computer name) only the name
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

    /** Readable, e.g. {@code MUSTER\mmuster @ PC-4711}; empty if both are unknown. */
    public static String describe(String user, String host) {
        if (blank(user) && blank(host)) {
            return "";
        }
        return (blank(user) ? "?" : user) + " @ " + (blank(host) ? "?" : host);
    }
}
