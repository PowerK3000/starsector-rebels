package upa;

import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.ui.*;
import java.util.*;
import static upa.Rebels.*;

/**
 * One Intel entry for something the player can still act on: peace talks, a quarrel between victors, a marked
 * anchorage. Says what is going on and where, and goes away a while after it is over. Saved by the game.
 */
public final class WarNote extends BaseIntelPlugin {
    private String title, line, market, entity;

    static WarNote post(String title,String line,MarketAPI m,SectorEntityToken at){
        WarNote n=new WarNote();
        n.title=title;n.line=line;
        n.market=m==null?null:m.getId();
        n.entity=at==null?null:at.getId();
        sector().getIntelManager().addIntel(n,false);
        return n;
    }
    /** Says where it stands now, and tells the player. */
    static void update(WarNote n,String line){
        if(n==null||n.isEnding()||n.isEnded())return;
        n.line=line;
        n.sendUpdateIfPlayerHasIntel(null,false);
    }
    /** The last word, after which the entry goes. */
    static void close(WarNote n,String line){
        update(n,line);
        if(n!=null&&!n.isEnding()&&!n.isEnded())n.endAfterDelay(30);
    }

    @Override protected String getName(){return title;}
    @Override public String getSmallDescriptionTitle(){return title;}
    @Override public String getIcon(){return "graphics/icons/markets/recent_unrest.png";}
    @Override protected void addBulletPoints(TooltipMakerAPI info,ListInfoMode mode,boolean isUpdate,java.awt.Color tc,float initPad){
        MarketAPI m=market==null?null:sector().getEconomy().getMarket(market);
        if(m!=null)info.addPara(m.getName(),tc,initPad);
    }
    @Override public void createIntelInfo(TooltipMakerAPI info,ListInfoMode mode){
        info.addPara(title,getTitleColor(mode),0);
        addBulletPoints(info,mode,false,getBulletColorForMode(mode),3);
    }
    @Override public void createSmallDescription(TooltipMakerAPI info,float width,float height){
        info.addPara(line,10);
    }
    @Override public SectorEntityToken getMapLocation(SectorMapAPI map){
        if(entity!=null){
            SectorEntityToken at=sector().getEntityById(entity);
            if(at!=null)return at;
        }
        MarketAPI m=market==null?null:sector().getEconomy().getMarket(market);
        return m==null?null:m.getPrimaryEntity();
    }
    @Override public Set<String> getIntelTags(SectorMapAPI map){Set<String> s=super.getIntelTags(map);s.add("Rebels");return s;}
}
