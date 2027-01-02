package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.loading.PersonMissionSpec;
import exerelin.campaign.intel.missions.SupplyRebellion;

/** Nex delivery mission routed through the local movement's books. */
public class SupplyMovement extends SupplyRebellion {
    static final String MISSION="nex_supReb";
    /** Set in code because a second person_missions.csv row for the same id loses to Nexerelin's (seen live). */
    static void register(){
        PersonMissionSpec spec=Global.getSettings().getMissionSpec(MISSION);
        if(spec==null)Global.getLogger(SupplyMovement.class).warn("Rebels: Nexerelin mission "+MISSION+" not found; its supply runs are not bridged");
        else spec.setPluginClass(SupplyMovement.class.getName());
    }
    @Override public void applyRebellionEffects(){
        if(!Concord.unified()){super.applyRebellionEffects();return;}
        MarketAPI m=deliveryMarket;
        if(!Rebels.eligible(m)||Rebels.data()==null)return;
        Politics v=Rebels.record(m);
        // The mission pays the player for these goods, so like a black-market sale they never go to the player's own network.
        Underground u=Fronts.tradeTarget(Shipments.receiver(m,v),Underground.get(m.getId(),Underground.movementOf(v)));
        if(u!=null&&!u.frozen){
            int marines=getCommodityRequired(Commodities.MARINES);
            int arms=getCommodityRequired(Commodities.HAND_WEAPONS);
            int supplies=getCommodityRequired(Commodities.SUPPLIES);
            if(marines>0)Ledger.volunteers(u,marines);
            if(arms>0)Ledger.equip(u,arms);
            if(supplies>0)Ledger.deliverSupplies(u,supplies,"Rebellion supply mission");
            v.addTradeAid(marines*.25f+arms*.5f+supplies*.1f,m.getSize());
        }else Rebels.add(m,5);
    }
}
