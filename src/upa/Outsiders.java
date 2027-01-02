package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import exerelin.campaign.AllianceManager;
import exerelin.campaign.intel.groundbattle.*;
import exerelin.utilities.NexUtilsMarket;
import java.util.*;
import static upa.Rebels.*;

/**
 * The people of a world when somebody from outside invades it. Nexerelin's rebels rise during an invasion only where
 * one of its own rebellions is running, and ours replace those, so without this nobody would. Loyalty decides whose
 * side they take: a world that hates its government helps the invader land, and a loyal one won't stay quiet under an
 * occupier who holds the ground too long. They come from the crowd, not from a network's books. Never saved.
 */
final class Outsiders implements GroundBattleCampaignListener {
    /** On the market while a battle runs: the militia it started with, and how many times its people have risen since. */
    static final String MILITIA="$rebelsMilitia", WAVES="$rebelsWaves";

    public void reportBattleStarted(GroundBattleIntel b){
        try{started(b);}catch(RuntimeException ex){Global.getLogger(Outsiders.class).error("Rebels: nobody could rise at "+b.getMarket().getId(),ex);}
    }
    private static boolean ours(GroundBattleIntel b){return b instanceof LocalBattle||p==null||!p.on("invasions")||data()==null;}
    private static void started(GroundBattleIntel b){
        MarketAPI m=b.getMarket();
        Politics v=data().worlds.get(m.getId());
        if(ours(b)||v==null||!v.owner.equals(m.getFactionId()))return;
        int militia=0;
        for(GroundUnit u:b.getSide(false).getUnits())if(GroundUnitDef.MILITIA.equals(u.getUnitDefId()))militia+=u.getPersonnelCount();
        mem(m).set(MILITIA,militia,365);mem(m).unset(WAVES);
        // A former ruler coming back is met by Nexerelin's own rebels, who are the same people: only the rest come on top.
        int n=SpaceRules.joiners(v.support,militia);
        for(GroundUnit u:b.getSide(true).getUnits())if(GroundUnitDef.REBEL.equals(u.getUnitDefId()))n-=u.getPersonnelCount();
        if(n<Muster.SMALLEST||m.getFactionId().equals(b.getSide(true).getFaction().getId()))return;
        b.getSide(true).createAndAllocateRebels(n,sector().getFaction(Uprising.RESISTANCE));
        tell(b,m.getName()+" - Rebels have come out to help the invaders.");
    }
    public void reportBattleAfterTurn(GroundBattleIntel b,int turn){
        try{turn(b,turn);}catch(RuntimeException ex){Global.getLogger(Outsiders.class).error("Rebels: no resistance at "+b.getMarket().getId(),ex);}
    }
    private static void turn(GroundBattleIntel b,int turn){
        MarketAPI m=b.getMarket();
        if(ours(b)||b.getOutcome()!=null||!mem(m).contains(MILITIA))return;
        Politics v=data().worlds.get(m.getId());
        int waves=mem(m).getInt(WAVES);
        if(v==null||!SpaceRules.riseDue(turn,m.getSize(),waves))return;
        int held=0,sites=0;
        for(IndustryForBattle i:b.getIndustries()){sites++;if(i.heldByAttacker)held++;}
        // An invader who has taken little is still the garrison's problem, and a former ruler coming back is not an occupier.
        String origin=NexUtilsMarket.getOriginalOwner(m),attacker=b.getSide(true).getFaction().getId();
        if(held*2<sites||origin!=null&&!origin.equals(m.getFactionId())&&AllianceManager.areFactionsAllied(attacker,origin))return;
        mem(m).set(WAVES,waves+1,365);
        int n=SpaceRules.partisans(v.support,mem(m).getInt(MILITIA));
        if(n<Muster.SMALLEST)return;
        raise(b,n);
        tell(b,m.getName()+" - The people are rising against the occupation.");
    }
    /** Behind the invader's lines: they come out where the occupier is standing. */
    private static void raise(GroundBattleIntel b,int n){
        GroundBattleSide side=b.getSide(false);
        List<IndustryForBattle> sites=new ArrayList<>();
        for(IndustryForBattle i:b.getIndustries())if(i.heldByAttacker)sites.add(i);
        Collections.shuffle(sites);
        int units=Math.max(1,n/Math.max(1,b.getUnitSize().getAverageSizeForType(GroundUnitDef.getUnitDef(GroundUnitDef.REBEL))));
        for(int i=0;i<units;i++)side.createUnit(GroundUnitDef.REBEL,side.getFaction(),n/units+(i<n%units?1:0),null).setLocation(sites.get(i%sites.size()));
    }
    /** The player hears it where they are fighting; elsewhere it is only news. */
    private static void tell(GroundBattleIntel b,String line){
        data().note(line);
        if(b.isPlayerInitiated()||b.isPlayerAttacker()!=null)say(line);
    }
    public void reportPlayerJoinedBattle(GroundBattleIntel b){
        try{CarrierRun.offer(b);}catch(RuntimeException ex){Global.getLogger(Outsiders.class).error("Rebels: no carrier runs at "+b.getMarket().getId(),ex);}
    }
    public void reportBattleBeforeTurn(GroundBattleIntel b,int turn){}
    public void reportBattleEnded(GroundBattleIntel b){mem(b.getMarket()).unset(MILITIA);mem(b.getMarket()).unset(WAVES);}
}
