package uncappedrecovery;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.fs.starfarer.api.campaign.CustomDialogDelegate;
import com.fs.starfarer.api.campaign.CustomUIPanelPlugin;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.DModManager;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;

/**
 * The mod's own ship-recovery selector — a custom dialog that replaces the
 * vanilla post-combat recovery picker.
 *
 * <p>It is a single <em>scrolling</em> list of one checkbox per recoverable
 * ship, so any number of ships fits without the vanilla dialog's overflow, and
 * there is no pagination: every ship is visible and editable at once. Selection
 * state lives in our own {@link ButtonAPI} checkboxes, so it needs no
 * reflection — pre-selecting is just {@code setChecked(true)}.
 *
 * <p>This is pure, game-API-only UI: no reflection, no obfuscated-class access.
 */
class RecoveryShipSelector implements CustomDialogDelegate {

    /** Dialog size passed to {@code InteractionDialogAPI.showCustomDialog}. */
    static final float WIDTH = 560f;
    static final float HEIGHT = 560f;

    /** Receives the outcome of the selector. */
    interface Listener {
        void selectionConfirmed(List<FleetMemberAPI> selected);

        void selectionCancelled();
    }

    private static final Color NORMAL_BASE = new Color(170, 200, 230);
    private static final Color NORMAL_BG = new Color(40, 55, 75);
    private static final Color STORY_BASE = new Color(205, 165, 235);
    private static final Color STORY_BG = new Color(55, 45, 75);
    private static final Color CHECK_HIGHLIGHT = new Color(140, 200, 255);

    private final List<FleetMemberAPI> normalShips;
    private final List<FleetMemberAPI> storyShips;
    private final Set<FleetMemberAPI> initiallySelected;
    private final Listener listener;

    // Populated in createCustomDialog: one entry per ship, index-aligned.
    private final List<ButtonAPI> checkboxes = new ArrayList<ButtonAPI>();
    private final List<FleetMemberAPI> checkboxShips = new ArrayList<FleetMemberAPI>();

    RecoveryShipSelector(List<FleetMemberAPI> normalShips, List<FleetMemberAPI> storyShips,
                         Set<FleetMemberAPI> initiallySelected, Listener listener) {
        this.normalShips = normalShips != null ? normalShips : new ArrayList<FleetMemberAPI>();
        this.storyShips = storyShips != null ? storyShips : new ArrayList<FleetMemberAPI>();
        this.initiallySelected = initiallySelected;
        this.listener = listener;
    }

    @Override
    public void createCustomDialog(CustomPanelAPI panel, CustomDialogDelegate.CustomDialogCallback callback) {
        checkboxes.clear();
        checkboxShips.clear();

        float margin = 10f;
        TooltipMakerAPI list = panel.createUIElement(WIDTH - margin * 2f, HEIGHT - margin * 2f, true);

        list.addPara("Select ships to recover. Story-point recoveries are charged when you confirm.",
                NORMAL_BASE, margin);

        if (!normalShips.isEmpty()) {
            list.addSectionHeading("Standard recovery", Alignment.MID, margin);
            for (FleetMemberAPI ship : normalShips) {
                addShipRow(list, ship, false);
            }
        }
        if (!storyShips.isEmpty()) {
            list.addSectionHeading("Difficult recovery - requires story points",
                    STORY_BASE, STORY_BG, Alignment.MID, margin);
            for (FleetMemberAPI ship : storyShips) {
                addShipRow(list, ship, true);
            }
        }

        panel.addUIElement(list).inTL(margin, margin);
    }

    private void addShipRow(TooltipMakerAPI list, FleetMemberAPI ship, boolean story) {
        ButtonAPI checkbox = list.addAreaCheckbox(describe(ship), ship,
                story ? STORY_BASE : NORMAL_BASE,
                story ? STORY_BG : NORMAL_BG,
                CHECK_HIGHLIGHT,
                WIDTH - 45f, 32f, 4f);
        if (initiallySelected != null && initiallySelected.contains(ship)) {
            checkbox.setChecked(true);
        }
        checkboxes.add(checkbox);
        checkboxShips.add(ship);
    }

    private static String describe(FleetMemberAPI ship) {
        String name = ship.getShipName();
        String hull = ship.getHullSpec().getHullName();
        String label = (name == null || name.isEmpty()) ? hull : name + " - " + hull;
        int dmods = DModManager.getNumDMods(ship.getVariant());
        if (dmods > 0) {
            label += "   (" + dmods + " d-mod" + (dmods == 1 ? "" : "s") + ")";
        }
        return label;
    }

    @Override
    public void customDialogConfirm() {
        List<FleetMemberAPI> selected = new ArrayList<FleetMemberAPI>();
        for (int i = 0; i < checkboxes.size(); i++) {
            if (checkboxes.get(i).isChecked()) {
                selected.add(checkboxShips.get(i));
            }
        }
        if (listener != null) {
            listener.selectionConfirmed(selected);
        }
    }

    @Override
    public void customDialogCancel() {
        if (listener != null) {
            listener.selectionCancelled();
        }
    }

    @Override
    public boolean hasCancelButton() {
        return true;
    }

    @Override
    public String getConfirmText() {
        return "Recover selected";
    }

    @Override
    public String getCancelText() {
        return "Cancel";
    }

    @Override
    public CustomUIPanelPlugin getCustomPanelPlugin() {
        return null; // the checkboxes toggle themselves; no custom input handling needed
    }
}
