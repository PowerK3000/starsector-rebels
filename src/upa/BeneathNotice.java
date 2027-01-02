package upa;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.Nex_MarketCMD;
import exerelin.campaign.DiplomacyManager;
import exerelin.campaign.InvasionRound;
import exerelin.campaign.ai.StrategicAI;
import exerelin.campaign.ai.StrategicAIListener;
import exerelin.campaign.ai.action.StrategicAction;
import exerelin.campaign.ai.action.StrategicActionDelegate;
import exerelin.campaign.ai.concern.StrategicConcern;
import exerelin.campaign.ai.concern.VulnerableFactionConcern;
import exerelin.campaign.fleets.InvasionFleetManager;
import exerelin.campaign.intel.fleets.OffensiveFleetIntel;
import exerelin.campaign.intel.raid.BaseStrikeIntel;
import exerelin.utilities.InvasionListener;
import exerelin.utilities.NexConfig;
import exerelin.utilities.NexFactionConfig;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Supplier;
import static upa.Rebels.*;

/**
 * Newborn nations are not worth a fleet to the major powers: no war declared on them, no invasion, no raid. Trade and
 * talk go on. The power a nation broke from is the exception, its allies may share its war but send nothing, and a
 * nation that provokes a power loses the protection against that one. Outlaws never ignore anybody. A war is stopped
 * before it starts by a floor on the two sides' relations, and the protection never ends a war already under way.
 */
final class BeneathNotice implements EveryFrameScript,StrategicAIListener,InvasionListener {
    /** "power|nation" pairs held back from war, so the hold is lifted exactly where it was put. */
    static final String KEY="rebels.beneathNotice";
    /** Set once the wars of the save have been taken note of. Cleared while the notice is off. */
    static final String KEPT=KEY+".kept";
    /** Floors put on Nexerelin's configs, "nation|power". Static like the configs, which outlive a loaded save. */
    private static final Set<String> floored=new HashSet<>();
    /** Starts due, so the floors are back on before the first day has passed. */
    private transient float days=1;

    /** An attack being mounted: who, on whose world, and how to call it off. */
    record Fleet(String attacker,String target,Runnable stop){}

    // Trials replace these, because the real ones need all of Nexerelin.
    static Supplier<List<Fleet>> fleets=BeneathNotice::mounted;
    static BiConsumer<String,String> holdBack=(a,b)->DiplomacyManager.getManager().getDiplomacyBrain(a).addCeasefire(b);
    static BiPredicate<String,String> ceasefire=(a,b)->DiplomacyManager.getManager().getDiplomacyBrain(a).hasCeasefireWith(b);
    static BiConsumer<String,String> release=(a,b)->DiplomacyManager.getManager().getDiplomacyBrain(a).getCeasefires().remove(b);

    /** A nation's lowest standing with each power, which Nexerelin applies before it looks for a war. Never saved. */
    static Function<String,Map<String,Float>> floors=nation->{
        NexFactionConfig config=NexConfig.getFactionConfig(nation,false);
        return config==null?null:config.minRelationships;
    };
    static Supplier<List<Fleet>> strikes=BeneathNotice::strikesMounted;

    private static void floor(String nation,String power){
        Map<String,Float> min=floors.apply(nation);
        // A floor someone else set is theirs to keep.
        if(min!=null&&!min.containsKey(power)){min.put(power,Nations.BITTER);floored.add(nation+"|"+power);}
    }
    private static void lift(String nation,String power){
        if(!floored.remove(nation+"|"+power))return;
        Map<String,Float> min=floors.apply(nation);
        if(min!=null)min.remove(power);
    }
    static void liftAll(){
        for(String pair:new ArrayList<>(floored)){String[] two=pair.split("\\|",2);lift(two[0],two[1]);}
    }

    static void install(){
        liftAll();
        BeneathNotice watch=new BeneathNotice();
        sector().getListenerManager().addListener(watch,true);
        sector().addTransientScript(watch);
    }
    static boolean on(){return Nations.on()&&p.on("beneathNotice");}

