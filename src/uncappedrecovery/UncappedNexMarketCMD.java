package uncappedrecovery;

import com.fs.starfarer.api.campaign.CampaignEventListener;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FleetAssignment;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.InteractionDialogPlugin;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.FleetEncounterContext;
import com.fs.starfarer.api.impl.campaign.FleetInteractionDialogPluginImpl;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.Nex_MarketCMD;
import com.fs.starfarer.api.util.Misc;

import exerelin.campaign.fleets.ResponseFleetManager;
import exerelin.utilities.StringHelper;

/**
 * Nexerelin-aware variant of {@link UncappedMarketCMD}: extends Nexerelin's
 * {@code Nex_MarketCMD} so its station-fight customizations
 * (response-fleet handling, faction-war hooks, etc.) are preserved, while
 * substituting {@link UncappedFleetInteractionDialogPlugin} for Nex's own
 * {@code NexFleetInteractionDialogPluginImpl} so recovery uses the mod's
 * uncapped scrolling selector.
 *
 * <p><strong>This class is only loaded when Nexerelin is installed.</strong>
 * {@link DefaultNexCompat#invokeNexDelegate} isolates the single
 * {@code new UncappedNexMarketCMD()} call so the JVM resolves this class (and
 * therefore {@code Nex_MarketCMD}) only at execution time, after a positive
 * {@code isModEnabled("nexerelin")} check. Without Nex installed, the
 * referencing opcode never executes and the JVM never tries to load
 * {@code Nex_MarketCMD} — no {@code NoClassDefFoundError}.
 *
 * <p>{@link #engage()} mirrors {@code Nex_MarketCMD.engage()}'s config setup
 * and plugin construction. The post-battle delegate is the shared
 * {@link BaseStationEngageDelegate} (same structural shape as vanilla
 * {@code MarketCMD}), with a {@code runExtraCleanup} override that reproduces
 * Nexerelin's response-fleet cleanup verbatim. That hook is the only
 * Nex-version-fragile surface here.
 *
 * <p><strong>Version-fragility:</strong> compiled against Nexerelin's jar at
 * build time. If a future Nexerelin release renames {@code Nex_MarketCMD},
 * changes a referenced field/method signature, or removes a referenced Nex
 * utility class ({@code ResponseFleetManager}, {@code StringHelper}), this
 * subclass fails to link at runtime — {@link DefaultNexCompat#tryDelegate}
 * catches the {@code LinkageError} and the router falls back to vanilla
 * recovery on station fights. Re-verify the {@code runExtraCleanup} body
 * against {@code Nex_MarketCMD.engage()}'s delegate on every Nexerelin update.
 */
public class UncappedNexMarketCMD extends Nex_MarketCMD {

    public UncappedNexMarketCMD() {
        super();
    }

    public UncappedNexMarketCMD(SectorEntityToken entity) {
        super(entity);
    }

