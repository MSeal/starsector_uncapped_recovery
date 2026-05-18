package uncappedrecovery;

import java.awt.Color;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.lwjgl.opengl.GL11;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.CustomDialogDelegate;
import com.fs.starfarer.api.campaign.CustomUIPanelPlugin;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.impl.campaign.DModManager;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;

/**
 * The mod's own ship-recovery selector — a custom dialog that replaces the
 * vanilla post-combat recovery picker.
 *
 * <p>A <em>scrolling</em> multi-column grid of ship icons (one cell per
 * recoverable ship), styled after the vanilla recovery screen but without that
 * dialog's no-scroll overflow: any fleet size fits. A fixed header above the
 * grid shows running Supplies/Crew cost bars against the player's available
 * resources, turning red on overspend.
 *
 * <p>The vanilla recovery grid is obfuscated UI with no public selection hook,
 * and the public ship-grid widgets are display-only — so the picker is
 * hand-built from {@link CustomPanelAPI} cells, each driven by a {@link ShipCell}
 * plugin. Selection lives in {@link #selected}, shared by every cell. No
 * reflection, no obfuscated-class access.
 *
 * <p>Coordinate note: component layout ({@code inTL}) measures Y down from the
 * parent's top; raw GL in {@code render()}/{@code renderBelow()} uses screen
 * coordinates where {@code PositionAPI.getY()} is the bottom edge and +Y is up.
 * The two are kept strictly separate below.
 */
class RecoveryShipSelector implements CustomDialogDelegate {

    static float preferredWidth() {
        return clamp(Global.getSettings().getScreenWidth() * 0.5f, 640f, 920f);
    }