    static boolean newborn(String slot){
        if(!Nations.isSlot(slot))return false;
        Nations.Identity n=Nations.holder(slot);
        return n!=null&&!n.grown;
    }
    private static boolean hostile(String a,String b){
        FactionAPI f=sector().getFaction(a);
        return f!=null&&f.isHostileTo(b);
    }
    /** Does this power pay the newborn no mind? False for the one it broke from, outlaws and anyone it has provoked. */
    static boolean barred(String power,String nation){
        if(power==null||nation==null||power.equals(nation)||!on()||!newborn(nation))return false;
        if(Factions.PLAYER.equals(power)||newborn(power)||Nations.outlaw.test(power)||power.equals(Nations.ruler(nation)))return false;
        Nations.Identity n=Nations.holder(nation);
        if(n.provoked!=null&&n.provoked.contains(power)||n.standing!=null&&n.standing.contains(power))return false;
        // Standing with its enemy is choosing a side.
        for(FactionAPI other:sector().getAllFactions()){
            String id=other.getId();
            if(!id.equals(nation)&&!id.equals(power)&&Nations.allied.test(nation,id)&&hostile(power,id))return false;
        }
        return true;
    }
    /** An ally of the old ruler may be at war beside it, on paper. */
    static boolean onPaper(String power,String nation){
        String ruler=Nations.ruler(nation);
        return ruler!=null&&Nations.allied.test(power,ruler)&&hostile(ruler,nation);
    }
    /** Held back for either reason: the nation is beneath this power's notice, or this is its old ruler under truce. */
    static boolean leftAlone(String power,String nation){return barred(power,nation)||OldRulerTruce.holds(nation,power);}
    /** The nation attacked this power or took a world from it: it has that power's attention from now on. */
    static void provoke(String nation,String power){
        if(OldRulerTruce.holds(nation,power))OldRulerTruce.broken(nation);
        // Recorded for grown nations too: an aggressor does not get the protection back by losing.
        if(!on()||!Nations.isSlot(nation)||power==null||power.equals(nation)||power.equals(Nations.ruler(nation)))return;
        Nations.Identity n=Nations.holder(nation);
        if(n==null)return;
        if(n.provoked==null)n.provoked=new LinkedHashSet<>();
        n.provoked.add(power);
        lift(nation,power);
    }

    @SuppressWarnings("unchecked")
    static Set<String> held(){
        Set<String> all=(Set<String>)sector().getPersistentData().get(KEY);
        if(all==null){all=new LinkedHashSet<>();sector().getPersistentData().put(KEY,all);}
        return all;
    }

    /**
     * A war under way with a power that is free to fight one (the nation was grown, had provoked it or had chosen a side),
     * or one already in the save when the notice first sees it, is left to run until peace.
     */
    private static void keepWars(Set<String> nations){
        boolean first=!Boolean.TRUE.equals(sector().getPersistentData().get(KEPT));
        for(String nation:nations){
            Nations.Identity n=Nations.holder(nation);
            if(n==null)continue;
            for(FactionAPI power:sector().getAllFactions()){
                String id=power.getId();
                if(id.equals(nation)||id.equals(Nations.ruler(nation)))continue;
                if(!power.isHostileTo(nation)){if(n.standing!=null)n.standing.remove(id);}
                else if(first||!barred(id,nation)){
                    if(n.standing==null)n.standing=new LinkedHashSet<>();
                    n.standing.add(id);
                }
            }
        }
        sector().getPersistentData().put(KEPT,true);
    }

    static void sweep(){
        if(data()==null)return;
        Set<String> held=held();
        Set<String> nations=new TreeSet<>(Nations.occupied(null));
        boolean notice=on(),any=notice||OldRulerTruce.on();
        if(!notice)sector().getPersistentData().remove(KEPT);
        if(any){
            List<Fleet> coming=new ArrayList<>(fleets.get());
            coming.addAll(strikes.get());
            for(Fleet f:coming)provoke(f.attacker(),f.target());
            if(notice)keepWars(nations);
            for(Fleet f:coming)if(leftAlone(f.attacker(),f.target()))f.stop().run();
        }
        Set<String> keep=new LinkedHashSet<>(),floor=new HashSet<>();
        if(any)for(String nation:nations){
            for(FactionAPI power:sector().getAllFactions()){
                String id=power.getId();
                if(!OldRulerTruce.holds(nation,id)&&(!barred(id,nation)||onPaper(id,nation)))continue;
                floor(nation,id);floor.add(nation+"|"+id);
                // The floor stops Nexerelin declaring one. This catches anything that set the relation directly.
                if(power.isHostileTo(nation))power.setRelationship(nation,Nations.BITTER);
                // A ceasefire Nexerelin made itself is not ours to record, or we would take it away on release.
                if(held.contains(id+"|"+nation)||!ceasefire.test(id,nation)&&!ceasefire.test(nation,id)){
                    holdBack.accept(id,nation);holdBack.accept(nation,id);
                    keep.add(id+"|"+nation);
                }
            }
        }
        for(String pair:new ArrayList<>(floored))if(!floor.contains(pair)){String[] two=pair.split("\\|",2);lift(two[0],two[1]);}
        for(String pair:held)if(!keep.contains(pair)){
            String[] two=pair.split("\\|",2);
            release.accept(two[0],two[1]);release.accept(two[1],two[0]);
        }
        held.clear();held.addAll(keep);
    }

