package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import exerelin.campaign.fleets.InvasionFleetManager;
import exerelin.utilities.NexConfig;
import java.util.Random;
import static upa.Rebels.*;

/** The power that lost a world tries to starve it out before it tries to take it back: one blockade, Nexerelin's own. */
final class Siege {
    /** On a freed world, the faction that lost it. */
    static final String KEY="$rebelsSiege";
    private Siege(){}

    static void expect(MarketAPI m,String loser){mem(m).set(KEY,loser,SpaceRules.SIEGE_DAYS);}
    static void month(MarketAPI m){
        String loser=mem(m).getString(KEY);
        if(loser==null||!p.on("sieges")||!NexConfig.enableHostileFleetEvents||m.getStarSystem()==null)return;
        var faction=sector().getFaction(loser);
        Random r=SpaceRules.dice(m.getId(),data().turn,9);
        if(faction==null||!faction.isHostileTo(m.getFaction())||r.nextFloat()>=SpaceRules.SIEGE_CHANCE)return;
        InvasionFleetManager nex=InvasionFleetManager.getManager();
        MarketAPI from=nex==null?null:nex.getSourceMarketForFleet(faction,m.getLocationInHyperspace(),sector().getEconomy().getMarketsCopy());
        if(from==null)return;
        try{
            if(nex.generateInvasionOrRaidFleet(from,m,InvasionFleetManager.EventType.BLOCKADE,1,null)==null)return;
            mem(m).unset(KEY);
            String line=m.getName()+" - "+faction.getDisplayNameWithArticle()+" wants its world back and is sending ships to blockade it.";
            data().note(line);say(line);
        }catch(RuntimeException ex){mem(m).unset(KEY);Global.getLogger(Siege.class).error("Rebels: no blockade of "+m.getId(),ex);}
    }
}
