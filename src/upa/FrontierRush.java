package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MarketImmigrationModifier;
import com.fs.starfarer.api.campaign.listeners.EconomyTickListener;
import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.impl.campaign.population.PopulationComposition;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import java.util.*;
import static upa.Rebels.*;

/**
 * A newborn nation's worlds fill up fast. Nexerelin halves NPC growth and only builds industries when a world grows a
 * size, so without this a freed nation stands still. Named in data/campaign/market_conditions.csv. Nothing is saved.
 */
public class FrontierRush extends BaseMarketConditionPlugin implements MarketImmigrationModifier {
    static final String ID="upa_rush", NAME="Frontier Rush";
    static final String EFFECT="Faster population growth. Increased demand for weapons and supplies, reduced demand for luxury goods.";
    /** Added to (supplies, weapons) or taken from (luxury goods) the population's demand. */
    static final int DEMAND=2;
    /** It ends when the nation holds this many worlds, or this many cycles after it was founded. */
    static final int WORLDS=ComingOfAge.WORLDS, CYCLES=10;

    @Override public void apply(String id){
        market.addTransientImmigrationModifier(this);
        Industry people=market.getIndustry(Industries.POPULATION);
        if(people==null)return;
        for(String c:new String[]{Commodities.SUPPLIES,Commodities.HAND_WEAPONS})
            people.getDemand(c).getQuantity().modifyFlat(getModId(),DEMAND,NAME);
        // A small world asks for few luxuries or none, and demand may not go below nothing.
        var luxuries=people.getDemand(Commodities.LUXURY_GOODS).getQuantity();
        luxuries.unmodifyFlat(getModId());
        float less=Math.min(DEMAND,Math.max(0,luxuries.getModifiedValue()));
        if(less>0)luxuries.modifyFlat(getModId(),-less,NAME);
    }
    @Override public void unapply(String id){
        market.removeTransientImmigrationModifier(this);
        Industry people=market.getIndustry(Industries.POPULATION);
        if(people==null)return;
        for(String c:new String[]{Commodities.SUPPLIES,Commodities.HAND_WEAPONS,Commodities.LUXURY_GOODS})
            people.getDemand(c).getQuantity().unmodifyFlat(getModId());
    }
    /** The one number to tune. Nexerelin halves it on NPC worlds, like the rest of their growth. */
    static float strength(){return p==null?0:p.n("frontierRushGrowth");}
    @Override public void modifyIncoming(MarketAPI m,PopulationComposition incoming){
        incoming.getWeight().modifyFlat(getModId(),strength(),NAME);
    }
    @Override public boolean hasCustomTooltip(){return true;}
    @Override protected void createTooltipAfterDescription(TooltipMakerAPI t,boolean expanded){
        super.createTooltipAfterDescription(t,expanded);
        t.addPara(EFFECT,10);
    }

    static boolean wanted(Nations.Identity n,int worlds,int cycle){
        if(n==null||n.grown||worlds>=WORLDS)return false;
        // A founding year of zero or less is one an older save never recorded: count from when it was first loaded.
        int from=n.cycle>0?n.cycle:n.rushFrom;
        return from<=0||cycle-from<CYCLES;
    }
    /** Puts the condition on every world that should carry it and takes it off every other one. */
    static void sweep(){
        if(data()==null)return;
        boolean on=Nations.on()&&p.on("frontierRush");
        Map<String,Integer> held=new HashMap<>();
        for(MarketAPI m:markets())if(!m.isHidden()&&Nations.isSlot(m.getFactionId()))held.merge(m.getFactionId(),1,Integer::sum);
        for(MarketAPI m:markets())try{
            String owner=m.getFactionId();
            Nations.Identity n=on&&Nations.isSlot(owner)?Nations.holder(owner):null;
            if(n!=null&&n.cycle<=0&&n.rushFrom==0)n.rushFrom=sector().getClock().getCycle();
            boolean should=on&&held.containsKey(owner)&&!m.isHidden()&&wanted(Nations.holder(owner),held.get(owner),sector().getClock().getCycle());
            if(should&&!m.hasCondition(ID))m.addCondition(ID);
            else if(!should&&m.hasCondition(ID))m.removeCondition(ID);
        }catch(RuntimeException ex){
            Global.getLogger(FrontierRush.class).error("Rebels: could not set the Frontier Rush on "+m.getId(),ex);
        }
    }

    static void install(){sector().getListenerManager().addListener(new Watch(),true);}
    static final class Watch implements EconomyTickListener {
        @Override public void reportEconomyTick(int iterIndex){if(!sector().isInNewGameAdvance())sweep();}
        @Override public void reportEconomyMonthEnd(){}
    }
}
