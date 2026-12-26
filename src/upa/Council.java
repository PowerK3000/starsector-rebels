package upa;

import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.util.Misc;
import static upa.Rebels.*;

final class Council {
    /** Support a patron wants to see behind the player's chapter before it shares its grant (the old 15% share). */
    static final float GRANT_SUPPORT=15;
    /**
     * Who leads a rising: the council with more fighters enlisted (reserve plus committed) draws the shared crowd
     * behind it. The player leads only with a live chapter and strictly more fighters, so a tie stays with the
     * local movement; with no NPC council on the world, the chapter leads alone.
     */
    static boolean playerLeads(MarketAPI m,Politics v){
        if(m==null||v==null||!founded()||!v.network)return false;
        Underground own=Underground.player(m);
        if(own==null)return false;
        Underground local=Underground.get(m.getId(),Underground.movementOf(v));
        return local==null||own.enlisted()>local.enlisted();
    }
    static void organize(MarketAPI m,Politics v){
        if(v.party!=null)return;
        // The platform is fixed once, here: a world that remembers another ruler wants its old flag back; anywhere
        // else the movement's founding is a coin flip. It is a tag on the movement, never a second Support number.
        boolean separatist=v.origin!=null||Nations.occupied(m,v.owner)||data().rng.nextBoolean();
        v.party=m.getName()+(separatist?" Sovereignty League":" Civic Assembly");
        v.platform=separatist?"Independence":"Reform";
        elect(m,v);
        Federation.connect(m,v);
    }
    static void elect(MarketAPI m,Politics v){
        var leader=sector().getFaction(IND).createRandomPerson();
        v.leader=leader.getNameString();v.portrait=leader.getPortraitSprite();
        // Still written so saves and old readers see a value, but no rule reads loyalty since the two-bar model.
        v.loyalty=35+data().rng.nextInt(41);
        v.term++;
    }
    static void succeed(MarketAPI m,Politics v,String reason){succeed(m,v,reason,null);}
    /**
     * A change of opposition leader. The cost is a flat Bars.SUCCESSION_LOSS of Control (it was loyalty/10, about
     * 1.5 on average) so the player never needs the hidden loyalty number. The common front and recognition are lost
     * with the leader; both are story events and can form again. With a headline during a war the change is told as
     * that story event; otherwise it keeps the plain note and the "Disputed succession" row.
     */
    static void succeed(MarketAPI m,Politics v,String reason,String headline){
        String previous=v.leader;
        v.previous=previous;
        v.control=Politics.cap(v.control-Bars.SUCCESSION_LOSS);
        v.support=Politics.cap(v.support*.9f);
        v.rapport/=2;v.coalition=false;v.backing=0;v.recognized=null;v.slump=0;
        elect(m,v);
        if(headline!=null&&v.war){
            Dispatch.event(v,headline,m.getName()+": "+v.leader+" replaces "+previous+" after "+reason+".");
            return;
        }
        String msg=m.getName()+" - "+v.leader+" succeeds "+previous+" after "+reason+".";
        data().note(msg);say(msg);
        if(v.war)Dispatch.publish(v,"Disputed succession");
    }
    static MarketAPI source(MarketAPI m,String id){
        if(id==null)return null;
        MarketAPI result=null;float dist=15;
        for(var q:markets()){
            if(!id.equals(q.getFactionId())||!target(q)||q.getStabilityValue()<4)continue;
            Politics home=data().worlds.get(q.getId());
            if(home!=null&&home.war)continue;
            float range=Misc.getDistanceLY(m.getPrimaryEntity(),q.getPrimaryEntity());
            if(range<dist){dist=range;result=q;}
        }
        return result;
    }
    static void month(MarketAPI m,Politics v){
        organize(m,v);
        if(v.aidTurn==data().turn)return;
        v.aidTurn=data().turn;
        // Story events on the Control bar replace the old tracked rules (Support 40% plus loyalty for the coalition,
        // the loyalty countdown for the confidence vote). Each fires from the bar alone and is announced once.
        if(v.coalitionDue()){
            v.coalition=true;
            Dispatch.event(v,"Common front",m.getName()+": rival opposition groups unite behind "+v.leader
                +". The opposition gains ground every month.");
        }
        v.backing=v.coalition?1:0;
        if(v.confidenceDue())succeed(m,v,"a vote of no confidence","Leadership crisis");
        MarketAPI patron=source(m,v.sponsor),ally=source(m,v.ally);
        boolean remnant=patron==null&&v.origin!=null&&v.origin.equals(v.sponsor)
            &&Remnants.formerWorld(v.origin,m.getId());
        if(patron==null&&!remnant){v.sponsor=null;v.fund=0;v.recognized=null;}
        if(ally==null)v.ally=null;
        v.intel=false;
        if(patron!=null||remnant){
            v.fund+=RemnantRules.monthlyGrant(remnant);
            if(remnant){
                // An exile committee has local collections, but no state intelligence, relief fleet or recognition.
                v.recognized=null;
            }else{
                if(v.age%3==0){
                    v.intel=true;
                    v.control=Politics.cap(v.control+2);
                    Dispatch.publish(v,"Intercepted security orders");
                }
                if(v.recognitionDue()){
                    v.recognized=v.sponsor;
                    v.rapport=Math.min(50,v.rapport+5);
                    Dispatch.event(v,"Foreign recognition",com.fs.starfarer.api.util.Misc.ucFirst(power(v.sponsor))+" recognizes the "+v.party+". A relief expedition will follow.");
                }
                // Reserve every third payment for physical deliveries when the chapter is active.
                if(v.age%3==1&&v.fund>=1500&&Routes.send(patron,m,"aid",v,false))v.fund-=1500;
                if(v.network&&founded()&&v.support>=GRANT_SUPPORT&&v.rapport>=0){
                    int grant=Math.min(v.fund,1500);
                    v.fund-=grant;
                    // One grant, one destination per credit: the local council keeps what its budget lacks when the
                    // player has delegated funding to it; the rest reaches the treasury exactly as before.
                    Underground local=Underground.player(m);
                    int keep=local==null?0:Ledger.depositCredits(local,Ledger.Source.CHAPTER_GRANT,local.claim(grant),"Patron grant");
                    Sanctuary.cargo().getCredits().add(grant-keep);
                    data().grants+=grant;data().allocated+=keep;
                }
                if(v.age>=4&&!v.expedition&&v.recognized!=null&&v.sponsor.equals(v.recognized))
                    v.expedition=Routes.send(patron,m,"intervention",v,false);
            }
        }
        if(ally!=null&&v.age>=3&&!v.reinforced
                &&v.sponsor!=null&&ally.getFaction().isHostileTo(sector().getFaction(v.sponsor)))
            v.reinforced=Routes.send(ally,m,"reinforcement",v,false);
        if(v.age>0&&v.age%3==0&&v.fund>=3000){
            v.fund-=3000;v.control=Politics.cap(v.control+3);
            Dispatch.publish(v,"Local procurement");
        }
        // The party's own underground draws on the patron's fund only after the procurement above, and only what
        // its budget lacks, so the patron's money is spent once: abstractly here or concretely by the council.
        Underground party=Underground.get(m.getId(),Underground.movementOf(v));
        if(party!=null&&v.fund>0){
            int share=Math.min(v.fund,Math.min(Underground.SPONSOR_SHARE,party.claim(v.fund)));
            if(share>0){v.fund-=share;Ledger.depositCredits(party,Ledger.Source.SPONSOR_FUND,share,"Patron fund");}
        }
    }
    static String power(String id){return Dispatch.power(id);}
    static void loss(CampaignFleetAPI fleet){
        String id=fleet.getMemoryWithoutUpdate().getString("$rebelsGuard");
        if(id==null)return;
        Politics v=data().worlds.get(id);
        MarketAPI m=sector().getEconomy().getMarket(id);
        if(v==null||!v.war||!fleet.getId().equals(v.reserve)||!target(m)||!v.owner.equals(m.getFactionId()))return;
        v.reserve=null;
        if(v.defected){v.defected=false;succeed(m,v,"the loss of the volunteer command");}
        else {v.control=Politics.cap(v.control+4);Dispatch.publish(v,"Reserve command lost");}
    }
}
