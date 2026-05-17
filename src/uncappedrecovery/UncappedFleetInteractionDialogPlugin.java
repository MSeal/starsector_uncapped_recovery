package uncappedrecovery;

import java.lang.reflect.Field;
import java.util.List;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FleetMemberPickerListener;
import com.fs.starfarer.api.campaign.listeners.ListenerUtil;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.FleetEncounterContext;
import com.fs.starfarer.api.impl.campaign.FleetInteractionDialogPluginImpl;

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
 * <p>It also swaps in {@link UncappedFleetEncounterContext} so the underlying
 * recoverable-ship lists are not capped at the vanilla 24.
 *
 * <p>Paging/selection logic lives in the game-API-free {@link RecoveryPaging};
 * see {@code notes/approach.md} for the design and known limitations.
 */
public class UncappedFleetInteractionDialogPlugin extends FleetInteractionDialogPluginImpl {

    /**
     * Ships per page. Kept at the vanilla per-list grid capacity (24) so each
     * page's picker is guaranteed to fit on screen without scrolling.
     */
    public static final int PAGE_SIZE = 24;

    /** Frames to wait after opening a picker before restoring its prior picks. */
    private static final int PRESELECT_DELAY_FRAMES = 2;

    /** Data objects carried by the paged-recovery menu options. */
    private enum RecoveryAction { PICK, NEXT, PREV, FINISH, CANCEL }

    // Per-encounter state (one dialog instance handles one encounter).
    private RecoveryPaging<FleetMemberAPI> paging;
    private List<FleetMemberAPI> pendingPreselect;
    private int preselectCountdown;

    public UncappedFleetInteractionDialogPlugin() {
        super();
        this.context = new UncappedFleetEncounterContext();
    }

    @Override
    public void optionSelected(String text, Object optionData) {
        if (optionData == OptionId.RECOVERY_SELECT) {
            // Small recoveries fit the vanilla dialog - leave them untouched.
            if (needsPaging()) {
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

    @Override
    public void advance(float amount) {
        super.advance(amount);
        // Restore a reopened page's earlier picks once the picker has had a
        // couple of frames to finish building.
        if (pendingPreselect != null && --preselectCountdown <= 0) {
            List<FleetMemberAPI> ships = pendingPreselect;
            pendingPreselect = null;
            Object recoveryDialog = RecoveryDialogReflector.findRecoveryDialog(this.dialog);
            if (recoveryDialog != null) {
                RecoveryDialogReflector.selectShips(recoveryDialog, ships);
            }
        }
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
            return;
        }
        this.textPanel.addPara("A large number of ships can be recovered - selection is "
                + "split across " + paging.getNumPages() + " pages.");
        // Open the first page's picker straight away - it holds the highest-
        // priority ships and is always worth a look. The navigation menu
        // appears once that picker is confirmed or cancelled.
        showPagePicker();
    }

    /** Rebuilds the navigation menu for the current page. */
    private void showMenu() {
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
        this.options.addOption("Finish - recover " + paging.selectedCount()
                + " of " + paging.totalCount() + " ships", RecoveryAction.FINISH);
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
                goToEncounterEndPath();
                break;
        }
    }

    /** Shows the vanilla recovery picker for just the current page's ships. */
    private void showPagePicker() {
        List<FleetMemberAPI> pageNormal = paging.currentNormalPage();
        List<FleetMemberAPI> pageStory = paging.currentStoryPage();
        String title = "Select ships to recover - page " + (paging.getCurrentPage() + 1)
                + " of " + paging.getNumPages();
        this.dialog.showFleetMemberRecoveryDialog(title, pageNormal, pageStory,
                new FleetMemberPickerListener() {
                    @Override
                    public void pickedFleetMembers(List<FleetMemberAPI> members) {
                        paging.applyCurrentPageSelection(members);
                        showMenu();
                    }

                    @Override
                    public void cancelledFleetMemberPicking() {
                        showMenu();
                    }
                });
        // If this page was visited before, restore its picks into the picker
        // (which always opens empty). Deferred a couple of frames - see advance().
        List<FleetMemberAPI> restore = paging.selectedOnCurrentPageList();
        if (!restore.isEmpty()) {
            pendingPreselect = restore;
            preselectCountdown = PRESELECT_DELAY_FRAMES;
        }
    }

    /** Commits the accumulated selection and resumes the vanilla post-recovery flow. */
    private void finishRecovery() {
        List<FleetMemberAPI> picked = paging.getSelectedList();
        if (picked.isEmpty()) {
            goToEncounterEndPath();
            return;
        }
        // Mirrors the vanilla RECOVERY_SELECT listener (FleetInteractionDialogPluginImpl).
        setRecoveredShipsField(picked);
        FleetEncounterContext.recoverShips(picked, this.context, this.playerFleet, this.otherFleet);
        ListenerUtil.reportShipsRecovered(picked, this.dialog);
        restoreOrigCaptains();
        Global.getSector().getPlayerFleet().getFleetData()
                .sortToMatchOrder(this.membersInOrderPreEncounter);
        showFleetInfo();
        winningPath();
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
            }
        } catch (Throwable t) {
            // Non-fatal: see method doc.
        }
    }

    private static int size(List<?> list) {
        return list == null ? 0 : list.size();
    }
}
