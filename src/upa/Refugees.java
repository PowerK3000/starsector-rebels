package upa;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.util.Misc;
import java.util.*;
import static upa.Rebels.*;

/** People who fled a war. The base game's own condition for it, put on the worlds that took them in and lifted again later. */
final class Refugees {
    /** On a world whose refugees are ours, until they leave: the name of the world they came from. */
    static final String KEY="$rebelsRefugees";
    private Refugees(){}

    /** A badly hurt world sends people to its nearest neighbours. */
    static void month(MarketAPI m,Politics v){
        if(!p.on("refugees")||!v.war||v.damage<SpaceRules.FLIGHT_DAMAGE||m.getStarSystem()==null)return;
        if(SpaceRules.dice(m.getId(),data().turn,6).nextFloat()>=SpaceRules.FLIGHT_CHANCE)return;
        MarketAPI best=null;float near=SpaceRules.FLIGHT_RANGE;
        for(MarketAPI o:markets()){
            if(o==m||!takes(o))continue;
            float d=Misc.getDistanceLY(o.getLocationInHyperspace(),m.getLocationInHyperspace());
            if(d<near){near=d;best=o;}
        }
        if(best==null)return;
        arrive(best,m);
        Dispatch.event(v,"Refugees leave",m.getName()+" - People are leaving for "+best.getName()+", which is filling up with refugees.");
    }
    private static boolean takes(MarketAPI o){
        Politics v=data().worlds.get(o.getId());
        return !o.isHidden()&&o.isInEconomy()&&!o.isPlayerOwned()&&o.getSize()>=3&&o.getStarSystem()!=null&&!protectedSystem(o.getStarSystem())&&!Misc.isStoryCritical(o)
            &&(v==null||!v.war)&&!o.hasCondition(Conditions.LARGE_REFUGEE_POPULATION);
    }
    static void arrive(MarketAPI to,MarketAPI from){
        if(!p.on("refugees"))return;
        // A world that already had refugees of its own keeps them: only ours are ever taken away.
        if(!to.hasCondition(Conditions.LARGE_REFUGEE_POPULATION)&&takes(to)){to.addCondition(Conditions.LARGE_REFUGEE_POPULATION);mem(to).set(KEY,from.getName());}
        if(mem(to).contains(KEY))mem(to).set(KEY+"Until",data().turn+SpaceRules.FLIGHT_MONTHS);
    }
    /** Month end, every world: those whose stay is over go home. Runs with the switch off too, so nothing is left behind. */
    static void leave(MarketAPI m){
        if(!mem(m).contains(KEY)||data().turn<mem(m).getInt(KEY+"Until")&&p.on("refugees"))return;
        // Only a stay that ran its course can leave people behind: switching refugees off sends everyone home.
        if(p.on("refugees")&&!m.hasCondition(Settlers.ID)&&stays(m.getId(),data().turn))settle(m,mem(m).getString(KEY));
        m.removeCondition(Conditions.LARGE_REFUGEE_POPULATION);
        mem(m).unset(KEY);mem(m).unset(KEY+"Until");
    }
    static boolean stays(String world,int turn){return SpaceRules.dice(world,turn,11).nextFloat()<SpaceRules.SETTLE_CHANCE;}
    /** Once a world, and for good. */
    private static void settle(MarketAPI m,String from){
        MarketAPI origin=null;
        for(MarketAPI o:markets())if(o.getName().equals(from)){origin=o;break;}
        mem(m).set(Settlers.FROM,from);
        if(origin!=null)mem(m).set(Settlers.PEOPLE,origin.getFactionId());
        m.addCondition(Settlers.ID);
        if(m.getCondition(Settlers.ID)!=null)m.getCondition(Settlers.ID).setSurveyed(true);
        data().note(m.getName()+" - Some of the refugees from "+from+" are staying for good.");
    }
}
