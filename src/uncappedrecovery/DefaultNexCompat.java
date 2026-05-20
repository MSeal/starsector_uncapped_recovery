package uncappedrecovery;

import java.util.List;
import java.util.Map;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * Production {@link NexCompat}. Delegates to {@link UncappedNexMarketCMD} when
 * Nexerelin is installed; falls back (returns {@code null}) otherwise.
 *
 * <p><strong>How the Nex classpath stays optional:</strong> Java resolves
 * referenced classes lazily at execution time, not at class load. The single
 * line that touches {@code UncappedNexMarketCMD} is isolated in
 * {@link #invokeNexDelegate} and only reached after {@link #isNexEnabled}
 * returns true. If Nex is absent the {@code new UncappedNexMarketCMD()} opcode
 * never executes, so {@code UncappedNexMarketCMD}'s superclass
 * ({@code Nex_MarketCMD}) is never resolved — no {@code NoClassDefFoundError}.
 *
 * <p><strong>Graceful degradation:</strong> both checks are wrapped in
 * {@code try/catch (Throwable)}. If Nexerelin's API surface changes in a way
 * that breaks {@code UncappedNexMarketCMD}'s linkage at runtime (renamed class,
 * removed method, etc.), the resulting {@code LinkageError} is caught, a
 * warning is logged, and the router falls back to the vanilla recovery path.
 * The game never crashes from a broken Nex upgrade. The player loses Nex's
 * response-fleet handling on that station fight only.
 *
 * <p>{@link #isNexEnabled} and {@link #invokeNexDelegate} are {@code protected}
 * so the unit tests can override them to simulate each failure mode without
 * needing an actual Nex jar.
 */
class DefaultNexCompat implements NexCompat {

    static final DefaultNexCompat INSTANCE = new DefaultNexCompat();

    /** Nexerelin's mod id in {@code mod_info.json}. */
    static final String NEXERELIN_MOD_ID = "nexerelin";

    DefaultNexCompat() {
    }

    @Override
    public Boolean tryDelegate(String ruleId, InteractionDialogAPI dialog,
                               List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        boolean enabled;
        try {
            enabled = isNexEnabled();
        } catch (Throwable t) {
            Log.warn("Nexerelin presence check failed - treating as absent and "
                    + "using vanilla recovery routing for station engage", t);
            return null;
        }
        if (!enabled) {
            return null;
        }
        Log.info("Nexerelin detected for rule '" + ruleId
                + "' - delegating station engage to UncappedNexMarketCMD "
                + "(Nex_MarketCMD subclass; Nex's response-fleet handling preserved)");
        try {
            Boolean result = invokeNexDelegate(ruleId, dialog, params, memoryMap);
            Log.info("UncappedNexMarketCMD.execute(...) returned " + result
                    + " for rule '" + ruleId + "' - Nex-aware path completed");
            return result;
        } catch (Throwable t) {
            Log.warn("Nex-aware station engage failed (likely a Nexerelin API "
                    + "change) - falling back to vanilla recovery routing for "
                    + "this fight. Install the Uncapped Recovery + Nexerelin "
                    + "Compat addon (planned) once available.", t);
            return null;
        }
    }

    /** Public-API call isolated for testability. */
    protected boolean isNexEnabled() {
        return Global.getSettings().getModManager().isModEnabled(NEXERELIN_MOD_ID);
    }

    /**
     * Isolated to a separate method so the JVM resolves
     * {@link UncappedNexMarketCMD} (and its superclass {@code Nex_MarketCMD})
     * only when this method actually runs — never at class load time of
     * {@code DefaultNexCompat} itself. {@code protected} for testability.
     */
    protected Boolean invokeNexDelegate(String ruleId, InteractionDialogAPI dialog,
                                        List<Misc.Token> params,
                                        Map<String, MemoryAPI> memoryMap) {
        return new UncappedNexMarketCMD().execute(ruleId, dialog, params, memoryMap);
    }
}
