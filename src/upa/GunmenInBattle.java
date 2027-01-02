package upa;

import com.fs.starfarer.api.combat.StatBonus;
import exerelin.campaign.intel.groundbattle.GroundUnit;
import exerelin.campaign.intel.groundbattle.plugins.BaseGroundBattlePlugin;

/** Added to every Nexerelin ground battle by groundBattleDefs.json. The class name is in saves. */
public class GunmenInBattle extends BaseGroundBattlePlugin {
    /** Gunmen on board are a flat bonus to raids. A battle would add it to each unit the fleet has landed, so it is taken off. */
    @Override public StatBonus modifyAttackStatBonus(GroundUnit unit,StatBonus attack){
        if(attack!=null)attack.unmodifyFlat(Gunmen.ID);
        return attack;
    }
    @Override public void afterTurnResolve(int turn){
        int n=0;
        for(GroundUnit u:intel.getPlayerData().getUnits())if(Gunmen.UNIT.equals(u.getUnitDefId()))n+=u.getPersonnelCount();
        if(n>0)Gunmen.fought(n);
    }
}
