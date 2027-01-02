package upa;

import com.fs.starfarer.api.combat.StatBonus;
import exerelin.campaign.intel.groundbattle.plugins.GroundUnitPlugin;

/**
 * Gunmen the player sends into a ground battle. Nexerelin gives every unit of the player's the marines' experience;
 * these have their own. The class name is in saves and in groundBattleDefs.json.
 */
public class GunmanUnit extends GroundUnitPlugin {
    private static final String MARINES="marineXP";
    @Override public StatBonus getAttackStatBonus(){
        StatBonus b=super.getAttackStatBonus();
        if(b==null||!unit.isPlayer())return b;
        b.unmodifyPercent(MARINES);
        float level=Gunmen.fielded();
        if(level>0)b.modifyPercent(MARINES,Gunmen.effect(level),Gunmen.rank(level)+" Gunmen");
        return b;
    }
    @Override public StatBonus getDefenseStatBonus(){
        StatBonus b=super.getDefenseStatBonus();
        if(b==null||!unit.isPlayer())return b;
        b.unmodifyMult(MARINES);
        float level=Gunmen.fielded();
        if(level>0)b.modifyMult(MARINES,1-Gunmen.spared(level)*.01f,Gunmen.rank(level)+" Gunmen");
        return b;
    }
}
