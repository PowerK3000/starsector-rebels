package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.FactionDoctrineAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.loading.Description;
import exerelin.campaign.alliances.Alliance.Alignment;
import exerelin.campaign.diplomacy.DiplomacyTraits;
import exerelin.utilities.NexConfig;
import exerelin.utilities.NexFactionConfig;
import java.util.Map;

/**
 * Gives a slot the character of the nation in it. Traits and alignments live in faction memory and are saved. The AI's
 * priorities, the colony weight and the faction page belong to the running program, not to the campaign, so every load
 * clears all twelve slots and sets the living ones again.
 */
final class NationProfile {
    private NationProfile(){}
    private static final String SOURCE="upa_character";

    /** The war just settled, as the character rules read it. The support is the figure from before the settlement spent it. */
    static NationCharacter.Birth birth(MarketAPI m,Politics v,int turn){
        boolean hub=m.hasIndustry(Industries.MEGAPORT)||m.hasIndustry(Industries.COMMERCE)||m.isFreePort();
        if(v==null)return new NationCharacter.Birth(0,Bars.TIME_LIMIT,0,99,99,m.getSize(),hub);
        return new NationCharacter.Birth(v.damage,v.age,v.backed>0?v.backed:v.support,ago(turn,v.raided),ago(turn,v.raidedBefore),m.getSize(),hub);
    }
    private static int ago(int turn,int stamp){return stamp<=0?99:Math.max(0,turn+1-stamp);}

    static void apply(String slot,Nations.Identity nation){
        NationCharacter c=NationCharacter.named(nation.character);
        FactionAPI f=Global.getSector().getFaction(slot);
        if(c==null||f==null)return;
        for(NationCharacter other:NationCharacter.values())for(String trait:other.traits)
            if(!c.traits.contains(trait))DiplomacyTraits.removeAddedTrait(slot,trait);
        for(String trait:c.traits)DiplomacyTraits.addAddedTrait(slot,trait);
        NexFactionConfig config=config(slot);
        if(config!=null){
            for(var entry:config.getAlignments().entrySet()){
                Float shift=c.alignments.get(entry.getKey().name());
                if(shift==null)entry.getValue().unmodify(SOURCE);
                else entry.getValue().modifyFlat(SOURCE,shift,"National character");
            }
            tune(config,c.priorities,c.colonies);
        }
        doctrine(f.getDoctrine(),c.fleet);
        describe(slot,NationStory.page(nation,c));
    }
    /** An empty slot wants nothing and has only a placeholder page. */
    static void blank(String slot){
        NexFactionConfig config=config(slot);
        if(config!=null)tune(config,Map.of(),0);
        describe(slot,NationStory.NOBODY);
    }
    private static void tune(NexFactionConfig config,Map<String,Float> priorities,float colonies){
        config.strategyPriorityMults.clear();
        config.strategyPriorityMults.putAll(priorities);
        config.colonyExpeditionChance=colonies;
    }
    private static void doctrine(FactionDoctrineAPI d,NationCharacter.Fleet fleet){
        if(d==null)return;
        d.setWarships(fleet.warships());d.setCarriers(fleet.carriers());d.setPhaseShips(fleet.phase());
        d.setOfficerQuality(fleet.officers());d.setShipQuality(fleet.quality());d.setNumShips(fleet.numbers());
        d.setShipSize(fleet.size());d.setAggression(fleet.aggression());
    }
    /** Nexerelin answers an unknown faction with one shared default, which must never be written to. */
    private static NexFactionConfig config(String slot){
        NexFactionConfig config=NexConfig.getFactionConfig(slot,false);
        return config!=null&&slot.equals(config.factionId)?config:null;
    }
    private static void describe(String slot,String text){
        Description page=Global.getSettings().getDescription(slot,Description.Type.FACTION);
        if(page!=null)page.setText1(text);
    }
    /** Every alignment named in the character table, for a test: a misspelt one would silently do nothing. */
    static boolean known(String alignment){
        for(Alignment a:Alignment.values())if(a.name().equals(alignment))return true;
        return false;
    }
}
