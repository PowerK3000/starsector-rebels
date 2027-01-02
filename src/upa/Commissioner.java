package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.PersonImportance;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.intel.contacts.ContactIntel;
import com.fs.starfarer.api.impl.campaign.intel.contacts.ContactIntel.ContactState;
import static upa.Rebels.*;

/**
 * The Commissioner for Public Order: the government's answer to the Cell Leader, listed in the comm directory of a world
 * for as long as there is a rebellion there to work against. All government work ({@link GovJob}) comes from this one
 * person. Like the chair, an ordinary person saved with the market, and sync() is the only writer.
 */
public final class Commissioner {
    static final String PREFIX="upa_commissioner_", POST="upa_commissioner", FLAG="$upa_commissioner";
    private Commissioner(){}

    static PersonAPI of(MarketAPI m){
        if(m!=null)for(PersonAPI person:m.getPeopleCopy())if((PREFIX+m.getId()).equals(person.getId()))return person;
        return null;
    }
    /** Whether the office exists. A contact or somebody with a job outstanding keeps the post after the trouble is over. */
    static boolean keep(boolean eligible,boolean trouble,boolean held){return eligible&&(trouble||held);}

    /** Never throws: a failure here must not stop the daily market loop, so it is logged and tried again. */
    static void sync(MarketAPI m){
        if(m==null||data()==null)return;
        try{
            PersonAPI person=of(m);
            // A new government brings its own commissioner, and the old one leaves with the old one.
            if(person!=null&&(person.getFaction()==null||!m.getFactionId().equals(person.getFaction().getId()))){remove(m,person);person=null;}
            Politics v=data().worlds.get(m.getId());
            boolean trouble=v!=null&&v.owner!=null&&v.owner.equals(m.getFactionId())&&(v.war||!Underground.at(m).isEmpty());
            if(!keep(eligible(m)&&p.on("missions"),trouble,person!=null&&(card(person)!=null||GovJob.active(m)!=null))){
                if(person!=null)remove(m,person);
                return;
            }
            if(person==null){
                person=m.getFaction().createRandomPerson();
                person.setId(PREFIX+m.getId());
                person.setRankId(Ranks.CITIZEN);
                m.addPerson(person);
            }
            person.setPostId(POST);
            person.setImportance(PersonImportance.MEDIUM);
            // The base game picks a contact's ordinary work by this.
            if(!person.hasTag(Tags.CONTACT_MILITARY))person.addTag(Tags.CONTACT_MILITARY);
            person.getMemoryWithoutUpdate().set(FLAG,true);
            if(m.getCommDirectory().getEntryForPerson(person)==null)m.getCommDirectory().addPerson(person);
        }catch(RuntimeException ex){
            Global.getLogger(Commissioner.class).error("Rebels: could not sync the commissioner at "+m.getId(),ex);
        }
    }
    private static ContactIntel card(PersonAPI person){
        for(var i:sector().getIntelManager().getIntel(ContactIntel.class)){
            ContactIntel c=(ContactIntel)i;
            if(c.getPerson()==person&&!c.isEnding()&&!c.isEnded()&&c.getState()!=ContactState.LOST_CONTACT&&c.getState()!=ContactState.LOST_CONTACT_DECIV)return c;
        }
        return null;
    }
    private static void remove(MarketAPI m,PersonAPI person){
        ContactIntel c=card(person);
        if(c!=null){if(c.getState()==ContactState.POTENTIAL)c.endImmediately();else c.loseContact(null);}
        m.getCommDirectory().removePerson(person);
        m.removePerson(person);
    }
}
