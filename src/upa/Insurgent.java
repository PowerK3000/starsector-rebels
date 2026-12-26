package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import exerelin.campaign.backgrounds.BaseCharacterBackground;
import exerelin.utilities.NexFactionConfig;
import static upa.Rebels.*;

/** Nexerelin background: a new game that begins with a cell already in place and a government that remembers you. */
public class Insurgent extends BaseCharacterBackground {
    static final String KEY="$rebelsInsurgent";
    static final int MARINES=20, WEAPONS=40;
    @Override public void onNewGameAfterTimePass(FactionSpecAPI faction,NexFactionConfig config){
        // The movement's own record doesn't exist until the campaign has loaded.
        Global.getSector().getMemoryWithoutUpdate().set(KEY,faction==null?"":faction.getId());
    }
    @Override public void addTooltipForIntel(TooltipMakerAPI t,FactionSpecAPI faction,NexFactionConfig config){
        super.addTooltipForIntel(t,faction,config);
        String at=Global.getSector().getMemoryWithoutUpdate().getString(KEY+"World");
        if(at!=null)t.addPara("Your old cell is on "+at+".",10,Misc.getHighlightColor(),at);
    }
    /** On the first load of a campaign begun with this background: the world whose people like their government least. */
    static void begin(){
        var mind=sector().getMemoryWithoutUpdate();
        if(!mind.contains(KEY))return;
        String own=mind.getString(KEY);
        MarketAPI best=null;float most=-1;
        for(MarketAPI m:markets()){
            if(!target(m)||m.isHidden()||m.getSize()<4||m.getFactionId().equals(own)||Factions.INDEPENDENT.equals(m.getFactionId()))continue;
            Politics v=record(m);
            float unrest=v.support+(10-m.getStabilityValue())*2+m.getSize();
            if(!v.war&&!v.network&&unrest>most){most=unrest;best=m;}
        }
        if(best==null){Global.getLogger(Insurgent.class).warn("Rebels: no world for the insurgent's cell");return;}
        mind.unset(KEY);mind.set(KEY+"World",best.getName());
        record(best).network=true;
        Underground.open(best,Underground.PLAYER);
        add(best,p.n("seed"));
        Sanctuary.cargo().addMarines(MARINES);
        Sanctuary.cargo().addCommodity(Commodities.HAND_WEAPONS,WEAPONS);
        best.getFaction().adjustRelationship(Factions.PLAYER,-.2f);
        Founding.firstCell();
        Chair.sync(best);
        data().note("Your old cell on "+best.getName()+" is still there.");
    }
}
