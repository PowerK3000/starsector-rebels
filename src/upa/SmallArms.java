package upa;

import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.SubmarketAPI;
import com.fs.starfarer.api.campaign.listeners.SubmarketUpdateListener;
import com.fs.starfarer.api.impl.campaign.ids.Submarkets;
import static upa.Rebels.*;

/**
 * Rifles for a cell that has few marines: a black-market commodity outside the economy. A crate handed to a network is
 * booked as one supply, which arms {@link Underground#ARMED_PER_SUPPLY} fighters, so no muster rule changes.
 * The commodity id is in saves, so it is permanent.
 */
public final class SmallArms implements SubmarketUpdateListener {
    public static final String ID="upa_small_arms";
    /** Market memory: set for a month after a restock, so buying the shelf empty does not refill it on the next visit. */
    static final String RESTOCKED="$upa_small_arms_stocked";
    static final float RESTOCK_DAYS=30;
    /** Below this many trained marines a gun run asks for small arms; from here on, heavy armaments. */
    static final int FEW_MARINES=50;

    /** Crates a black market aims to hold. Twice what a gun run from a world of the same size asks for. */
    static int target(int size){return size<3?0:20+10*size;}
    static int topUp(int held,int size){return Math.max(0,target(size)-Math.max(0,held));}
    static boolean stocks(boolean blackMarket,boolean playerOwned,boolean playerFaction,boolean hidden,boolean ours){
        return blackMarket&&!playerOwned&&!playerFaction&&!hidden&&!ours;
    }
    static boolean preferred(int marines){return marines<FEW_MARINES;}
    /** Crates a network can take now: what the fleet carries beyond what a job is waiting for, up to its storage room. */
    static int handable(int carried,int reserved,int room){
        return Math.max(0,Math.min(carried-Math.max(0,reserved),room));
    }

    @Override public void reportSubmarketCargoAndShipsUpdated(SubmarketAPI sub){
        if(sub==null||sub.getPlugin()==null)return;
        MarketAPI m=sub.getMarket();
        if(m==null||!stocks(Submarkets.SUBMARKET_BLACK.equals(sub.getSpecId()),m.isPlayerOwned(),
            m.getFaction().isPlayerFaction(),m.isHidden(),ShadowColony.isGhost(m)))return;
        if(mem(m).contains(RESTOCKED))return;
        CargoAPI cargo=sub.getCargo();
        if(cargo==null)return;
        int add=topUp((int)cargo.getCommodityQuantity(ID),m.getSize());
        if(add>0)cargo.addCommodity(ID,add);
        mem(m).set(RESTOCKED,true,RESTOCK_DAYS);
    }

    public static int carried(){return (int)Sanctuary.cargo().getCommodityQuantity(ID);}
    private static Underground taker(MarketAPI m){
        Underground u=Underground.player(m);
        return u==null||u.frozen||Underground.paused(u)?null:u;
    }
    /** The Cell Leader's menu line, or null when there is nothing to hand over. reserved: crates a gun run here needs. */
    public static String option(MarketAPI m,int reserved){
        Underground u=taker(m);
        int spare=u==null?0:carried()-Math.max(0,reserved);
        if(spare<=0)return null;
        // With a full depot the choice stays, so that the leader can say why.
        int n=handable(carried(),reserved,Ledger.room(u));
        return "Hand over "+(n>0?Words.count(n,"crate","crates")+" of small arms":"small arms");
    }
    /** Moves the crates into the network's supplies and says what happened. */
    public static String handOver(MarketAPI m,int reserved){
        Underground u=taker(m);
        if(u==null)return "The network here can't take them now.";
        int room=Ledger.room(u), n=handable(carried(),reserved,room);
        if(n<=0)return room<=0?"There's no room left to store them. A bigger Underground Depot would help.":"You have no small arms to spare.";
        CargoAPI cargo=Sanctuary.cargo();
        cargo.removeCommodity(ID,n);
        int got=Ledger.depositSupplies(u,Ledger.Source.FLEET_CARGO,n,"Small arms");
        // Room was read just above, so this only returns crates if storage changed in between.
        if(got<n)cargo.addCommodity(ID,n-got);
        return Words.count(got,"crate","crates")+" of small arms went into the network's supplies, enough to arm "
            +got*Underground.ARMED_PER_SUPPLY+" fighters.";
    }
}
