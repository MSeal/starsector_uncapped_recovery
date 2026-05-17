package uncappedrecovery;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FleetMemberPickerListener;
import com.fs.starfarer.api.campaign.listeners.ListenerUtil;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.FleetEncounterContext;
import com.fs.starfarer.api.impl.campaign.FleetInteractionDialogPluginImpl;
import com.fs.starfarer.api.util.Misc;

/**
 * Post-combat fleet interaction dialog with bidirectional paged ship recovery.
 *
 * <p>The vanilla recovery dialog ({@code FleetMemberRecoveryDialog}) is a fixed
 * 2-row grid that widens with the ship count and does not scroll, so a large
 * recoverable list overflows the screen. This subclass intercepts the single
 * "Consider ship recovery" option and, when the list is larger than one
 * screen-safe page, presents it as a navigable menu of {@value #PAGE_SIZE}-ship
 * pages — each page shown through the unmodified vanilla picker. Small
 * recoveries are left entirely to the superclass.
 *
 * <p>Story-point handling (Option A — see {@code notes/approach.md}): every
 * page's ships, normal and story-point alike, are handed to the picker in its
 * <em>normal</em> slot, so the picker never spends story points on its own
 * confirm. Story points are spent here, once, at Finish.
 *
 * <p>It also swaps in {@link UncappedFleetEncounterContext} so the underlying
 * recoverable-ship lists are not capped at the vanilla 24. Paging/selection
 * logic lives in the game-API-free {@link RecoveryPaging}.
 */
public class UncappedFleetInteractionDialogPlugin extends FleetInteractionDialogPluginImpl {

    /**
     * Ships per page. Kept at the vanilla per-list grid capacity (24) so each
     * page's picker is guaranteed to fit on screen without scrolling.
     */
    public static final int PAGE_SIZE = 24;

    /** Data objects carried by the paged-recovery menu options. */
    private enum RecoveryAction { PICK, NEXT, PREV, FINISH, CANCEL }

    /** Per-encounter paging state (one dialog instance handles one encounter). */
    private RecoveryPaging<FleetMemberAPI> paging;

    public UncappedFleetInteractionDialogPlugin() {
        super();
        this.context = new UncappedFleetEncounterContext();
    }

    @Override
    public void optionSelected(String text, Object optionData) {
        if (optionData == OptionId.RECOVERY_SELECT) {
            boolean paged = needsPaging();
            Log.info("ship recovery opened: " + size(normalList()) + " standard + "
                    + size(storyList()) + " story-point recoverable; using "
                    + (paged ? "paged flow" : "vanilla dialog (small enough)"));
            // Small recoveries fit the vanilla dialog - leave them untouched.
            if (paged) {
                beginPagedRecovery();
            } else {
                super.optionSelected(text, optionData);
            }
            return;
        }
        if (optionData instanceof RecoveryAction) {
            handleRecoveryAction((RecoveryAction) optionData);
            return;
        }
        super.optionSelected(text, optionData);
    }

    @Override
    public void optionMousedOver(String optionText, Object optionData) {
        // The vanilla implementation blindly casts option data to OptionId; our
        // paged-recovery menu options carry RecoveryAction, so intercept those.
        if (optionData instanceof RecoveryAction) {
            return;
        }
        super.optionMousedOver(optionText, optionData);
    }

    // --- recoverable-ship lists (from our context) --------------------------

    private List<FleetMemberAPI> normalList() {
        return ((UncappedFleetEncounterContext) this.context).getComputedRecoverableShips();
    }

    private List<FleetMemberAPI> storyList() {
        return this.context.getStoryRecoverableShips();
    }

    private boolean needsPaging() {
        return RecoveryPaging.needsPaging(size(normalList()), size(storyList()), PAGE_SIZE);
    }

    // --- paged recovery flow ------------------------------------------------

    private void beginPagedRecovery() {
        paging = new RecoveryPaging<FleetMemberAPI>(normalList(), storyList(), PAGE_SIZE);
        if (paging.totalCount() == 0) {
            Log.warn("paged recovery began with no recoverable ships - aborting");
            return;
        }
        Log.info("paged recovery: " + paging.totalCount() + " ships across "
                + paging.getNumPages() + " pages of up to " + PAGE_SIZE);
        this.textPanel.addPara("A large number of ships can be recovered - selection is "
                + "split across " + paging.getNumPages() + " pages. Story points are "
                + "charged only when you finish.");
        // Open the first page's picker straight away - it holds the highest-
        // priority ships and is always worth a look.
        showPagePicker();
    }

    /** Rebuilds the navigation menu for the current page. */
    private void showMenu() {
        int storySelected = paging.selectedStoryCount();
        int availablePoints = Global.getSector().getPlayerStats().getStoryPoints();

        this.options.clearOptions();
        this.options.addOption("Select ships to recover on this page ("
                + paging.selectedOnCurrentPage() + " selected, page "
                + (paging.getCurrentPage() + 1) + " of " + paging.getNumPages() + ")",
                RecoveryAction.PICK);
        if (paging.hasNextPage()) {
            this.options.addOption("Next page (" + (paging.getCurrentPage() + 2)
                    + " of " + paging.getNumPages() + ")", RecoveryAction.NEXT);
        }
        if (paging.hasPreviousPage()) {
            this.options.addOption("Previous page (" + paging.getCurrentPage()
                    + " of " + paging.getNumPages() + ")", RecoveryAction.PREV);
        }

        String finishLabel = "Finish - recover " + paging.selectedCount()
                + " of " + paging.totalCount() + " ships";
        if (storySelected > 0) {
            finishLabel += " (" + storySelected + " via story points, "
                    + availablePoints + " available)";
        }
        if (storySelected > availablePoints) {
            this.options.addOption(finishLabel, RecoveryAction.FINISH,
                    Misc.getNegativeHighlightColor(),
                    "More story-point recoveries are selected than you have story "
                    + "points; the excess will be skipped.");
        } else {
            this.options.addOption(finishLabel, RecoveryAction.FINISH);
        }
        this.options.addOption("Cancel - recover nothing", RecoveryAction.CANCEL);
        this.options.addOptionConfirmation(RecoveryAction.CANCEL,
                "Ships not selected for recovery will be lost permanently.",
                "Proceed", "Cancel");
    }

