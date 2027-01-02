package upa;

import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.econ.CommodityOnMarketAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.econ.impl.BaseIndustry;
import com.fs.starfarer.api.impl.campaign.econ.impl.GroundDefenses;
import com.fs.starfarer.api.impl.campaign.econ.impl.HeavyIndustry;
import com.fs.starfarer.api.impl.campaign.econ.impl.MilitaryBase;
import com.fs.starfarer.api.impl.campaign.econ.impl.PopulationAndInfrastructure;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import static upa.Rebels.*;

/**
 * Small arms as an ordinary good of the base game's economy. Industries decide what they make and want in their own
 * code, which can't list a new commodity, so the same quantities are put on them from outside, through the methods they
 * use themselves. Everything after that (trade, prices, shortages, shop stock, smuggling) is the base game's.
 */
final class ArmsTrade {
    /** The key these quantities have in saved industries, so it is permanent. */
    static final String SOURCE="upa_arms";
    static final String WHY="Base value for colony size";
    private ArmsTrade(){}

    /** What works of this size turn out, short of metals or not: the same sum Heavy Industry does for Heavy Armaments. */
    static int made(int size,int metalsShort){
        int full=size-2;
        return Math.max(0,full-Math.max(0,Math.min(metalsShort,size-3)));
    }
    static int garrisonWants(int size){return Math.max(0,size-1);}
    static int baseWants(int size){return Math.max(0,size-2);}
    /** Constables, guards and private owners. Small settlements get by with what they have. */
    static int peopleWant(int size){return Math.max(0,size-3);}

    private static int supplyOf(BaseIndustry ind,int size){
        if(!ind.isFunctional()||!(ind instanceof HeavyIndustry))return 0;
        return made(size,ind.getMaxDeficit(Commodities.METALS,Commodities.RARE_METALS).two);
    }
    private static int demandOf(BaseIndustry ind,int size){
        if(!ind.isFunctional())return 0;
        if(ind instanceof GroundDefenses)return garrisonWants(size);
        if(ind instanceof MilitaryBase)return baseWants(size);
        return ind instanceof PopulationAndInfrastructure?peopleWant(size):0;
    }
    private static int now(com.fs.starfarer.api.combat.MutableStat stat){
        var mod=stat.getFlatStatMod(SOURCE);
        return mod==null?0:Math.round(mod.value);
    }
    /** Idempotent. Writes only what changed, because a disrupted industry clears its own lists and grows back later. */
    static void stock(MarketAPI m){
        boolean changed=false;
        for(Industry i:m.getIndustries()){
            // The underground screen's industries are a display, not an economy.
            if(!(i instanceof BaseIndustry ind)||ind.getId()==null||ind.getId().startsWith("upa_u_"))continue;
            int supply=supplyOf(ind,m.getSize()), demand=demandOf(ind,m.getSize());
            changed|=put(ind,SmallArms.ID,supply,demand);
        }
        if(changed)refresh(m,SmallArms.ID);
    }
    /** Writes one good's quantities on an industry. True when anything changed. */
    static boolean put(BaseIndustry ind,String good,int supply,int demand){
        boolean changed=false;
        if(now(ind.getSupply(good).getQuantity())!=supply){ind.supply(SOURCE,good,supply,WHY);changed=true;}
        if(now(ind.getDemand(good).getQuantity())!=demand){ind.demand(SOURCE,good,demand,WHY);changed=true;}
        return changed;
    }
    static void refresh(MarketAPI m,String good){
        CommodityOnMarketAPI c=m.getCommodityData(good);
        if(c!=null)c.updateMaxSupplyAndDemand();
    }
    /** Every market, each day and on load, so new colonies and new industries join the trade by themselves. */
    static void reconcile(){
        // Whoever bans Heavy Armaments bans rifles: mods and new nations included, with no list to keep.
        for(FactionAPI f:sector().getAllFactions())
            if(f.isIllegal(Commodities.HAND_WEAPONS)&&!f.isIllegal(SmallArms.ID))f.makeCommodityIllegal(SmallArms.ID);
        Contraband.ban();
        for(MarketAPI m:sector().getEconomy().getMarketsCopy())if(!ShadowColony.isGhost(m)){stock(m);Contraband.stock(m);Gunmen.stock(m);}
    }
    /**
     * The game empties every industry's lists before a save and refills only its own goods after it, and again on load,
     * both after this mod's turn. So the restocking waits for the next frame, which comes even while paused.
     */
    static final class Keeper implements com.fs.starfarer.api.EveryFrameScript {
        private boolean stale=true;
        void wiped(){stale=true;}
        @Override public void advance(float dt){if(stale){stale=false;reconcile();}}
        @Override public boolean runWhilePaused(){return true;}
        @Override public boolean isDone(){return false;}
    }
}
