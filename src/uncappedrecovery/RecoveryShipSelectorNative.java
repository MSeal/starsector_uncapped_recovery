package uncappedrecovery;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.lwjgl.opengl.GL11;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.CustomDialogDelegate;
import com.fs.starfarer.api.campaign.CustomUIPanelPlugin;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.MutableStat;
import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.combat.StatBonus;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.fleet.FleetMemberType;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.impl.campaign.DModManager;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.loading.Description;
import com.fs.starfarer.api.loading.HullModSpecAPI;
import com.fs.starfarer.api.loading.WeaponSlotAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * The recovery ship selector.
 *
 * <p>A scrolling multi-column grid of recoverable ships with a Supplies/Crew
 * cost header. Each cell renders its ship with the game's own
 * {@code addShipList} widget, so icons get genuine vanilla rendering and native
 * d-mod indicators. A transparent click-catcher panel on top of each cell owns
 * all interaction (selection click, hover tooltip, F1/F2).
 *
 * <p>Coordinate note: component layout ({@code inTL}) measures Y down from the
 * parent's top; raw GL in {@code renderBelow()} uses screen coordinates where
 * {@code PositionAPI.getY()} is the bottom edge and +Y is up.
 */
class RecoveryShipSelectorNative implements CustomDialogDelegate {

    /**
     * Dialog width for a recovery list of {@code shipCount} ships: only as wide
     * as the grid needs for a few ships, never below a header-friendly minimum,
     * and capped to half the screen for large lists.
     */
    static float preferredWidth(int shipCount) {
        float screenCap = clamp(Global.getSettings().getScreenWidth() * 0.5f, 640f, 920f);
        float gridNeeded = Math.max(1, shipCount) * TARGET_CELL_W + SCROLLBAR_W + MARGIN * 2f;
        return clamp(Math.min(screenCap, gridNeeded), 560f, 920f);
    }

    /**
     * Dialog height sized to the grid: tall enough to show every row without a
     * scrollbar for small lists, capped to most of the screen for large ones.
     */
    static float preferredHeight(int normalCount, int storyCount) {
        float contentWidth = preferredWidth(normalCount + storyCount) - MARGIN * 2f - SCROLLBAR_W;
        int cols = Math.max(1, (int) (contentWidth / TARGET_CELL_W));
        float gridH = 0f;
        if (normalCount > 0) {
            gridH += SECTION_HEADING_H + ceilDiv(normalCount, cols) * (CELL_H + ROW_GAP);
        }
        if (storyCount > 0) {
            gridH += SECTION_HEADING_H + ceilDiv(storyCount, cols) * (CELL_H + ROW_GAP);
        }
        float chrome = MARGIN * 2f + HEADER_H + FOOTER_H + 18f;
        return clamp(chrome + gridH + 8f, 320f,
                Global.getSettings().getScreenHeight() * 0.85f);
    }

    private static int ceilDiv(int a, int b) {
        return (a <= 0 || b <= 0) ? 0 : (a + b - 1) / b;
    }

    private static float clamp(float value, float min, float max) {
        return value < min ? min : (value > max ? max : value);
    }

    /** Receives the outcome of the selector. */
    interface Listener {
        void selectionConfirmed(List<FleetMemberAPI> selected);

        void selectionCancelled();
    }

    // --- geometry (px) ---
    private static final float MARGIN = 10f;
    private static final float HEADER_H = 108f;
    private static final float FOOTER_H = 30f;
    private static final float ICON_SIZE = 72f;
    private static final float ICON_TOP = 3f;
    private static final float CELL_H = ICON_SIZE + ICON_TOP * 2f; // 78
    private static final float TARGET_CELL_W = ICON_SIZE + 8f;      // 80
    private static final float ROW_GAP = 4f;
    private static final float SCROLLBAR_W = 24f;
    // Approximate height of a section heading row, for dialog sizing.
    private static final float SECTION_HEADING_H = 24f;
    // header bar geometry, as distances down from the header's top
    private static final float BAR_TOP = 30f;
    private static final float BAR_BOTTOM = 48f;
    private static final float COMMODITY_ICON = 22f;

    // --- colours ---
    private static final Color NORMAL_BASE = new Color(170, 200, 230);
    private static final Color ICON_COLOR = new Color(150, 170, 195);
    private static final Color FACTION_NEUTRAL = new Color(165, 165, 150);
    // Player's own ships are tinted with textNeutralColor at low opacity.
    private static final Color OWNED_BG = new Color(70, 200, 255);
    // Supply yellow / crew cyan, kept identical to the F1 tooltip's value
    // colours: buttonShortcut (255,210,0) and progressBarCrewColor (0,225,160).
    private static final Color RECOVER_YELLOW = new Color(255, 210, 0);
    private static final Color CREW_BLUE = new Color(0, 225, 160);
    private static final Color SUPPLY_COLOR = new Color(255, 210, 0);
    private static final Color CREW_COLOR = new Color(0, 225, 160);
    private static final Color BAR_BG = new Color(14, 18, 24);
    private static final Color BAR_LABEL = new Color(235, 240, 245);
    private static final Color OVERSPEND_RED = new Color(235, 80, 80);
    // Over-capacity overflow on the recovery-page commodity bars (darkRedTextColor).
    private static final Color BAR_OVERSPEND_RED = new Color(155, 0, 0);

    private final List<FleetMemberAPI> normalShips;
    private final List<FleetMemberAPI> storyShips;
    private final Set<FleetMemberAPI> ownedShips;
    private final Listener listener;

    /** Live selection model, shared with every cell. */
    private final Set<FleetMemberAPI> selected = new LinkedHashSet<FleetMemberAPI>();

    /** Every cell's plugin, so the All / None button can refresh them. */
    private final List<ShipCell> allCells = new ArrayList<ShipCell>();

    // Player resources, read once when the dialog opens.
    private float availSupplies;
    private float availCrew;
    private float fleetCrewNeed;
    // Supplies the existing fleet already needs for ongoing repairs / CR recovery.
    private float ongoingRepairSupplies;
    // Running selection cost, recomputed on each toggle.
    private float usedSupplies;
    private float usedCrew;

    // Header captions updated by recomputeTotals().
    private LabelAPI suppliesBarLabel;
    private LabelAPI suppliesRecovLabel;
    private LabelAPI crewBarLabel;
    private LabelAPI crewRecovLabel;
    private LabelAPI suppliesRepairLabel;

    RecoveryShipSelectorNative(List<FleetMemberAPI> normalShips, List<FleetMemberAPI> storyShips,
                               Set<FleetMemberAPI> ownedShips, Set<FleetMemberAPI> initiallySelected,
                               Listener listener) {
        this.normalShips = normalShips != null ? normalShips : new ArrayList<FleetMemberAPI>();
        this.storyShips = storyShips != null ? storyShips : new ArrayList<FleetMemberAPI>();
        this.ownedShips = ownedShips != null ? ownedShips : new LinkedHashSet<FleetMemberAPI>();
        this.listener = listener;
        if (initiallySelected != null) {
            this.selected.addAll(initiallySelected);
        }
    }

    @Override
    public void createCustomDialog(CustomPanelAPI panel, CustomDialogDelegate.CustomDialogCallback callback) {
        selected.retainAll(allShips());
        readAvailableResources();

        float width = preferredWidth(normalShips.size() + storyShips.size());
        float height = preferredHeight(normalShips.size(), storyShips.size());
        float elementWidth = width - MARGIN * 2f;

        CustomPanelAPI header = panel.createCustomPanel(elementWidth, HEADER_H, new HeaderPlugin());
        addHeaderLabels(header, elementWidth);
        panel.addComponent(header).inTL(MARGIN, MARGIN);

        // Footer with the All / None buttons, bottom-right — as close to the
        // dialog's Recover/Cancel row as the API allows (showCustomDialog only
        // exposes Confirm + Cancel, so these can't be true bottom-row buttons).
        float footerTop = height - MARGIN - FOOTER_H;
        CustomPanelAPI footer = panel.createCustomPanel(elementWidth, FOOTER_H, new FooterPlugin());
        addFooterButton(footer, "All", "ALL", elementWidth - 124f);
        addFooterButton(footer, "None", "NONE", elementWidth - 62f);
        panel.addComponent(footer).inTL(MARGIN, footerTop);

        float contentWidth = elementWidth - SCROLLBAR_W;
        int cols = Math.max(1, (int) (contentWidth / TARGET_CELL_W));
        float cellWidth = contentWidth / cols;

        float scrollerTop = MARGIN + HEADER_H + 6f;
        TooltipMakerAPI list = panel.createUIElement(elementWidth, footerTop - scrollerTop - 6f, true);
        if (!normalShips.isEmpty()) {
            list.addSectionHeading("Standard recovery", Alignment.MID, 0f);
            buildGrid(panel, list, normalShips, false, cols, cellWidth);
        }
        if (!storyShips.isEmpty()) {
            // Vanilla styles this heading gray with "story points" highlighted
            // in the story-option colour (not purple).
            LabelAPI storyHeading = list.addSectionHeading(
                    "Difficult recovery - requires story points", Alignment.MID, 6f);
            storyHeading.setHighlight("story points");
            storyHeading.setHighlightColor(Misc.getStoryOptionColor());
            buildGrid(panel, list, storyShips, true, cols, cellWidth);
        }
        panel.addUIElement(list).inTL(MARGIN, scrollerTop);

        recomputeTotals();
    }

    private void readAvailableResources() {
        availSupplies = 0f;
        availCrew = 0f;
        fleetCrewNeed = 0f;
        ongoingRepairSupplies = 0f;
        try {
            CargoAPI cargo = Global.getSector().getPlayerFleet().getCargo();
            availSupplies = cargo.getSupplies();
            availCrew = cargo.getTotalCrew();
            fleetCrewNeed = Global.getSector().getPlayerFleet().getFleetData().getMinCrew();
        } catch (Throwable t) {
            Log.warn("could not read player resources for the recovery header", t);
        }
        try {
            ongoingRepairSupplies = Global.getSector().getPlayerFleet().getLogistics()
                    .getTotalRepairAndRecoverySupplyCost();
        } catch (Throwable t) {
            Log.warn("could not read the fleet's ongoing-repair supply cost", t);
        }
    }

