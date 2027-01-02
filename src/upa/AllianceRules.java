package upa;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Engine-free decision rules for the United Persean Alliance.
 * Kept free of Starsector and Nexerelin types so AllianceTrial can verify every rule standalone.
 */
final class AllianceRules {
    static final String NAME = "United Persean Alliance";
    static final String IND = "independent";
    static final String PLAYER = "player";
    static final int IND_MIN_NATIONS = 3;
    /** Matches Starsector RepLevel.FRIENDLY.getMin(). */
    static final float FRIENDLY_MIN = 0.49f;
    /** Matches Starsector RepLevel.WELCOMING.getMin(). */
    static final float WELCOMING_MIN = 0.24f;
    static final float WELCOMING_TARGET = 0.25f;
    /** Matches Nexerelin AllianceManager.HOSTILE_THRESHOLD. */
    static final float HOSTILE_THRESHOLD = 0.49f;

    /**
     * Pairwise relation lookup supplied by the campaign layer or tests.
     * {@code hostile} defaults to {@code <= -HOSTILE_THRESHOLD} so lambdas work cleanly, while campaign adapters can
     * override it to report explicit war/hostility state.
     */
    @FunctionalInterface
    interface Relations {
        float rel(String a, String b);

        default boolean hostile(String a, String b) {
            return rel(a, b) <= -HOSTILE_THRESHOLD;
        }
    }

    /** Canonical symmetric key for a distinct pair of faction IDs. */
    static String pairKey(String a, String b) {
        if (a == null || b == null || a.equals(b)) return null;
        return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
    }

    /**
     * Two freed nations that broke from the same ruler start Welcoming once; weldedPairs prevents re-nudging
     * if their relationship later drifts apart.
     */
    static boolean shouldWelcomeSameRuler(String slotA, String slotB, String rulerA, String rulerB,
                                          Set<String> weldedPairs) {
        if (!NationSlots.contains(slotA) || !NationSlots.contains(slotB)) return false;
        if (rulerA == null || rulerA.isBlank() || !rulerA.equals(rulerB)) return false;
        if (weldedPairs == null) return false;
        String key = pairKey(slotA, slotB);
        return key != null && !weldedPairs.contains(key);
    }

    /** True if factionId is hostile to any other non-null member in members. */
    static boolean anyHostile(String factionId, Collection<String> members, Relations r) {
        if (factionId == null || members == null || r == null) return false;
        for (String member : members) {
            if (member != null && !member.equals(factionId) && r.hostile(factionId, member)) return true;
        }
        return false;
    }

    /** Arithmetic mean relation of factionId toward other non-null members; 0f when empty or null (fail-closed). */
    static float averageRel(String factionId, Collection<String> members, Relations r) {
        if (factionId == null || members == null || r == null) return 0f;
        double sum = 0d;
        int count = 0;
        for (String member : members) {
            if (member != null && !member.equals(factionId)) {
                sum += r.rel(factionId, member);
                count++;
            }
        }
        return count == 0 ? 0f : (float) (sum / count);
    }

    // ---- Inclination: how much two powers feel like standing together, 0 to 100 ----
    static final float BASE=30, ASK=62, ACCEPT=55, LEAVE=35;
    /** How far a pair moves towards what events justify each month, and the chance luck behind it. */
    static final float DRIFT=.15f, NOISE=3, DOUBT=8;
    /** Monthly chance an unaligned nation thinks about asking, and that an unhappy member walks out. */
    static final float CONSIDER=.25f, WALK=.2f;
    /** Months a fight side by side and a broken promise are remembered, and before a refused nation asks again. */
    static final int AID_MEMORY=24, BROKEN_MEMORY=36, COOLDOWN=12, FRIENDSHIP=36;

    /** What stands between two powers this month. aidAge and brokenAge are months since, or -1 for never. */
    record Facts(boolean sameRuler,boolean sharedFear,int aidAge,float relation,int friendMonths,boolean sameWorld,
                 int brokenAge,boolean playerFriend,boolean hostile){}

