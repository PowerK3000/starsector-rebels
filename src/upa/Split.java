package upa;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.econ.RecentUnrest;
import java.util.*;
import static upa.Rebels.*;

/**
 * The people who won a rising falling out with each other some months later. Only where the rebels really won, and
 * never on a colony of the player's or under an organizer the player seated there. The player can back either side,
 * which is a gamble with the odds shown, pay to get them to share power, or stay out. Saved in War.Book, one record
 * per world.
 */
final class Split {
    static final float CHANCE=.3f;
    /** Months after the victory before the quarrel, at the least and on top, and months it lasts. */
    static final int WAIT=3, WAIT_MORE=3, LENGTH=3;
    static final int CLOSE=15, SPREAD=12;
    static final int BACK_COST=10_000, SHARE_COST=25_000;
    /** A heavy backing costs this many times more, for better odds. */
    static final int HEAVY=3;
    /** A backed side's chances: the start, what each point of strength and a heavy backing add, and the limits. */
    static final float ODDS=.58f, EDGE=.005f, HEAVY_ODDS=.11f, LEAST=.5f, MOST=.75f;
    /** What a winning side sends back for each credit. Below one over MOST, so backing never pays on average. */
    static final float PAYBACK=1.3f;
    enum End{LEADER,RIVAL,SHARED,FIGHT_LEADER,FIGHT_RIVAL}
    private static final String[] QUARRELS={"who runs the port","what to do with the old officials","when to hold elections","who commands the fighters","how the old ruler's property is shared out"};

    String world, owner, leader, rival, portrait, quarrel;
    int epoch, wait, left, mine, theirs;
    /** 1 the player backed the leader, -1 the rival, 0 nobody. */
    int backed;
    boolean open, shared;
    /** What the player has put in, for paying back if events overtake the quarrel; and whether they backed heavily. */
    int paid;
    boolean heavy;
    WarNote note;

    static int cost(int base,int size){return base*Math.max(1,size-2);}
    /** How the quarrel ends. A close one is settled in the street, and the dice lean to the stronger side. Pure. */
    static End end(int mine,int theirs,boolean shared,float roll){
        if(shared)return End.SHARED;
        if(Math.abs(mine-theirs)>=CLOSE)return mine>theirs?End.LEADER:End.RIVAL;
        return roll*Math.max(1,mine+theirs)<mine?End.FIGHT_LEADER:End.FIGHT_RIVAL;
    }
    /** The chance that the side the player backs comes out ahead. strength: that side's; other: the other's. Pure. */
    static float chance(int strength,int other,boolean heavy){
        return Math.max(LEAST,Math.min(MOST,ODDS+(strength-other)*EDGE+(heavy?HEAVY_ODDS:0)));
    }
    /** How a backed quarrel ends: the dice decide for or against the player's side at its chance. Pure. */
    static End backedEnd(int mine,int theirs,int backed,boolean heavy,float roll){
        boolean won=roll<chance(backed>0?mine:theirs,backed>0?theirs:mine,heavy), leader=won==backed>0;
        if(Math.abs(mine-theirs)>=CLOSE)return leader?End.LEADER:End.RIVAL;
        return leader?End.FIGHT_LEADER:End.FIGHT_RIVAL;
    }
    static int percent(float chance){return Math.round(chance*100);}
    static boolean leaderWins(End end){return end==End.LEADER||end==End.FIGHT_LEADER;}
    /** Who the winners followed. A movement that has stood down has no leader any more, only the one who led it. */
    static String winner(Politics v){return v.champion!=null?v.champion:v.leader;}
    /** Whether this record is a fresh victory that has not been looked at. Pure. */
    static boolean fresh(Politics v,Integer seen){
        // A record copied over to a conqueror has no victor, so a world taken from the winners is not theirs to quarrel over.
        // Only winners stand down, so a champion stands for the verdict: the platform it was judged by is gone by then.
        return !v.war&&v.truce>0&&winner(v)!=null&&v.victor!=null&&!v.victor.equals("Government")&&(seen==null||seen!=v.epoch)
            &&(v.champion!=null||Politics.prevailed(v.result,v.victor,v.platform));
    }

