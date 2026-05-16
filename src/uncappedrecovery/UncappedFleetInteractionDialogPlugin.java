package uncappedrecovery;

import com.fs.starfarer.api.impl.campaign.FleetInteractionDialogPluginImpl;

/**
 * Post-combat fleet interaction dialog that uses {@link UncappedFleetEncounterContext}
 * instead of the vanilla {@code FleetEncounterContext}.
 *
 * <p>{@code FleetInteractionDialogPluginImpl} declares
 * {@code protected FleetEncounterContext context = new FleetEncounterContext();}
 * as a field initializer. That initializer runs as part of the superclass
 * construction; this constructor then reassigns the (still uninitialized-for-use)
 * {@code context} field to the uncapped variant before the game calls
 * {@code init(...)} on the dialog.
 */
public class UncappedFleetInteractionDialogPlugin extends FleetInteractionDialogPluginImpl {

    public UncappedFleetInteractionDialogPlugin() {
        super();
        this.context = new UncappedFleetEncounterContext();
    }
}