    /** Every attack Nexerelin is running. One the player ordered counts as provocation but is never called off. */
    private static List<Fleet> mounted(){
        return attacks(InvasionFleetManager.getManager().getActiveIntelCopy());
    }
    /** Base strikes are left off Nexerelin's list of running attacks, so they are read from the intel. */
    private static List<Fleet> strikesMounted(){
        List<OffensiveFleetIntel> all=new ArrayList<>();
        for(var i:sector().getIntelManager().getIntel(BaseStrikeIntel.class))all.add((OffensiveFleetIntel)i);
        for(var i:sector().getIntelManager().getCommQueue(BaseStrikeIntel.class))all.add((OffensiveFleetIntel)i);
        return attacks(all);
    }
    private static List<Fleet> attacks(List<OffensiveFleetIntel> running){
        List<Fleet> out=new ArrayList<>();
        for(OffensiveFleetIntel i:running){
            if(i.getOutcome()!=null||i.isEnding()||i.isEnded()||i.getFaction()==null||i.getTarget()==null)continue;
            out.add(new Fleet(i.getFaction().getId(),i.getTarget().getFactionId(),
                i.isPlayerSpawned()?()->{}:()->i.terminateEvent(OffensiveFleetIntel.OffensiveOutcome.NO_LONGER_HOSTILE)));
        }
        return out;
    }

    // ---- The strategic AI: what a power does not notice, it does not plan against ----
    private static String about(StrategicConcern c){
        if(c==null)return null;
        if(c.getMarket()!=null)return c.getMarket().getFactionId();
        return c.getFaction()==null?null:c.getFaction().getId();
    }
    @Override public boolean allowConcern(StrategicAI ai,StrategicConcern c){return plans(ai.getFactionId(),c);}
    @Override public boolean allowAction(StrategicAI ai,StrategicAction action){return allows(ai.getFactionId(),action);}
    static boolean plans(String power,StrategicConcern c){
        if(c instanceof BeneathNoticeConcern||!leftAlone(power,about(c)))return true;
        var def=c.getDef();
        return !(c instanceof VulnerableFactionConcern||def.hasTag("canInvade")||def.hasTag("canRaid")||def.hasTag("canDeclareWar")||def.hasTag("canSatBomb"));
    }
    static boolean allows(String power,StrategicAction action){
        var def=action.getDef();
        if(!def.hasTag("unfriendly")&&!def.hasTag("aggressive"))return true;
        String target=action.getFaction()!=null?action.getFaction().getId():about(action.getConcern());
        return !leftAlone(power,target);
    }
    @Override public void reportAIAdded(String factionId,StrategicAI ai){}
    @Override public void reportAIRemoved(String factionId,StrategicAI ai){}
    @Override public void reportStrategyMeetingHeld(StrategicAI ai){}
    @Override public void reportConcernAdded(StrategicAI ai,StrategicConcern concern){}
    @Override public void reportConcernUpdated(StrategicAI ai,StrategicConcern concern){}
    @Override public void reportConcernRemoved(StrategicAI ai,StrategicConcern concern){}
    /**
     * Some actions only choose their target as they start, after allowAction has passed them. Calling one off here also
     * catches pirates hired by a power, whose fleet would otherwise look like the pirates' own.
     */
    @Override public void reportActionAdded(StrategicAI ai,StrategicAction action){
        if(!allows(ai.getFactionId(),action))action.abort();
    }
    @Override public void reportActionPriorityUpdated(StrategicAI ai,StrategicAction action){}
    @Override public void reportActionUpdated(StrategicAI ai,StrategicAction action,StrategicActionDelegate.ActionStatus status){}
    @Override public void reportActionCancelled(StrategicAI ai,StrategicAction action){}

    // ---- Taking a world is noticed ----
    @Override public void reportMarketTransfered(MarketAPI market,FactionAPI newOwner,FactionAPI oldOwner,boolean playerInvolved,
            boolean isCapture,List<String> factionsToNotify,float repChangeStrength){
        // Only a capture: a world handed over, or one rising to join, is nobody's defeat.
        if(isCapture&&newOwner!=null&&oldOwner!=null)provoke(newOwner.getId(),oldOwner.getId());
    }
    @Override public void reportInvadeLoot(InteractionDialogAPI dialog,MarketAPI market,Nex_MarketCMD.TempDataInvasion actionData,CargoAPI cargo){}
    @Override public void reportInvasionRound(InvasionRound.InvasionRoundResult result,CampaignFleetAPI fleet,MarketAPI defender,float atkStr,float defStr){}
    @Override public void reportInvasionFinished(CampaignFleetAPI fleet,FactionAPI attackerFaction,MarketAPI market,float numRounds,boolean success){}

    @Override public void advance(float amount){
        days+=sector().getClock().convertToDays(amount);
        if(days<1)return;
        days%=1;
        try{sweep();}catch(RuntimeException ex){Global.getLogger(BeneathNotice.class).error("Rebels: could not keep the powers off the newborn nations",ex);}
    }
    @Override public boolean isDone(){return false;}
    @Override public boolean runWhilePaused(){return false;}
}