    private static String manufacturerOf(FleetMemberAPI ship) {
        try {
            String mfr = ship.getHullSpec().getManufacturer();
            return mfr != null ? mfr : "";
        } catch (Throwable t) {
            return "";
        }
    }

    /**
     * The fleet member to draw in a cell's icon. The player's own ships (those
     * in {@link #ownedShips}) keep their captain when the {@code showOwnCaptains}
     * config key is on; enemy ships — and own ships when the key is off — are
     * drawn as a captain-less copy built from the hull variant, so no officer
     * shows on the tile while d-mod indicators still render. The real ship is
     * untouched (the copy is display-only — selection, cost and the tooltip all
     * use the real member).
     */
    private FleetMemberAPI iconMember(FleetMemberAPI ship) {
        if (ownedShips.contains(ship) && Config.isShowOwnCaptains()) {
            return ship;
        }
        try {
            return Global.getFactory().createFleetMember(
                    FleetMemberType.SHIP, ship.getVariant());
        } catch (Throwable t) {
            return ship;
        }
    }

    /**
     * Colour for a hull's design type / manufacturer, via the game's built-in
     * {@code designTypeColors} table — the same source the vanilla hull-info
     * "?" expansion uses. Neutral grey for design types with no entry.
     */
    private static Color originColorFor(String manufacturer) {
        if (manufacturer != null && !manufacturer.isEmpty()) {
            try {
                Color color = Misc.getDesignTypeColor(manufacturer);
                if (color != null) {
                    return color;
                }
            } catch (Throwable t) {
                // fall through to neutral
            }
        }
        return FACTION_NEUTRAL;
    }

    /** Two-half header (Supplies left, Crew right), mirroring the vanilla top bar. */
    private void addHeaderLabels(CustomPanelAPI header, float width) {
        float halfW = width / 2f;
        addHeaderLabel(header, 0f, 5f, width, "Select ships to recover", NORMAL_BASE, Alignment.MID);

        float barX = 12f + COMMODITY_ICON + 6f;
        suppliesBarLabel = addHeaderLabel(header, barX, BAR_TOP + 1f, halfW - 12f - barX,
                "", BAR_LABEL, Alignment.MID);
        addHeaderLabel(header, 14f, 56f, halfW - 26f,
                round(availSupplies) + " supplies available", SUPPLY_COLOR, Alignment.LMID);
        suppliesRepairLabel = addHeaderLabel(header, 14f, 74f, halfW - 26f,
                round(ongoingRepairSupplies) + " needed for ongoing repairs",
                SUPPLY_COLOR, Alignment.LMID);
        suppliesRecovLabel = addHeaderLabel(header, 14f, 92f, halfW - 26f,
                "", SUPPLY_COLOR, Alignment.LMID);

        crewBarLabel = addHeaderLabel(header, halfW + barX, BAR_TOP + 1f, halfW - 12f - barX,
                "", BAR_LABEL, Alignment.MID);
        addHeaderLabel(header, halfW + 14f, 56f, halfW - 26f,
                round(availCrew) + " crew available", CREW_COLOR, Alignment.LMID);
        addHeaderLabel(header, halfW + 14f, 74f, halfW - 26f,
                round(fleetCrewNeed) + " needed for ships in fleet", CREW_COLOR, Alignment.LMID);
        crewRecovLabel = addHeaderLabel(header, halfW + 14f, 92f, halfW - 26f,
                "", CREW_COLOR, Alignment.LMID);
    }

    private static LabelAPI addHeaderLabel(CustomPanelAPI panel, float x, float y, float width,
                                           String text, Color color, Alignment align) {
        TooltipMakerAPI holder = panel.createUIElement(width, 16f, false);
        LabelAPI label = holder.addPara(text, color, 0f);
        label.setAlignment(align);
        panel.addUIElement(holder).inTL(x, y);
        return label;
    }

    private static void addFooterButton(CustomPanelAPI footer, String text, Object id, float x) {
        TooltipMakerAPI holder = footer.createUIElement(58f, FOOTER_H, false);
        holder.addButton(text, id, 58f, 22f, 0f);
        footer.addUIElement(holder).inTL(x, 4f);
    }

    /** All / None apply to non-story ships only, matching vanilla. */
    private void selectAllNormal() {
        selected.addAll(normalShips);
        refreshAllCells();
    }

    private void clearAllNormal() {
        selected.removeAll(normalShips);
        refreshAllCells();
    }

    private void refreshAllCells() {
        for (ShipCell cell : allCells) {
            cell.refreshCostLabels();
        }
        recomputeTotals();
    }

    /** Lays the ships into a {@code cols}-wide grid of icon cells inside {@code list}. */
    private void buildGrid(CustomPanelAPI factory, TooltipMakerAPI list,
                           List<FleetMemberAPI> ships, boolean story, int cols, float cellWidth) {
        float rowWidth = cols * cellWidth;
        for (int start = 0; start < ships.size(); start += cols) {
            int count = Math.min(cols, ships.size() - start);
            CustomPanelAPI row = factory.createCustomPanel(rowWidth, CELL_H, null);
            for (int c = 0; c < count; c++) {
                FleetMemberAPI ship = ships.get(start + c);
                ShipCell cellPlugin = new ShipCell(ship, story);
                CustomPanelAPI cell = factory.createCustomPanel(cellWidth, CELL_H, cellPlugin);
                buildCell(cell, cellPlugin, cellWidth);
                row.addComponent(cell).inTL(c * cellWidth, 0f);
            }
            list.addCustom(row, ROW_GAP);
            // addCustom indents the first row by 5px (setXAlignOffset); undo it
            // so the grid sits flush against the left edge.
            row.getPosition().setXAlignOffset(0f);
        }
    }

    /**
     * Builds a cell: native ship icon (bottom), cost-overlay labels, then a
     * transparent click-catcher panel on top that owns all interaction.
     */
    private void buildCell(CustomPanelAPI cell, ShipCell cellPlugin, float cellWidth) {
        allCells.add(cellPlugin);
        // Native ship icon — vanilla rendering + d-mod pips. Purely visual.
        TooltipMakerAPI iconHolder = cell.createUIElement(ICON_SIZE, ICON_SIZE, false);
        iconHolder.addShipList(1, 1, ICON_SIZE, ICON_COLOR,
                Collections.singletonList(iconMember(cellPlugin.ship)), 0f);
        // addShipList indents the list with the standard ~5px x-align offset,
        // which reads as a left pad on the icon; zero it so the icon sits flush.
        try {
            iconHolder.getPrev().getPosition().setXAlignOffset(0f);
        } catch (Throwable t) {
            Log.warn("could not flush-align ship icon for " + describe(cellPlugin.ship), t);
        }
        cell.addUIElement(iconHolder).inTL((cellWidth - ICON_SIZE) / 2f, ICON_TOP);

        // Cost overlay: RECOVER (centred), then supply / crew numbers below,
        // centred at ~25% and ~75% of the cell width.
        cellPlugin.recoverLabel = addCellLabel(cell, 0f, 24f, cellWidth, RECOVER_YELLOW, "", false);
        cellPlugin.supplyLabel = addCellLabel(cell, 0f, 40f, cellWidth / 2f, RECOVER_YELLOW, "", false);
        cellPlugin.crewLabel = addCellLabel(cell, cellWidth / 2f, 40f, cellWidth / 2f, CREW_BLUE, "", false);
        cellPlugin.refreshCostLabels();

        // Hull design-type caption along the bottom of the icon, in its origin
        // colour. Small font, single line. Sits low enough to slightly overlap
        // the next cell's top edge, by design, for clearance from the icon.
        // Optional — hidden when the cellDesignType config key is false.
        if (Config.isCellDesignType()) {
            String mfr = manufacturerOf(cellPlugin.ship);
            addCellLabel(cell, 1f, CELL_H - 9f, cellWidth - 2f, originColorFor(mfr), mfr, true);
        }

        // Transparent click-catcher on top: owns clicks and the hover tooltip.
        CustomPanelAPI catcher = cell.createCustomPanel(cellWidth, CELL_H, new ClickCatcher(cellPlugin));
        TooltipMakerAPI catcherWrap = cell.createUIElement(cellWidth, CELL_H, false);
        catcherWrap.addComponent(catcher).inTL(0f, 0f);
        try {
            catcherWrap.addTooltipTo(new ShipTooltip(cellPlugin.ship), catcher,
                    TooltipMakerAPI.TooltipLocation.RIGHT);
        } catch (Throwable t) {
            Log.warn("could not attach tooltip for " + describe(cellPlugin.ship), t);
        }
        cell.addUIElement(catcherWrap).inTL(0f, 0f);
    }

    private static LabelAPI addCellLabel(CustomPanelAPI cell, float x, float y, float width,
                                         Color color, String text, boolean small) {
        TooltipMakerAPI holder = cell.createUIElement(width, 16f, false);
        String shown = text;
        if (small) {
            // The small insignia font rendered far too large for a cell caption;
            // victor10 is roughly half its glyph size and a plain mixed-case font.
            try {
                holder.setParaFont("graphics/fonts/victor10.fnt");
            } catch (Throwable t) {
                holder.setParaFontVictor14();
            }
            // Design-type captions are reduced to the first whitespace-delimited
            // word (e.g. "Hegemony" for "Hegemony Auxiliary"); a few ambiguous
            // types keep their full name instead. Hard-cut to width, no ellipsis.
            shown = truncateToWidth(holder, captionFor(text), width - 8f);
        }
        LabelAPI label = holder.addPara(shown == null ? "" : shown, color, 0f);
        label.setAlignment(Alignment.MID);
        cell.addUIElement(holder).inTL(x, y);
        return label;
    }

    /**
     * Cell-caption overrides for design types whose first word alone would
     * mislead. "Low"/"High" are bare adjectives and both Luddic types collapse to
     * an identical "Luddic", so those keep their full name; "Ko" is too terse;
     * and "Starlight Cabal" reads better as just "Cabal". Any design type not
     * listed here is reduced to its first word.
     */
    private static final Map<String, String> DESIGN_TYPE_CAPTIONS =
            new LinkedHashMap<String, String>();
    static {
        DESIGN_TYPE_CAPTIONS.put("Low Tech", "Low Tech");
        DESIGN_TYPE_CAPTIONS.put("High Tech", "High Tech");
        DESIGN_TYPE_CAPTIONS.put("Luddic Path", "Luddic Path");
        DESIGN_TYPE_CAPTIONS.put("Luddic Church", "Luddic Church");
        DESIGN_TYPE_CAPTIONS.put("Ko Combine", "Ko Combine");
        DESIGN_TYPE_CAPTIONS.put("Starlight Cabal", "Cabal");
    }

