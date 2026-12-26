package upa;

import com.fs.starfarer.api.impl.campaign.intel.deciv.DecivTracker;
import com.fs.starfarer.api.impl.campaign.ids.Conditions;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.util.Misc;
import java.util.ArrayList;

/** The ruin ending; native decivilization owns the market and its ruins. */
final class Collapse {
    private Collapse(){}

    static boolean permitted(MarketAPI m){
        return m!=null&&m.isInEconomy()&&!m.isHidden()&&!ShadowColony.isGhost(m)
            &&m.getPrimaryEntity()!=null&&!m.getPrimaryEntity().isDiscoverable()
            &&!m.isPlayerOwned()&&!m.getFaction().isPlayerFaction()
            &&!Misc.isStoryCritical(m)&&!Misc.isStoryCritical(m.getMemoryWithoutUpdate())
            &&!m.getMemoryWithoutUpdate().getBoolean(DecivTracker.NO_DECIV_KEY)
            &&!m.hasCondition(Conditions.DECIVILIZED)&&!Rebels.RESERVED.contains(m.getId())
            &&!Rebels.protectedSystem(m.getStarSystem())&&!capital(m);
    }

    /** Nex marks faction seats with these market conditions. Both are guarded as capitals. */
    static boolean capital(MarketAPI m){
        return m.hasCondition("headquarters")||m.hasCondition(Conditions.REGIONAL_CAPITAL);
    }

    /** Returns a settlement note after all underground books are released and the market is decivilized. */
    static String enact(MarketAPI m){
        String name=m.getName();
        Politics v=Rebels.data().worlds.get(m.getId());
        int fighters=0,credits=0,supplies=0,kits=0;
        ArrayList<Underground> cells=new ArrayList<>(Underground.at(m));
        for(Underground u:cells){
            // The world record is retired below. Only durable sister cells or the player's fleet receive assets.
            Ledger.CollapseRelease r=Ledger.releaseOnCollapse(u,null);
            fighters+=r.fightersLost;credits+=r.creditsLost;supplies+=r.suppliesLost;kits+=r.kitsLost;
            Rebels.cells().remove(u.key());
        }
        ShadowColony.sweepAll();
        Rebels.sync(m,null);
        WarEconomy.clear(m);
        DecivTracker.decivilize(m,false);
        Rebels.data().worlds.remove(m.getId());
        String note=name+" collapses into ruin.";
        if(!cells.isEmpty())
            note+=" The network on "+name+" went with it: "+Words.count(fighters,"fighter","fighters")+", "+Words.count(kits/RaidRules.KITS_PER_WEAPON,"heavy weapon","heavy weapons")
                +", "+Words.count(credits,"credit","credits")+" and "+supplies+" supplies lost.";
        note+=discardedBalances(v);
        return note;
    }
    static String discardedBalances(Politics v){
        if(v==null||v.fund<=0&&v.depot<=0&&v.stock<=0)return "";
        return " The local movement also lost "+v.fund+" credits in its patron fund, "+v.depot
            +" supplies in its depot and "+v.stock+" "+v.cargo+" in stock.";
    }
}
