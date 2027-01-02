package upa;

import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.ui.TooltipMakerAPI;

/** Shows a world trait in the colony's condition list. It changes nothing about the market's economy. */
public class TraitCondition extends BaseMarketConditionPlugin {
    @Override public void createTooltipAfterDescription(TooltipMakerAPI t,boolean expanded){
        if(condition==null)return;
        for(Trait trait:Trait.values())
            if(condition.getId().equals(trait.condition)){t.addPara(trait.effect,10);return;}
    }
}
