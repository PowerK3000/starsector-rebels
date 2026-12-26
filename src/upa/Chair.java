package upa;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CommDirectoryEntryAPI;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import java.util.ArrayList;
import java.util.List;

/**
 * The underground chair: the one person in a world's comm directory through whom the player runs that world's
 * underground council. Rebels adds no port-menu options; everything a chapter does locally is reached by talking to
 * this contact (rules.csv rows keyed on $upa_chair), the way Nexerelin reaches its own rebellion contacts.
 *
 * The chair is an ordinary vanilla PersonAPI on the market, so it saves and loads with the market and nothing in the
 * Rebels save state points at it. sync() is the only writer: it makes "a chair is listed here" equal Board.contact(m),
 * so the chair appears when a chapter is founded, survives stand-down (the council keeps its books), and disappears
 * when a Nex rebellion or a foreign ground battle takes the world over, the movement is dissolved, or the world
 * stops being a valid target. It is deliberately not registered with ImportantPeople: that registry feeds vanilla's
 * mission-giver and contact systems, and the chair must never be picked up by them.
 */
public final class Chair {
    static final String PREFIX="upa_chair_", POST="upa_underground_chair", FLAG="$upa_chair", FACTION="rebels_resistance", FACED="$upa_chair_faced";
    private Chair(){}

    /** Stable per-market id. Keying on the market is what makes repeated syncs idempotent instead of stacking chairs. */
    static String id(MarketAPI m){return PREFIX+m.getId();}

    /** The listed chair of a world, or null. The underground screen seats this same face so the two never disagree. */
    static PersonAPI of(MarketAPI m){
        if(m==null)return null;
        List<PersonAPI> found=find(m);
        return found.isEmpty()?null:found.get(0);
    }

    /**
     * Creates, repairs or removes the chair so it is listed exactly when Board.contact(m) holds. Called on load, from
     * the daily loop, at month end for worlds that stopped being targets, and when Establish succeeds. Never throws:
     * a failure here must not stop the daily or monthly market loop, so it is logged and retried on the next call.
     */
    static void sync(MarketAPI m){
        if(m==null)return;
        try{
            List<PersonAPI> found=find(m);
            boolean want=Board.contact(m);
            // Duplicates can only come from an earlier failure or another mod copying people; keep at most one.
            for(int i=want?1:0;i<found.size();i++)remove(m,found.get(i));
            if(!want){purgeEntries(m);return;}
            seat(m,found.isEmpty()?null:found.get(0));
        }catch(RuntimeException ex){
            Global.getLogger(Chair.class).error("Rebels: could not sync the underground chair at "+m.getId(),ex);
        }
    }

    private static List<PersonAPI> find(MarketAPI m){
        String id=id(m);
        List<PersonAPI> out=new ArrayList<>();
        for(PersonAPI person:m.getPeopleCopy())if(id.equals(person.getId()))out.add(person);
        return out;
    }

    /** Creates the chair when missing and repairs flag, post and directory listing on an existing one. */
    private static void seat(MarketAPI m,PersonAPI chair){
        if(chair==null){
            FactionAPI faction=Global.getSector().getFaction(FACTION);
            if(faction==null)throw new IllegalStateException("faction "+FACTION+" is not loaded");
            chair=faction.createRandomPerson();
            chair.setId(id(m));
            chair.setRankId(Ranks.CITIZEN);
            m.addPerson(chair);
            // A directory entry left behind by a removed person would otherwise sit beside the new one.
            purgeEntries(m);
        }
        // Repaired on every sync: a save edited by hand or another mod clearing memory must not orphan the contact.
        // The chair speaks for the resistance whoever owns the world; another mod reassigning market people's
        // factions on a transfer must not turn it into a government official.
        if(chair.getFaction()==null||!FACTION.equals(chair.getFaction().getId()))chair.setFaction(FACTION);
        chair.setPostId(POST);
        chair.getMemoryWithoutUpdate().set(FLAG,true);
        // The resistance faction file ships an empty portrait pool, so its random people come out faceless (seen live
        // in testing). Borrow an independent face once; the flag keeps an existing chair's face stable across syncs.
        if(!chair.getMemoryWithoutUpdate().getBoolean(FACED)){
            FactionAPI independent=Global.getSector().getFaction(Factions.INDEPENDENT);
            if(independent!=null){
                PersonAPI face=independent.createRandomPerson(chair.getGender());
                if(face!=null&&face.getPortraitSprite()!=null)chair.setPortraitSprite(face.getPortraitSprite());
            }
            chair.getMemoryWithoutUpdate().set(FACED,true);
        }
        if(m.getCommDirectory().getEntryForPerson(chair)==null)m.getCommDirectory().addPerson(chair);
    }

    private static void remove(MarketAPI m,PersonAPI chair){
        m.getCommDirectory().removePerson(chair);
        m.removePerson(chair);
    }

    /** Removes any directory entry still carrying the chair's id. Bounded so a misbehaving directory cannot spin. */
    private static void purgeEntries(MarketAPI m){
        String id=id(m);
        for(int guard=0;guard<8;guard++){
            CommDirectoryEntryAPI entry=m.getCommDirectory().getEntryForPerson(id);
            if(entry==null)return;
            m.getCommDirectory().removeEntry(entry);
        }
        Global.getLogger(Chair.class).warn("Rebels: stale underground chair entries remain at "+m.getId());
    }
}
