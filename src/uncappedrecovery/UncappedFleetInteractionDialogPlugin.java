package uncappedrecovery;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.listeners.ListenerUtil;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.FleetEncounterContext;
import com.fs.starfarer.api.impl.campaign.FleetInteractionDialogPluginImpl;
import com.fs.starfarer.api.util.Misc;

/**
 * Post-combat fleet interaction dialog that routes ship recovery through the
 * mod's custom scrolling selector.
 *
 * <p>The vanilla recovery dialog ({@code FleetMemberRecoveryDialog}) is a fixed
 * 2-row grid that widens with the ship count and does not scroll, so a large
 * recoverable list overflows the screen. This subclass intercepts the single
 * "Consider ship recovery" option and, in every case, opens
 * {@link RecoveryShipSelectorNative} (or the hand-drawn {@link RecoveryShipSelector}
 * fallback when the {@code nativeIcons} config key is false) — a scrolling grid
 * that handles any number of ships.
 *
 * <p>It also swaps in {@link UncappedFleetEncounterContext} so the underlying
 * recoverable-ship lists are not capped at the vanilla 24.
 *
 * <p>Story points are charged here, once, when the selection is confirmed — the
 * custom selector never spends them itself.
 */
public class UncappedFleetInteractionDialogPlugin extends FleetInteractionDialogPluginImpl {

    public UncappedFleetInteractionDialogPlugin() {
        super();
        this.context = new UncappedFleetEncounterContext();
    }

    @Override
    public void optionSelected(String text, Object optionData) {
        if (optionData == OptionId.RECOVERY_SELECT) {
            openRecoverySelector();
            return;
        }
        super.optionSelected(text, optionData);
    }

    // --- recoverable-ship lists (from our context) --------------------------

    private List<FleetMemberAPI> normalList() {
        return ((UncappedFleetEncounterContext) this.context).getComputedRecoverableShips();
    }

    private List<FleetMemberAPI> storyList() {
        return this.context.getStoryRecoverableShips();
    }

    // --- custom-selector recovery flow --------------------------------------

    /** Opens the custom recovery selector for the full recoverable list. */
    private void openRecoverySelector() {
        final List<FleetMemberAPI> normal = normalList();
        final List<FleetMemberAPI> story = storyList();
        Log.info("ship recovery: " + size(normal) + " standard + " + size(story)
                + " story-point recoverable - opening the custom recovery selector");
        if (size(normal) + size(story) == 0) {
            Log.info("no recoverable ships - ending recovery");
            goToEncounterEndPath();
            return;
        }
        // The player's own ships in the list are highlighted in the selector.
        final Set<FleetMemberAPI> owned = recoverableOwnShips(normal, story);
        Log.info(owned.size() + " of the recoverable ships are the player's own");
        if (Config.isNativeIcons()) {
            this.dialog.showCustomDialog(
                    RecoveryShipSelectorNative.preferredWidth(size(normal) + size(story)),
                    RecoveryShipSelectorNative.preferredHeight(size(normal), size(story)),
                    new RecoveryShipSelectorNative(normal, story, owned,
                            Collections.<FleetMemberAPI>emptySet(),
                            new RecoveryShipSelectorNative.Listener() {
                                @Override
                                public void selectionConfirmed(List<FleetMemberAPI> selected) {
                                    commitRecovery(selected);
                                }

                                @Override
                                public void selectionCancelled() {
                                    cancelRecovery();
                                }
                            }));
        } else {
            this.dialog.showCustomDialog(
                    RecoveryShipSelector.preferredWidth(),
                    RecoveryShipSelector.preferredHeight(),
                    new RecoveryShipSelector(normal, story, owned,
                            Collections.<FleetMemberAPI>emptySet(),
                            new RecoveryShipSelector.Listener() {
                                @Override
                                public void selectionConfirmed(List<FleetMemberAPI> selected) {
                                    commitRecovery(selected);
                                }

                                @Override
                                public void selectionCancelled() {
                                    cancelRecovery();
                                }
                            }));
        }
    }

    private void cancelRecovery() {
        Log.info("recovery cancelled by player - nothing recovered");
        goToEncounterEndPath();
    }

