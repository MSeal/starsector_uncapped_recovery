package uncappedrecovery;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.FleetEncounterContextPlugin;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.SpecialItemData;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.combat.BattleCreationContext;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.AbyssalLightEntityPlugin;
import com.fs.starfarer.api.impl.campaign.FleetEncounterContext;
import com.fs.starfarer.api.impl.campaign.FleetInteractionDialogPluginImpl;
import com.fs.starfarer.api.impl.campaign.rulecmd.DwellerCMD;
import com.fs.starfarer.api.util.Misc;

/**
 * {@code DwellerCMD} subclass that routes the Dweller-fight path through
 * {@link UncappedFleetInteractionDialogPlugin}, so a Dweller battle gets the
 * uncapped recovery list and the custom scrolling selector.
 *
 * <p>Like {@code MarketCMD}, vanilla {@code DwellerCMD.engageFleet()} constructs
 * a plain {@code FleetInteractionDialogPluginImpl} directly, bypassing the
 * campaign plugin's {@code pickInteractionDialogPlugin} hook. The mod's
 * {@code data/campaign/rules.csv} repoints the Dweller fight rule rows
 * ({@code smallFleet} / {@code mediumFleet} / {@code largeFleet}) to this class.
 *
 * <p>{@link #engageFleet} is a copy of the vanilla {@code DwellerCMD.engageFleet()}
 * body, <strong>including its substrate / first-time-item loot logic</strong>,
 * so this class is <strong>version-fragile</strong> — re-verify against
 * {@code DwellerCMD} on every Starsector update, the loot logic especially.
 */
public class UncappedDwellerCMD extends DwellerCMD {

