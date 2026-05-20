package uncappedrecovery;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.InteractionDialogPlugin;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.combat.BattleCreationContext;
import com.fs.starfarer.api.impl.campaign.FleetEncounterContext;
import com.fs.starfarer.api.impl.campaign.FleetInteractionDialogPluginImpl;

/**
 * Shared station / pirate-base engage delegate. Reproduces the structural
 * shape of the anonymous {@code BaseFIDDelegate} that both vanilla
 * {@code MarketCMD.engage()} and Nexerelin's {@code Nex_MarketCMD.engage()}
 * install on the recovery dialog. Subclasses fill in:
 *
 * <ul>
 *   <li>{@link #showDefenses(boolean)} — bridge back into the enclosing
 *       {@code MarketCMD} subclass's protected {@code showDefenses(...)},
 *       which the {@code MarketCMD} hierarchy itself uses to surface the
 *       post-battle defenses panel.</li>
 *   <li>{@link #runExtraCleanup(InteractionDialogAPI, FleetEncounterContext)}
 *       — optional hook for subclass-specific work, run after the
 *       {@code $tradeMode} update and before {@code showDefenses(...)}.
 *       The Nex variant uses this to preserve Nex's response-fleet
 *       cleanup. The vanilla variant leaves it as the default no-op.</li>
 * </ul>
 *
 * <p><strong>Why this exists:</strong> both vanilla {@code MarketCMD} and
 * {@code Nex_MarketCMD} bake an anonymous delegate inline in {@code engage()}.
 * The two delegates share ~30 lines of structural code (leave-on-invalid-fleet
 * handling, {@code FleetEncounterContext} branch, {@code showDefenses},
 * {@code finishFadeFast}); Nex's only adds ~25 lines of response-fleet
 * cleanup. Sharing the structural code here keeps the two paths in lockstep
 * and reduces the Nex-version-fragile surface to just the contents of
 * {@link UncappedNexMarketCMD}'s {@code runExtraCleanup} override.
 *
 * <p><strong>Literal strings / keycodes:</strong> {@code "non_clickable"},
 * {@code "Leave"}, and the {@code 1} shortcut keycode match the vanilla
 * {@code MarketCMD} body. Nex's variant uses {@code Tags.NON_CLICKABLE},
 * {@code StringHelper.getString("leave", true)}, and {@code Keyboard.KEY_ESCAPE}
 * for the same values; the trade-off here is that the post-battle "Leave"
 * button is shown in English on non-English Nex installs (only in the
 * already-rare invalid-player-fleet branch). The {@code text.updateSize()}
 * call is wrapped in a defensive try/catch to mirror Nex's own — vanilla
 * does not need it, but the catch is harmless on the vanilla path.
 */
abstract class BaseStationEngageDelegate extends FleetInteractionDialogPluginImpl.BaseFIDDelegate {

    private final CampaignFleetAPI primary;
    private final InteractionDialogPlugin originalPlugin;
    private final SectorEntityToken engageEntity;
    private final FleetInteractionDialogPluginImpl plugin;
    private final TextPanelAPI text;

    BaseStationEngageDelegate(CampaignFleetAPI primary,
                              InteractionDialogPlugin originalPlugin,
                              SectorEntityToken engageEntity,
                              FleetInteractionDialogPluginImpl plugin,
                              TextPanelAPI text) {
        this.primary = primary;
        this.originalPlugin = originalPlugin;
        this.engageEntity = engageEntity;
        this.plugin = plugin;
        this.text = text;
    }

    @Override
    public void notifyLeave(InteractionDialogAPI dialog) {
        if (primary.isStationMode()) {
            primary.getMemoryWithoutUpdate().clear();
            primary.clearAssignments();
        }
        dialog.setPlugin(originalPlugin);
        dialog.setInteractionTarget(engageEntity);

        boolean quickExit = engageEntity.hasTag("non_clickable");
        if (!Global.getSector().getPlayerFleet().isValidPlayerFleet() || quickExit) {
            dialog.getOptionPanel().clearOptions();
            dialog.getOptionPanel().addOption("Leave", "marketLeave");
            dialog.getOptionPanel().setShortcut("marketLeave", 1, false, false, false, true);
            dialog.showTextPanel();
            dialog.setPromptText("You decide to...");
            dialog.getVisualPanel().finishFadeFast();
            try {
                text.updateSize();
            } catch (Error ex) {
                Log.warn("text panel updateSize failed (defensive catch mirrors Nex's)", ex);
            }
            return;
        }

        if (plugin.getContext() instanceof FleetEncounterContext) {
            FleetEncounterContext context = (FleetEncounterContext) plugin.getContext();
            context.didPlayerWinMostRecentBattleOfEncounter();
            if (context.isEngagedInHostilities()) {
                dialog.getInteractionTarget().getMemoryWithoutUpdate()
                        .set("$tradeMode", "NONE", 0f);
            }
            runExtraCleanup(dialog, context);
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

    /**
     * Bridge to the enclosing {@code MarketCMD} subclass's protected
     * {@code showDefenses(boolean)}. Required because the delegate lives
     * outside the {@code MarketCMD} package and cannot call the protected
     * method directly.
     */
    protected abstract void showDefenses(boolean withText);

    /**
     * Hook for subclass-specific post-battle work. Called when the dialog's
     * plugin reports a {@code FleetEncounterContext}, after the
     * {@code $tradeMode} memory update and before {@code showDefenses(...)}.
     * Default is a no-op (matching vanilla {@code MarketCMD}). The Nex
     * variant uses this to run Nex's response-fleet cleanup verbatim.
     */
    protected void runExtraCleanup(InteractionDialogAPI dialog, FleetEncounterContext context) {
    }
}
