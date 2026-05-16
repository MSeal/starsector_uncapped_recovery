package uncappedrecovery;

import com.fs.starfarer.api.PluginPick;
import com.fs.starfarer.api.campaign.BaseCampaignPlugin;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CampaignPlugin;
import com.fs.starfarer.api.campaign.InteractionDialogPlugin;
import com.fs.starfarer.api.campaign.SectorEntityToken;

/**
 * Campaign plugin that supplies {@link UncappedFleetInteractionDialogPlugin} for
 * fleet encounters, replacing the core dialog.
 *
 * <p>The core game registers its fleet dialog at {@code PickPriority.CORE_GENERAL}
 * (see {@code CoreCampaignPluginImpl.pickInteractionDialogPlugin}). Returning
 * {@code MOD_GENERAL} here outranks it, so this dialog is used instead.
 *
 * <p>This plugin is transient (see {@link #isTransient()}): it is not saved with
 * the game and must be re-registered on each load — handled by
 * {@link UncappedRecoveryModPlugin}.
 */
public class UncappedRecoveryCampaignPlugin extends BaseCampaignPlugin {

    public static final String PLUGIN_ID = "uncapped_recovery_campaign_plugin";

    @Override
    public String getId() {
        return PLUGIN_ID;
    }

    @Override
    public boolean isTransient() {
        return true;
    }

    @Override
    public PluginPick<InteractionDialogPlugin> pickInteractionDialogPlugin(SectorEntityToken interactionTarget) {
        if (interactionTarget instanceof CampaignFleetAPI) {
            return new PluginPick<InteractionDialogPlugin>(
                    new UncappedFleetInteractionDialogPlugin(),
                    CampaignPlugin.PickPriority.MOD_GENERAL);
        }
        return null;
    }
}
