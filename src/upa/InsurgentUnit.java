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
    private Personnel cell(){
        Underground u=intel instanceof LocalBattle b&&b.locals.contains(unit.id)?b.books():null;
        return u==null?null:u.personnel;
    }
    private static String why(Personnel p){return p.green()>0?"Insurgents, some still Gunmen":Gunmen.rank(p.drill)+" Insurgents";}
    @Override public MutableStat getAttackStat(){
        MutableStat s=super.getAttackStat();
        Personnel p=cell();
        if(p!=null&&p.insurgentWorth()!=Personnel.GREEN)s.modifyMult(DRILL,p.insurgentWorth()/Personnel.GREEN,why(p));
        return s;
    }
    @Override public MutableStat getDefenseStat(){
        MutableStat s=super.getDefenseStat();
        Personnel p=cell();
        if(p!=null&&p.insurgentWorth()!=Personnel.GREEN)s.modifyMult(DRILL,Personnel.GREEN/p.insurgentWorth(),why(p));
        return s;
    }
}
