package uncappedrecovery;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.InteractionDialogPlugin;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.combat.EngagementResultAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;

/**
 * Debug harness for iterating on {@link RecoveryShipSelector} without having to
 * fight a 24+ ship battle each time.
 *
 * <p>Enabled by the {@code uncappedRecovery_debugSelector} setting. When on,
 * shortly after a save loads this opens the selector populated with the
 * player's current fleet — most ships as "standard recovery", the last few as
 * "story-point recovery" so both sections render, and one pre-checked to
 * exercise restore. Confirm/Cancel just log and close. Turn the setting off for
 * normal play.
 */
final class DebugSelector implements EveryFrameScript {

    private boolean done = false;
    private float elapsed = 0f;

    /** Whether the {@code uncappedRecovery_debugSelector} dev setting is on. */
    static boolean isEnabled() {
        try {
            return Global.getSettings().getBoolean("uncappedRecovery_debugSelector");
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public boolean isDone() {
        return done;
    }

    @Override
    public boolean runWhilePaused() {
        return true;
    }

    @Override
    public void advance(float amount) {
        if (done) {
            return;
        }
        elapsed += amount;
        if (elapsed < 0.5f) {
            return; // let the campaign settle after load
        }
        if (Global.getSector().getCampaignUI().isShowingDialog()) {
            return; // wait until nothing else is open
        }
        done = true;
        try {
            Global.getSector().getCampaignUI().showInteractionDialog(
                    new HarnessDialogPlugin(), Global.getSector().getPlayerFleet());
            Log.info("debug selector opened against the current fleet");
        } catch (Throwable t) {
            Log.warn("debug selector failed to open", t);
        }
    }

    /** Minimal interaction dialog whose only job is to host the selector. */
    private static final class HarnessDialogPlugin implements InteractionDialogPlugin {

        @Override
        public void init(final InteractionDialogAPI dialog) {
            List<FleetMemberAPI> fleet = new ArrayList<FleetMemberAPI>(
                    Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy());
            // Split the fleet so both selector sections render: last 3 -> "story".
            List<FleetMemberAPI> normal = new ArrayList<FleetMemberAPI>();
            List<FleetMemberAPI> story = new ArrayList<FleetMemberAPI>();
            for (int i = 0; i < fleet.size(); i++) {
                if (i >= fleet.size() - 3) {
                    story.add(fleet.get(i));
                } else {
                    normal.add(fleet.get(i));
                }
            }
            Set<FleetMemberAPI> preselected = new HashSet<FleetMemberAPI>();
            if (!normal.isEmpty()) {
                preselected.add(normal.get(0)); // exercise setChecked()
            }
            Log.info("debug selector: " + normal.size() + " standard + " + story.size()
                    + " story-point test ships");
            dialog.showCustomDialog(RecoveryShipSelector.WIDTH, RecoveryShipSelector.HEIGHT,
                    new RecoveryShipSelector(normal, story, preselected,
                            new RecoveryShipSelector.Listener() {
                                @Override
                                public void selectionConfirmed(List<FleetMemberAPI> selected) {
                                    Log.info("debug selector: confirmed " + selected.size() + " ship(s)");
                                    dialog.dismiss();
                                }

                                @Override
                                public void selectionCancelled() {
                                    Log.info("debug selector: cancelled");
                                    dialog.dismiss();
                                }
                            }));
        }

        @Override
        public void optionSelected(String optionText, Object optionData) {
        }

        @Override
        public void optionMousedOver(String optionText, Object optionData) {
        }

        @Override
        public void advance(float amount) {
        }

        @Override
        public void backFromEngagement(EngagementResultAPI result) {
        }

        @Override
        public Object getContext() {
            return null;
        }

        @Override
        public Map<String, MemoryAPI> getMemoryMap() {
            return new HashMap<String, MemoryAPI>();
        }
    }
}
