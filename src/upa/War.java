package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.EconomyTickListener;
import java.util.*;
import static upa.Rebels.*;

/**
 * The war division's saved book and month end: peace talks, hidden anchorages and victors falling out. Kept under its
 * own persistent key, so no older record changes shape. Registered after Rebels, so each month it reads a world as
 * the month left it.
 */
final class War implements EconomyTickListener {
    static final String KEY="rebels.war";

    /** Everything here is created on demand: XStream skips initializers, and older saves hold none of it. */
    static final class Book {
        Map<String,Talks> talks;
        Map<String,Talks> talks(){if(talks==null)talks=new LinkedHashMap<>();return talks;}
        Map<String,Anchorage> hidden;
        Map<String,Anchorage> hidden(){if(hidden==null)hidden=new LinkedHashMap<>();return hidden;}
        Map<String,Split> splits;
        Map<String,Split> splits(){if(splits==null)splits=new LinkedHashMap<>();return splits;}
        /** The war (Politics.epoch) whose victors have been looked at, by world. */
        Map<String,Integer> seen;
        Map<String,Integer> seen(){if(seen==null)seen=new LinkedHashMap<>();return seen;}
        /** How powers feel about each other (Alliance), by AllianceRules.pairKey. */
        Map<String,Alliance.Bond> bonds;
        Map<String,Alliance.Bond> bonds(){if(bonds==null)bonds=new LinkedHashMap<>();return bonds;}
        /** Whether the alliances a save already had have been marked to keep. */
        boolean alliancesSeen;
    }

    /** One thing the player can say in a conversation. refusal: why it is greyed out, or null when it can be chosen. */
    record Choice(String id,String label,String tooltip,String refusal){}

    static Book book(){
        Book b=(Book)sector().getPersistentData().get(KEY);
        if(b==null){b=new Book();sector().getPersistentData().put(KEY,b);}
        return b;
    }
    static void install(){
        sector().getListenerManager().addListener(new War(),true);
        run("anchorage repair",Anchorage::repair);
    }

    @Override public void reportEconomyTick(int i){}
    @Override public void reportEconomyMonthEnd(){
        if(sector().isInNewGameAdvance()||data()==null||!p.on("movement")||data().turn<=grace())return;
        run("peace talks",Talks::monthAll);
        run("hidden anchorages",Anchorage::monthAll);
        run("victors falling out",Split::monthAll);
    }
    /** One part failing must not cost the others their month, and is never silent. */
    static void run(String name,Runnable part){
        try{part.run();}
        catch(RuntimeException ex){Global.getLogger(War.class).error("Rebels: the month's "+name+" failed",ex);}
    }
    static MarketAPI market(String id){return sector().getEconomy().getMarket(id);}
    static float credits(){return sector().getPlayerFleet().getCargo().getCredits().get();}
    static void pay(int amount){sector().getPlayerFleet().getCargo().getCredits().subtract(amount);}
    static void earn(int amount){sector().getPlayerFleet().getCargo().getCredits().add(amount);}
    static void standing(String faction,float by){
        var f=sector().getFaction(faction);
        if(f!=null&&!f.isPlayerFaction())f.adjustRelationship(com.fs.starfarer.api.impl.campaign.ids.Factions.PLAYER,by);
    }
    static String money(int amount){return String.format("%,d",amount);}
    /** Why an option that costs this much is greyed out, or null when the player can pay. */
    static String afford(int cost){return credits()>=cost?null:"You don't have "+money(cost)+" credits.";}
    /** News the player hears wherever they are, when they have something to do with this world. */
    static void tell(MarketAPI m,boolean involved,String line){
        data().note(line);
        if(involved)say(line);
    }
    /** The player has a cell on this world, awake or not. */
    static boolean involved(MarketAPI m){return founded()&&Underground.player(m)!=null;}
}
