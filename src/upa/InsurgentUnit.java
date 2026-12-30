package upa;

import com.fs.starfarer.api.combat.MutableStat;
import exerelin.campaign.intel.groundbattle.plugins.GroundUnitPlugin;

/**
 * Insurgents in a battle for their world. The unit's own strength is a newcomer's; what their cell has been through is
 * added here, on both sides of the exchange so that it is worth exactly what the raid sums say it is.
 * The class name is in saves and in groundBattleDefs.json.
 */
public class InsurgentUnit extends GroundUnitPlugin {
    private static final String DRILL="upa_drill";
    private float drill(){
        Underground u=intel instanceof LocalBattle b&&b.locals.contains(unit.id)?b.books():null;
        return u==null?0:u.personnel.drill;
    }
    private static String why(float drill){return Gunmen.rank(drill)+" Insurgents";}
    @Override public MutableStat getAttackStat(){
        MutableStat s=super.getAttackStat();
        float d=drill();
        if(d>0)s.modifyMult(DRILL,Personnel.worth(d)/Personnel.GREEN,why(d));
        return s;
    }
    @Override public MutableStat getDefenseStat(){
        MutableStat s=super.getDefenseStat();
        float d=drill();
        if(d>0)s.modifyMult(DRILL,Personnel.GREEN/Personnel.worth(d),why(d));
        return s;
    }
}