    /**
     * Mirrors {@code Nex_MarketCMD.engage()}'s config setup and plugin
     * construction. The plugin is {@link UncappedFleetInteractionDialogPlugin}
     * rather than Nex's {@code NexFleetInteractionDialogPluginImpl} (so
     * recovery routes through the uncapped scrolling selector), and the
     * post-battle delegate is the shared {@link BaseStationEngageDelegate}
     * with a {@code runExtraCleanup} override that runs Nex's response-fleet
     * cleanup verbatim. The structural delegate code (leave-on-invalid-fleet
     * handling, {@code FleetEncounterContext} branch, {@code showDefenses},
     * {@code finishFadeFast}) is shared with the vanilla
     * {@link UncappedMarketCMD} path via {@code BaseStationEngageDelegate}.
     */
    @Override
    protected void engage() {
        final SectorEntityToken entity = this.dialog.getInteractionTarget();
        final MemoryAPI memoryMarket = this.memoryMap.get(com.fs.starfarer.api.campaign.rules.MemKeys.MARKET);
        final CampaignFleetAPI primary = this.getInteractionTargetForFIDPI();
        this.dialog.setInteractionTarget(primary);

        final FleetInteractionDialogPluginImpl.FIDConfig config = new FleetInteractionDialogPluginImpl.FIDConfig();
        config.leaveAlwaysAvailable = true;
        config.showCommLinkOption = false;
        config.showEngageText = false;
        config.showFleetAttitude = false;
        config.showTransponderStatus = false;
        config.alwaysAttackVsAttack = true;
        config.impactsAllyReputation = true;
        config.noSalvageLeaveOptionText = StringHelper.getString("continue", true);
        config.dismissOnLeave = false;
        config.printXPToDialog = true;
        config.straightToEngage = true;
        CampaignFleetAPI station = this.getStationFleet();
        config.playerAttackingStation = station != null;

        // Our plugin (uncapped recovery selector) replaces Nex's
        // NexFleetInteractionDialogPluginImpl. Nex's response-fleet cleanup
        // is preserved via the runExtraCleanup hook below.
        final FleetInteractionDialogPluginImpl plugin = new UncappedFleetInteractionDialogPlugin(config);
        final InteractionDialogPlugin originalPlugin = this.dialog.getPlugin();
        config.delegate = new BaseStationEngageDelegate(primary, originalPlugin, entity,
                plugin, this.text) {
            @Override
            protected void showDefenses(boolean withText) {
                UncappedNexMarketCMD.this.showDefenses(withText);
            }
            @Override
            protected void runExtraCleanup(InteractionDialogAPI dialog, FleetEncounterContext context) {
                // Nex's response-fleet cleanup, preserved verbatim. The whole
                // reason we extend Nex_MarketCMD rather than vanilla MarketCMD.
                CampaignFleetAPI responder = memoryMarket.getFleet(ResponseFleetManager.MEMORY_KEY_FLEET);
                Log.info("station fight notifyLeave: running Nex response-fleet cleanup "
                        + "(playerWonOutright=" + context.didPlayerWinEncounterOutright()
                        + ", responderPresent=" + (responder != null) + ")");

                if (context.didPlayerWinEncounterOutright()) {
                    memoryMarket.set(ResponseFleetManager.MEMORY_KEY_FLEET, null,
                            ResponseFleetManager.RESPONSE_FLEET_TTL);
                    if (responder != null) {
                        responder.despawn(CampaignEventListener.FleetDespawnReason.OTHER, null);
                    }
                } else if (responder != null) {
                    boolean persistResponders = false;
                    if (context.isEngagedInHostilities()) {
                        persistResponders |= !Misc.getSnapshotMembersLost(responder).isEmpty();
                        for (FleetMemberAPI member : responder.getFleetData().getMembersListCopy()) {
                            if (member.getStatus().needsRepairs()) {
                                persistResponders = true;
                                break;
                            }
                        }
                    }
                    if (persistResponders) {
                        responder.getMemoryWithoutUpdate().set("$nex_responder_no_cleanup", true);
                        responder.addAssignment(FleetAssignment.ORBIT_PASSIVE, entity,
                                ResponseFleetManager.RESPONSE_FLEET_TTL);
                        responder.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN, entity, 999);
                        memoryMarket.set(ResponseFleetManager.MEMORY_KEY_FLEET, null,
                                ResponseFleetManager.RESPONSE_FLEET_TTL);
                    } else {
                        UncappedNexMarketCMD.this.cleanupResponder(responder);
                    }
                }
            }
        };

        this.dialog.setPlugin(plugin);
        plugin.init(this.dialog);
        Log.info("Nex_MarketCMD.engage() body executed via UncappedNexMarketCMD subclass "
                + "- station fight set up with Nex's config + uncapped recovery dialog; "
                + "Nex response-fleet cleanup will run on notifyLeave");
    }
}
