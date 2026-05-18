package uncappedrecovery;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BattleAPI;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FleetEncounterContextPlugin;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.DModManager;
import com.fs.starfarer.api.impl.campaign.FleetEncounterContext;
import com.fs.starfarer.api.loading.VariantSource;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;

/**
 * Drop-in replacement for {@link FleetEncounterContext} whose only behavioural
 * change is the per-list cap on recoverable ships.
 *
 * <p>Vanilla hardcodes {@code int maxRecoverablePerType = 24;} as a local
 * variable inside {@code getRecoverableShips(...)}. That value caps both the
 * normal recoverable list and the story-point recoverable list at 24 ships
 * each. Because it is a local (not a field or a setting), the only way to
 * change it without bytecode editing is to override the whole method.
 *
 * <p>{@link #getRecoverableShips} below is a faithful copy of the Starsector
 * 0.98a-RC7 method, with exactly two differences:
 * <ul>
 *   <li>{@code maxRecoverablePerType} is read from the
 *       {@code uncappedRecovery_maxRecoverablePerType} setting instead of being
 *       hardcoded to 24;</li>
 *   <li>the {@code private} field {@code salvageRandom} is accessed through the
 *       public {@code getSalvageRandom()} getter.</li>
 * </ul>
 *
 * <p><b>Maintenance:</b> this body must be re-checked against
 * {@code FleetEncounterContext.getRecoverableShips} whenever Starsector updates.
 */
public class UncappedFleetEncounterContext extends FleetEncounterContext {

    /** The configured per-list recoverable-ship cap (see {@link Config}). */
    public static int getMaxRecoverablePerType() {
        return Config.getMaxRecoverablePerType();
    }

    /**
     * The normal recoverable-ship list produced by the most recent
     * {@link #getRecoverableShips} call. The base class stores this in a
     * {@code protected} field but exposes no getter for it (only the
     * story-point list has {@code getStoryRecoverableShips()}); the paged
     * recovery UI needs both, so this surfaces it.
     */
    public List<FleetMemberAPI> getComputedRecoverableShips() {
        return this.recoverableShips;
    }

    /**
     * Ensures recovered ships still contribute to the salvage pool.
     *
     * <p>Vanilla's recovery dialog keeps a {@code private recoveredShips} list,
     * fills it on confirm, and passes it to {@code generateLoot} so each
     * recovered hull adds its fleet-point value to the salvage that becomes
     * credits and commodities. The mod's custom selector recovers ships through
     * the public {@code recoverShips(...)} and cannot reach that private list,
     * so {@code generateLoot} would otherwise be called with an empty list and
     * under-value the salvage.
     *
     * <p>{@code recoverShips(...)} does populate the {@code protected}
     * {@code origSourceForRecoveredShips} map (keyed by recovered ship), so when
     * loot is generated with no list supplied, the recovered ships are taken
     * from there instead. Weapon/hull-mod/fighter loot from destroyed ships is
     * generated from the casualty lists and is unaffected either way.
     */
    @Override
    public void generateLoot(List<FleetMemberAPI> recoveredShips, boolean withCredits) {
        if ((recoveredShips == null || recoveredShips.isEmpty())
                && this.origSourceForRecoveredShips != null
                && !this.origSourceForRecoveredShips.isEmpty()) {
            recoveredShips = new ArrayList<FleetMemberAPI>(
                    this.origSourceForRecoveredShips.keySet());
        }
        super.generateLoot(recoveredShips, withCredits);
    }