    /**
     * Mirrors {@code DwellerCMD.engageFleet()} verbatim except that the fleet
     * dialog is {@link UncappedFleetInteractionDialogPlugin} rather than the
     * plain {@code FleetInteractionDialogPluginImpl}. The {@code memory}
     * parameter is part of the overridden signature but, as in vanilla, unused.
     */
    @Override
    protected boolean engageFleet(InteractionDialogAPI dialog, Map<String, MemoryAPI> memoryMap,
                                  MemoryAPI memory, DwellerCMD.DwellerStrength str, Random random) {
        CampaignFleetAPI fleet = DwellerCMD.createDwellerFleet(str, random);
        if (fleet == null) {
            return false;
        }
        CampaignFleetAPI pf = Global.getSector().getPlayerFleet();
        fleet.setContainingLocation(pf.getContainingLocation());
        final SectorEntityToken entity = dialog.getInteractionTarget();
        dialog.setInteractionTarget(fleet);
        Global.getSector().getCampaignUI().restartEncounterMusic(fleet);

        FleetInteractionDialogPluginImpl.FIDConfig config = new FleetInteractionDialogPluginImpl.FIDConfig();
        config.delegate = new FleetInteractionDialogPluginImpl.BaseFIDDelegate() {

            @Override
            public void postPlayerSalvageGeneration(InteractionDialogAPI dialog,
                                                    FleetEncounterContext context, CargoAPI salvage) {
                if (!(dialog.getInteractionTarget() instanceof CampaignFleetAPI)) {
                    return;
                }
                CampaignFleetAPI fleet = (CampaignFleetAPI) dialog.getInteractionTarget();
                FleetEncounterContextPlugin.DataForEncounterSide data = context.getDataFor(fleet);
                ArrayList<FleetMemberAPI> losses = new ArrayList<FleetMemberAPI>();
                for (FleetEncounterContextPlugin.FleetMemberData fmd : data.getOwnCasualties()) {
                    losses.add(fmd.getMember());
                }
                float min = 0f;
                float max = 0f;
                boolean gotGuaranteed = false;
                for (FleetMemberAPI member : losses) {
                    if (!member.getHullSpec().hasTag("dweller")) continue;
                    String key = "substrate_";
                    float[] sDrops = Misc.getFloatArray(key + member.getHullSpec().getHullId());
                    if (sDrops == null) {
                        sDrops = Misc.getFloatArray(key + member.getHullSpec().getHullSize().name());
                    }
                    if (sDrops == null) continue;
                    min += sDrops[0];
                    max += sDrops[1];
                    String hullId = member.getHullSpec().getRestoredToHullId();
                    String defeatedKey = "$defeatedDweller_" + hullId;
                    boolean firstTime = !Global.getSector().getPlayerMemoryWithoutUpdate()
                            .getBoolean(defeatedKey);
                    Global.getSector().getPlayerMemoryWithoutUpdate().set(defeatedKey, true);
                    if (!firstTime || gotGuaranteed) continue;
                    List<String> drops = GUARANTEED_FIRST_TIME_ITEMS.get(hullId);
                    for (String itemId : drops) {
                        SpecialItemData sid = new SpecialItemData(itemId, null);
                        boolean add = firstTime
                                && salvage.getQuantity(CargoAPI.CargoItemType.SPECIAL, sid) <= 0f;
                        if (!add) continue;
                        salvage.addItems(CargoAPI.CargoItemType.SPECIAL, sid, 1f);
                        gotGuaranteed = true;
                    }
                }
                long seed = Misc.getSalvageSeed(entity);
                Random random = Misc.getRandom(seed, 50);
                int substrate = 0;
                if (min + max < 1f) {
                    if (random.nextFloat() < (min + max) / 2f) {
                        substrate = 1;
                    }
                } else {
                    substrate = Math.round(min + (max - min) * random.nextFloat());
                }
                if (substrate > 0) {
                    salvage.addItems(CargoAPI.CargoItemType.SPECIAL,
                            new SpecialItemData("shrouded_substrate", null), substrate);
                }
            }

            @Override
            public void battleContextCreated(InteractionDialogAPI dialog, BattleCreationContext bcc) {
                bcc.aiRetreatAllowed = false;
                bcc.fightToTheLast = true;
                bcc.objectivesAllowed = false;
                bcc.enemyDeployAll = true;
                if (entity.getCustomPlugin() instanceof AbyssalLightEntityPlugin) {
                    AbyssalLightEntityPlugin plugin = (AbyssalLightEntityPlugin) entity.getCustomPlugin();
                    plugin.despawn(AbyssalLightEntityPlugin.DespawnType.FADE_OUT);
                }
            }
        };
        config.alwaysAttackVsAttack = true;
        config.alwaysHarry = true;
        config.showTransponderStatus = false;
        config.lootCredits = false;
        config.showCommLinkOption = false;
        config.showEngageText = false;
        config.showFleetAttitude = false;
        config.showTransponderStatus = false;
        config.impactsAllyReputation = false;
        config.impactsEnemyReputation = false;
        config.pullInAllies = false;
        config.pullInEnemies = false;
        config.pullInStations = false;
        config.showCrRecoveryText = false;
        config.firstTimeEngageOptionText = "\"Battle stations!\"";
        config.afterFirstTimeEngageOptionText = "Move in to re-engage";
        if (str == DwellerCMD.DwellerStrength.LOW) {
            config.firstTimeEngageOptionText = null;
            config.leaveAlwaysAvailable = true;
        } else {
            config.leaveAlwaysAvailable = true;
            config.noLeaveOptionOnFirstEngagement = true;
        }
        long seed = Misc.getSalvageSeed(entity);
        config.salvageRandom = Misc.getRandom(seed, 75);
        Global.getSector().getPlayerMemoryWithoutUpdate().set("$encounteredDweller", true);
        Global.getSector().getPlayerMemoryWithoutUpdate().set("$encounteredMonster", true);
        Global.getSector().getPlayerMemoryWithoutUpdate().set("$encounteredWeird", true);

        FleetInteractionDialogPluginImpl plugin = new UncappedFleetInteractionDialogPlugin(config);
        dialog.setPlugin(plugin);
        plugin.init(dialog);
        Log.info("Dweller fight routed through the uncapped recovery dialog");
        return true;
    }
}