    /**
     * The recoverable ships that are the player's own — highlighted in the
     * selector. A ship counts as the player's if its owner is the player side,
     * or it was in the player's fleet before this encounter.
     */
    private Set<FleetMemberAPI> recoverableOwnShips(List<FleetMemberAPI> normal,
                                                    List<FleetMemberAPI> story) {
        Set<FleetMemberAPI> own = new LinkedHashSet<FleetMemberAPI>();
        collectOwnShips(own, normal);
        collectOwnShips(own, story);
        return own;
    }

    private void collectOwnShips(Set<FleetMemberAPI> own, List<FleetMemberAPI> list) {
        if (list == null) {
            return;
        }
        for (FleetMemberAPI ship : list) {
            boolean isOwn = false;
            try {
                isOwn = ship.getOwner() == 0;
            } catch (Throwable t) {
                // owner unreadable - fall back to the pre-encounter roster
            }
            if (!isOwn && this.membersInOrderPreEncounter != null) {
                isOwn = this.membersInOrderPreEncounter.contains(ship);
            }
            if (isOwn) {
                own.add(ship);
            }
        }
    }

    /** Commits the confirmed selection and resumes the vanilla post-recovery flow. */
    private void commitRecovery(List<FleetMemberAPI> selected) {
        // Split the selection back into normal and story-point recoveries.
        List<FleetMemberAPI> story = storyList();
        List<FleetMemberAPI> normalPicked = new ArrayList<FleetMemberAPI>();
        List<FleetMemberAPI> storyPicked = new ArrayList<FleetMemberAPI>();
        if (selected != null) {
            for (FleetMemberAPI ship : selected) {
                if (story != null && story.contains(ship)) {
                    storyPicked.add(ship);
                } else {
                    normalPicked.add(ship);
                }
            }
        }

        // Enforce the story-point budget: trim any excess in selection order.
        int availablePoints = Global.getSector().getPlayerStats().getStoryPoints();
        int skipped = 0;
        if (storyPicked.size() > availablePoints) {
            skipped = storyPicked.size() - availablePoints;
            storyPicked = new ArrayList<FleetMemberAPI>(
                    storyPicked.subList(0, Math.max(0, availablePoints)));
            Log.info(skipped + " story-point recovery(ies) skipped - not enough story points");
        }

        List<FleetMemberAPI> picked = new ArrayList<FleetMemberAPI>(normalPicked);
        picked.addAll(storyPicked);
        if (picked.isEmpty()) {
            Log.info("nothing selected - ending recovery without recovering anything");
            goToEncounterEndPath();
            return;
        }

        // Mirrors the vanilla RECOVERY_SELECT listener (FleetInteractionDialogPluginImpl).
        FleetEncounterContext.recoverShips(picked, this.context, this.playerFleet, this.otherFleet);
        spendStoryPointsFor(storyPicked);
        if (skipped > 0) {
            this.textPanel.addPara(skipped + " story-point recoveries were skipped - "
                    + "not enough story points.");
        }
        Log.info("recovered " + picked.size() + " ship(s)"
                + (storyPicked.isEmpty() ? "" : " (" + storyPicked.size() + " via story points)"));
        ListenerUtil.reportShipsRecovered(picked, this.dialog);
        restoreOrigCaptains();
        Global.getSector().getPlayerFleet().getFleetData()
                .sortToMatchOrder(this.membersInOrderPreEncounter);
        showFleetInfo();
        winningPath();
    }

    /**
     * Spends story points for the story-point recoveries, mirroring what the
     * vanilla recovery dialog does on its own confirm (the custom selector does
     * not spend them itself).
     */
    private void spendStoryPointsFor(List<FleetMemberAPI> storyShips) {
        if (storyShips.isEmpty()) {
            return;
        }
        float totalBonusXP = 0f;
        for (FleetMemberAPI ship : storyShips) {
            totalBonusXP += Misc.getBonusXPForRecovering(ship);
        }
        int count = storyShips.size();
        String reason = count == 1
                ? "Made exceptional efforts to recover a ship"
                : "Made exceptional efforts to recover " + count + " ships";
        Global.getSector().getPlayerStats().spendStoryPoints(
                count, true, this.textPanel, true, totalBonusXP / count, reason);
        Global.getSoundPlayer().playUISound("ui_char_spent_story_point_industry", 1f, 1f);
        Log.info("spent " + count + " story point(s) on recovery (" + (int) totalBonusXP
                + " bonus XP granted)");
    }

    private static int size(List<?> list) {
        return list == null ? 0 : list.size();
    }
}
