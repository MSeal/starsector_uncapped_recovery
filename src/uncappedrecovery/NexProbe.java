package uncappedrecovery;

/**
 * Two boolean checks the {@link UncappedRecoveryModPlugin} runs at game load
 * to decide whether our station rule should fire at all this session.
 * Injected so unit tests can simulate each combination — Nex absent, Nex
 * present + compat OK, Nex present + compat broken — without needing the
 * actual Nexerelin jar on the classpath.
 *
 * <p>The production implementation lives inside
 * {@code UncappedRecoveryModPlugin}.
 */
interface NexProbe {

    /** Whether Nexerelin's mod is currently enabled. */
    boolean isNexInstalled();

    /**
     * Whether the mod's Nex-compat path links cleanly against the currently
     * installed Nexerelin. Implementations typically try to instantiate
     * {@link UncappedNexMarketCMD} once and catch any {@code LinkageError} /
     * {@code NoClassDefFoundError} that would indicate a Nexerelin API change.
     *
     * <p>Only consulted when {@link #isNexInstalled()} returned {@code true}.
     */
    boolean probeNexCompat();
}
