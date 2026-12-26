package upa;

import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.RepLevel;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import exerelin.campaign.intel.agents.*;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import java.util.Map;

/** Nex agent order whose successful effect is political pressure rather than a second intel event. */
public class Instigate extends InstigateRebellion {
    public Instigate(){}
    public Instigate(AgentIntel agent,MarketAPI market,FactionAPI faction,FactionAPI target,
                     boolean player,Map<String,Object> params){super(agent,market,faction,target,player,params);}
    @Override public void onSuccess(){
        if(!Concord.unified()){super.onSuccess();return;}
        if(Rebels.data()!=null&&Rebels.eligible(market)){
            int min=15,max=25;
            float amount=(min+Rebels.data().rng.nextInt(max-min+1))*getEffectMultForLevel();
            Rebels.add(market,amount);
            Politics v=Rebels.record(market);
            Concord.prime(v);
        }
        adjustRepIfDetected(RepLevel.HOSTILE,null);
        reportEvent();
    }
    @Override public void dialogPrintActionInfo(AgentOrdersDialog dialog){
        if(!Concord.unified()){super.dialogPrintActionInfo(dialog);return;}
        dialog.getText().addPara("Local Loyalty on "+market.getName()+": "+Bars.loyaltyPct(Rebels.x(market)));
        dialog.getText().addPara("Success lowers Loyalty by 15-25 points, scaled by agent level. A civil war can open at the next monthly review if a slot is free.");
        dialog.getText().addPara("Success chance and detection are shown in the agent order.");
    }
    @Override public void addMainDescPara(TooltipMakerAPI info,float pad){
        if(!Concord.unified()){super.addMainDescPara(info,pad);return;}
        info.addPara("Operatives lowered Loyalty on "+market.getName()+". A civil war can begin at a monthly review if a slot is free.",pad);
    }
}