    /** Where events are pushing a pair. */
    static float target(Facts f){
        if(f.hostile())return 0;
        float t=BASE+f.relation()*25+Math.min(FRIENDSHIP,f.friendMonths())*.5f;
        if(f.sameRuler())t+=15;
        if(f.sharedFear())t+=18;
        if(f.aidAge()>=0&&f.aidAge()<=AID_MEMORY)t+=20;
        if(f.sameWorld())t-=15;
        if(f.brokenAge()>=0&&f.brokenAge()<=BROKEN_MEMORY)t-=30;
        if(f.playerFriend())t+=6;
        return Math.max(0,Math.min(100,t));
    }
    /** One month's movement. roll, from 0 to 1, is luck. */
    static float drift(float pull,float target,float roll){
        return Math.max(0,Math.min(100,pull+(target-pull)*DRIFT+(roll*2-1)*NOISE));
    }
    /** What a power's own nature adds to what it feels for anybody. character: a NationCharacter name, or null. */
    static float temper(String character,int worlds){
        float t=0;
        if("FEDERALIST".equals(character))t+=12;
        else if("LIBERATOR".equals(character))t+=8;
        else if("RECLUSE".equals(character))t-=25;
        if(worlds>=3)t-=15;
        return t;
    }

    /** The campaign, as far as deciding goes. */
    interface Ground {
        /** Living free nations, the ones that can ask. */
        List<String> nations();
        /** Every alliance, as its members. */
        List<List<String>> blocs();
        float pull(String a,String b);
        float temper(String id);
        boolean hostile(String a,String b);
        /** Whether asker was turned down by that power too recently to ask again. */
        boolean cooling(String asker,String other);
        /** A vassal: its overlord speaks for it, so it neither asks nor leaves. */
        default boolean tied(String id){return false;}
        /** Whether that alliance's cause is one the asker can hold to. */
        default boolean fits(String asker,int bloc){return true;}
        /** A member of an alliance that was there before the save knew about consent. */
        default boolean bound(String id,int bloc){return false;}
    }
    enum Kind{FOUND,JOIN,REFUSED,LEAVE}
    /** a asked, or left; b was asked; bloc is the alliance concerned, or -1. */
    record Move(Kind kind,String a,String b,int bloc){}

    static int blocOf(List<List<String>> blocs,String id){
        for(int i=0;i<blocs.size();i++)if(blocs.get(i).contains(id))return i;
        return -1;
    }
    /** What one power feels towards a group: its mean pull to the others there, coloured by its own nature. */
    static float will(Ground g,String id,Collection<String> others){
        float sum=0;int n=0;
        for(String o:others)if(!o.equals(id)){sum+=g.pull(id,o);n++;}
        return n==0?0:sum/n+g.temper(id);
    }
    /** At most one thing happens in a month. Somebody unhappy leaves, or somebody asks and is welcomed or refused. */
    static Move decide(Ground g,java.util.Random dice){
        List<List<String>> blocs=g.blocs();
        for(String id:g.nations()){
            int in=blocOf(blocs,id);
            if(in>=0&&!g.tied(id)&&!g.bound(id,in)&&will(g,id,blocs.get(in))<LEAVE&&dice.nextFloat()<WALK)return new Move(Kind.LEAVE,id,null,in);
        }
        List<String> free=new ArrayList<>();
        for(String id:g.nations())if(blocOf(blocs,id)<0&&!g.tied(id))free.add(id);
        java.util.Collections.shuffle(free,dice);
        for(String asker:free){
            if(dice.nextFloat()>=CONSIDER)continue;
            String best=null;int bloc=-1;float most=ASK;
            for(String other:free){
                if(other.equals(asker)||g.hostile(asker,other)||g.cooling(asker,other))continue;
                float w=will(g,asker,List.of(other));
                if(w>=most){most=w;best=other;bloc=-1;}
            }
            for(int i=0;i<blocs.size();i++){
                List<String> members=blocs.get(i);
                if(members.isEmpty()||!g.fits(asker,i)||anyHostile(asker,members,(x,y)->g.hostile(x,y)?-1:0)||g.cooling(asker,members.get(0)))continue;
                float w=will(g,asker,members);
                if(w>=most){most=w;best=members.get(0);bloc=i;}
            }
            if(best==null)continue;
            // The other side makes up its own mind, by its own nature.
            float theirs=0;
            if(bloc<0)theirs=will(g,best,List.of(asker));
            else{for(String m:blocs.get(bloc))theirs+=will(g,m,List.of(asker));theirs/=blocs.get(bloc).size();}
            if(theirs+(dice.nextFloat()*2-1)*DOUBT<ACCEPT)return new Move(Kind.REFUSED,asker,best,bloc);
            return new Move(bloc<0?Kind.FOUND:Kind.JOIN,asker,best,bloc);
        }
        return null;
    }