    /**
     * The cell-caption form of a design type: the override from
     * {@link #DESIGN_TYPE_CAPTIONS} for special-cased types, otherwise the first
     * whitespace-delimited word.
     */
    private static String captionFor(String designType) {
        if (designType == null) {
            return "";
        }
        String trimmed = designType.trim();
        String override = DESIGN_TYPE_CAPTIONS.get(trimmed);
        if (override != null) {
            return override;
        }
        return firstWord(trimmed);
    }

    /** The first whitespace-delimited word of {@code text} ("" if none). */
    private static String firstWord(String text) {
        if (text == null) {
            return "";
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        return trimmed.split("\\s+", 2)[0];
    }

    /**
     * Hard-cuts trailing characters off {@code text} until it fits
     * {@code maxWidth} — no ellipsis, just a clean cut.
     */
    private static String truncateToWidth(TooltipMakerAPI holder, String text, float maxWidth) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String s = text;
        while (s.length() > 1 && holder.computeStringWidth(s) > maxWidth) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static String describe(FleetMemberAPI ship) {
        String name = ship.getShipName();
        String hull = ship.getHullSpec().getHullName();
        return (name == null || name.isEmpty()) ? hull : name;
    }

    private List<FleetMemberAPI> allShips() {
        List<FleetMemberAPI> all = new ArrayList<FleetMemberAPI>(normalShips);
        all.addAll(storyShips);
        return all;
    }

    private static float shipSupplyCost(FleetMemberAPI ship) {
        try {
            return Math.max(0f, ship.getHullSpec().getSuppliesToRecover());
        } catch (Throwable t) {
            return Math.max(0f, ship.getDeploymentCostSupplies());
        }
    }

    private static float shipCrewCost(FleetMemberAPI ship) {
        return Math.max(0f, ship.getMinCrew());
    }

    /** Re-sums the selection's resource cost and rewrites the header captions. */
    private void recomputeTotals() {
        usedSupplies = 0f;
        usedCrew = 0f;
        for (FleetMemberAPI ship : selected) {
            usedSupplies += shipSupplyCost(ship);
            usedCrew += shipCrewCost(ship);
        }
        // The bar tallies the fleet's existing need plus this selection's cost.
        float barSupplies = ongoingRepairSupplies + usedSupplies;
        float barCrew = fleetCrewNeed + usedCrew;
        boolean overSupplies = barSupplies > availSupplies;
        boolean overCrew = barCrew > availCrew;
        if (suppliesBarLabel != null) {
            suppliesBarLabel.setText(round(barSupplies) + " / " + round(availSupplies));
            suppliesBarLabel.setColor(overSupplies ? OVERSPEND_RED : BAR_LABEL);
        }
        if (suppliesRepairLabel != null) {
            suppliesRepairLabel.setColor(overSupplies ? OVERSPEND_RED : SUPPLY_COLOR);
        }
        if (suppliesRecovLabel != null) {
            suppliesRecovLabel.setText(round(usedSupplies) + " to repair recovered ships");
            suppliesRecovLabel.setColor(overSupplies ? OVERSPEND_RED : SUPPLY_COLOR);
        }
        if (crewBarLabel != null) {
            crewBarLabel.setText(round(barCrew) + " / " + round(availCrew));
            crewBarLabel.setColor(overCrew ? OVERSPEND_RED : BAR_LABEL);
        }
        if (crewRecovLabel != null) {
            crewRecovLabel.setText(round(usedCrew) + " to crew recovered ships");
            crewRecovLabel.setColor(overCrew ? OVERSPEND_RED : CREW_COLOR);
        }
    }

    private static int round(float value) {
        return Math.round(value);
    }

    @Override
    public void customDialogConfirm() {
        List<FleetMemberAPI> result = new ArrayList<FleetMemberAPI>();
        for (FleetMemberAPI ship : allShips()) {
            if (selected.contains(ship)) {
                result.add(ship);
            }
        }
        if (listener != null) {
            listener.selectionConfirmed(result);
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
        return "Recover";
    }

    @Override
    public String getCancelText() {
        return "Cancel";
    }

    @Override
    public CustomUIPanelPlugin getCustomPanelPlugin() {
        return null;
    }

    // ====================================================================
    // Header plugin — draws the Supplies/Crew commodity bars and icons.
    // ====================================================================

    private final class HeaderPlugin implements CustomUIPanelPlugin {

        private PositionAPI pos;
        private SpriteAPI suppliesIcon;
        private SpriteAPI crewIcon;
        private boolean iconsLoaded;

        @Override
        public void positionChanged(PositionAPI position) {
            this.pos = position;
        }

        private void loadIcons() {
            iconsLoaded = true;
            // Vanilla recovery uses the fleet-tab logistics icons.
            suppliesIcon = loadIconSprite("graphics/ui/icons/fleettab/supplies_24x24.png");
            crewIcon = loadIconSprite("graphics/ui/icons/fleettab/crew_24x.png");
        }

        private SpriteAPI loadIconSprite(String path) {
            try {
                return Global.getSettings().getSprite(path);
            } catch (Throwable t) {
                Log.warn("could not load header icon " + path, t);
                return null;
            }
        }

        @Override
        public void renderBelow(float alpha) {
            if (pos == null) {
                return;
            }
            if (!iconsLoaded) {
                loadIcons();
            }
            float halfW = pos.getWidth() / 2f;
            float barX = 12f + COMMODITY_ICON + 6f;
            float top = fromTop(BAR_TOP);
            float bottom = fromTop(BAR_BOTTOM);

            drawBar(pos.getX() + barX, pos.getX() + halfW - 12f, top, bottom,
                    ongoingRepairSupplies + usedSupplies, availSupplies, SUPPLY_COLOR, alpha);
            drawBar(pos.getX() + halfW + barX, pos.getX() + pos.getWidth() - 12f, top, bottom,
                    fleetCrewNeed + usedCrew, availCrew, CREW_COLOR, alpha);

            float iconCY = fromTop((BAR_TOP + BAR_BOTTOM) / 2f);
            drawIcon(suppliesIcon, pos.getX() + 12f + COMMODITY_ICON / 2f, iconCY, alpha);
            drawIcon(crewIcon, pos.getX() + halfW + 12f + COMMODITY_ICON / 2f, iconCY, alpha);
        }

        private float fromTop(float d) {
            return pos.getY() + pos.getHeight() - d;
        }

        /**
         * Draws one commodity bar. On overspend the bar rescales so its full
         * width represents {@code used}: the {@code available} share is drawn
         * in {@code color}, the overflow share in red — matching the vanilla
         * {@code N} bar's "reverse red" overflow.
         */
        private void drawBar(float left, float right, float top, float bottom,
                             float used, float avail, Color color, float alpha) {
            // Recessed background; the gap below capacity stays neutral, only an
            // over-capacity overflow is drawn red.
            fillRect(left, bottom, right, top, BAR_BG, 0.95f * alpha);
            float barW = right - left;
            if (used > 0f && barW > 0f) {
                if (avail > 0f && used <= avail) {
                    float fillRight = left + barW * (used / avail);
                    fillBarSegment(left, bottom, fillRight, top, color, alpha);
                } else {
                    float frac = (avail > 0f && used > 0f) ? avail / used : 0f;
                    float split = left + barW * frac;
                    fillBarSegment(left, bottom, split, top, color, alpha);
                    fillBarSegment(split, bottom, right, top, BAR_OVERSPEND_RED, alpha);
                }
            }
            outlineRect(left, bottom, right, top, color, 0.5f * alpha, 1f);
            drawCornerTicks(left, bottom, right, top, color, alpha);
        }

        private void drawIcon(SpriteAPI sprite, float centerX, float centerY, float alpha) {
            if (sprite == null) {
                return;
            }
            sprite.setSize(COMMODITY_ICON, COMMODITY_ICON);
            sprite.setColor(Color.WHITE);
            sprite.setAlphaMult(alpha);
            sprite.renderAtCenter(centerX, centerY);
        }

        @Override
        public void render(float alpha) {
        }

        @Override
        public void advance(float amount) {
        }

        @Override
        public void processInput(List<InputEventAPI> events) {
        }

        @Override
        public void buttonPressed(Object buttonId) {
        }
    }

    // ====================================================================
    // Footer plugin — hosts the All / None toggle.
    // ====================================================================

    private final class FooterPlugin implements CustomUIPanelPlugin {

        @Override
        public void buttonPressed(Object buttonId) {
            if ("ALL".equals(buttonId)) {
                selectAllNormal();
            } else if ("NONE".equals(buttonId)) {
                clearAllNormal();
            }
        }

        @Override
        public void positionChanged(PositionAPI position) {
        }

        @Override
        public void renderBelow(float alpha) {
        }

        @Override
        public void render(float alpha) {
        }

        @Override
        public void advance(float amount) {
        }

        @Override
        public void processInput(List<InputEventAPI> events) {
        }
    }

    // ====================================================================
    // Ship cell plugin — owned-ship backing + cost overlay state.
    // ====================================================================

    private final class ShipCell implements CustomUIPanelPlugin {

        private final FleetMemberAPI ship;
        private final boolean story;
        private final boolean owned;
        private PositionAPI pos;
        boolean hovered;
        private SpriteAPI hullSprite;
        private boolean hullSpriteResolved;

        private LabelAPI recoverLabel;
        private LabelAPI supplyLabel;
        private LabelAPI crewLabel;

        ShipCell(FleetMemberAPI ship, boolean story) {
            this.ship = ship;
            this.story = story;
            this.owned = ownedShips.contains(ship);
        }

        void refreshCostLabels() {
            boolean sel = selected.contains(ship);
            if (recoverLabel != null) {
                recoverLabel.setText(sel ? "RECOVER" : "");
            }
            if (supplyLabel != null) {
                supplyLabel.setText(sel ? String.valueOf(round(shipSupplyCost(ship))) : "");
            }
            if (crewLabel != null) {
                crewLabel.setText(sel ? String.valueOf(round(shipCrewCost(ship))) : "");
            }
        }

        @Override
        public void positionChanged(PositionAPI position) {
            this.pos = position;
        }

        @Override
        public void renderBelow(float alpha) {
            if (pos == null || !owned) {
                return;
            }
            // A low-opacity textNeutralColor tint over the dialog background
            // (~13% reads as roughly (9,28,32) over near-black). Drawn behind
            // the icon, so it reads as a cell-background highlight.
            float left = pos.getX();
            float bottom = pos.getY();
            fillRect(left, bottom, left + pos.getWidth(), bottom + pos.getHeight(),
                    OWNED_BG, 0.13f * alpha);
        }

        /** The hull sprite, loaded and cached on first hover. */
        private SpriteAPI hullSprite() {
            if (!hullSpriteResolved) {
                hullSpriteResolved = true;
                try {
                    String name = ship.getHullSpec().getSpriteName();
                    if (name != null && !name.isEmpty()) {
                        hullSprite = Global.getSettings().getSprite(name);
                    }
                } catch (Throwable t) {
                    Log.warn("could not load hull sprite for " + describe(ship), t);
                }
            }
            return hullSprite;
        }

        @Override
        public void render(float alpha) {
            if (pos == null || !hovered) {
                return;
            }
            // Hover highlights the ship itself, not the cell: the hull sprite is
            // re-rendered additively over the icon, so only the ship-shaped
            // pixels brighten (transparent areas add nothing). Mirrors vanilla
            // ship lists. Drawn here (not renderBelow) so it sits above the icon
            // and stacks on top of the owned-ship tint.
            SpriteAPI sprite = hullSprite();
            if (sprite == null) {
                return;
            }
            float sw = sprite.getWidth();
            float sh = sprite.getHeight();
            if (sw <= 0f || sh <= 0f) {
                return;
            }
            // Fit the sprite into the icon box the same way addShipList does.
            float scale = Math.min(Math.min(ICON_SIZE / sw, ICON_SIZE / sh), 1f);
            float centerX = pos.getX() + pos.getWidth() / 2f;
            float centerY = pos.getY() + pos.getHeight() - ICON_TOP - ICON_SIZE / 2f;
            sprite.setSize(sw * scale, sh * scale);
            sprite.setColor(Color.WHITE);
            sprite.setAdditiveBlend();
            sprite.setAlphaMult(0.35f * alpha);
            sprite.renderAtCenter(centerX, centerY);
            // Restore the shared sprite's state — getSprite hands back a cached
            // instance other code also renders.
            sprite.setNormalBlend();
            sprite.setAlphaMult(1f);
        }

        @Override
        public void processInput(List<InputEventAPI> events) {
        }

        @Override
        public void advance(float amount) {
        }

        @Override
        public void buttonPressed(Object buttonId) {
        }
    }

    // ====================================================================
    // Click-catcher plugin — transparent overlay that owns interaction.
    // ====================================================================

    private final class ClickCatcher implements CustomUIPanelPlugin {

        private final ShipCell cell;
        private PositionAPI pos;

        ClickCatcher(ShipCell cell) {
            this.cell = cell;
        }

        @Override
        public void positionChanged(PositionAPI position) {
            this.pos = position;
        }

        @Override
        public void processInput(List<InputEventAPI> events) {
            if (pos == null || events == null) {
                return;
            }
            for (InputEventAPI event : events) {
                if (event.isMouseMoveEvent()) {
                    boolean over = pos.containsEvent(event);
                    if (over) {
                        // This cell owns the hover. Clear every other cell from
                        // here rather than letting each cell's catcher react to
                        // the move event itself: this catcher consumes the event
                        // (see below), and a consumed move event is not delivered
                        // to catchers processed later in the frame — which left a
                        // stale highlight on cells passed when moving left-to-right.
                        for (ShipCell other : allCells) {
                            other.hovered = (other == cell);
                        }
                        // Swallow hover from the icon widget below so it
                        // doesn't draw its own selection bracket.
                        event.consume();
                    } else {
                        cell.hovered = false;
                    }
                } else if (event.isLMBDownEvent() && pos.containsEvent(event)) {
                    if (!selected.remove(cell.ship)) {
                        selected.add(cell.ship);
                    }
                    cell.refreshCostLabels();
                    recomputeTotals();
                    event.consume();
                }
            }
        }

        @Override
        public void renderBelow(float alpha) {
        }

        @Override
        public void render(float alpha) {
        }

        @Override
        public void advance(float amount) {
        }

        @Override
        public void buttonPressed(Object buttonId) {
        }
    }

    // ====================================================================
    // Expandable ship tooltip — F1 toggles compact vs detailed.
    // ====================================================================

    private static final class ShipTooltip implements TooltipMakerAPI.TooltipCreator {

        private static final float TOOLTIP_W = 700f;
        private static final float SPRITE_BOX = 250f;
        private static final float DESC_REGION_H = 180f;
        private static final float HOVER_SPRITE_BOX = 140f;
        private static final float HOVER_REGION_H = 150f;
        private static final float STAT_ROW_H = 18f;

        // Game-palette colours: textEnemyColor, mountGreenColor (positive
        // deltas), storyOptionColor (S-mod marker), buttonShortcut.
        private static final Color DMOD_COLOR = new Color(255, 100, 0);
        private static final Color BUFF_GREEN = new Color(155, 255, 0);
        private static final Color SMOD_GREEN = new Color(163, 239, 128);
        private static final Color VALUE_YELLOW = new Color(255, 210, 0);
        // Per-stat value colours (see valueColorFor), taken from the game's own
        // palette: progressBarCRColor for the CR-class stats, plus the other
        // progress-bar commodity colours from settings.json.
        private static final Color STAT_LIGHT_GREY = new Color(168, 204, 184);
        private static final Color STAT_CYAN = new Color(0, 225, 160);
        private static final Color STAT_LIGHT_BROWN = new Color(203, 203, 144);
        private static final Color STAT_ORANGE_RED = new Color(255, 125, 25);
        private static final Color STAT_NEUTRAL = new Color(70, 200, 255);
        private static final Color TITLE_COLOR = new Color(245, 248, 255);
        private static final Color DESIGNATION_COLOR = new Color(150, 175, 205);
        private static final Color CR_COLOR = new Color(168, 204, 184);
        private static final Color HULL_COLOR = new Color(120, 182, 182);
        // Negative space (value -> max) on each bar.
        private static final Color CR_GAP = new Color(95, 30, 0);
        private static final Color HULL_GAP = new Color(50, 75, 75);
        private static final Color BODY_TEXT = new Color(220, 220, 220);

        private final FleetMemberAPI ship;

        ShipTooltip(FleetMemberAPI ship) {
            this.ship = ship;
        }

        @Override
        public boolean isTooltipExpandable(Object tooltipParam) {
            return true;
        }

        @Override
        public float getTooltipWidth(Object tooltipParam) {
            return TOOLTIP_W;
        }

        @Override
        public void createTooltip(TooltipMakerAPI tt, boolean expanded, Object tooltipParam) {
            try {
                tt.setCodexEntryFleetMember(ship);
            } catch (Throwable t) {
                // codex hookup is best-effort
            }
            ShipHullSpecAPI hull = ship.getHullSpec();
            try {
                tt.setTitleOrbitronLarge();
                tt.setTitleFontColor(TITLE_COLOR);
            } catch (Throwable t) {
                // title font is best-effort
            }
            tt.addTitle(describe(ship));
            if (expanded) {
                buildExpanded(tt, hull);
            } else {
                buildHover(tt, hull);
            }
        }

        // --- hover (compact) — mirrors the vanilla recovery hover tooltip ---

        private void buildHover(TooltipMakerAPI tt, ShipHullSpecAPI hull) {
            // Class line directly under the name, in the title's font and colour.
            try {
                tt.setParaFontOrbitron();
            } catch (Throwable t) {
                // font is best-effort
            }
            tt.addPara(nameWithDesignation(hull), TITLE_COLOR, 1f);
            try {
                tt.setParaFontDefault();
            } catch (Throwable t) {
                // font is best-effort
            }
            String dmods = dModSummary(ship);
            if (!dmods.isEmpty()) {
                tt.addPara("Lasting damage: " + dmods, DMOD_COLOR, 3f);
            }
            CustomPanelAPI region = createRegion(TOOLTIP_W, HOVER_REGION_H);
            if (region != null) {
                float textW = TOOLTIP_W - HOVER_SPRITE_BOX - 12f;
                float barW = textW - 8f;
                TooltipMakerAPI col = region.createUIElement(textW, HOVER_REGION_H, false);
                // CR / hull bars stacked, then the stats below — their values
                // line up under the bars' percentage text.
                addBar(col, "Combat readiness", crFraction(ship), maxCr(ship),
                        CR_COLOR, CR_GAP, barW, 5f);
                addBar(col, "Hull integrity", hullFraction(ship), 1f,
                        HULL_COLOR, HULL_GAP, barW, 16f);
                CustomPanelAPI stats = createRegion(textW, 3f * STAT_ROW_H);
                if (stats != null) {
                    addHoverStat(stats, 0f, "CR per deployment",
                            str(round(hull.getCRToDeploy())) + "%",
                            valueColorFor("CR per deployment"), barW);
                    addHoverStat(stats, STAT_ROW_H, "Peak performance (sec)",
                            peakText(hull.getNoCRLossSeconds()),
                            valueColorFor("Peak performance"), barW);
                    addHoverStat(stats, 2f * STAT_ROW_H, "Deployment recovery cost (supplies)",
                            str(round(hull.getSuppliesToRecover())),
                            valueColorFor("Recovery cost"), barW);
                    col.addCustom(stats, 16f);
                }
                region.addUIElement(col).inTL(0f, 0f);
                addSpriteTo(region, hull, textW + 12f, HOVER_SPRITE_BOX, HOVER_REGION_H);
                tt.addCustom(region, 18f);
            }
            tt.addPara("Press F1 for more info", Misc.getGrayColor(), 6f);
        }

        // --- expanded (F1) — mirrors the vanilla full ship tooltip ---

        private void buildExpanded(TooltipMakerAPI tt, ShipHullSpecAPI hull) {
            // Design type sits above the description.
            try {
                Misc.addDesignTypePara(tt, manufacturerOf(ship), 3f);
            } catch (Throwable t) {
                // design-type line is best-effort
            }

            // Upper region: description on the left, CR / hull bars pinned to the
            // bottom of the left column, hull sprite on the right. The sprite is
            // measured first so the description claims all the leftover width.
            CustomPanelAPI region = createRegion(TOOLTIP_W, DESC_REGION_H);
            if (region != null) {
                float gap = 12f;
                float barAreaH = 44f;
                float descH = DESC_REGION_H - barAreaH;
                float[] spr = spriteScaledSize(hull, SPRITE_BOX, DESC_REGION_H);
                float spriteW = spr[0];
                float textW = TOOLTIP_W - (spriteW > 0f ? spriteW + gap : 0f);
                TooltipMakerAPI descCol = region.createUIElement(textW, descH, false);
                descCol.setTextWidthOverride(textW);
                String desc = descriptionText(hull);
                if (!desc.isEmpty()) {
                    // Leave a 14px gap above the bars so a truncated description
                    // can never wrap down into them.
                    descCol.addPara(truncateDescription(desc, textW, descH - 14f),
                            BODY_TEXT, 0f);
                }
                region.addUIElement(descCol).inTL(0f, 0f);
                addBarPairRegion(region, ship, textW, descH, barAreaH);
                if (spriteW > 0f) {
                    addSpriteTo(region, hull, textW + gap, spriteW, DESC_REGION_H);
                }
                tt.addCustom(region, 6f);
            }

            // Values run through ship.getStats(): the effective value shows in
            // yellow, and any hull-mod / d-mod delta from the hull base follows
            // in parentheses (red = worse, green = better).
            MutableShipStatsAPI st = ship.getStats();
            int crew = crewComplement(ship);
            Stat crewStat = crew == 0
                    ? new Stat("Crew complement", "none", DMOD_COLOR, null, null)
                    : new Stat("Crew complement", str(crew),
                            valueColorFor("Crew complement"), null, null);
            Stat ordnanceStat = new Stat("Ordnance points", ordnancePoints(hull),
                    valueColorFor("Ordnance points"), null, null);
            Stat peakStat = peakPerformanceRow(st, hull);
            Stat deploymentStat = new Stat("  Deployment points",
                    str(round(ship.getDeploymentPointsCost())),
                    valueColorFor("Deployment points"), null, null);
            Stat hullSizeStat = new Stat("Hull size", prettyHullSize(hull),
                    valueColorFor("Hull size"), null, null);

            addHeading(tt, "Logistical Data", 6f);
            twoColStatGrid(tt,
                    new Stat[] {
                            sbRow("CR per deployment", st.getCRPerDeploymentPercent(),
                                    hull.getCRToDeploy(), true, false, "%"),
                            msRow("  Recovery rate / day",
                                    st.getBaseCRRecoveryRatePercentPerDay(), false, false, "%"),
                            msRow("  Recovery cost (supplies)", st.getSuppliesToRecover(),
                                    true, false, ""),
                            deploymentStat,
                            peakStat,
                            crewStat,
                            null,
                            hullSizeStat,
                            ordnanceStat,
                    },
                    new Stat[] {
                            maintenanceRow(st),
                            sbRow("Cargo capacity", st.getCargoMod(), hull.getCargo(),
                                    false, false, ""),
                            sbRow("Maximum crew", st.getMaxCrewMod(), hull.getMaxCrew(),
                                    false, false, ""),
                            sbRow("Skeleton crew required", st.getMinCrewMod(), hull.getMinCrew(),
                                    true, false, ""),
                            sbRow("Fuel capacity", st.getFuelMod(), hull.getFuel(),
                                    false, false, ""),
                            msRow("Maximum burn", st.getMaxBurnLevel(), false, false, ""),
                            fuelCostRow(st, hull),
                            msRow("Sensor profile", st.getSensorProfile(), true, false, ""),
                            msRow("Sensor strength", st.getSensorStrength(), false, false, ""),
                    });

            addHeading(tt, "Combat Performance", 6f);
            // The three defence rows are shield stats for a shielded hull, cloak
            // stats for a phase hull, or blank — surrounding fields keep their
            // positions either way.
            boolean shielded = hasShield(hull);
            boolean phase = isPhaseHull(hull);
            Stat defLeftA = null;
            Stat defLeftB = null;
            Stat defRight = null;
            if (shielded) {
                float shArc = 0f;
                float shUpkeep = 0f;
                float shFlux = 0f;
                try {
                    shArc = hull.getShieldSpec().getArc();
                    shUpkeep = hull.getShieldSpec().getUpkeepCost();
                    shFlux = hull.getShieldSpec().getFluxPerDamageAbsorbed();
                } catch (Throwable t) {
                    // best-effort
                }
                defLeftA = sbRow("Shield arc", st.getShieldArcBonus(), shArc, false, false, "");
                defLeftB = multRow("Shield upkeep / sec", st.getShieldUpkeepMult(),
                        shUpkeep, true, true, "");
                defRight = multRow("Shield flux / damage", st.getShieldAbsorptionMult(),
                        shFlux, true, true, "");
            } else if (phase) {
                float actBase = 0f;
                float upBase = 0f;
                try {
                    actBase = hull.getShieldSpec().getPhaseCost();
                    upBase = hull.getShieldSpec().getPhaseUpkeep();
                } catch (Throwable t) {
                    // best-effort
                }
                defLeftA = sbRow("Cloak activation cost", st.getPhaseCloakActivationCostBonus(),
                        actBase, true, false, "");
                defLeftB = sbRow("Cloak upkeep / sec", st.getPhaseCloakUpkeepCostBonus(),
                        upBase, true, false, "");
            }
            twoColStatGrid(tt,
                    new Stat[] {
                            sbRow("Hull integrity", st.getHullBonus(), hull.getHitpoints(),
                                    false, false, ""),
                            sbRow("Armor rating", st.getArmorBonus(), hull.getArmorRating(),
                                    false, false, ""),
                            new Stat("Defense", defenseLabel(hull),
                                    valueColorFor("Defense"), null, null),
                            defLeftA,
                            defLeftB,
                    },
                    new Stat[] {
                            defRight,
                            msRow("Flux capacity", st.getFluxCapacity(), false, false, ""),
                            msRow("Flux dissipation", st.getFluxDissipation(), false, false, ""),
                            msRow("Top speed", st.getMaxSpeed(), false, false, ""),
                    });

            addSystem(tt, hull);
            addWeaponMounts(tt, hull);
            addArmaments(tt, ship);
            addHullMods(tt, hull, ship);
        }

        /** Combat readiness + hull integrity bars laid out side by side. */
        private static CustomPanelAPI buildBarPair(FleetMemberAPI ship, float w, float h) {
            CustomPanelAPI barRow = createRegion(w, h);
            if (barRow == null) {
                return null;
            }
            float half = w / 2f;
            // Bars sit close together: the right bar starts just past the left
            // bar's percentage text rather than at a half-width column boundary.
            TooltipMakerAPI left = barRow.createUIElement(half, h, false);
            addBar(left, "Combat readiness", crFraction(ship), maxCr(ship),
                    CR_COLOR, CR_GAP, half - 8f, 5f);
            barRow.addUIElement(left).inTL(0f, 0f);
            TooltipMakerAPI right = barRow.createUIElement(half, h, false);
            addBar(right, "Hull integrity", hullFraction(ship), 1f,
                    HULL_COLOR, HULL_GAP, half - 8f, 5f);
            barRow.addUIElement(right).inTL(half - 6f, 0f);
            return barRow;
        }

        /** The side-by-side bar pair pinned to {@code region} at {@code yTop}. */
        private static void addBarPairRegion(CustomPanelAPI region, FleetMemberAPI ship,
                                             float w, float yTop, float h) {
            CustomPanelAPI barRow = buildBarPair(ship, w, h);
            if (barRow != null) {
                region.addComponent(barRow).inTL(0f, yTop);
            }
        }

        /** Peak-performance row; an effectively limitless duration reads "Unlimited". */
        private static Stat peakPerformanceRow(MutableShipStatsAPI st, ShipHullSpecAPI hull) {
            float base = hull.getNoCRLossSeconds();
            float effective = base;
            try {
                effective = st.getPeakCRDuration().computeEffective(base);
            } catch (Throwable t) {
                // fall back to the hull base
            }
            if (effective >= 100000f) {
                return new Stat("Peak performance (sec)", "Unlimited",
                        valueColorFor("Peak performance (sec)"), null, null);
            }
            return sbRow("Peak performance (sec)", st.getPeakCRDuration(), base, false, false, "");
        }

        /**
         * Formats a supply/fuel figure: a plain integer above 10, otherwise to
         * two decimal places. (Maintenance and fuel-cost rows use this.)
         */
        private static String fmtAdaptive(float value) {
            return value > 10f ? str(round(value)) : String.format("%.2f", value);
        }

        /**
         * Like {@link #statRow}, but the value and the delta are each formatted
         * with {@link #fmtAdaptive} — precision decided independently for each.
         */
        private static Stat adaptiveRow(String label, float base, float effective,
                                        boolean lowerIsBetter) {
            String baseStr = fmtAdaptive(base);
            String effStr = fmtAdaptive(effective);
            Color valueColor = valueColorFor(label);
            if (baseStr.equals(effStr)) {
                return new Stat(label, effStr, valueColor, null, null);
            }
            float delta = effective - base;
            boolean worse = lowerIsBetter ? delta > 0f : delta < 0f;
            String mag = (delta > 0f ? "+" : "-") + fmtAdaptive(Math.abs(delta));
            return new Stat(label, effStr, valueColor,
                    "(" + mag + ")", worse ? DMOD_COLOR : BUFF_GREEN);
        }

        /** Maintenance row: supplies/month, adaptive precision. */
        private static Stat maintenanceRow(MutableShipStatsAPI st) {
            try {
                MutableStat m = st.getSuppliesPerMonth();
                return adaptiveRow("Maintenance (supplies/mo)",
                        m.getBaseValue(), m.getModifiedValue(), true);
            } catch (Throwable t) {
                return new Stat("Maintenance (supplies/mo)", "-",
                        valueColorFor("Maintenance"), null, null);
            }
        }

        /** Fuel-per-light-year row: adaptive precision. */
        private static Stat fuelCostRow(MutableShipStatsAPI st, ShipHullSpecAPI hull) {
            String label = "Fuel / light-year, jump cost";
            try {
                float base = hull.getFuelPerLY();
                float effective = st.getFuelUseMod().computeEffective(base);
                return adaptiveRow(label, base, effective, true);
            } catch (Throwable t) {
                return new Stat(label, "-", valueColorFor(label), null, null);
            }
        }

        /** Whether the hull's defence is a phase cloak (rather than a shield). */
        private static boolean isPhaseHull(ShipHullSpecAPI hull) {
            try {
                return hull.isPhase();
            } catch (Throwable t) {
                return false;
            }
        }

        /** A section heading recoloured to the body-text white (default is grey). */
        private static void addHeading(TooltipMakerAPI tt, String text, float pad) {
            LabelAPI heading = tt.addSectionHeading(text, Alignment.MID, pad);
            try {
                if (heading != null) {
                    heading.setColor(BODY_TEXT);
                }
            } catch (Throwable t) {
                // recolour is best-effort
            }
        }

        /** Formats a peak-CR duration, collapsing a limitless value to "Unlimited". */
        private static String peakText(float seconds) {
            return seconds >= 100000f ? "Unlimited" : str(round(seconds));
        }

        /** Scaled {@code {width, height}} of a hull sprite within a box, or {@code {0,0}}. */
        private static float[] spriteScaledSize(ShipHullSpecAPI hull, float box, float regionH) {
            try {
                String name = hull.getSpriteName();
                if (name == null || name.isEmpty()) {
                    return new float[] {0f, 0f};
                }
                SpriteAPI sprite = Global.getSettings().getSprite(name);
                float sw = sprite.getWidth();
                float sh = sprite.getHeight();
                if (sw <= 0f || sh <= 0f) {
                    return new float[] {0f, 0f};
                }
                float scale = Math.min(Math.min(box / sw, regionH / sh), 1f);
                return new float[] {sw * scale, sh * scale};
            } catch (Throwable t) {
                return new float[] {0f, 0f};
            }
        }

        private static String defenseLabel(ShipHullSpecAPI hull) {
            try {
                String s = String.valueOf(hull.getDefenseType());
                if ("FRONT".equals(s)) {
                    return "Front shield";
                }
                if ("OMNI".equals(s)) {
                    return "Omni shield";
                }
                if ("PHASE".equals(s)) {
                    return "Phase cloak";
                }
            } catch (Throwable t) {
                // fall through
            }
            return "None";
        }

        /** Ship system name plus a description of how it works. */
        private static void addSystem(TooltipMakerAPI tt, ShipHullSpecAPI hull) {
            String name = shipSystemName(hull);
            if (name.isEmpty()) {
                return;
            }
            addHeading(tt, "Systems", 6f);
            tt.addPara(name, Misc.getHighlightColor(), 6f);
            String desc = systemDescription(hull);
            if (!desc.isEmpty()) {
                tt.addPara(desc, BODY_TEXT, 2f);
            }
        }

        private static String systemDescription(ShipHullSpecAPI hull) {
            try {
                String id = hull.getShipSystemId();
                if (id == null || id.isEmpty()) {
                    return "";
                }
                Description d = Global.getSettings().getDescription(id,
                        Description.Type.SHIP_SYSTEM);
                if (d != null && d.hasText1() && d.getText1() != null) {
                    return d.getText1();
                }
            } catch (Throwable t) {
                // system description is best-effort
            }
            return "";
        }

        // --- shared building blocks ---

        private static CustomPanelAPI createRegion(float w, float h) {
            try {
                return Global.getSettings().createCustom(w, h, null);
            } catch (Throwable t) {
                return null;
            }
        }

        /** Adds the hull sprite into {@code region}, right-aligned at column {@code x}. */
        private static void addSpriteTo(CustomPanelAPI region, ShipHullSpecAPI hull,
                                        float x, float box, float regionH) {
            try {
                String name = hull.getSpriteName();
                if (name == null || name.isEmpty()) {
                    return;
                }
                SpriteAPI sprite = Global.getSettings().getSprite(name);
                float sw = sprite.getWidth();
                float sh = sprite.getHeight();
                if (sw <= 0f || sh <= 0f) {
                    return;
                }
                float scale = Math.min(Math.min(box / sw, regionH / sh), 1f);
                float dw = sw * scale;
                float dh = sh * scale;
                // Size the holder to the scaled sprite and pin it to the right
                // edge of the sprite box, so narrow hulls don't leave a gap.
                TooltipMakerAPI img = region.createUIElement(dw, regionH, false);
                img.addImage(name, dw, dh, 0f);
                region.addUIElement(img).inTL(x + box - dw, 0f);
            } catch (Throwable t) {
                // sprite is best-effort
            }
        }

        /**
         * A labelled progress bar: caption above, then the bar with the current
         * percentage inline to its right; the max value is a notch on the bar.
         */
        private static void addBar(TooltipMakerAPI target, String label, float fraction,
                                   float maxFraction, Color color, Color gapColor,
                                   float barWidth, float labelPad) {
            target.addPara(label, BODY_TEXT, labelPad);
            try {
                float pctW = 46f;
                CustomPanelAPI row = Global.getSettings().createCustom(barWidth, 14f, null);
                CustomPanelAPI bar = Global.getSettings().createCustom(barWidth - pctW, 14f,
                        new BarPlugin(fraction, maxFraction, color, gapColor));
                row.addComponent(bar).inTL(0f, 0f);
                TooltipMakerAPI pct = row.createUIElement(pctW - 6f, 14f, false);
                pct.addPara(round(fraction * 100f) + "%", VALUE_YELLOW, 0f);
                row.addUIElement(pct).inTL(barWidth - pctW + 6f, 0f);
                target.addCustom(row, 1f);
            } catch (Throwable t) {
                // bar is best-effort
            }
        }

        /**
         * One hover stat row: grey-white label on the left, value left-aligned at
         * the same x as a bar's percentage text ({@code barW - 40}) so the stats
         * column lines up under the bars above.
         */
        private static void addHoverStat(CustomPanelAPI panel, float y, String label,
                                         String value, Color valueColor, float barW) {
            float valX = barW - 40f;
            TooltipMakerAPI lbl = panel.createUIElement(valX, STAT_ROW_H, false);
            lbl.setTextWidthOverride(barW);
            lbl.addPara(label, BODY_TEXT, 0f);
            panel.addUIElement(lbl).inTL(0f, y);
            TooltipMakerAPI val = panel.createUIElement(48f, STAT_ROW_H, false);
            val.addPara(value, valueColor, 0f);
            panel.addUIElement(val).inTL(valX, y);
        }

        private static float maxCr(FleetMemberAPI ship) {
            if (Config.isDebugSelectorEnabled()) {
                return 0.70f + debugFrac(ship, 2) * 0.25f;
            }
            try {
                return ship.getRepairTracker().getMaxCR();
            } catch (Throwable t) {
                return 1f;
            }
        }

        /** A stable 0..1 pseudo-random keyed off the ship, for debug-only test fills. */
        private static float debugFrac(FleetMemberAPI ship, int salt) {
            String id = null;
            try {
                id = ship.getId();
            } catch (Throwable t) {
                // fall through to a zero hash
            }
            int h = (id == null ? 0 : id.hashCode()) * 31 + salt * 7919;
            return (((h % 1000) + 1000) % 1000) / 1000f;
        }

        /**
         * Truncates a hull description with an ellipsis so it cannot overflow the
         * fixed-height upper region. The cap is estimated from the text area:
         * roughly 5.2px per character and 13.5px per wrapped line, kept
         * conservative since word-wrap wastes some of every line.
         */
        private static String truncateDescription(String desc, float textW, float maxH) {
            // Deliberately conservative: ~6.2px per character, ~16px per wrapped
            // line, 0.78 packing — overshooting here lets the text spill into
            // the bars below, so err toward cutting a little early.
            int perLine = Math.max(8, (int) (textW / 6.2f));
            int lines = Math.max(1, (int) (maxH / 16f));
            int maxChars = (int) (perLine * lines * 0.78f);
            if (desc.length() <= maxChars) {
                return desc;
            }
            String cut = desc.substring(0, maxChars);
            int space = cut.lastIndexOf(' ');
            if (space > maxChars / 2) {
                cut = cut.substring(0, space);
            }
            return cut + "...";
        }

        /**
         * Escapes {@code %} as {@code %%}. The vararg / highlight-token
         * {@code addPara} overloads run their text through {@code String.format},
         * so a literal {@code %} in dynamic data (a CR percentage, a stat delta)
         * is otherwise parsed as a format specifier and throws. Highlight tokens
         * are matched against the formatted (un-escaped) result, so those are
         * passed through unescaped — only the format string is escaped.
         */
        private static String esc(String s) {
            return s == null ? "" : s.replace("%", "%%");
        }

        /**
         * A two-column grid of stat rows. {@code null} entries render as blank
         * rows, so the surrounding values keep their positions.
         */
        private static void twoColStatGrid(TooltipMakerAPI tt, Stat[] left, Stat[] right) {
            int rows = Math.max(left.length, right.length);
            CustomPanelAPI grid = createRegion(TOOLTIP_W, rows * STAT_ROW_H);
            if (grid == null) {
                return;
            }
            float colW = TOOLTIP_W / 2f;
            for (int i = 0; i < rows; i++) {
                float y = i * STAT_ROW_H;
                if (i < left.length && left[i] != null) {
                    addStatRowCell(grid, 0f, y, colW, left[i]);
                }
                if (i < right.length && right[i] != null) {
                    addStatRowCell(grid, colW, y, colW, right[i]);
                }
            }
            tt.addCustom(grid, 6f);
        }

        /** One stat row: grey label on the left, value (+ optional delta) right-aligned. */
        private static void addStatRowCell(CustomPanelAPI grid, float x, float y,
                                           float w, Stat s) {
            float valueW = 120f;
            float rightPad = 12f;
            TooltipMakerAPI lbl = grid.createUIElement(w - valueW - rightPad, STAT_ROW_H, false);
            lbl.setTextWidthOverride(w);
            lbl.addPara(s.label, BODY_TEXT, 0f);
            grid.addUIElement(lbl).inTL(x, y);

            TooltipMakerAPI val = grid.createUIElement(valueW, STAT_ROW_H, false);
            val.setTextWidthOverride(valueW);
            LabelAPI vl;
            if (s.delta != null) {
                vl = val.addPara(esc(s.value + " " + s.delta), 0f,
                        new Color[] {s.valueColor, s.deltaColor},
                        new String[] {s.value, s.delta});
            } else {
                vl = val.addPara(s.value, s.valueColor, 0f);
            }
            vl.setAlignment(Alignment.RMID);
            // The value column stops short of the panel edge by rightPad.
            grid.addUIElement(val).inTL(x + w - valueW - rightPad, y);
        }

        /** One stat row's rendered value: a yellow figure plus an optional coloured delta. */
        private static final class Stat {
            final String label;
            final String value;
            final Color valueColor;
            final String delta;
            final Color deltaColor;

            Stat(String label, String value, Color valueColor, String delta, Color deltaColor) {
                this.label = label;
                this.value = value;
                this.valueColor = valueColor;
                this.delta = delta;
                this.deltaColor = deltaColor;
            }
        }

        /**
         * The value colour for a stat, keyed off its label. Most stats are
         * yellow; a handful mirror the codex's per-stat colouring. These are
         * best-effort approximations of the codex palette.
         */
        private static Color valueColorFor(String rawLabel) {
            String label = rawLabel.trim();
            if (label.startsWith("CR per deployment")
                    || label.startsWith("Recovery rate")
                    || label.startsWith("Recovery cost")
                    || label.startsWith("Peak performance")
                    || label.startsWith("Maintenance")) {
                // Vanilla's ship tooltip tints recovery cost with this same
                // light grey, not white.
                return STAT_LIGHT_GREY;
            }
            if (label.startsWith("Crew complement")
                    || label.startsWith("Maximum crew")
                    || label.startsWith("Skeleton crew")) {
                return STAT_CYAN;
            }
            if (label.startsWith("Cargo")) {
                return STAT_LIGHT_BROWN;
            }
            if (label.startsWith("Fuel capacity")) {
                return STAT_ORANGE_RED;
            }
            if (label.startsWith("Deployment points")) {
                return STAT_NEUTRAL;
            }
            return VALUE_YELLOW;
        }

        /**
         * Builds a {@link Stat}: the effective value in its per-stat colour, plus
         * a parenthesised delta when it differs from the hull base value
         * (red = worse, green = better).
         */
        private static Stat statRow(String label, float base, float effective,
                                    boolean lowerIsBetter, boolean asFloat, String suffix) {
            String baseStr;
            String effStr;
            float delta;
            if (asFloat) {
                baseStr = trim(base);
                effStr = trim(effective);
                delta = effective - base;
            } else {
                int bi = round(base);
                int ei = round(effective);
                baseStr = str(bi);
                effStr = str(ei);
                delta = ei - bi;
            }
            Color valueColor = valueColorFor(label);
            if (baseStr.equals(effStr)) {
                return new Stat(label, effStr + suffix, valueColor, null, null);
            }
            boolean worse = lowerIsBetter ? delta > 0f : delta < 0f;
            String mag = asFloat ? trim(delta) : str((int) delta);
            if (delta > 0f && !mag.startsWith("+")) {
                mag = "+" + mag;
            }
            return new Stat(label, effStr + suffix, valueColor,
                    "(" + mag + suffix + ")", worse ? DMOD_COLOR : BUFF_GREEN);
        }

        /** A {@link MutableStat}-backed row: base vs. modified value. */
        private static Stat msRow(String label, MutableStat stat, boolean lowerIsBetter,
                                  boolean asFloat, String suffix) {
            try {
                return statRow(label, stat.getBaseValue(), stat.getModifiedValue(),
                        lowerIsBetter, asFloat, suffix);
            } catch (Throwable t) {
                return new Stat(label, "-", valueColorFor(label), null, null);
            }
        }

        /** A {@link StatBonus}-backed row: hull base vs. the bonus applied to it. */
        private static Stat sbRow(String label, StatBonus bonus, float base,
                                  boolean lowerIsBetter, boolean asFloat, String suffix) {
            try {
                return statRow(label, base, bonus.computeEffective(base),
                        lowerIsBetter, asFloat, suffix);
            } catch (Throwable t) {
                return new Stat(label, (asFloat ? trim(base) : str(round(base))) + suffix,
                        valueColorFor(label), null, null);
            }
        }

        /** A row backed by a multiplier stat applied to a hull base value. */
        private static Stat multRow(String label, MutableStat mult, float base,
                                    boolean lowerIsBetter, boolean asFloat, String suffix) {
            try {
                return statRow(label, base, base * mult.getModifiedValue(),
                        lowerIsBetter, asFloat, suffix);
            } catch (Throwable t) {
                return new Stat(label, (asFloat ? trim(base) : str(round(base))) + suffix,
                        valueColorFor(label), null, null);
            }
        }

        private static boolean hasShield(ShipHullSpecAPI hull) {
            try {
                String s = String.valueOf(hull.getShieldType());
                return "FRONT".equals(s) || "OMNI".equals(s);
            } catch (Throwable t) {
                return false;
            }
        }

        /** Weapon mounts as one comma-separated list with coloured counts. */
        private static void addWeaponMounts(TooltipMakerAPI tt, ShipHullSpecAPI hull) {
            try {
                Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
                for (String size : new String[] {"Small", "Medium", "Large"}) {
                    for (WeaponSlotAPI slot : hull.getAllWeaponSlotsCopy()) {
                        if (!slot.isWeaponSlot() || slot.isDecorative()
                                || slot.isSystemSlot() || slot.isHidden()) {
                            continue;
                        }
                        if (!size.equals(slotSize(slot))) {
                            continue;
                        }
                        String type = slot.getWeaponType() != null
                                ? slot.getWeaponType().getDisplayName() : "Mount";
                        String key = size + " " + type;
                        Integer c = counts.get(key);
                        counts.put(key, c == null ? 1 : c + 1);
                    }
                }
                if (counts.isEmpty()) {
                    return;
                }
                addHeading(tt, "Mounts", 6f);
                addCountedList(tt, counts);
            } catch (Throwable t) {
                // weapon mounts are best-effort
            }
        }

        /** Fitted weapons as one comma-separated list with coloured counts. */
        private static void addArmaments(TooltipMakerAPI tt, FleetMemberAPI ship) {
            Map<String, Integer> weapons = new LinkedHashMap<String, Integer>();
            try {
                for (String slot : ship.getVariant().getFittedWeaponSlots()) {
                    try {
                        String name = ship.getVariant().getWeaponSpec(slot).getWeaponName();
                        if (name != null && !name.isEmpty()) {
                            Integer c = weapons.get(name);
                            weapons.put(name, c == null ? 1 : c + 1);
                        }
                    } catch (Throwable t) {
                        // skip an unreadable slot
                    }
                }
            } catch (Throwable t) {
                // armaments are best-effort
            }
            if (weapons.isEmpty()) {
                return;
            }
            addHeading(tt, "Armaments", 6f);
            addCountedList(tt, weapons);
        }

        /** Renders {@code "Nx item, Nx item, ..."} with the {@code Nx} counts highlighted. */
        private static void addCountedList(TooltipMakerAPI tt, Map<String, Integer> counts) {
            StringBuilder sb = new StringBuilder();
            // One token per entry in text order, including duplicates: highlight
            // matching is sequential, so a deduplicated set would leave every
            // repeat of a count (e.g. a second "2x") uncoloured.
            List<String> tokens = new ArrayList<String>();
            for (Map.Entry<String, Integer> e : counts.entrySet()) {
                String token = e.getValue() + "x";
                tokens.add(token);
                if (sb.length() > 0) {
                    sb.append(",   ");
                }
                sb.append(token).append(" ").append(e.getKey());
            }
            tt.addPara(esc(sb.toString()), 6f, BODY_TEXT, Misc.getHighlightColor(),
                    tokens.toArray(new String[tokens.size()]));
        }

        /**
         * All hull mods in one comma-separated list, grouped in the order
         * built-in, S-mod, regular, then d-mod. Names are white except d-mods,
         * which are grey; S-mods carry a green "(S)" and d-mods a red "(D)".
         */
        private static void addHullMods(TooltipMakerAPI tt, ShipHullSpecAPI hull, FleetMemberAPI ship) {
            LinkedHashSet<String> ids = new LinkedHashSet<String>();
            try {
                ids.addAll(hull.getBuiltInMods());
            } catch (Throwable t) {
                // best-effort
            }
            try {
                ids.addAll(ship.getVariant().getHullMods());
            } catch (Throwable t) {
                // best-effort
            }
            if (ids.isEmpty()) {
                return;
            }
            Set<String> builtIn = new LinkedHashSet<String>();
            try {
                builtIn.addAll(hull.getBuiltInMods());
            } catch (Throwable t) {
                // best-effort
            }
            Set<String> sMods = new LinkedHashSet<String>();
            try {
                sMods.addAll(ship.getVariant().getSMods());
            } catch (Throwable t) {
                // best-effort
            }
            // Bucket each mod so the list can be emitted in category order.
            List<String> builtInE = new ArrayList<String>();
            List<String> sModE = new ArrayList<String>();
            List<String> regularE = new ArrayList<String>();
            List<String> dModE = new ArrayList<String>();
            for (String id : ids) {
                HullModSpecAPI spec;
                try {
                    spec = Global.getSettings().getHullModSpec(id);
                } catch (Throwable t) {
                    continue;
                }
                if (spec == null) {
                    continue;
                }
                boolean isD = spec.hasTag("dmod");
                boolean isBuiltIn = builtIn.contains(id);
                boolean isS = sMods.contains(id);
                if (spec.isHidden() && !isD && !isBuiltIn && !isS) {
                    continue;
                }
                String name = spec.getDisplayName();
                if (isD) {
                    dModE.add(name);
                } else if (isBuiltIn) {
                    builtInE.add(name);
                } else if (isS) {
                    sModE.add(name);
                } else {
                    regularE.add(name);
                }
            }
            StringBuilder sb = new StringBuilder();
            List<String> tokens = new ArrayList<String>();
            List<Color> colors = new ArrayList<Color>();
            for (String name : builtInE) {
                appendEntry(sb, name);
            }
            for (String name : sModE) {
                appendEntry(sb, name + " (S)");
                tokens.add("(S)");
                colors.add(SMOD_GREEN);
            }
            for (String name : regularE) {
                appendEntry(sb, name);
            }
            for (String name : dModE) {
                appendEntry(sb, name + " (D)");
                tokens.add(name);
                colors.add(Misc.getGrayColor());
                tokens.add("(D)");
                colors.add(DMOD_COLOR);
            }
            if (sb.length() == 0) {
                return;
            }
            addHeading(tt, "Hull mods", 6f);
            if (tokens.isEmpty()) {
                tt.addPara(sb.toString(), BODY_TEXT, 6f);
            } else {
                tt.addPara(esc(sb.toString()), 6f, colors.toArray(new Color[colors.size()]),
                        tokens.toArray(new String[tokens.size()]));
            }
        }

        /** Appends one comma-separated entry to {@code sb}. */
        private static void appendEntry(StringBuilder sb, String entry) {
            if (sb.length() > 0) {
                sb.append(",   ");
            }
            sb.append(entry);
        }

        // --- data helpers ---

        private static String descriptionText(ShipHullSpecAPI hull) {
            try {
                Description d = Global.getSettings().getDescription(hull.getDescriptionId(),
                        Description.Type.SHIP);
                if (d != null && d.hasText1() && d.getText1() != null) {
                    return d.getText1();
                }
            } catch (Throwable t) {
                // description is best-effort
            }
            return "";
        }

        private static String nameWithDesignation(ShipHullSpecAPI hull) {
            try {
                String s = hull.getNameWithDesignationWithDashClass();
                if (s != null && !s.isEmpty()) {
                    return s;
                }
            } catch (Throwable t) {
                // fall through
            }
            return hull.getHullName() + " - " + safe(hull.getDesignation());
        }

        private static String dModSummary(FleetMemberAPI ship) {
            List<String> names = new ArrayList<String>();
            try {
                for (String id : ship.getVariant().getHullMods()) {
                    HullModSpecAPI spec = Global.getSettings().getHullModSpec(id);
                    if (spec != null && spec.hasTag("dmod") && spec.getDisplayName() != null) {
                        names.add(spec.getDisplayName().toLowerCase());
                    }
                }
            } catch (Throwable t) {
                // d-mods are best-effort
            }
            return join(names);
        }

        private static String shipSystemName(ShipHullSpecAPI hull) {
            try {
                String id = hull.getShipSystemId();
                if (id == null || id.isEmpty()) {
                    return "";
                }
                return safe(Global.getSettings().getShipSystemSpec(id).getName());
            } catch (Throwable t) {
                return "";
            }
        }

        private static String speedStat(FleetMemberAPI ship, boolean topSpeed) {
            try {
                return str(round(topSpeed
                        ? ship.getStats().getMaxSpeed().getBaseValue()
                        : ship.getStats().getMaxTurnRate().getBaseValue()));
            } catch (Throwable t) {
                return "-";
            }
        }

        private static float crFraction(FleetMemberAPI ship) {
            if (Config.isDebugSelectorEnabled()) {
                return maxCr(ship) * (0.45f + debugFrac(ship, 1) * 0.5f);
            }
            try {
                return ship.getRepairTracker().getCR();
            } catch (Throwable t) {
                return 0f;
            }
        }

        private static float hullFraction(FleetMemberAPI ship) {
            if (Config.isDebugSelectorEnabled()) {
                return 0.30f + debugFrac(ship, 3) * 0.65f;
            }
            try {
                return ship.getStatus().getHullFraction();
            } catch (Throwable t) {
                return 1f;
            }
        }

        private static String ordnancePoints(ShipHullSpecAPI hull) {
            try {
                return String.valueOf(hull.getOrdnancePoints(Global.getSector().getPlayerStats()));
            } catch (Throwable t) {
                return "-";
            }
        }

        /** The crew actually aboard the ship; {@code getNeededCrew} only reports a deficit. */
        private static int crewComplement(FleetMemberAPI ship) {
            try {
                return Math.round(ship.getCrewComposition().getCrew());
            } catch (Throwable t) {
                return 0;
            }
        }

        private static String slotSize(WeaponSlotAPI slot) {
            String s = String.valueOf(slot.getSlotSize());
            if (s.startsWith("SMALL")) {
                return "Small";
            }
            if (s.startsWith("MEDIUM")) {
                return "Medium";
            }
            if (s.startsWith("LARGE")) {
                return "Large";
            }
            return null;
        }

        private static String str(int value) {
            return String.valueOf(value);
        }

        private static String join(List<String> items) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < items.size(); i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append(items.get(i));
            }
            return sb.toString();
        }
    }

