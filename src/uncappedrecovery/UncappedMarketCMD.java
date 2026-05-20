package uncappedrecovery;

import java.util.List;
import java.util.Map;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.InteractionDialogPlugin;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.FleetInteractionDialogPluginImpl;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.MarketCMD;
import com.fs.starfarer.api.util.Misc;

/**
 * Routes the station-attack ("engage") path through the mod's recovery dialog.
 *
 * <p>Station and pirate-base fights do <em>not</em> go through the campaign
 * plugin's {@code pickInteractionDialogPlugin} hook: vanilla
 * {@code MarketCMD.engage()} constructs a plain {@code FleetInteractionDialogPluginImpl}
 * directly. The only interception point is to subclass {@code MarketCMD} and
 * override {@code engage()}; the mod's {@code data/campaign/rules.csv} repoints
 * the {@code marketHostileEngageSel} rule row at this class.
 *
 * <p><strong>Nexerelin compatibility (router pattern):</strong> When Nexerelin
 * is installed, its {@code Nex_MarketCMD.engage()} adds response-fleet handling
 * and other faction-war customizations that should not be lost. This class
 * therefore acts as a router: {@link #execute} delegates to {@link NexCompat}
 * first, which (in production) runs the Nex-aware
 * {@link UncappedNexMarketCMD} subclass when Nex is present. Java's lazy class
 * loading keeps {@code UncappedNexMarketCMD}'s reference to {@code Nex_MarketCMD}
 * from being resolved when Nex isn't installed (see {@link DefaultNexCompat}).
 * If the Nex path throws — Nex absent, classpath broken, API change — the
 * router falls back to the vanilla path implemented by {@link #engage()} in
 * this class. No reflection involved.
 *
 * <p>{@link #engage()} is a copy of the vanilla {@code MarketCMD.engage()} body
 * (and {@link StationEngageDelegate} reproduces its FID delegate), so this class
 * is <strong>version-fragile</strong> — re-verify against {@code MarketCMD} on
 * every Starsector update.
 */
public class UncappedMarketCMD extends MarketCMD {

    private final NexCompat nexCompat;

    /**
     * No-arg constructor mirroring vanilla {@code MarketCMD()}. The rules engine
     * resolves a script-column command by {@code Class.forName(...).newInstance()},
     * which requires a public no-arg form; {@code execute()} then self-inits via
     * {@code init(dialog.getInteractionTarget())}. Without this, the rules
     * engine reports "Command [UncappedMarketCMD] not found in packages" at
     * load — the instantiation failure is surfaced as a not-found error.
     */
    public UncappedMarketCMD() {
        super();
        this.nexCompat = DefaultNexCompat.INSTANCE;
    }

    /** Mirror of vanilla {@code MarketCMD(SectorEntityToken)}, for any direct caller. */
    public UncappedMarketCMD(SectorEntityToken entity) {
        super(entity);
        this.nexCompat = DefaultNexCompat.INSTANCE;
    }

    /**
     * Package-private constructor injecting a {@link NexCompat} strategy — used
     * by unit tests so the conditional routing logic can be exercised without
     * an actual Nexerelin jar on the classpath.
     */
    UncappedMarketCMD(NexCompat nexCompat) {
        super();
        this.nexCompat = nexCompat;
    }

    /**
     * Routes between the Nex-aware path and the vanilla path. The router holds
     * a {@link NexCompat} strategy: if it returns non-null, that is the result
     * of a Nex-delegated {@code execute(...)}; if it returns null, fall back
     * to vanilla via {@link #callSuperExecute}.
     */
    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog,
                           List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        Boolean delegated = nexCompat.tryDelegate(ruleId, dialog, params, memoryMap);
        if (delegated != null) {
            return delegated.booleanValue();
        }
        return callSuperExecute(ruleId, dialog, params, memoryMap);
    }

    /**
     * Thin wrapper around {@code super.execute(...)}. Exists as its own
     * package-private method so tests can override it and assert that the
     * vanilla path was reached (or not) without invoking real vanilla code.
     */
    boolean callSuperExecute(String ruleId, InteractionDialogAPI dialog,
                             List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        return super.execute(ruleId, dialog, params, memoryMap);
    }

    /**
     * Mirrors {@code MarketCMD.engage()}'s config setup and plugin construction
     * verbatim except that the fleet dialog is
     * {@link UncappedFleetInteractionDialogPlugin} rather than the plain
     * {@code FleetInteractionDialogPluginImpl}. The post-battle delegate is
     * {@link BaseStationEngageDelegate} with the default no-op
     * {@code runExtraCleanup} — matching vanilla {@code MarketCMD}, which does
     * no Nex-style response-fleet cleanup. (The unused {@code memory} local
     * the vanilla method declares is omitted.)
     */
    @Override
    protected void engage() {
        final SectorEntityToken engageEntity = this.dialog.getInteractionTarget();
        final CampaignFleetAPI primary = this.getInteractionTargetForFIDPI();
        this.dialog.setInteractionTarget(primary);

        FleetInteractionDialogPluginImpl.FIDConfig config = new FleetInteractionDialogPluginImpl.FIDConfig();
        config.leaveAlwaysAvailable = true;
        config.showCommLinkOption = false;
        config.showEngageText = false;
        config.showFleetAttitude = false;
        config.showTransponderStatus = false;
        config.alwaysAttackVsAttack = true;
        config.impactsAllyReputation = true;
        config.noSalvageLeaveOptionText = "Continue";
        config.dismissOnLeave = false;
        config.printXPToDialog = true;
        config.straightToEngage = true;
        CampaignFleetAPI station = this.getStationFleet();
        config.playerAttackingStation = station != null;

        final FleetInteractionDialogPluginImpl plugin = new UncappedFleetInteractionDialogPlugin(config);
        final InteractionDialogPlugin originalPlugin = this.dialog.getPlugin();
        config.delegate = new BaseStationEngageDelegate(primary, originalPlugin, engageEntity,
                plugin, this.text) {
            @Override
            protected void showDefenses(boolean withText) {
                UncappedMarketCMD.this.showDefenses(withText);
            }
            // runExtraCleanup left at the no-op default - vanilla MarketCMD has
            // no extra post-battle cleanup at this point.
        };
        this.dialog.setPlugin(plugin);
        plugin.init(this.dialog);
        Log.info("station 'engage' routed through the uncapped recovery dialog");
    }
}
