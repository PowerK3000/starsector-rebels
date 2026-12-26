package upa;

import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import java.awt.Color;
import java.util.List;

/**
 * The council's own books, shown as a condition icon on the underground colony screen (ShadowColony only), so the
 * numbers that have no vanilla box (fund, stores, reserve, exposure, recent activity) are one hover away, in the
 * same place a colony shows its conditions. No effect on any market.
 */
public class CouncilStatus extends BaseMarketConditionPlugin {
    static final String ID="upa_council";

    @Override public void apply(String id){}
    @Override public void unapply(String id){}
    @Override public boolean isTooltipExpandable(){return false;}

    @Override protected void createTooltipAfterDescription(TooltipMakerAPI t,boolean expanded){
        super.createTooltipAfterDescription(t,expanded);
        Underground u=ShadowColony.books(market);
        if(u==null){t.addPara("No contact with the network.",10);return;}
        Color hl=Misc.getHighlightColor(), bad=Misc.getNegativeHighlightColor();
        Personnel n=u.personnel;
        t.addPara("Local fund %s credits. Monthly bill %s. Last month %s.",10,u.credits<u.upkeep()?bad:hl,
            String.format("%,d",u.credits),String.format("%,d",u.upkeep()),String.format("%+,d",u.net));
        t.addPara(WardView.billLine(u.upkeep(),u.enlisted(),u.facilityUpkeep()),Misc.getGrayColor(),4);
        t.addPara("Stores %s of %s supplies, %s heavy weapons.",4,hl,
            String.valueOf(u.supplies),String.valueOf(u.storage()),String.valueOf(ShadowColony.storeCount(u,2)));
        t.addPara("Trained reserve %s, %s ready to arm. In the field %s. Lost %s.",4,hl,
            String.valueOf(n.reserve),String.valueOf(u.available()),String.valueOf(n.committed),String.valueOf(n.losses));
        int e=Math.max(0,Math.min(100,u.exposure));
        t.addPara("Exposure %s. "+WardView.exposure(e),4,e>=WardView.VISIBLE_EXPOSURE?bad:hl,e+"%");
        t.addPara("Facilities %s of %s levels built. "+(u.automatic?"The network chooses its own projects.":"Projects wait for your orders."),4,hl,
            String.valueOf(u.built()),String.valueOf(WardView.maxBuilt()));
        if(u.work!=null)t.addPara("Building %s, %s left.",4,hl,u.work.title,WardView.months(u.remaining));
        String report=u.report();
        if(report!=null&&!report.isBlank())t.addPara(report,Misc.getGrayColor(),8);
        List<String> journal=Ledger.journal(u);
        if(!journal.isEmpty()){
            t.addPara("Recent transactions",Misc.getGrayColor(),10);
            for(int i=0;i<Math.min(5,journal.size());i++)t.addPara(journal.get(i),3);
        }
        // Rebels adds no port-menu options: funding and build policy are handled by the world's underground chair.
        t.addPara("Fund the network and change how it builds through its cell leader in the comm directory.",Misc.getGrayColor(),10);
    }
}