    /** Renders one progress bar (combat readiness, hull integrity) inside a tooltip. */
    private static final class BarPlugin implements CustomUIPanelPlugin {

        private final float fraction;
        private final float maxFraction;
        private final Color color;
        private final Color gapColor;
        private PositionAPI pos;

        BarPlugin(float fraction, float maxFraction, Color color, Color gapColor) {
            this.fraction = clamp01(fraction);
            this.maxFraction = clamp01(maxFraction);
            this.color = color;
            this.gapColor = gapColor;
        }

        private static float clamp01(float v) {
            return v < 0f ? 0f : (v > 1f ? 1f : v);
        }

        @Override
        public void positionChanged(PositionAPI position) {
            this.pos = position;
        }

        @Override
        public void renderBelow(float alpha) {
            if (pos == null) {
                return;
            }
            float l = pos.getX();
            float b = pos.getY();
            float r = l + pos.getWidth();
            float t = b + pos.getHeight();
            float w = r - l;
            float fillRight = l + w * fraction;
            float maxX = l + w * maxFraction;
            // Gap colour fills only between the current value and the maximum;
            // anything past the maximum (unreachable capacity) is left clear.
            if (maxX > fillRight) {
                fillRect(fillRight, b, maxX, t, gapColor, 0.95f * alpha);
            }
            // Solid fill up to the current value.
            if (fillRight > l) {
                fillRect(l, b, fillRight, t, color, 0.95f * alpha);
            }
            outlineRect(l, b, r, t, color, 0.6f * alpha, 1f);
        }

