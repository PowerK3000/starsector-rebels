package upa;

import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.ui.*;
import com.fs.starfarer.api.util.Misc;
import java.awt.Color;
import java.util.Set;
import static upa.Rebels.*;

/**
 * Points a Former Insurgent at the cell they start with, the way the game points at a mission: a message, an important
 * Intel entry, and the mission marker on the world and on the cell leader. Done once the player visits the underground.
 */
public class OldCell extends BaseIntelPlugin {
    private static final String DUE="$rebelsOldCellDue", REASON="rebels_old_cell";
    String world;

    static void due(MarketAPI m){sector().getMemoryWithoutUpdate().set(DUE,m.getId());}
    /** Posts the entry once the player can see it arrive, and drops one that leads nowhere any more. */
    static void check(){
        for(OldCell o:open())if(!Board.contact(o.market()))o.finish();
        var memory=sector().getMemoryWithoutUpdate();
        if(!memory.contains(DUE)||sector().getCampaignUI().isShowingDialog())return;
        MarketAPI m=sector().getEconomy().getMarket(memory.getString(DUE));
        memory.unset(DUE);
        if(!Board.contact(m))return;
        OldCell o=new OldCell();
        o.world=m.getId();o.setImportant(true);
        Misc.makeImportant(m.getPrimaryEntity(),REASON);
        PersonAPI leader=Chair.of(m);
        if(leader!=null)Misc.makeImportant(leader,REASON);
        sector().getIntelManager().addIntel(o);
    }
    static void visited(MarketAPI m){
        for(OldCell o:open())if(m!=null&&m.getId().equals(o.world))o.finish();
    }
    private static java.util.List<OldCell> open(){
        java.util.List<OldCell> out=new java.util.ArrayList<>();
        for(var i:sector().getIntelManager().getIntel(OldCell.class))if(!((OldCell)i).isEnding()&&!((OldCell)i).isEnded())out.add((OldCell)i);
        return out;
    }
    private MarketAPI market(){return world==null?null:sector().getEconomy().getMarket(world);}
    private void finish(){
        MarketAPI m=market();
        if(m!=null){
            if(m.getPrimaryEntity()!=null)Misc.makeUnimportant(m.getPrimaryEntity(),REASON);
            PersonAPI leader=Chair.of(m);
            if(leader!=null)Misc.makeUnimportant(leader,REASON);
        }
        setImportant(false);
        endImmediately();
    }

    @Override protected String getName(){return "Your old cell";}
    @Override public String getSmallDescriptionTitle(){return getName();}
    @Override public String getIcon(){return "graphics/icons/missions/jailbreak.png";}
    @Override public String getCommMessageSound(){return getSoundMajorPosting();}
    @Override public FactionAPI getFactionForUIColors(){MarketAPI m=market();return m==null?super.getFactionForUIColors():m.getFaction();}
    @Override public SectorEntityToken getMapLocation(SectorMapAPI map){MarketAPI m=market();return m==null?null:m.getPrimaryEntity();}
    @Override public Set<String> getIntelTags(SectorMapAPI map){Set<String> tags=super.getIntelTags(map);tags.add(Tags.INTEL_MISSIONS);tags.add("Rebels");return tags;}
    @Override protected void addBulletPoints(TooltipMakerAPI info,ListInfoMode mode,boolean isUpdate,Color tc,float initPad){
        MarketAPI m=market();
        if(m!=null)info.addPara("Contact the Cell Leader on %s",initPad,tc,Misc.getHighlightColor(),m.getName());
    }
    @Override public void createSmallDescription(TooltipMakerAPI info,float width,float height){
        MarketAPI m=market();
        if(m==null){info.addPara("Contact with this world has been lost.",10);return;}
        info.addImage(getIcon(),64,10);
        info.addPara("Some of the people you fought beside are still hiding on %s, and they still have their guns.",10,Misc.getHighlightColor(),m.getName());
        info.addPara("They have been running themselves and will go on doing so. If you take direct control, handing it back takes an agent who stays there.",10);
        info.addPara("Go to %s, open the comm directory and call the %s. Then choose %s.",10,Misc.getHighlightColor(),m.getName(),"Cell Leader","Visit the underground");
        info.addPara("If the port won't talk to you, turn your transponder off first.",Misc.getGrayColor(),10);
    }
}
