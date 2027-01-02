package com.fs.starfarer.api.impl.campaign.rulecmd;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemKeys;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.util.Misc.Token;
import java.util.List;
import java.util.Map;

/**
 * The menu a player outpost gets (rules.csv, rows upaOutpost*). UPAOutpost menu shows it, picked is true for one of its
 * options, act carries the option out.
 */
public class UPAOutpost extends BaseCommandPlugin {
    @Override
    public boolean execute(String ruleId,InteractionDialogAPI dialog,List<Token> params,Map<String,MemoryAPI> memoryMap){
        if(dialog==null||params==null||params.isEmpty())return false;
        String op=params.get(0).getString(memoryMap);
        MemoryAPI local=memoryMap.get(MemKeys.LOCAL);
        String option=local==null?null:local.getString("$option");
        if("picked".equals(op))return option!=null&&option.startsWith(upa.OutpostMenu.PREFIX);
        var entity=dialog.getInteractionTarget();
        var market=entity==null?null:entity.getMarket();
        if(market==null)return false;
        if("act".equals(op)){
            if(upa.OutpostMenu.LEAVE.equals(option)){FireAll.fire(null,dialog,memoryMap,"PopulateOptions");return true;}
            upa.OutpostMenu.act(market,option);
        }
        upa.OutpostMenu.show(dialog,market);
        return true;
    }
}
