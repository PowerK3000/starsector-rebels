package upa;

import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

/** The colony screen's side of unrest on the player's own world: what it costs, and where to answer it. */
public class HomeCondition extends BaseMarketConditionPlugin {
    static final String ID="upa_home";

    static void clear(MarketAPI m){
        if(m==null)return;
        m.getStability().unmodifyFlat(ID);
        m.getAccessibilityMod().unmodifyFlat(ID);
    }
    static void refresh(MarketAPI m){
        clear(m);
        HomeRules.Colony r=HomeUnrest.record(m);
        if(r==null||!m.isPlayerOwned())return;
        int penalty=HomeRules.penalty(r.stage);
        if(penalty>0)m.getStability().modifyFlat(ID,-penalty,r.stage==HomeRules.Stage.WAR?"Civil war":"Underground movement");
        if(r.stage==HomeRules.Stage.WAR)m.getAccessibilityMod().modifyFlat(ID,-.15f,"Civil war");
    }
    @Override public void apply(String id){refresh(market);}
    @Override public void unapply(String id){clear(market);}
    @Override public void createTooltipAfterDescription(TooltipMakerAPI t,boolean expanded){
        HomeRules.Colony r=HomeUnrest.record(market);
        if(r==null)return;
        t.addPara(HomeIntel.headline(r,market.getName()),6,r.stage==HomeRules.Stage.WAR?Misc.getNegativeHighlightColor():Misc.getHighlightColor(),
            HomeIntel.headline(r,market.getName()));
        t.addPara("Loyalty to you is %s.",4,Misc.getHighlightColor(),Bars.loyaltyPct(r.support));
        if(r.stage==HomeRules.Stage.WAR)t.addPara("Stability is reduced by 3 and accessibility by 15 points. Rebel control is %s.",4,
            Misc.getHighlightColor(),Bars.pct(r.control)+"%");
        else if(r.stage==HomeRules.Stage.UNDERGROUND)t.addPara("Stability is reduced by 1.",4);
        t.addPara("Open the report in your intel screen to answer it.",4);
    }
}
