package uncappedrecovery;

import com.fs.starfarer.api.BaseModPlugin;
import com.fs.starfarer.api.Global;

/**
 * Mod entry point. Registers {@link UncappedRecoveryCampaignPlugin} with the
 * sector on every game load.
 *
 * <p>The campaign plugin is transient, so it is dropped on save and must be
 * re-added each load; doing so in {@code onGameLoad} cannot create duplicates.
 * The {@code unregisterPlugin} call is a defensive guard for dev-mode reloads.
 */
public class UncappedRecoveryModPlugin extends BaseModPlugin {

    @Override
    public void onGameLoad(boolean newGame) {
        Config.load();
        Global.getSector().unregisterPlugin(UncappedRecoveryCampaignPlugin.PLUGIN_ID);
        Global.getSector().registerPlugin(new UncappedRecoveryCampaignPlugin());
        Log.info("active - registered recovery dialog plugin (max recoverable per type: "
                + Config.getMaxRecoverablePerType() + ")");
        publishActiveFlag(new DefaultNexProbe());
        if (Config.isDebugSelectorEnabled()) {
            Global.getSector().addTransientScript(new DebugSelector());
            Log.info("debug selector enabled - opens shortly after load");
        }
    }

    /**
     * Decides whether the station-engage rule should fire at all this session
     * and stores the result in {@code $global.uncappedRecovery_active}, which
     * the rule reads as a second condition. There are three outcomes:
     *
     * <ul>
     *   <li><b>Nexerelin not installed</b> → flag {@code true}. Rule fires and
     *       the router uses the vanilla-derived path (no Nex involvement).</li>
     *   <li><b>Nexerelin installed and the compat probe succeeds</b> → flag
     *       {@code true}. Rule fires and the router delegates to
     *       {@link UncappedNexMarketCMD}, preserving Nex's response-fleet
     *       handling alongside our uncapped recovery.</li>
     *   <li><b>Nexerelin installed but the compat probe fails</b> (a future
     *       Nexerelin release renamed or restructured something the subclass
     *       depends on) → flag {@code false}. Our rule does <em>not</em> fire
     *       this session, Nex's {@code nex_marketHostileEngageSel} wins the
     *       picker, and station fights get vanilla (Nex-customized) behavior.
     *       The user's Nex install is never broken by our mod.</li>
     * </ul>
     *
     * The probe is run once at game load via {@link NexProbe} — package-private
     * and injected so unit tests can simulate each outcome without an actual
     * Nexerelin jar.
     */
    static void publishActiveFlag(NexProbe probe) {
        boolean active = computeActive(probe);
        Global.getSector().getMemoryWithoutUpdate().set("$uncappedRecovery_active", active);
        if (active) {
            Log.info(statusFor(probe, active));
        } else {
            Log.warn(statusFor(probe, active));
        }
    }

    /**
     * Pure decision: whether the station rule should fire this session. Split
     * out from {@link #publishActiveFlag} so unit tests can verify the
     * conditional logic without touching {@code Global.getSector()}.
     *
     * <p>{@code probe.probeNexCompat()} is intentionally not consulted when
     * {@code probe.isNexInstalled()} is false — the probe would otherwise
     * trigger an unnecessary class-load attempt.
     */
    static boolean computeActive(NexProbe probe) {
        if (!probe.isNexInstalled()) {
            return true;
        }
        return probe.probeNexCompat();
    }

    private static String statusFor(NexProbe probe, boolean active) {
        if (!probe.isNexInstalled()) {
            return "Nexerelin not present - station 'engage' router ACTIVE (vanilla-derived path)";
        }
        if (active) {
            return "Nexerelin detected and compat probe OK - station 'engage' router "
                    + "ACTIVE (Nex-aware path, preserving Nex's response-fleet handling)";
        }
        return "Nexerelin detected but compat probe FAILED - station 'engage' router "
                + "DEFERRED to Nex_MarketCMD this session (Nex's own behavior preserved; "
                + "this mod will NOT touch station fights)";
    }

    /**
     * Production {@link NexProbe}. Uses the real {@code ModManager} and tries
     * a real instantiation of {@link UncappedNexMarketCMD} to flush out class
     * load / link errors at startup.
     */
    private static final class DefaultNexProbe implements NexProbe {
        @Override
        public boolean isNexInstalled() {
            try {
                return Global.getSettings().getModManager().isModEnabled("nexerelin");
            } catch (Throwable t) {
                Log.warn("isModEnabled(nexerelin) threw - treating Nex as absent", t);
                return false;
            }
        }

        @Override
        public boolean probeNexCompat() {
            try {
                // Instantiation forces resolution of UncappedNexMarketCMD and its
                // supertypes (Nex_MarketCMD -> MarketCMD), exercising the constructor
                // chain. Catches class load / superclass-link issues at startup,
                // before any combat. Isolated to a separate method so the JVM
                // resolves UncappedNexMarketCMD only when this code runs.
                new UncappedNexMarketCMD();
                return true;
            } catch (Throwable t) {
                return false;
            }
        }
    }
}
