package upa;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MarketImmigrationModifier;
import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.impl.campaign.population.PopulationComposition;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * Refugees who stayed for good. A lasting, gentle change: a little more population growth, some of it their own people.
 * Named in data/campaign/market_conditions.csv, and the two memory keys are in saves.
 */
public class Settlers extends BaseMarketConditionPlugin implements MarketImmigrationModifier {
    static final String ID="upa_settlers", FROM="$rebelsSettlersFrom", PEOPLE="$rebelsSettlersPeople";
    static final int GROWTH=3;
    static final float SHARE=10;

    @Override public void apply(String id){market.addTransientImmigrationModifier(this);}
    @Override public void unapply(String id){market.removeTransientImmigrationModifier(this);}
    @Override public void modifyIncoming(MarketAPI m,PopulationComposition incoming){
        incoming.getWeight().modifyFlat(getModId(),GROWTH,"Settled refugees");
        String people=m.getMemoryWithoutUpdate().getString(PEOPLE);
        if(people!=null)incoming.add(people,SHARE);
    }
    @Override public boolean hasCustomTooltip(){return true;}
    @Override protected void createTooltipAfterDescription(TooltipMakerAPI t,boolean expanded){
        super.createTooltipAfterDescription(t,expanded);
        String from=market.getMemoryWithoutUpdate().getString(FROM);
        if(from!=null)t.addPara("The first of them came from "+from+".",10);
        t.addPara("%s population growth",10,Misc.getHighlightColor(),"+"+GROWTH);
    }
}
