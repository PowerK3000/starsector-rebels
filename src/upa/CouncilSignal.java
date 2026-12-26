package upa;

import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * Situational condition icons on the underground colony screen (ShadowColony only): civil war, raid danger and
 * construction. They borrow vanilla icons but carry the council's own wording, and have no effect on any market.
 */
public class CouncilSignal extends BaseMarketConditionPlugin {
    static final String WAR="upa_sig_war", RAID="upa_sig_raid", BUILD="upa_sig_build";

    @Override public void apply(String id){}
    @Override public void unapply(String id){}
    @Override public boolean isTooltipExpandable(){return false;}

    @Override protected void createTooltipAfterDescription(TooltipMakerAPI t,boolean expanded){
        super.createTooltipAfterDescription(t,expanded);
        Underground u=ShadowColony.books(market);
        if(u==null)return;
        String id=condition.getId();
        if(WAR.equals(id)){
            t.addPara("This world is at war. Households in the districts the movement holds still give money, and Exposure rises each month. The trained reserve will be called up for the decisive battle.",10);
        }else if(RAID.equals(id)){
            int e=Math.max(0,Math.min(100,u.exposure));
            t.addPara("Exposure %s. "+WardView.exposure(e),10,Misc.getNegativeHighlightColor(),e+"%");
            t.addPara("A raid seizes part of the fund and stores, arrests part of the reserve and delays construction. Safe Houses keep exposure down and may give warning of a raid.",6);
        }else if(BUILD.equals(id)&&u.work!=null){
            t.addPara("%s is under construction, %s left.",10,Misc.getHighlightColor(),u.work.title,WardView.months(u.remaining));
            t.addPara("The network builds one thing at a time.",6);
        }
    }
}
