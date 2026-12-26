package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import exerelin.ExerelinConstants;
import exerelin.campaign.AllianceManager;
import exerelin.campaign.DiplomacyManager;
import exerelin.campaign.SectorManager;
import exerelin.campaign.ai.ExecutiveAIModule;
import exerelin.campaign.ai.StrategicAI;
import exerelin.campaign.ai.action.EnterAllianceAction;
import exerelin.campaign.diplomacy.DiplomacyBrain;
import exerelin.campaign.diplomacy.VassalManager;
import exerelin.campaign.econ.FleetPoolManager;
import exerelin.campaign.econ.GroundPoolManager;
import exerelin.campaign.econ.ResourcePoolManager;
import exerelin.campaign.fleets.InvasionFleetManager;
import exerelin.campaign.intel.diplomacy.AllianceOfferIntel;
import exerelin.utilities.NexUtilsMarket;
import java.util.ArrayList;
import static upa.Rebels.*;

/**
 * Wipes what the base game and Nexerelin remember about a slot whose last nation is gone, before another takes it.
 * Nexerelin ends the alliance, the AI and the profile itself when it notices a faction's death, but it notices a ruined
 * world only at its next check, and it never forgets relations, grudges, war weariness or fleet points.
 */
final class NationSlate {
    private NationSlate(){}

    static void clear(String slot){
        FactionAPI f=sector().getFaction(slot);
        if(f==null)return;
        step(slot,"alliance",()->AllianceManager.leaveAlliance(slot,true,true));
        step(slot,"vassals",()->vassals(slot));
        step(slot,"strategic AI",()->StrategicAI.removeAI(slot));
        // Also what makes Nexerelin announce the new nation and give it a new AI. It reads "has regained a foothold",
        // because Nexerelin keeps every faction that ever lived in a list no other mod can reach.
        step(slot,"live list",()->SectorManager.removeLiveFactionId(slot));
        step(slot,"diplomacy",()->diplomacy(slot,f));
        step(slot,"pools",()->pools(slot));
        for(FactionAPI other:sector().getAllFactions())if(!slot.equals(other.getId()))f.setRelationship(other.getId(),Nations.opening(other.getId()));
        MemoryAPI mem=f.getMemoryWithoutUpdate();
        for(String key:new String[]{Nations.FOUNDER,DiplomacyManager.MEM_KEY_BADBOY,DiplomacyManager.MEM_KEY_MAX_RELATIONS,
            ExecutiveAIModule.ACTIONS_BONUS_MEM_KEY,EnterAllianceAction.MEMKEY_ANTISPAM,AllianceOfferIntel.MEM_KEY_COOLDOWN})mem.unset(key);
        // A world the dead nation founded would otherwise read as the new nation's lost homeland.
        for(MarketAPI m:markets())if(slot.equals(NexUtilsMarket.getOriginalOwner(m)))
            mem(m).set(ExerelinConstants.MEMKEY_MARKET_STARTING_FACTION,IND);
    }
    private static void vassals(String slot){
        VassalManager manager=VassalManager.getInstance();
        if(manager==null)return;
        manager.devassalize(slot,false);
        for(String vassal:new ArrayList<>(manager.getVassals(slot)))manager.devassalize(vassal,false);
    }
    private static void diplomacy(String slot,FactionAPI f){
        DiplomacyManager manager=DiplomacyManager.getManager();
        if(manager==null)return;
        manager.modifyWarWeariness(slot,-DiplomacyManager.getWarWeariness(slot));
        manager.getDiplomacyBrains().remove(slot);
        for(DiplomacyBrain brain:new ArrayList<>(manager.getDiplomacyBrains().values())){
            brain.getCeasefires().remove(slot);
            brain.getRecentWars().remove(slot);
            brain.getDisposition(slot).disposition.unmodify("events");
        }
        for(FactionAPI other:sector().getAllFactions())
            if(other.getMemoryWithoutUpdate().contains(DiplomacyManager.MEM_KEY_MAX_RELATIONS))
                manager.getMaxRelationshipModMap(other).remove(slot);
        // Made here because Nexerelin walks this map while it handles the coming transfer.
        manager.getDiplomacyBrain(slot);
    }
    private static void pools(String slot){
        for(ResourcePoolManager pool:new ResourcePoolManager[]{FleetPoolManager.getManager(),GroundPoolManager.getManager()})
            if(pool!=null&&pool.isEnabled())pool.modifyPool(slot,ResourcePoolManager.STARTING_POOL_SIZE-pool.getCurrentPool(slot));
        InvasionFleetManager fleets=InvasionFleetManager.getManager();
        if(fleets!=null)fleets.getSpawnCounter().remove(slot);
    }
    /** One part failing must not leave the rest of the old nation in place, or stop the world going free. */
    private static void step(String slot,String what,Runnable work){
        try{work.run();}
        catch(RuntimeException ex){Global.getLogger(NationSlate.class).error("Rebels: could not clear the "+what+" of "+slot,ex);}
    }
}