    @Override
    public List<FleetMemberAPI> getRecoverableShips(BattleAPI battle, CampaignFleetAPI winningFleet,
                                                    CampaignFleetAPI otherFleet) {
        this.storyRecoverableShips.clear();
        ArrayList<FleetMemberAPI> result = new ArrayList<FleetMemberAPI>();
        if (Misc.isPlayerOrCombinedContainingPlayer(otherFleet)) {
            return result;
        }
        FleetEncounterContextPlugin.DataForEncounterSide winnerData = this.getDataFor(winningFleet);
        // Kept for parity with vanilla: getDataFor may lazily initialise side data.
        this.getDataFor(otherFleet);
        float playerContribMult = this.computePlayerContribFraction();
        List<FleetEncounterContextPlugin.FleetMemberData> enemyCasualties = winnerData.getEnemyCasualties();
        List<FleetEncounterContextPlugin.FleetMemberData> ownCasualties = winnerData.getOwnCasualties();
        ArrayList<FleetEncounterContextPlugin.FleetMemberData> all =
                new ArrayList<FleetEncounterContextPlugin.FleetMemberData>();
        all.addAll(ownCasualties);
        Collections.sort(all, new Comparator<FleetEncounterContextPlugin.FleetMemberData>() {
            @Override
            public int compare(FleetEncounterContextPlugin.FleetMemberData o1,
                                FleetEncounterContextPlugin.FleetMemberData o2) {
                int r = o2.getMember().getVariant().getSMods().size()
                        - o1.getMember().getVariant().getSMods().size();
                if (r == 0) {
                    r = o2.getMember().getHullSpec().getHullSize().ordinal()
                            - o1.getMember().getHullSpec().getHullSize().ordinal();
                }
                return r;
            }
        });
        Random random = Misc.getRandom(Global.getSector().getPlayerBattleSeed(), 11);
        WeightedRandomPicker enemyPicker = new WeightedRandomPicker(random);
        ArrayList<FleetEncounterContextPlugin.FleetMemberData> enemy =
                new ArrayList<FleetEncounterContextPlugin.FleetMemberData>(enemyCasualties);
        Collections.sort(enemy, new Comparator<FleetEncounterContextPlugin.FleetMemberData>() {
            @Override
            public int compare(FleetEncounterContextPlugin.FleetMemberData o1,
                                FleetEncounterContextPlugin.FleetMemberData o2) {
                return o2.getMember().getId().hashCode() - o1.getMember().getId().hashCode();
            }
        });
        for (FleetEncounterContextPlugin.FleetMemberData curr : enemy) {
            float base = 10.0f;
            switch (curr.getMember().getHullSpec().getHullSize()) {
                case CAPITAL_SHIP:
                    base = 40.0f;
                    break;
                case CRUISER:
                    base = 20.0f;
                    break;
                case DESTROYER:
                    base = 10.0f;
                    break;
                case FRIGATE:
                    base = 5.0f;
                    break;
                default:
                    break;
            }
            float w = curr.getMember().getUnmodifiedDeploymentPointsCost() / base;
            enemyPicker.add(curr, w);
        }
        ArrayList<FleetEncounterContextPlugin.FleetMemberData> sortedEnemy =
                new ArrayList<FleetEncounterContextPlugin.FleetMemberData>();
        while (!enemyPicker.isEmpty()) {
            sortedEnemy.add((FleetEncounterContextPlugin.FleetMemberData) enemyPicker.pickAndRemove());
        }
        all.addAll(sortedEnemy);
        CampaignFleetAPI playerFleet = Global.getSector().getPlayerFleet();
        int maxRecoverablePerType = getMaxRecoverablePerType(); // vanilla: hardcoded 24
        float probLessDModsOnNext = Global.getSettings().getFloat("baseProbLessDModsOnRecoverableEnemyShip");
        float lessDmodsOnNextMult = Global.getSettings().getFloat("lessDModsOnRecoverableEnemyShipMultNext");
        for (FleetEncounterContextPlugin.FleetMemberData data : all) {
            boolean own = false;
            if (Misc.isUnboardable(data.getMember())
                    || (data.getStatus() != FleetEncounterContextPlugin.Status.DISABLED
                        && data.getStatus() != FleetEncounterContextPlugin.Status.DESTROYED)
                    || ((own = ownCasualties.contains(data)) && data.getMember().isAlly())) {
                continue;
            }
            float mult = 1.0f;
            if (data.getStatus() == FleetEncounterContextPlugin.Status.DESTROYED) {
                mult = 0.5f;
            }
            if (!own) {
                mult *= playerContribMult;
            }
            boolean useOfficerRecovery = false;
            if (own && (useOfficerRecovery = winnerData.getMembersWithOfficerOrPlayerAsOrigCaptain()
                    .contains(data.getMember()))) {
                mult = 1.0f;
            }
            boolean noRecovery = false;
            if (battle != null && battle.getSourceFleet(data.getMember()) != null
                    && battle.getSourceFleet(data.getMember()).getMemoryWithoutUpdate()
                            .getBoolean("$noShipRecovery")) {
                noRecovery = true;
            }
            boolean normalRecovery = !noRecovery && Misc.isShipRecoverable(
                    data.getMember(), playerFleet, own, useOfficerRecovery, 1.0f * mult);
            boolean storyRecovery = !noRecovery && !normalRecovery;
            boolean alwaysRec = data.getMember().getVariant().hasTag("always_recoverable");
            float shipRecProb = data.getMember().getStats().getDynamic()
                    .getMod("individual_ship_recovery_mod").computeEffective(0.0f);
            if (!own && !alwaysRec && (storyRecovery || normalRecovery) && shipRecProb < 1.0f) {
                float per = Global.getSettings().getFloat("probNonOwnNonRecoverablePerDMod");
                float perAlready = Global.getSettings().getFloat("probNonOwnNonRecoverablePerAlreadyRecoverable");
                float max = Global.getSettings().getFloat("probNonOwnNonRecoverableMax");
                int dmods = DModManager.getNumDMods(data.getMember().getVariant());
                float assumedAddedDmods = 3.0f;
                assumedAddedDmods -= Global.getSector().getPlayerFleet().getStats().getDynamic()
                        .getValue("ship_dmod_reduction_mod", 0.0f) * 0.5f;
                assumedAddedDmods = Math.min(assumedAddedDmods, (float) (5 - dmods));
                float recoveredSoFar = storyRecovery
                        ? (float) this.storyRecoverableShips.size()
                        : (float) result.size();
                if (random.nextFloat() < Math.min(max, ((float) dmods + assumedAddedDmods) * per)
                        + recoveredSoFar * perAlready) {
                    noRecovery = true;
                }
            }
            if (noRecovery || (!normalRecovery && !storyRecovery)) {
                continue;
            }
            if (!own || !Misc.isUnremovable(data.getMember().getCaptain())) {
                String aiCoreId = null;
                if (own && data.getMember().getCaptain() != null
                        && data.getMember().getCaptain().isAICore()) {
                    aiCoreId = data.getMember().getCaptain().getAICoreId();
                }
                if (aiCoreId != null) {
                    data.getMember().setCaptain(Global.getFactory().createPerson());
                    data.getMember().getCaptain().getMemoryWithoutUpdate()
                            .set("$aiCoreIdForRecovery", aiCoreId);
                } else if (!own && data.getMember().getCaptain() != null
                        && data.getMember().getCaptain().isAICore()) {
                    aiCoreId = data.getMember().getCaptain().getAICoreId();
                    data.getMember().setCaptain(Global.getFactory().createPerson());
                    data.getMember().getCaptain().getMemoryWithoutUpdate()
                            .set("$aiCoreIdForPossibleRecovery", aiCoreId);
                }
            }
            ShipVariantAPI variant = data.getMember().getVariant();
            variant = variant.clone();
            variant.setSource(VariantSource.REFIT);
            data.getMember().setVariant(variant, false, true);
            boolean lessDmods = false;
            if (!own && data.getStatus() != FleetEncounterContextPlugin.Status.DESTROYED
                    && random.nextFloat() < probLessDModsOnNext) {
                lessDmods = true;
                probLessDModsOnNext *= lessDmodsOnNextMult;
            }
            Random dModRandom = new Random(
                    (long) (1000000 * data.getMember().getId().hashCode())
                            + Global.getSector().getPlayerBattleSeed());
            dModRandom = Misc.getRandom(dModRandom.nextLong(), 5);
            if (lessDmods) {
                DModManager.reduceNextDmodsBy = 3;
            }
            float probAvoidDmods = data.getMember().getStats().getDynamic()
                    .getMod("dmod_avoid_prob_mod").computeEffective(0.0f);
            float probAcquireDmods = data.getMember().getStats().getDynamic()
                    .getMod("dmod_acquire_prob_mod").computeEffective(1.0f);
            if (dModRandom.nextFloat() >= probAvoidDmods && dModRandom.nextFloat() < probAcquireDmods) {
                DModManager.addDMods(data, own, Global.getSector().getPlayerFleet(), dModRandom);
                if (DModManager.getNumDMods(variant) > 0) {
                    DModManager.setDHull(variant);
                }
            }
            float weaponProb = Global.getSettings().getFloat("salvageWeaponProb");
            float wingProb = Global.getSettings().getFloat("salvageWingProb");
            if (own) {
                weaponProb = Global.getSettings().getFloat("salvageOwnWeaponProb");
                wingProb = Global.getSettings().getFloat("salvageOwnWingProb");
                weaponProb = playerFleet.getStats().getDynamic()
                        .getValue("own_weapon_recovery_mod", weaponProb);
                wingProb = playerFleet.getStats().getDynamic()
                        .getValue("own_wing_recovery_mod", wingProb);
            }
            boolean retain = data.getMember().getHullSpec().hasTag("retain_smods_on_recovery")
                    || data.getMember().getVariant().hasTag("retain_smods_on_recovery");
            FleetEncounterContext.prepareShipForRecovery(data.getMember(), own, true, !own && !retain,
                    weaponProb, wingProb, this.getSalvageRandom());
            if (normalRecovery) {
                if (result.size() >= maxRecoverablePerType) {
                    continue;
                }
                result.add(data.getMember());
                continue;
            }
            if (!storyRecovery || this.storyRecoverableShips.size() >= maxRecoverablePerType) {
                continue;
            }
            this.storyRecoverableShips.add(data.getMember());
        }
        this.recoverableShips.clear();
        this.recoverableShips.addAll(result);
        return result;
    }
}
