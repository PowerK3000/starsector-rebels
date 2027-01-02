package upa;

import com.fs.starfarer.api.impl.campaign.ids.Industries;
import exerelin.campaign.intel.groundbattle.*;
import java.util.*;

/**
 * Open ground in a rising: civilian places neither side holds when the fighting starts. They count for nobody until
 * one side has troops there alone. Fighting over them hurts the world, and holding one keeps that side's nerve.
 * The battle saves which places they are (LocalBattle.open); this class holds nothing.
 */
final class NeutralGround {
    static final int OPEN=0, RISING=1, GOVERNMENT=-1;
    /** A battle smaller than this has no ground to spare. */
    static final int SITES=4, TWO=6;
    static final float NERVE=.05f, DAMAGE=.1f;
    static final String MOD="upa_open_ground";
    /** Places people live and work, never anything a garrison would be posted to as a matter of course. */
    private static final Set<String> CIVILIAN=Set.of("commerce","lightindustry","farming","aquaculture","mining","refining");

    private NeutralGround(){}

    /** Which of a battle's places start open: none in a small one, one, or two in a large one. Pure and repeatable. */
    static List<String> pick(List<String> sites,java.util.Random dice){
        List<String> could=new ArrayList<>();
        for(String id:sites)if(CIVILIAN.contains(id))could.add(id);
        Collections.sort(could);
        Collections.shuffle(could,dice);
        int n=sites.size()<SITES?0:sites.size()>=TWO?2:1;
        return new ArrayList<>(could.subList(0,Math.min(n,could.size())));
    }
    /** Who takes an open place with these troops in it. Both sides there, or nobody, leaves it open. Pure. */
    static int claim(boolean rising,boolean government){return rising==government?OPEN:rising?RISING:GOVERNMENT;}
    /** What the map says of a place: open, the side still holding what it took, or nothing. state is null for other places. Pure. */
    static Integer mark(Integer state,boolean heldByAttacker){
        if(state==null)return null;
        if(state==OPEN)return OPEN;
        return (state==RISING)==heldByAttacker?state:null;
    }
    static float nerve(int held){return 1-NERVE*Math.max(0,held);}

    private static String id(IndustryForBattle site){return site.getIndustry().getId();}
    static boolean open(LocalBattle b,IndustryForBattle site){
        return b.open!=null&&Integer.valueOf(OPEN).equals(b.open.get(id(site)));
    }
    /** Places that count towards who is winning. */
    static int counted(LocalBattle b){
        int n=0;
        for(IndustryForBattle site:b.getIndustries())if(!open(b,site))n++;
        return n;
    }
    /** At the opening muster of a rising: choose the places and clear them. Underground battles have none. */
    static void start(LocalBattle b){
        // A battle already under way, loaded from an older save, keeps its ground as it is. Nexerelin's first turn is 1.
        if(b.open!=null||b.getTurnNum()>1||!b.localAttacker()||Rebels.p==null||!Rebels.p.on("neutralGround"))return;
        b.open=new LinkedHashMap<>();
        List<String> sites=new ArrayList<>();
        for(IndustryForBattle site:b.getIndustries())sites.add(id(site));
        var dice=SpaceRules.dice(b.getMarket().getId(),b.epoch,30);
        for(String site:pick(sites,dice))b.open.put(site,OPEN);
        clear(b,b.getSide(true).getUnits());
        clear(b,b.getSide(false).getUnits());
        if(!b.open.isEmpty())LocalBattle.LOG.info("Rebels: open ground at "+b.getMarket().getId()+": "+b.open.keySet());
    }
    /** Moves newly raised troops out of places nobody has taken yet, so that taking one is always a march. */
    static void clear(LocalBattle b,List<GroundUnit> units){
        if(b.open==null||b.open.isEmpty())return;
        List<IndustryForBattle> other=new ArrayList<>();
        for(IndustryForBattle site:b.getIndustries())if(!open(b,site))other.add(site);
        if(other.isEmpty())return;
        int next=0;
        for(GroundUnit unit:new ArrayList<>(units)){
            IndustryForBattle at=unit.getLocation();
            if(at!=null&&open(b,at))unit.setLocation(other.get(next++%other.size()));
        }
    }
    /** After a day's fighting: anyone alone in an open place takes it. */
    static void day(LocalBattle b){
        if(b.open==null||b.open.isEmpty())return;
        Politics v=b.front();
        for(IndustryForBattle site:b.getIndustries()){
            Integer state=b.open.get(id(site));
            if(state==null)continue;
            boolean rising=false,government=false;
            for(GroundUnit unit:site.getUnits())if(unit.isAttacker())rising=true;else government=true;
            if(rising&&government&&v!=null)v.damage=Politics.cap(v.damage+DAMAGE);
            if(state!=OPEN)continue;
            int taken=claim(rising,government);
            if(taken==OPEN)continue;
            b.open.put(id(site),taken);
            if(v!=null)Dispatch.field(v,"Open ground taken",(taken==RISING?b.movement():"The garrison")+" got to "+site.getName()+" first.");
        }
    }
    /** How many once open places each side holds now, and what that does for its nerve. Set again each day. */
    static int held(LocalBattle b,boolean attacker){
        if(b.open==null)return 0;
        int n=0;
        for(IndustryForBattle site:b.getIndustries()){
            Integer state=b.open.get(id(site));
            if(state!=null&&state==(attacker?RISING:GOVERNMENT)&&site.heldByAttacker==attacker)n++;
        }
        return n;
    }
    static void apply(LocalBattle b){
        if(b.open==null)return;
        for(boolean attacker:new boolean[]{true,false}){
            var mod=b.getSide(attacker).getMoraleDamTakenMod();
            int n=held(b,attacker);
            if(n>0)mod.modifyMult(MOD,nerve(n),"Won over the neighborhoods");
            else mod.unmodifyMult(MOD);
        }
    }
    /** The names of the places still open, or null when there are none. */
    static String names(LocalBattle b){
        List<String> out=new ArrayList<>();
        for(IndustryForBattle site:b.getIndustries())if(open(b,site))out.add(site.getName());
        return out.isEmpty()?null:String.join(" and ",out);
    }
}