    private void handleRecoveryAction(RecoveryAction action) {
        switch (action) {
            case PICK:
                showPagePicker();
                break;
            case NEXT:
                paging.nextPage();
                showMenu();
                break;
            case PREV:
                paging.previousPage();
                showMenu();
                break;
            case FINISH:
                finishRecovery();
                break;
            case CANCEL:
                Log.info("recovery cancelled by player - nothing recovered");
                goToEncounterEndPath();
                break;
        }
    }

    /** Shows the vanilla recovery picker for just the current page's ships. */
    private void showPagePicker() {
        List<FleetMemberAPI> pageNormal = paging.currentNormalPage();
        List<FleetMemberAPI> pageStory = paging.currentStoryPage();
        final int pageNumber = paging.getCurrentPage() + 1;
        Log.info("opened recovery page " + pageNumber + " of " + paging.getNumPages()
                + " (" + pageNormal.size() + " standard + " + pageStory.size() + " story-point)");
        String title = "Select ships to recover - page " + pageNumber
                + " of " + paging.getNumPages();
        // Story ships go in the picker's story slot so it draws the separate
        // "Difficult recovery" section. The picker would normally spend story
        // points on its own Recover button; suppressStoryPointSpend() below
        // disables that so the mod can spend them once, at Finish.
        this.dialog.showFleetMemberRecoveryDialog(title, pageNormal, pageStory,
                new FleetMemberPickerListener() {
                    @Override
                    public void pickedFleetMembers(List<FleetMemberAPI> members) {
                        paging.applyCurrentPageSelection(members);
                        Log.info("page " + pageNumber + " confirmed: "
                                + (members == null ? 0 : members.size())
                                + " picked here, " + paging.selectedCount()
                                + " selected in total");
                        showMenu();
                    }

                    @Override
                    public void cancelledFleetMemberPicking() {
                        showMenu();
                    }
                });
        // Reach into the just-opened picker: disable its per-page story-point
        // spend, and restore any prior picks for this page.
        Object recoveryDialog = RecoveryDialogReflector.findRecoveryDialog(this.dialog);
        if (recoveryDialog == null) {
            Log.warn("recovery dialog NOT FOUND for page " + pageNumber
                    + " - story-point spend not suppressed and prior picks not restored");
            return;
        }
        Log.info("recovery dialog found for page " + pageNumber);
        RecoveryDialogReflector.suppressStoryPointSpend(recoveryDialog);
        List<FleetMemberAPI> restore = paging.selectedOnCurrentPageList();
        if (!restore.isEmpty()) {
            Log.info("restoring " + restore.size() + " prior pick(s) on page " + pageNumber);
            RecoveryDialogReflector.selectShips(recoveryDialog, restore);
        }
    }

    /** Commits the accumulated selection and resumes the vanilla post-recovery flow. */
    private void finishRecovery() {
        List<FleetMemberAPI> normalPicked = paging.getSelectedNormalList();
        List<FleetMemberAPI> storyPicked = paging.getSelectedStoryList();
        int availablePoints = Global.getSector().getPlayerStats().getStoryPoints();
        Log.info("finishing recovery: " + normalPicked.size() + " standard + "
                + storyPicked.size() + " story-point ship(s) selected; "
                + availablePoints + " story points available");

        // Enforce the story-point budget ourselves (the picker no longer does).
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
        setRecoveredShipsField(picked);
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
     * vanilla recovery dialog does on its own confirm (which we deliberately
     * bypass so nothing is spent until the player finishes).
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
        // The vanilla picker's Recover button plays this on spend; we bypass
        // that picker behaviour, so play it here for feedback on the real spend.
        Global.getSoundPlayer().playUISound("ui_char_spent_story_point_industry", 1f, 1f);
        Log.info("spent " + count + " story point(s) on recovery (" + (int) totalBonusXP
                + " bonus XP granted)");
    }

    /**
     * Sets the superclass's {@code private recoveredShips} list. The vanilla
     * recovery listener populates it and it is later read by loot generation
     * ({@code context.generateLoot(recoveredShips, ...)}), so it must be filled
     * before {@link #winningPath()} runs. Reflection is the only way in from a
     * different package; failure here is non-fatal (only loot from recovered
     * ships would be incomplete).
     */
    @SuppressWarnings("unchecked")
    private void setRecoveredShipsField(List<FleetMemberAPI> picked) {
        try {
            Field f = FleetInteractionDialogPluginImpl.class.getDeclaredField("recoveredShips");
            f.setAccessible(true);
            Object value = f.get(this);
            if (value instanceof List) {
                List<FleetMemberAPI> recoveredShips = (List<FleetMemberAPI>) value;
                recoveredShips.clear();
                recoveredShips.addAll(picked);
            } else {
                Log.warn("recoveredShips field missing or unexpected type - "
                        + "recovered-ship loot may be incomplete");
            }
        } catch (Throwable t) {
            Log.warn("could not populate recoveredShips field - "
                    + "recovered-ship loot may be incomplete", t);
        }
    }

    private static int size(List<?> list) {
        return list == null ? 0 : list.size();
    }
}
