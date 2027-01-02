package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.PersonImportance;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import com.fs.starfarer.api.util.Misc;
import java.util.*;
import static upa.Rebels.*;

/**
 * Somebody the player smuggled out. When the world they left becomes its own nation, they come home to lead it and are
 * listed in its comm directory. Saved in persistent data under a key of its own, so older saves simply have none; the
 * class and field names are in saves, so they are permanent. sync() is the only writer of who is listed where.
 */
public final class Known {
    static final String KEY="rebels.known", FLAG="$upa_known";
    /** What a passage given for nothing is worth to the new nation's opinion, and the leader's own. */
    static final float NATION_THANKS=.2f, THANKS=.5f, PAID_THANKS=.15f;

    PersonAPI person;
    /** Market id of the world they were taken off. */
    String world;
    int cycle, pay;
    boolean waived, thanked, met;

    @SuppressWarnings("unchecked")
    static List<Known> all(){
        Map<String,Object> store=sector().getPersistentData();
        List<Known> list=(List<Known>)store.get(KEY);
        if(list==null){list=new ArrayList<>();store.put(KEY,list);}
        return list;
    }
    static void record(MarketAPI home,PersonAPI passenger,boolean waived,int pay){
        Known k=new Known();
        k.person=passenger;k.world=home.getId();k.waived=waived;k.pay=waived?0:pay;k.cycle=sector().getClock().getCycle();
        all().add(k);
    }
    /** The one who would lead this world's nation: whoever got away first. */
    static Known of(String world){
        for(Known k:all())if(k.world.equals(world)&&k.person!=null)return k;
        return null;
    }
    /** Only the nation this world itself founded, and only while it still holds the world. */
    static boolean leads(boolean nations,String owner,String foundedSlot){return nations&&owner!=null&&Nations.isSlot(owner)&&owner.equals(foundedSlot);}

    /** Never throws: a failure here must not stop the daily market loop, so it is logged and tried again. */
    static void sync(MarketAPI m){
        if(m==null||data()==null)return;
        try{
            Known k=of(m.getId());
            if(k==null)return;
            Nations.Identity nation=data().nations==null?null:data().nations.get(m.getId());
            boolean listed=m.getPeopleCopy().contains(k.person);
            if(!leads(Nations.on(),m.getFactionId(),nation==null?null:nation.slot)){
                if(listed){m.getCommDirectory().removePerson(k.person);m.removePerson(k.person);}
                return;
            }
            PersonAPI who=k.person;
            if(who.getFaction()==null||!m.getFactionId().equals(who.getFaction().getId()))who.setFaction(m.getFactionId());
            who.setRankId(Ranks.FACTION_LEADER);
            who.setPostId(Ranks.POST_FACTION_LEADER);
            who.setImportance(PersonImportance.HIGH);
            who.getMemoryWithoutUpdate().set(FLAG,true);
            if(!listed)m.addPerson(who);
            if(m.getCommDirectory().getEntryForPerson(who)==null)m.getCommDirectory().addPerson(who,0);
            if(!k.thanked){
                k.thanked=true;
                who.getRelToPlayer().adjustRelationship(k.waived?THANKS:PAID_THANKS,null);
                if(k.waived)m.getFaction().adjustRelationship(Factions.PLAYER,NATION_THANKS);
                say(who.getNameString()+", the organizer you took off "+m.getName()+", is running things there now.");
            }
        }catch(RuntimeException ex){
            Global.getLogger(Known.class).error("Rebels: could not seat the organizer at "+m.getId(),ex);
        }
    }
    /** What they say on a call. The first time it is about the trip. */
    public static String greet(MarketAPI m,PersonAPI who){
        Known k=m==null?null:of(m.getId());
        if(k==null||k.person!=who)return Talk.say(who,m,"known_again");
        String key=k.met?"known_again":k.waived?"known_free":"known_paid";
        k.met=true;
        return Talk.say(who,m,key,"fee",Misc.getDGSCredits(k.pay),"cycle",""+k.cycle);
    }
}
