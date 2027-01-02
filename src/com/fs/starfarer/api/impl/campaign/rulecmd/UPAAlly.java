package com.fs.starfarer.api.impl.campaign.rulecmd;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.util.Misc.Token;
import java.util.List;
import java.util.Map;
import upa.NationAllianceAction;

/** Condition for the rows that stand in front of Nexerelin's alliance options: true when the other side says no. */
public class UPAAlly extends BaseCommandPlugin {
    @Override public boolean execute(String ruleId,InteractionDialogAPI dialog,List<Token> params,Map<String,MemoryAPI> memoryMap){
        try{
            if(dialog==null||dialog.getInteractionTarget()==null||params.isEmpty())return false;
            return NationAllianceAction.refusesPlayer(params.get(0).getString(memoryMap),
                dialog.getInteractionTarget().getFaction().getId());
        }catch(RuntimeException e){
            Global.getLogger(UPAAlly.class).error("Rebels: could not judge an alliance offer",e);
            return false;
        }
    }
}
