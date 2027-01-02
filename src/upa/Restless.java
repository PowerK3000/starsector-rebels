package upa;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.impl.campaign.tutorial.TutorialMissionIntel;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import java.util.Set;
import static upa.Rebels.*;

/** The one notice a campaign gets that a world nearby would take a cell, and how to start one. Saved by the game. */
public final class Restless extends BaseIntelPlugin {
    private final String world;
    private Restless(String world){this.world=world;}

    /** Still worth saying: never said before, and the player has never had a cell. */
    static boolean due(Rebels.State s){
        if(s==null||s.toldRestless||s.name!=null&&!s.name.isEmpty())return false;
        // A cell counts whether or not the movement has been named.
        for(Politics v:s.worlds.values())if(v!=null&&v.network)return false;
        if(s.cells!=null)for(Underground u:s.cells.values())if(u!=null&&Underground.PLAYER.equals(u.movement))return false;
        return true;
    }

    static void check(){
        State s=data();
        if(!due(s)||sector().getPlayerFleet()==null||TutorialMissionIntel.isTutorialInProgress())return;
        MarketAPI best=null;float near=SpaceRules.RUMOR_RANGE;
        for(MarketAPI m:markets()){
            if(!Contact.offered(m))continue;
            float d=Misc.getDistanceLY(m.getLocationInHyperspace(),sector().getPlayerFleet().getLocationInHyperspace());
            if(d<near){near=d;best=m;}
        }
        if(best==null)return;
        s.toldRestless=true;
        sector().getIntelManager().addIntel(new Restless(best.getId()));
    }

    private MarketAPI market(){return sector().getEconomy().getMarket(world);}
    private String name(){MarketAPI m=market();return m==null?"a nearby world":m.getName();}
    private void body(TooltipMakerAPI t,float pad){
        t.addPara("People on "+name()+" are turning against their government.",pad);
        t.addPara("To start a cell there, meet someone in the bar, or order an agent to Establish Local Presence.",pad);
    }
    @Override public void createIntelInfo(TooltipMakerAPI t,ListInfoMode mode){
        t.addPara("Unrest on "+name(),getTitleColor(mode),0);
    }
    @Override public boolean hasSmallDescription(){return true;}
    @Override public void createSmallDescription(TooltipMakerAPI t,float width,float height){body(t,10);}
    @Override public String getSmallDescriptionTitle(){return "Unrest on "+name();}
    @Override public String getIcon(){return "graphics/icons/markets/dissidents.png";}
    @Override public SectorEntityToken getMapLocation(SectorMapAPI map){MarketAPI m=market();return m==null?null:m.getPrimaryEntity();}
    @Override public Set<String> getIntelTags(SectorMapAPI map){Set<String> s=super.getIntelTags(map);s.add("Rebels");return s;}
    /** A cell, or a world that is gone, ends it. */
    @Override public boolean shouldRemoveIntel(){return founded()||market()==null||super.shouldRemoveIntel();}
}
