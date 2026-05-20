package uncappedrecovery;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignEventListener;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.FleetAssignment;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.InteractionDialogPlugin;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.combat.BattleCreationContext;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.FleetEncounterContext;
import com.fs.starfarer.api.impl.campaign.FleetInteractionDialogPluginImpl;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.Nex_MarketCMD;
import com.fs.starfarer.api.util.Misc;

import exerelin.campaign.fleets.ResponseFleetManager;
import exerelin.utilities.StringHelper;

import org.lwjgl.input.Keyboard;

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
 * <p>{@link #engage()} is a copy of {@code Nex_MarketCMD.engage()} (current as
 * of the build target's Nexerelin), with the lone change being the plugin
 * construction line. The anonymous {@code BaseFIDDelegate} therefore retains
 * Nexerelin's response-fleet logic verbatim.
 *
 * <p><strong>Version-fragility:</strong> compiled against Nexerelin's jar at
 * build time. If a future Nexerelin release renames {@code Nex_MarketCMD},
 * changes a referenced field/method signature, or removes a referenced Nex
 * utility class, this subclass fails to link at runtime —
 * {@link DefaultNexCompat#tryDelegate} catches the {@code LinkageError} and
 * the router falls back to vanilla recovery on station fights. Re-verify
 * against {@code Nex_MarketCMD.engage()} on every Nexerelin update.
 */
public class UncappedNexMarketCMD extends Nex_MarketCMD {

    public UncappedNexMarketCMD() {
        super();
    }

    public UncappedNexMarketCMD(SectorEntityToken entity) {
        super(entity);
    }

    /**
     * Mirrors {@code Nex_MarketCMD.engage()} verbatim except that the plugin
     * is {@link UncappedFleetInteractionDialogPlugin} rather than Nex's
     * {@code NexFleetInteractionDialogPluginImpl}. Nex's response-fleet
     * cleanup inside the delegate is preserved exactly.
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

        // The substitution: build *our* plugin instead of NexFleetInteractionDialogPluginImpl.
        // Recovery option-handling thus routes through UncappedFleetInteractionDialogPlugin,
        // giving the uncapped scrolling selector. Everything else - including Nex's
        // response-fleet handling in the delegate below - stays exactly as Nex authored it.
        final FleetInteractionDialogPluginImpl plugin = new UncappedFleetInteractionDialogPlugin(config);

        final TextPanelAPI text2 = this.text;  // mirrors Nex's IllegalAccessError workaround

        final InteractionDialogPlugin originalPlugin = this.dialog.getPlugin();
        config.delegate = new FleetInteractionDialogPluginImpl.BaseFIDDelegate() {
            @Override
            public void notifyLeave(InteractionDialogAPI dialog) {
                if (primary.isStationMode()) {
                    primary.getMemoryWithoutUpdate().clear();
                    primary.clearAssignments();
                }

                dialog.setPlugin(originalPlugin);
                dialog.setInteractionTarget(entity);

                boolean quickExit = entity.hasTag(Tags.NON_CLICKABLE);

                if (!Global.getSector().getPlayerFleet().isValidPlayerFleet() || quickExit) {
                    dialog.getOptionPanel().clearOptions();
                    dialog.getOptionPanel().addOption(StringHelper.getString("leave", true), "marketLeave");
                    dialog.getOptionPanel().setShortcut("marketLeave", Keyboard.KEY_ESCAPE,
                            false, false, false, true);

                    dialog.showTextPanel();
                    dialog.setPromptText("You decide to...");
                    dialog.getVisualPanel().finishFadeFast();
                    try {
                        text2.updateSize();
                    } catch (Error ex) {
                        Log.warn("text panel updateSize failed (mirrors Nex's defensive catch)", ex);
                    }
                    return;
                }

                if (plugin.getContext() instanceof FleetEncounterContext) {
                    FleetEncounterContext context = (FleetEncounterContext) plugin.getContext();
                    context.didPlayerWinMostRecentBattleOfEncounter();

                    if (context.isEngagedInHostilities()) {
                        dialog.getInteractionTarget().getMemoryWithoutUpdate().set("$tradeMode", "NONE", 0);
                    }

                    // Nex's response-fleet cleanup, preserved verbatim. This is the
                    // whole reason we extend Nex_MarketCMD rather than the vanilla one.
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

                    showDefenses(context.isEngagedInHostilities());
                } else {
                    showDefenses(false);
                }
                dialog.getVisualPanel().finishFadeFast();
            }

            @Override
            public void battleContextCreated(InteractionDialogAPI dialog, BattleCreationContext bcc) {
                bcc.objectivesAllowed = false;
            }

            @Override
            public void postPlayerSalvageGeneration(InteractionDialogAPI dialog,
                                                    FleetEncounterContext context, CargoAPI salvage) {
            }
        };

        this.dialog.setPlugin(plugin);
        plugin.init(this.dialog);
        Log.info("Nex_MarketCMD.engage() body executed via UncappedNexMarketCMD subclass "
                + "- station fight set up with Nex's config + uncapped recovery dialog; "
                + "Nex response-fleet cleanup will run on notifyLeave");
    }
}
