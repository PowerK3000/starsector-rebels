package upa;

import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import static upa.Rebels.*;

/**
 * Rifles for a cell that has few marines. What a crate is worth to a network: it is booked as one supply, which arms
 * {@link Underground#ARMED_PER_SUPPLY} fighters, so no muster rule changes. How the Sector trades it is in ArmsTrade.
 * The commodity id is in saves, so it is permanent.
 */
public final class SmallArms {
    public static final String ID="upa_small_arms";
    /** Below this many trained marines a gun run asks for small arms; from here on, heavy armaments. */
    static final int FEW_MARINES=50;

    static boolean preferred(int marines){return marines<FEW_MARINES;}
    /** Crates a network can take now: what the fleet carries beyond what a job is waiting for, up to its storage room. */
    static int handable(int carried,int reserved,int room){
        return Math.max(0,Math.min(carried-Math.max(0,reserved),room));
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
        int n=handable(carried(),reserved,Ledger.rack(u));
        return "Hand over "+(n>0?Words.count(n,"crate","crates")+" of small arms":"small arms");
    }
    /** Moves the crates into the network's supplies and says what happened. */
    public static String handOver(MarketAPI m,int reserved){
        Underground u=taker(m);
        if(u==null)return "The network here can't take them now.";
        int room=Ledger.rack(u), n=handable(carried(),reserved,room);
        if(n<=0)return room<=0?"There's no room left to store them. A bigger Underground Depot would help.":"You have no small arms to spare.";
        CargoAPI cargo=Sanctuary.cargo();
        cargo.removeCommodity(ID,n);
        int got=Ledger.arm(u,n,false,"Handed over");
        // Room was read just above, so this only returns crates if storage changed in between.
        if(got<n)cargo.addCommodity(ID,n-got);
        return Words.count(got,"crate","crates")+" of small arms went into the network's store. Each one turns "
            +RaidBooks.ARMED_PER_CRATE+" recruits into Insurgents, a few more every month.";
    }
}