        @Override
        public void render(float alpha) {
        }

        @Override
        public void advance(float amount) {
        }

        @Override
        public void processInput(List<InputEventAPI> events) {
        }

        @Override
        public void buttonPressed(Object buttonId) {
        }
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    /** Formats a float as an int when whole, else to one decimal place. */
    private static String trim(float value) {
        if (value == Math.round(value)) {
            return String.valueOf(Math.round(value));
        }
        return String.format("%.1f", value);
    }

    private static int numDMods(FleetMemberAPI ship) {
        try {
            return DModManager.getNumDMods(ship.getVariant());
        } catch (Throwable t) {
            return 0;
        }
    }

    private static int numSMods(FleetMemberAPI ship) {
        try {
            return ship.getVariant().getSMods().size();
        } catch (Throwable t) {
            return 0;
        }
    }

    private static String prettyHullSize(ShipHullSpecAPI hull) {
        try {
            return prettyEnum(hull.getHullSize());
        } catch (Throwable t) {
            return "";
        }
    }

    /** Turns an enum like {@code CAPITAL_SHIP} into {@code "Capital ship"}. */
    private static String prettyEnum(Object value) {
        if (value == null) {
            return "";
        }
        String s = value.toString().replace('_', ' ').toLowerCase();
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ====================================================================
    // Raw GL primitives.
    // ====================================================================

    private static void fillRect(float l, float b, float r, float t, Color color, float alpha) {
        beginPrimitive(color, alpha);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glVertex2f(l, b);
        GL11.glVertex2f(r, b);
        GL11.glVertex2f(r, t);
        GL11.glVertex2f(l, t);
        GL11.glEnd();
        endPrimitive();
    }

    /** Filled rect with a vertical gradient: {@code bottomColor} up to {@code topColor}. */
    private static void fillRectGradient(float l, float b, float r, float t,
                                         Color bottomColor, Color topColor, float alpha) {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glBegin(GL11.GL_QUADS);
        setColor(bottomColor, alpha);
        GL11.glVertex2f(l, b);
        GL11.glVertex2f(r, b);
        setColor(topColor, alpha);
        GL11.glVertex2f(r, t);
        GL11.glVertex2f(l, t);
        GL11.glEnd();
        endPrimitive();
    }

    /** One bar fill segment: a subtle top-lit gradient for a glossy look. */
    private static void fillBarSegment(float l, float b, float r, float t, Color base, float alpha) {
        if (r <= l) {
            return;
        }
        fillRectGradient(l, b, r, t, base, lighten(base, 1.35f), 0.92f * alpha);
    }

    private static void drawCornerTicks(float l, float b, float r, float t, Color color, float alpha) {
        float len = 6f;
        GL11.glLineWidth(1.5f);
        beginPrimitive(color, 0.85f * alpha);
        GL11.glBegin(GL11.GL_LINES);
        GL11.glVertex2f(l, t); GL11.glVertex2f(l + len, t);
        GL11.glVertex2f(l, b); GL11.glVertex2f(l + len, b);
        GL11.glVertex2f(r, t); GL11.glVertex2f(r - len, t);
        GL11.glVertex2f(r, b); GL11.glVertex2f(r - len, b);
        GL11.glEnd();
        endPrimitive();
        GL11.glLineWidth(1f);
    }

    private static void outlineRect(float l, float b, float r, float t, Color color, float alpha, float lineWidth) {
        GL11.glLineWidth(lineWidth);
        beginPrimitive(color, alpha);
        GL11.glBegin(GL11.GL_LINE_LOOP);
        GL11.glVertex2f(l, b);
        GL11.glVertex2f(r, b);
        GL11.glVertex2f(r, t);
        GL11.glVertex2f(l, t);
        GL11.glEnd();
        endPrimitive();
        GL11.glLineWidth(1f);
    }

    private static Color lighten(Color c, float factor) {
        return new Color(
                Math.min(255, (int) (c.getRed() * factor)),
                Math.min(255, (int) (c.getGreen() * factor)),
                Math.min(255, (int) (c.getBlue() * factor)));
    }

    private static void beginPrimitive(Color color, float alpha) {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        setColor(color, alpha);
    }

    private static void setColor(Color color, float alpha) {
        float a = alpha < 0f ? 0f : (alpha > 1f ? 1f : alpha);
        GL11.glColor4f(color.getRed() / 255f, color.getGreen() / 255f,
                color.getBlue() / 255f, (color.getAlpha() / 255f) * a);
    }

    private static void endPrimitive() {
        GL11.glColor4f(1f, 1f, 1f, 1f);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
    }
}