    static float preferredHeight() {
        return clamp(Global.getSettings().getScreenHeight() * 0.78f, 480f, 880f);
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
    private static final float HEADER_H = 92f;
    private static final float TARGET_CELL_W = 116f;
    private static final float CELL_H = 104f;
    private static final float CELL_PAD = 6f;
    private static final float ICON_SIDE_PAD = 16f;
    /** Height of the bottom strip reserved for the ship-name caption. */
    private static final float NAME_STRIP_H = 22f;
    private static final float ICON_TOP_PAD = 6f;
    private static final float ROW_GAP = 4f;
    private static final float SCROLLBAR_W = 24f;

    // --- colours ---
    private static final Color NORMAL_BASE = new Color(170, 200, 230);
    private static final Color STORY_BASE = new Color(205, 165, 235);
    private static final Color STORY_BG = new Color(55, 45, 75);
    private static final Color OWNED_BG = new Color(95, 130, 120);
    private static final Color SELECT_SCRIM = new Color(10, 14, 20);
    private static final Color RECOVER_YELLOW = new Color(255, 220, 90);
    private static final Color CREW_BLUE = new Color(120, 190, 255);
    private static final Color DMOD_RED = new Color(235, 110, 90);
    private static final Color SMOD_GREEN = new Color(120, 220, 140);
    private static final Color SUPPLY_BAR = new Color(150, 200, 150);
    private static final Color CREW_BAR = new Color(120, 175, 235);
    private static final Color BAR_BG = new Color(20, 26, 34);
    private static final Color OVERSPEND_RED = new Color(235, 80, 80);

    private final List<FleetMemberAPI> normalShips;
    private final List<FleetMemberAPI> storyShips;
    private final Set<FleetMemberAPI> ownedShips;
    private final Listener listener;

    /** Live selection model, shared with every {@link ShipCell}. */
    private final Set<FleetMemberAPI> selected = new LinkedHashSet<FleetMemberAPI>();

    // Running totals + the player's available resources, recomputed on each toggle.
    private float availSupplies;
    private float availCrew;
    private float usedSupplies;
    private float usedCrew;

    // Header captions, updated by recomputeTotals().
    private LabelAPI suppliesLabel;
    private LabelAPI crewLabel;

    RecoveryShipSelector(List<FleetMemberAPI> normalShips, List<FleetMemberAPI> storyShips,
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
        selected.retainAll(allShips()); // drop any preselection not actually in the list
        readAvailableResources();

        float width = preferredWidth();
        float height = preferredHeight();
        float elementWidth = width - MARGIN * 2f;

        // Fixed header: intro line + Supplies/Crew cost bars (does not scroll).
        CustomPanelAPI header = panel.createCustomPanel(elementWidth, HEADER_H, new HeaderPlugin());
        addHeaderLabels(header, elementWidth);
        panel.addComponent(header).inTL(MARGIN, MARGIN);

        // One ShipCell per ship, built up front so a single shared sprite scale
        // can be derived across the whole fleet (vanilla-style proportions).
        List<ShipCell> normalCells = makeCells(normalShips, false);
        List<ShipCell> storyCells = makeCells(storyShips, true);

        float contentWidth = elementWidth - SCROLLBAR_W;
        int cols = Math.max(1, (int) (contentWidth / TARGET_CELL_W));
        float cellWidth = contentWidth / cols;
        applySharedScale(normalCells, storyCells, cellWidth);

        float scrollerTop = MARGIN + HEADER_H + 6f;
        TooltipMakerAPI list = panel.createUIElement(elementWidth, height - scrollerTop - MARGIN, true);
        if (!normalCells.isEmpty()) {
            list.addSectionHeading("Standard recovery", Alignment.MID, 0f);
            buildGrid(panel, list, normalCells, cols, cellWidth);
        }
        if (!storyCells.isEmpty()) {
            list.addSectionHeading("Difficult recovery - requires story points",
                    STORY_BASE, STORY_BG, Alignment.MID, 6f);
            buildGrid(panel, list, storyCells, cols, cellWidth);
        }
        panel.addUIElement(list).inTL(MARGIN, scrollerTop);

        recomputeTotals();
    }

    private void readAvailableResources() {
        availSupplies = 0f;
        availCrew = 0f;
        try {
            CargoAPI cargo = Global.getSector().getPlayerFleet().getCargo();
            availSupplies = cargo.getSupplies();
            availCrew = cargo.getTotalCrew();
        } catch (Throwable t) {
            Log.warn("could not read player resources for the recovery header", t);
        }
    }

    /** Header child labels are positioned with inTL (Y measured down from the top). */
    private void addHeaderLabels(CustomPanelAPI header, float width) {
        LabelAPI title = addLabel(header, width - CELL_PAD * 2f,
                "Select ships to recover. Story-point recoveries are charged when you confirm.",
                NORMAL_BASE, Alignment.LMID, CELL_PAD, 6f);
        suppliesLabel = addLabel(header, width - CELL_PAD * 2f, "", SUPPLY_BAR,
                Alignment.LMID, CELL_PAD, 30f);
        crewLabel = addLabel(header, width - CELL_PAD * 2f, "", CREW_BAR,
                Alignment.LMID, CELL_PAD, 62f);
    }

    private static LabelAPI addLabel(CustomPanelAPI panel, float width, String text, Color color,
                                     Alignment align, float xFromLeft, float yFromTop) {
        TooltipMakerAPI holder = panel.createUIElement(width, 16f, false);
        LabelAPI label = holder.addPara(text, color, 0f);
        label.setAlignment(align);
        panel.addUIElement(holder).inTL(xFromLeft, yFromTop);
        return label;
    }

    private List<ShipCell> makeCells(List<FleetMemberAPI> ships, boolean story) {
        List<ShipCell> cells = new ArrayList<ShipCell>();
        for (FleetMemberAPI ship : ships) {
            cells.add(new ShipCell(ship, story));
        }
        return cells;
    }

    /**
     * Picks one sprite scale used by every cell: the largest ship just fits the
     * icon box, all others scale proportionally, and nothing is ever upscaled.
     */
    private void applySharedScale(List<ShipCell> normalCells, List<ShipCell> storyCells, float cellWidth) {
        float maxW = 1f;
        float maxH = 1f;
        for (ShipCell cell : combined(normalCells, storyCells)) {
            maxW = Math.max(maxW, cell.spriteW);
            maxH = Math.max(maxH, cell.spriteH);
        }
        // Deliberately modest: the icon box is smaller than the cell so ships
        // read at roughly vanilla-recovery size, not edge-to-edge.
        float iconBoxW = cellWidth - ICON_SIDE_PAD * 2f;
        float iconBoxH = CELL_H - NAME_STRIP_H - ICON_TOP_PAD * 2f - 8f;
        float scale = Math.min(Math.min(iconBoxW / maxW, iconBoxH / maxH), 1f);
        for (ShipCell cell : combined(normalCells, storyCells)) {
            cell.scale = scale;
        }
    }

    private static List<ShipCell> combined(List<ShipCell> a, List<ShipCell> b) {
        List<ShipCell> all = new ArrayList<ShipCell>(a);
        all.addAll(b);
        return all;
    }

    /** Lays {@code cells} into a {@code cols}-wide grid of icon cells inside {@code list}. */
    private void buildGrid(CustomPanelAPI factory, TooltipMakerAPI list,
                           List<ShipCell> cells, int cols, float cellWidth) {
        float rowWidth = cols * cellWidth;
        for (int start = 0; start < cells.size(); start += cols) {
            int count = Math.min(cols, cells.size() - start);
            CustomPanelAPI row = factory.createCustomPanel(rowWidth, CELL_H, null);
            for (int c = 0; c < count; c++) {
                ShipCell cellPlugin = cells.get(start + c);
                CustomPanelAPI cell = factory.createCustomPanel(cellWidth, CELL_H, cellPlugin);
                buildCellLabels(cell, cellPlugin, cellWidth);
                row.addComponent(cell).inTL(c * cellWidth, 0f);
            }
            list.addCustom(row, ROW_GAP);
        }
    }

    /**
     * Adds a cell's child labels: the always-on name caption at the bottom and
     * the (initially blank) RECOVER / supply / crew cost overlay over the icon.
     */
    private void buildCellLabels(CustomPanelAPI cell, ShipCell cellPlugin, float cellWidth) {
        float textWidth = cellWidth - CELL_PAD * 2f;
        Color nameColor = cellPlugin.story ? STORY_BASE : NORMAL_BASE;

        TooltipMakerAPI nameHolder = cell.createUIElement(textWidth, 16f, false);
        String name = nameHolder.shortenString(describe(cellPlugin.ship), textWidth - 2f);
        LabelAPI nameLabel = nameHolder.addPara(name, nameColor, 0f);
        nameLabel.setAlignment(Alignment.MID);
        cell.addUIElement(nameHolder).inTL(CELL_PAD, CELL_H - NAME_STRIP_H + 3f);

        // Cost overlay — yellow RECOVER + supply count, blue crew count below.
        TooltipMakerAPI recoverHolder = cell.createUIElement(textWidth, 34f, false);
        cellPlugin.recoverLabel = recoverHolder.addPara("", RECOVER_YELLOW, 0f);
        cellPlugin.recoverLabel.setAlignment(Alignment.MID);
        cell.addUIElement(recoverHolder).inTL(CELL_PAD, 26f);

        TooltipMakerAPI crewHolder = cell.createUIElement(textWidth, 16f, false);
        cellPlugin.crewLabel = crewHolder.addPara("", CREW_BLUE, 0f);
        cellPlugin.crewLabel.setAlignment(Alignment.MID);
        cell.addUIElement(crewHolder).inTL(CELL_PAD, 62f);

        cellPlugin.refreshCostLabels();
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
        return Math.max(0f, ship.getDeploymentCostSupplies());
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
        if (suppliesLabel != null) {
            suppliesLabel.setText("Supplies     " + round(usedSupplies) + " / " + round(availSupplies));
            suppliesLabel.setColor(usedSupplies > availSupplies ? OVERSPEND_RED : SUPPLY_BAR);
        }
        if (crewLabel != null) {
            crewLabel.setText("Crew     " + round(usedCrew) + " / " + round(availCrew));
            crewLabel.setColor(usedCrew > availCrew ? OVERSPEND_RED : CREW_BAR);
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
        return "Recover selected";
    }

    @Override
    public String getCancelText() {
        return "Cancel";
    }

    @Override
    public CustomUIPanelPlugin getCustomPanelPlugin() {
        return null; // header and each cell carry their own plugin
    }

    // ====================================================================
    // Header plugin — draws the Supplies/Crew cost bars.
    // ====================================================================

    private final class HeaderPlugin implements CustomUIPanelPlugin {

        private PositionAPI pos;

        @Override
        public void positionChanged(PositionAPI position) {
            this.pos = position;
        }

        @Override
        public void renderBelow(float alpha) {
            if (pos == null) {
                return;
            }
            // Bars sit just under their captions; Y here is the screen bottom edge.
            float left = pos.getX() + CELL_PAD;
            float right = pos.getX() + pos.getWidth() - CELL_PAD;
            drawBar(left, right, fromTop(46f), fromTop(56f), usedSupplies, availSupplies, SUPPLY_BAR, alpha);
            drawBar(left, right, fromTop(78f), fromTop(88f), usedCrew, availCrew, CREW_BAR, alpha);
        }

        /** Converts a "distance below the panel's top" into a screen Y coordinate. */
        private float fromTop(float d) {
            return pos.getY() + pos.getHeight() - d;
        }

        private void drawBar(float left, float right, float top, float bottom,
                             float used, float avail, Color color, float alpha) {
            fillRect(left, bottom, right, top, BAR_BG, 0.9f * alpha);
            if (avail > 0f) {
                float frac = used / avail;
                boolean over = frac > 1f;
                float fillRight = left + (right - left) * Math.min(frac, 1f);
                fillRect(left, bottom, fillRight, top, over ? OVERSPEND_RED : color, 0.95f * alpha);
            } else if (used > 0f) {
                fillRect(left, bottom, right, top, OVERSPEND_RED, 0.95f * alpha);
            }
            outlineRect(left, bottom, right, top, color, 0.5f * alpha, 1f);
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
    // Ship cell plugin — one recoverable ship.
    // ====================================================================

    private final class ShipCell implements CustomUIPanelPlugin {

        private final FleetMemberAPI ship;
        private final boolean story;
        private final boolean owned;
        private final SpriteAPI sprite;
        private final float spriteW;
        private final float spriteH;
        private final int dMods;
        private final int sMods;
        private float scale = 1f;
        private PositionAPI pos;
        private boolean hovered;

        // Cost-overlay labels, assigned by buildCellLabels().
        private LabelAPI recoverLabel;
        private LabelAPI crewLabel;

        ShipCell(FleetMemberAPI ship, boolean story) {
            this.ship = ship;
            this.story = story;
            this.owned = ownedShips.contains(ship);
            this.sprite = loadSprite(ship);
            this.spriteW = sprite != null ? sprite.getWidth() : 1f;
            this.spriteH = sprite != null ? sprite.getHeight() : 1f;
            this.dMods = countDMods(ship);
            this.sMods = countSMods(ship);
        }

        private SpriteAPI loadSprite(FleetMemberAPI member) {
            try {
                String name = member.getHullSpec().getSpriteName();
                if (name != null && !name.isEmpty()) {
                    return Global.getSettings().getSprite(name);
                }
            } catch (Throwable t) {
                Log.warn("could not load sprite for " + describe(member), t);
            }
            return null;
        }

        private int countDMods(FleetMemberAPI member) {
            try {
                return DModManager.getNumDMods(member.getVariant());
            } catch (Throwable t) {
                return 0;
            }
        }

        private int countSMods(FleetMemberAPI member) {
            try {
                return member.getVariant().getSMods().size();
            } catch (Throwable t) {
                return 0;
            }
        }

        /** Sets the cost overlay text from the current selection state. */
        void refreshCostLabels() {
            boolean sel = selected.contains(ship);
            if (recoverLabel != null) {
                recoverLabel.setText(sel ? "RECOVER\n" + round(shipSupplyCost(ship)) : "");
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
            if (pos == null) {
                return;
            }
            float left = pos.getX();
            float bottom = pos.getY();
            float right = left + pos.getWidth();
            float top = bottom + pos.getHeight();
            boolean sel = selected.contains(ship);

            // Owned ships get a highlighted backing (no bounding box).
            if (owned) {
                fillRect(left, bottom, right, top, OWNED_BG, 0.4f * alpha);
            } else if (hovered) {
                fillRect(left, bottom, right, top, Color.WHITE, 0.07f * alpha);
            }

            // Hull sprite, centred in the icon region above the name strip.
            if (sprite != null) {
                float centerX = left + pos.getWidth() / 2f;
                float centerY = bottom + NAME_STRIP_H
                        + (pos.getHeight() - NAME_STRIP_H - ICON_TOP_PAD) / 2f;
                sprite.setSize(spriteW * scale, spriteH * scale);
                sprite.setColor(Color.WHITE);
                sprite.setAlphaMult(alpha);
                sprite.renderAtCenter(centerX, centerY);
            }

            // Darken behind the cost overlay so the text reads (drawn before
            // the child labels, which render on top of renderBelow()).
            if (sel) {
                float scrimBottom = bottom + NAME_STRIP_H;
                float scrimTop = top - ICON_TOP_PAD;
                fillRect(left + 2f, scrimBottom, right - 2f, scrimTop, SELECT_SCRIM, 0.55f * alpha);
            }
        }

        @Override
        public void render(float alpha) {
            if (pos == null) {
                return;
            }
            // d-mod / s-mod bars in the upper-left corner, on top of everything.
            float x = pos.getX() + CELL_PAD;
            float y = pos.getY() + pos.getHeight() - CELL_PAD; // top edge, screen coords
            float barW = 16f;
            float barH = 3f;
            float gap = 2f;
            for (int i = 0; i < dMods; i++) {
                fillRect(x, y - barH, x + barW, y, DMOD_RED, 0.95f * alpha);
                y -= barH + gap;
            }
            for (int i = 0; i < sMods; i++) {
                fillRect(x, y - barH, x + barW, y, SMOD_GREEN, 0.95f * alpha);
                y -= barH + gap;
            }
        }

        @Override
        public void processInput(List<InputEventAPI> events) {
            if (pos == null || events == null) {
                return;
            }
            for (InputEventAPI event : events) {
                if (event.isConsumed()) {
                    continue;
                }
                if (event.isMouseMoveEvent()) {
                    hovered = pos.containsEvent(event);
                } else if (event.isLMBDownEvent() && pos.containsEvent(event)) {
                    if (!selected.remove(ship)) {
                        selected.add(ship);
                    }
                    refreshCostLabels();
                    recomputeTotals();
                    event.consume();
                }
            }
        }

        @Override
        public void advance(float amount) {
        }

        @Override
        public void buttonPressed(Object buttonId) {
        }
    }

    // ====================================================================
    // Raw GL primitives — render()/renderBelow() run inside the UI pass.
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

    private static void beginPrimitive(Color color, float alpha) {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        float a = alpha < 0f ? 0f : (alpha > 1f ? 1f : alpha);
        GL11.glColor4f(color.getRed() / 255f, color.getGreen() / 255f,
                color.getBlue() / 255f, (color.getAlpha() / 255f) * a);
    }

    private static void endPrimitive() {
        GL11.glColor4f(1f, 1f, 1f, 1f);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
    }
}