    /**
     * Whether an alliance may be made between two sides, by whatever road. Nothing to say unless a freed nation is on
     * one of them. Each side has to want it as it would in decide, and no freed nation is carried along unwilling.
     * The player speaks for himself.
     */
    static boolean consents(Ground g,Collection<String> askers,Collection<String> asked,boolean playerAsks){
        if(countFreedMembers(askers)+countFreedMembers(asked)==0)return true;
        for(String a:askers)for(String b:asked)if(!a.equals(b)&&g.hostile(a,b))return false;
        return (playerAsks||feeling(g,askers,asked)>=ASK)&&feeling(g,asked,askers)>=ACCEPT
            &&eachNation(g,askers,asked)&&eachNation(g,asked,askers);
    }
    private static float feeling(Ground g,Collection<String> side,Collection<String> toward){
        float sum=0;int n=0;
        for(String id:side)if(!PLAYER.equals(id)){sum+=will(g,id,toward);n++;}
        return n==0?Float.MAX_VALUE:sum/n;
    }
    private static boolean eachNation(Ground g,Collection<String> side,Collection<String> toward){
        for(String id:side)if(NationSlots.contains(id)&&will(g,id,toward)<ACCEPT)return false;
        return true;
    }

    /**
     * Who is asking and who is asked in one of Nexerelin's alliance actions. one and two are the alliances it names,
     * or null; other is the faction it names, which is the asker itself when the asker is applying to join.
     */
    static List<Collection<String>> sides(String asker,String other,Collection<String> one,Collection<String> two){
        if(two!=null&&one!=null)return one.contains(asker)?List.of(one,two):List.of(two,one);
        if(one==null)return List.of(List.of(asker),List.of(other));
        return asker.equals(other)?List.of(List.of(asker),one):List.of(one,List.of(other));
    }

    /** Counts distinct freed-nation slots, excluding "independent", "player", and major factions. */
    static int countFreedMembers(Collection<String> members) {
        if (members == null || members.isEmpty()) return 0;
        Set<String> freed = new HashSet<>();
        for (String member : members) {
            if (NationSlots.contains(member)) freed.add(member);
        }
        return freed.size();
    }

    /** Independents join only with enough free nations inside, a reason of their own and the inclination. */
    static boolean independentsJoin(Collection<String> members,boolean reason,float will){
        return members!=null&&!members.contains(IND)&&countFreedMembers(members)>=IND_MIN_NATIONS&&reason&&will>=ASK;
    }

    /** Reverts war hostility dragged in by an alliance vote so Independents sit out unless already hostile or attacked. */
    static boolean shouldRevertVoteHostility(boolean wasHostileBefore, boolean isHostileNow, boolean directlyAttacked) {
        return !wasHostileBefore && isHostileNow && !directlyAttacked;
    }

    /** True when a recorded diplomatic event is between the Independents and one of the powers a vote set against them. */
    static boolean warOnIndependents(Set<String> parties, Collection<String> foes) {
        if (parties == null || foes == null || !parties.contains(IND)) return false;
        for (String foe : foes) if (parties.contains(foe)) return true;
        return false;
    }

    /** Prevents Independent ports from triggering an accidental Nexerelin alliance victory. */
    static boolean countsForVictory(String factionId, boolean playableFaction) {
        return playableFaction && !IND.equals(factionId);
    }

}
