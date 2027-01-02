package upa;
import com.fs.starfarer.api.characters.FullName;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CommDirectoryEntryAPI;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.campaign.PersonImportance;
import com.fs.starfarer.api.impl.campaign.intel.contacts.ContactIntel;
import com.fs.starfarer.api.impl.campaign.intel.contacts.ContactIntel.ContactState;
import com.fs.starfarer.api.impl.campaign.missions.hub.BaseMissionHub;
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
 * mission-giver system, and the chair must never be picked up by it.
 *
 * A leader the player has finished a job for is also a vanilla contact (ContactIntel holds the same PersonAPI). The
 * card and the person have one life: a listed contact keeps its chair seated through a passing rebellion or battle,
 * and a chair that goes for good ends the card first, so intel never points at somebody who isn't there.
 */
public final class Chair {
    static final String PREFIX="upa_chair_", POST="upa_underground_chair", FLAG="$upa_chair", FACTION="rebels_resistance", FACED="$upa_chair_faced";
    /** How often a man leading a cell wears one of the two unused portraits. */
    static final double UNSEEN=.15;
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
        Commissioner.sync(m);
        Known.sync(m);
        try{
            List<PersonAPI> found=find(m);
            ContactIntel card=card(m);
            boolean want=keep(Board.contact(m),card!=null,Rebels.founded()&&Underground.player(m)!=null,Rebels.eligible(m));
            // The person on a contact card wins over any other with the same id. Duplicates can only come from an
            // earlier failure or another mod copying people; keep at most one.
            PersonAPI chair=card!=null?card.getPerson():found.isEmpty()?null:found.get(0);
            for(PersonAPI other:found)if(!want||other!=chair)remove(m,other);
            if(!want){
                if(card!=null)end(card);
                purgeEntries(m);return;
            }
            seat(m,chair);
        }catch(RuntimeException ex){
            Global.getLogger(Chair.class).error("Rebels: could not sync the underground chair at "+m.getId(),ex);
        }
    }

    /** Whether a chair is listed. held: a contact card names them. chapter: the player still has a council there. */
    static boolean keep(boolean contact,boolean held,boolean chapter,boolean eligible){return contact||held&&chapter&&eligible;}

    /** Contact cards, potential or developed, that name a cell leader and are not on their way out. */
    static List<ContactIntel> cards(){
        List<ContactIntel> out=new ArrayList<>();
        for(var i:Global.getSector().getIntelManager().getIntel(ContactIntel.class)){
            ContactIntel c=(ContactIntel)i;
            if(c.isEnding()||c.isEnded()||c.getState()==ContactState.LOST_CONTACT||c.getState()==ContactState.LOST_CONTACT_DECIV)continue;
            if(c.getPerson()!=null&&c.getPerson().getId().startsWith(PREFIX))out.add(c);
        }
        return out;
    }
    private static ContactIntel card(MarketAPI m){
        for(ContactIntel c:cards())if(id(m).equals(c.getPerson().getId()))return c;
        return null;
    }
    /** The world a card's leader belongs to, or null when it has left the economy. */
    static MarketAPI home(ContactIntel c){
        return Global.getSector().getEconomy().getMarket(c.getPerson().getId().substring(PREFIX.length()));
    }
    /** An offer never taken up just goes; a developed contact is reported lost, the way the base game does it. */
    private static void end(ContactIntel c){
        if(c.getState()==ContactState.POTENTIAL)c.endImmediately();else c.loseContact(null);
    }
    /** Worlds that have left the economy are in no market loop, so their cards are ended from the card's side. */
    static void sweep(){
        try{
            for(ContactIntel c:cards()){
                if(home(c)!=null)continue;
                PersonAPI person=c.getPerson();
                MarketAPI at=person.getMarket();
                end(c);
                if(at!=null)remove(at,person);
            }
        }catch(RuntimeException ex){
            Global.getLogger(Chair.class).error("Rebels: could not check the cell leader contacts",ex);
        }
    }
    /** True when the base game shows its own work option on this leader, so ours would be a second row. */
    /** A contact the player has suspended: the leader still answers, with no work to give. */
    public static boolean suspended(MarketAPI m){
        ContactIntel card=m==null?null:card(m);
        return card!=null&&card.getState()==ContactState.SUSPENDED;
    }
    public static boolean hubbed(MarketAPI m){
        PersonAPI chair=of(m);
        return chair!=null&&BaseMissionHub.get(chair)!=null;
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
        }
        if(!m.getPeopleCopy().contains(chair)){
            m.addPerson(chair);
            // A directory entry left behind by a removed person would otherwise sit beside this one.
            purgeEntries(m);
        }
        // Repaired on every sync: a save edited by hand or another mod clearing memory must not orphan the contact.
        // The chair speaks for the resistance whoever owns the world; another mod reassigning market people's
        // factions on a transfer must not turn it into a government official.
        if(chair.getFaction()==null||!FACTION.equals(chair.getFaction().getId()))chair.setFaction(FACTION);
        chair.setPostId(POST);
        // At the lowest importance the base game drops a contact whose world is gone instead of moving them, with
        // their job menu, to another world.
        chair.setImportance(PersonImportance.VERY_LOW);
        chair.getMemoryWithoutUpdate().set(FLAG,true);
        // The resistance faction file ships an empty portrait pool, so its random people come out faceless (seen live
        // in testing). Borrow an independent face once; the flag keeps an existing chair's face stable across syncs.
        if(!chair.getMemoryWithoutUpdate().getBoolean(FACED)){
            FactionAPI independent=Global.getSector().getFaction(Factions.INDEPENDENT);
            if(independent!=null){
                PersonAPI face=independent.createRandomPerson(chair.getGender());
                if(face!=null&&face.getPortraitSprite()!=null)chair.setPortraitSprite(face.getPortraitSprite());
                // Two portraits the base game ships and never shows. Loaded by data/config/settings.json, never copied.
                if(chair.getGender()==FullName.Gender.MALE&&Math.random()<UNSEEN)
                    chair.setPortraitSprite(Global.getSettings().getSpriteName("rebels",Math.random()<.5?"face_fenius":"face_simisola"));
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
