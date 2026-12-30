package upa;

import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import exerelin.campaign.intel.agents.*;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import java.util.Map;

/** Counterinsurgency against an organized Rebels movement or civil war. */
public class CounterMovement extends CounterInsurgency {
    private boolean credited;
    public CounterMovement(){}
    public CounterMovement(AgentIntel agent,MarketAPI market,FactionAPI faction,FactionAPI target,
                           boolean player,Map<String,Object> params){super(agent,market,faction,target,player,params);}
    static boolean organized(MarketAPI m){
        if(!Concord.unified()||Rebels.data()==null||!Rebels.target(m))return false;
        Politics v=Rebels.data().worlds.get(m.getId());
        return v!=null&&(v.war||v.support>=Politics.ORGANIZED&&(v.network||v.party!=null));
    }
    boolean claim(){if(credited)return false;credited=true;return true;}
    @Override protected void checkRebellionOngoing(){if(!Concord.unified())super.checkRebellionOngoing();else if(!organized(market))abort();}
    @Override public boolean dialogCanShowAction(AgentOrdersDialog dialog){
        return Concord.unified()?organized(market):super.dialogCanShowAction(dialog);
    }
    @Override public void onSuccess(){
        if(!Concord.unified()){super.onSuccess();return;}
        if(!organized(market))return;
        targetFaction=market.getFaction();
        adjustRepIfDetected(null,null);
        reportEvent();
    }
    @Override public void onFailure(){
        if(!Concord.unified()){super.onFailure();return;}
        targetFaction=market.getFaction();
        adjustRepIfDetected(null,null);
        reportEvent();
    }
    @Override public void addMainDescPara(TooltipMakerAPI info,float pad){
        if(!Concord.unified()){super.addMainDescPara(info,pad);return;}
        info.addPara("Your agent worked against the local movement on "+market.getName()+". Success raises Loyalty and may expose rival networks.",pad);
    }
}
