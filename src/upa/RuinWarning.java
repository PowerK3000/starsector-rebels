package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.campaign.comm.IntelInfoPlugin;
import com.fs.starfarer.api.campaign.comm.IntelManagerAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.intel.deciv.DecivIntel;
import com.fs.starfarer.api.impl.campaign.rulecmd.Nex_IsBaseOfficial;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import java.util.ArrayList;
import static upa.Rebels.*;

/**
 * The base game's own "- Deterioration" report, raised for a war that has wrecked three quarters of a world Collapse
 * could decivilize. It changes nothing: the base game's tracker keeps its own warnings and its own odds.
 */
public final class RuinWarning extends DecivIntel {
    /** Damage has to fall this far under the mark before the report is withdrawn, so a swing on the line does not. */
    static final float MARGIN=5;
    private final String market;

    private RuinWarning(MarketAPI m){super(m,m.getPrimaryEntity(),false,true);market=m.getId();}

    static boolean due(boolean war,float damage,boolean warned,boolean permitted){
        return war&&!warned&&permitted&&damage>=Bars.FRACTURE;
    }
    static boolean over(boolean war,float damage,boolean permitted){
        return !war||!permitted||damage<Bars.FRACTURE-MARGIN;
    }
    /** Names only the people who are on the world and would take it. Empty where neither would. */
    static String help(boolean official,boolean cell){
        if(!official&&!cell)return "";
        return "Food and supplies would slow this. Bring them to "
            +(official&&cell?"an official or the Cell Leader.":official?"an official.":"the Cell Leader.");
    }
    static String help(MarketAPI m){
        if(m==null||!Board.aid(m))return "";
        boolean official=false;
        if(m.getFaction().isAtWorst("player",com.fs.starfarer.api.campaign.RepLevel.INHOSPITABLE))
            for(PersonAPI person:m.getPeopleCopy())if(person.getPostId()!=null&&Nex_IsBaseOfficial.isOfficial(person.getPostId(),"admin")){official=true;break;}
        return help(official,Shipments.civilianDoor(m));
    }

    /** Daily. Never throws: a report must not stop the market loop. */
    static void sync(){
        if(data()==null)return;
        try{
            IntelManagerAPI intel=Global.getSector().getIntelManager();
            for(IntelInfoPlugin item:new ArrayList<>(intel.getIntel(RuinWarning.class))){
                RuinWarning w=(RuinWarning)item;
                MarketAPI m=Global.getSector().getEconomy().getMarket(w.market);
                Politics v=data().worlds.get(w.market);
                // The tracker may post its own for the same world later; one report is enough.
                if(m==null||v==null||over(v.war,v.damage,Collapse.permitted(m))||vanillaReport(m)){
                    intel.unqueueIntel(w);intel.removeIntel(w);
                }
            }
            for(Politics v:data().worlds.values())if(v!=null&&!v.war)v.ruinWarned=false;
            for(MarketAPI m:markets()){
                Politics v=data().worlds.get(m.getId());
                if(v==null||!due(v.war,v.damage,v.ruinWarned,Collapse.permitted(m)))continue;
                v.ruinWarned=true;
                if(!vanillaReport(m))intel.addIntel(new RuinWarning(m));
            }
        }catch(RuntimeException ex){
            Global.getLogger(RuinWarning.class).error("Rebels: could not check the ruin warnings",ex);
        }
    }
    /** Whether the base game already has its own deterioration report on this world. */
    private static boolean vanillaReport(MarketAPI m){
        for(IntelInfoPlugin item:Global.getSector().getIntelManager().getIntel(DecivIntel.class)){
            if(item instanceof RuinWarning)continue;
            DecivIntel other=(DecivIntel)item;
            if(other.getMapLocation(null)==m.getPrimaryEntity()&&other.getName().equals(m.getName()+" - Deterioration"))return true;
        }
        return false;
    }

    @Override public void createSmallDescription(TooltipMakerAPI info,float width,float height){
        super.createSmallDescription(info,width,height);
        String help=help(Global.getSector().getEconomy().getMarket(market));
        if(!help.isEmpty())info.addPara(help,10);
    }
}
