package uncappedrecovery;

import com.fs.starfarer.api.Global;

/**
 * Thin logging helper so every mod message lands in {@code starsector.log} with
 * a consistent, greppable {@code [Uncapped Recovery]} prefix.
 *
 * <p>Ship recovery is a rare, one-off event, so the mod logs its flow at INFO
 * fairly liberally — it is not write-heavy, and it makes player-reported issues
 * (which are tedious to reproduce: they need a 24+ ship battle) diagnosable
 * straight from the log. Failures in the best-effort reflection paths are
 * logged at WARN.
 */
final class Log {

    private static final String PREFIX = "[Uncapped Recovery] ";

    private Log() {
    }

    static void info(String message) {
        Global.getLogger(Log.class).info(PREFIX + message);
    }

    static void warn(String message) {
        Global.getLogger(Log.class).warn(PREFIX + message);
    }

    static void warn(String message, Throwable t) {
        Global.getLogger(Log.class).warn(PREFIX + message, t);
    }
}
