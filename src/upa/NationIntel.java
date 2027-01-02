package upa;

import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import exerelin.campaign.SectorManager;
import exerelin.campaign.ai.StrategicAI;
import exerelin.campaign.intel.FactionSpawnedOrEliminatedIntel;
import exerelin.utilities.NexConfig;
import exerelin.utilities.NexUtils;

/**
 * The birth of a nation in Intel. Nexerelin announces any faction that gains its first world as one "moving into the
 * Sector", which is wrong for people who already lived there.
 */
class NationIntel extends FactionSpawnedOrEliminatedIntel {
    private final String story;
    private NationIntel(String slot,MarketAPI home,String story){
        super(slot,EventType.SPAWNED,home,false,false);
        this.story=story;
    }
    /** Marks the nation as active before its world changes hands, so Nexerelin has nothing to announce. False when it already was. */
    static boolean reserve(String slot){
        if(SectorManager.getLiveFactionIdsCopy().contains(slot))return false;
        SectorManager.addLiveFactionId(slot);
        return true;
    }
    static void release(String slot){SectorManager.removeLiveFactionId(slot);}
    /** What Nexerelin does for a new faction, with our own words. */
    static void announce(MarketAPI home,String slot,String story){
        NexUtils.addExpiringIntel(new NationIntel(slot,home,story));
        SectorManager.setShowFactionInIntelTab(slot,true);
        if(NexConfig.enableStrategicAI)StrategicAI.addAIIfNeeded(slot);
    }
    @Override protected String getName(){return "Nation Founded";}
    @Override public java.util.Set<String> getIntelTags(com.fs.starfarer.api.ui.SectorMapAPI map){
        java.util.Set<String> tags=super.getIntelTags(map);tags.add("Rebels");return tags;
    }
    @Override public void createSmallDescription(TooltipMakerAPI info,float width,float height){
        FactionAPI nation=getFactionForUIColors();
        info.addImage(nation.getLogo(),width,128,10);
        info.addPara("%s",10,Misc.getTextColor(),Misc.getTextColor(),story);
        info.addPara("%s",10,Misc.getTextColor(),Misc.getTextColor(),Misc.getAgoStringForTimestamp(timestamp)+".");
    }
}