    /** A colony of the player's, or one an organizer the player saved now runs: nobody else's quarrel to have. */
    private static boolean spokenFor(MarketAPI m){
        if(m.isPlayerOwned()||m.getFaction().isPlayerFaction())return true;
        if(Known.of(m.getId())==null)return false;
        Nations.Identity nation=data().nations==null?null:data().nations.get(m.getId());
        return Known.leads(Nations.on(),m.getFactionId(),nation==null?null:nation.slot);
    }
    /** Money put into a quarrel that never reaches its end comes back, and the player is told. */
    private void refund(MarketAPI m){
        int due=paid;
        // Records from before the amount was kept.
        if(due==0&&m!=null&&(shared||backed!=0))due=cost(shared?SHARE_COST:BACK_COST,m.getSize());
        if(due<=0)return;
        War.earn(due);
        say((m==null?"":m.getName()+" - ")+"Events have overtaken the quarrel. Your "+War.money(due)+" credits are returned.");
    }

    static void monthAll(){
        Map<String,Split> all=War.book().splits();
        if(!p.on("falling")){
            // Switched off part way through: every quarrel is dropped and what was paid into it comes back.
            for(Split s:all.values()){
                WarNote.close(s.note,"Events have overtaken the quarrel.");
                s.refund(War.market(s.world));
            }
            all.clear();
            return;
        }
        for(var it=all.values().iterator();it.hasNext();){
            Split s=it.next();
            MarketAPI m=War.market(s.world);
            Politics v=data().worlds.get(s.world);
            if(m==null||v==null||v.war||v.epoch!=s.epoch||v.victor==null||!s.owner.equals(m.getFactionId())||!s.leader.equals(winner(v))||spokenFor(m)){
                WarNote.close(s.note,"Events have overtaken the quarrel.");
                s.refund(m);
                it.remove();continue;
            }
            if(!s.open){if(--s.wait<=0)s.begin(m);}
            else if(--s.left<=0){s.settle(m,v);it.remove();}
        }
        Map<String,Integer> seen=War.book().seen();
        for(MarketAPI m:markets()){
            Politics v=data().worlds.get(m.getId());
            if(v==null||all.containsKey(m.getId())||!v.owner.equals(m.getFactionId())||!fresh(v,seen.get(m.getId()))||spokenFor(m))continue;
            seen.put(m.getId(),v.epoch);
            var dice=SpaceRules.dice(m.getId(),data().turn,50);
            if(dice.nextFloat()>=CHANCE)continue;
            Split s=new Split();
            s.world=m.getId();s.owner=v.owner;s.epoch=v.epoch;s.leader=winner(v);
            s.wait=WAIT+dice.nextInt(WAIT_MORE);
            s.mine=50;s.theirs=50-SPREAD+dice.nextInt(2*SPREAD+1);
            s.quarrel=QUARRELS[dice.nextInt(QUARRELS.length)];
            all.put(s.world,s);
        }
    }
    private void begin(MarketAPI m){
        var person=sector().getFaction(IND).createRandomPerson();
        rival=person.getNameString();portrait=person.getPortraitSprite();
        open=true;left=LENGTH;
        String news=m.getName()+" - "+leader+" and "+rival+" led the rising together. Now they are quarrelling over "+quarrel+".";
        data().note(news);
        note=WarNote.post("Quarrel at "+m.getName(),news+" The administrator will hear you about it. It will come to a head within "+LENGTH+" months.",m,null);
    }
    private void settle(MarketAPI m,Politics v){
        float roll=SpaceRules.dice(m.getId(),data().turn,51).nextFloat();
        End end=shared||backed==0?end(mine,theirs,shared,roll):backedEnd(mine,theirs,backed,heavy,roll);
        String winner=leaderWins(end)?leader:rival, loser=leaderWins(end)?rival:leader;
        String line;
        if(end==End.SHARED){
            RecentUnrest.get(m).counter(1,"The victors share power");
            line=leader+" and "+rival+" have agreed to share the government.";
        }else if(end==End.LEADER||end==End.RIVAL)line=winner+" has pushed "+loser+" out of the government.";
        else{
            RecentUnrest.get(m).add(2,"The victors fight it out");
            v.damage=Politics.cap(v.damage+10);
            line="Supporters of "+leader+" and "+rival+" have fought in the streets. "+winner+" holds the government.";
        }
        if(end!=End.SHARED&&!leaderWins(end)){
            if(v.champion!=null)v.champion=rival;
            else{v.previous=leader;v.leader=rival;v.portrait=portrait;}
        }
        line=m.getName()+" - "+line;
        data().note(line);
        if(backed!=0){
            if((backed>0)==leaderWins(end)){
                int reward=Math.round(PAYBACK*(paid>0?paid:cost(BACK_COST,m.getSize())));
                War.earn(reward);War.standing(m.getFactionId(),.1f);
                line+=" "+winner+" has not forgotten your help and sends "+War.money(reward)+" credits.";
            }else{
                War.standing(m.getFactionId(),-.15f);
                line+=" Your money is gone, and "+winner+" knows you paid for the other side.";
            }
            say(line);
        }
        WarNote.close(note,line);
        sync(m,v);
    }

