package upa;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import exerelin.campaign.ai.concern.RevanchismConcern;
import exerelin.utilities.NexUtilsMarket;
import java.util.*;
import static upa.Rebels.*;

/**
 * "They broke away and must be brought back": the other side of FormerRulersConcern, for the power a nation freed
 * itself from. Nexerelin's own revanchism claims only worlds a faction held when the campaign began, so a world it
 * took later and then lost to its people would be forgotten. This claims those, and leaves the rest to Nexerelin.
 * Its actions are Nexerelin's: with the tags of revanchism it may invade, declare war or ask for the world back.
 *
 * Public with a public constructor because Nexerelin creates it by name. Saved with the AI.
 */
public class LostWorldConcern extends RevanchismConcern {
    private boolean ours(MarketAPI m){
        String us=ai.getFactionId();
        return m!=null&&us.equals(Nations.ruler(m.getFactionId()))&&!us.equals(NexUtilsMarket.getOriginalOwner(m));
    }
    @Override public boolean generate(){
        Set<?> known=getExistingConcernItems();
        market=null;
        // The nation's own home first; ties settled by id so a reload picks the same world.
        for(MarketAPI m:markets())if(ours(m)&&!known.contains(m)&&(market==null||m.getSize()>market.getSize()))market=m;
        if(market==null)return false;
        update();
        return true;
    }
    @Override public boolean isValid(){return super.isValid()&&ours(market);}
}
