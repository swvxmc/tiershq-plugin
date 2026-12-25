package za.tiernation.pvp;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Keeps passwords out of the server log. The server logs every command a player runs ("X issued server command: /login hunter2"),
 * so /login, /register and /changepassword lines are blanked before they reach the console or latest.log.
 * Paper bundles Log4j at runtime but the plugin only builds against its API, so the filter is attached by reflection
 * (the same way login plugins do it). If that ever fails, the plugin says so in the log and carries on.
 */
final class HidePasswords {
    /** "issued server command: /login …" and friends, any case, with or without a namespace (/tiernationpvp:login). */
    static final Pattern SECRET = Pattern.compile("issued server command: /(?:[a-z0-9_.-]+:)?(?:l|login|reg|register|changepassword|changepass)(?:\\s|$)", Pattern.CASE_INSENSITIVE);

    /** True if this log line would show a password. */
    static boolean secret(String line) { return line != null && SECRET.matcher(line).find(); }

    static void install(TierNationPvP plugin) {
        try {
            ClassLoader cl = org.apache.logging.log4j.LogManager.class.getClassLoader();
            Class<?> filterClass = Class.forName("org.apache.logging.log4j.core.Filter", true, cl);
            @SuppressWarnings({"unchecked", "rawtypes"}) Class<Enum> result = (Class<Enum>) Class.forName("org.apache.logging.log4j.core.Filter$Result", true, cl);
            Object deny = Enum.valueOf(result, "DENY"), neutral = Enum.valueOf(result, "NEUTRAL");
            Class<?> stateClass = Class.forName("org.apache.logging.log4j.core.LifeCycle$State", true, cl);
            @SuppressWarnings({"unchecked", "rawtypes"}) Object started = Enum.valueOf((Class<Enum>) stateClass, "STARTED");
            Object filter = Proxy.newProxyInstance(cl, new Class<?>[]{filterClass}, (proxy, m, args) -> {
                switch (m.getName()) {
                    case "filter": try { return secret(text(args)) ? deny : neutral; } catch (Throwable t) { return neutral; }
                    case "getOnMatch": case "getOnMismatch": return neutral;
                    case "getState": return started;
                    case "isStarted": return true;
                    case "isStopped": return false;
                    case "initialize": case "start": case "stop": return null;
                    case "hashCode": return System.identityHashCode(proxy);
                    case "equals": return proxy == args[0];
                    case "toString": return "TiersHQ password filter";
                    default: return m.getReturnType() == boolean.class ? false : null;
                }
            });
            Object root = org.apache.logging.log4j.LogManager.getRootLogger(); // a core Logger at runtime
            Method add = root.getClass().getMethod("addFilter", filterClass); add.invoke(root, filter);
            plugin.getLogger().info("Passwords typed with /login, /register and /changepassword are kept out of the log.");
        } catch (Throwable t) {
            plugin.getLogger().warning("Could not hide /login passwords from the log: " + t);
        }
    }

    /** The text of whatever is being logged, from any of Log4j's filter(...) shapes (a log event, a message or a plain string). */
    private static String text(Object[] args) {
        if (args == null) return null;
        StringBuilder sb = new StringBuilder();
        for (Object a : args) {
            // Never let the filter throw: an exception here aborts whatever is being logged, and chat messages went missing that way.
            try {
                if (a == null) continue;
                if (a instanceof String s) { sb.append(s).append(' '); continue; }
                Object msg = a;
                try { Method get = a.getClass().getMethod("getMessage"); if (org.apache.logging.log4j.message.Message.class.isAssignableFrom(get.getReturnType())) msg = get.invoke(a); }
                catch (NoSuchMethodException ignored) {}
                if (msg instanceof org.apache.logging.log4j.message.Message mm) sb.append(mm.getFormattedMessage()).append(' '); // can throw on a half-filled event: caught below
            } catch (Throwable ignored) {}
        }
        return sb.toString().toLowerCase(Locale.ROOT);
    }
}
