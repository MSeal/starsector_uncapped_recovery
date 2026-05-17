package uncappedrecovery;

import com.fs.starfarer.api.BaseModPlugin;
import com.fs.starfarer.api.Global;

/**
 * Mod entry point. Registers {@link UncappedRecoveryCampaignPlugin} with the
 * sector on every game load.
 *
 * <p>The campaign plugin is transient, so it is dropped on save and must be
 * re-added each load; doing so in {@code onGameLoad} cannot create duplicates.
 * The {@code unregisterPlugin} call is a defensive guard for dev-mode reloads.
 */
public class UncappedRecoveryModPlugin extends BaseModPlugin {

    @Override
    public void onGameLoad(boolean newGame) {
        Global.getSector().unregisterPlugin(UncappedRecoveryCampaignPlugin.PLUGIN_ID);
        Global.getSector().registerPlugin(new UncappedRecoveryCampaignPlugin());
        Log.info("active - registered recovery dialog plugin (max recoverable per type: "
                + UncappedFleetEncounterContext.getMaxRecoverablePerType() + ")");
        if (DebugSelector.isEnabled()) {
            Global.getSector().addTransientScript(new DebugSelector());
            Log.info("debug selector enabled (uncappedRecovery_debugSelector) - opens shortly after load");
        }
    }
}
