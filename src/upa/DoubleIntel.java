package upa;

import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.ui.*;
import java.awt.Color;
import java.util.Set;
import static upa.Rebels.*;

/** Where the player stands with each side of a world he works both ways. Saved; it reads the world's memory live. */
public class DoubleIntel extends BaseIntelPlugin {
    private String world;

    /** Lists the page while there is anything to say, and ends it when there is not. */
    static void show(MarketAPI m){
        DoubleIntel page=null;
        for(var i:sector().getIntelManager().getIntel(DoubleIntel.class)){
            DoubleIntel d=(DoubleIntel)i;
            if(m.getId().equals(d.world)&&!d.isEnding()&&!d.isEnded())page=d;
        }
        if(DoubleAgent.nothing(mem(m))){
            if(page!=null)page.endImmediately();
        }else if(page==null){
            page=new DoubleIntel();page.world=m.getId();
            sector().getIntelManager().addIntel(page,true);
        }
    }
    /** A page about a world that has collapsed or vanished has nobody left to suspect anybody, and would never end. */
    static void sweep(){
        for(var i:sector().getIntelManager().getIntel(DoubleIntel.class)){
            DoubleIntel d=(DoubleIntel)i;
            if(d.isEnding()||d.isEnded())continue;
            MarketAPI m=d.market();
            if(m==null||!m.isInEconomy())d.endImmediately();
        }
    }
    private MarketAPI market(){return sector().getEconomy().getMarket(world);}
    @Override protected String getName(){
        MarketAPI m=market();
        return m==null?"Two Employers":"Two Employers on "+m.getName();
    }
    private void lines(TooltipMakerAPI info,Color tc,float pad){
        MarketAPI m=market();
        if(m==null)return;
        for(DoubleAgent.Side s:DoubleAgent.Side.values())info.addPara(DoubleAgent.line(mem(m),s),tc,pad);
    }
    @Override public void createIntelInfo(TooltipMakerAPI info,ListInfoMode mode){
        info.addPara(getName(),getTitleColor(mode),0);
        lines(info,getBulletColorForMode(mode),3);
    }
    @Override public void createSmallDescription(TooltipMakerAPI info,float width,float height){
        MarketAPI m=market();
        if(m==null)return;
        info.addPara("You keep a cell on "+m.getName()+" and you've taken the government's work there too. Each side notices when you help the other. Stay out of it for a month and their suspicion eases.",10);
        lines(info,com.fs.starfarer.api.util.Misc.getTextColor(),10);
    }
    @Override public String getIcon(){return "graphics/icons/missions/security_codes.png";}
    @Override public Set<String> getIntelTags(SectorMapAPI map){Set<String> s=super.getIntelTags(map);s.add("Rebels");return s;}
    @Override public SectorEntityToken getMapLocation(SectorMapAPI map){
        MarketAPI m=market();
        return m==null?null:m.getPrimaryEntity();
    }
}