    int stake(int size,boolean heavily){return cost(BACK_COST,size)*(heavily?HEAVY:1);}

    static Split of(MarketAPI m){return m==null||data()==null?null:War.book().splits().get(m.getId());}
    static String brief(MarketAPI m){
        Split s=of(m);
        if(s==null||!s.open||p==null||!p.on("falling"))return null;
        String line=s.leader+" and "+s.rival+" are quarrelling over "+s.quarrel+". It will come to a head within "+Words.count(Math.max(1,s.left),"month","months")+".";
        if(s.shared)return line+" You have got them to agree to share power.";
        if(s.backed!=0)return line+" You are backing "+(s.backed>0?s.leader:s.rival)+", with a "
            +percent(chance(s.backed>0?s.mine:s.theirs,s.backed>0?s.theirs:s.mine,s.heavy))+"% chance.";
        return line;
    }
    static List<War.Choice> choices(MarketAPI m){
        List<War.Choice> out=new ArrayList<>();
        Split s=of(m);
        if(s==null||brief(m)==null||s.shared||s.backed!=0)return out;
        int share=cost(SHARE_COST,m.getSize());
        for(String id:new String[]{"leader","rival","leader_heavy","rival_heavy"}){
            boolean first=id.startsWith("leader"), heavy=id.endsWith("_heavy");
            int stake=s.stake(m.getSize(),heavy);
            String name=first?s.leader:s.rival;
            int odds=percent(chance(first?s.mine:s.theirs,first?s.theirs:s.mine,heavy));
            out.add(new War.Choice(id,"Back "+name+(heavy?" heavily":"")+" ("+War.money(stake)+" credits, "+odds+"% chance)",
                "If "+name+" comes out ahead you get "+War.money(Math.round(PAYBACK*stake))+" credits back. If not, the money is gone and the winner will remember.",
                War.afford(stake)));
        }
        out.add(new War.Choice("share","Get them to share power ("+War.money(share)+" credits)",
            "Buys both sides what they want. Nobody fights and the world stays calm.",War.afford(share)));
        return out;
    }
    static String act(MarketAPI m,String id){
        Split s=of(m);
        if(s==null||choices(m).stream().noneMatch(c->c.id().equals(id)&&c.refusal()==null))return "That is no longer possible.";
        if(id.equals("share")){
            s.paid=cost(SHARE_COST,m.getSize());
            War.pay(s.paid);
            s.shared=true;
            War.standing(m.getFactionId(),.05f);
            return "It takes all night and most of your money. "+s.leader+" and "+s.rival+" shake hands.";
        }
        s.heavy=id.endsWith("_heavy");
        s.backed=id.startsWith("leader")?1:-1;
        s.paid=s.stake(m.getSize(),s.heavy);
        War.pay(s.paid);
        return "Your money goes to "+(s.backed>0?s.leader:s.rival)+". The other side will hear of it soon enough.";
    }
}
