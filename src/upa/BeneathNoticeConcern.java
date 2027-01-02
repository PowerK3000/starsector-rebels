package upa;

import com.fs.starfarer.api.campaign.FactionAPI;
import exerelin.campaign.ai.StrategicAI;
import exerelin.campaign.ai.concern.DiplomacyConcern;
import java.util.*;
import static upa.Rebels.*;

/**
 * The line on a power's strategy page saying why it leaves a newborn alone. It has no actions.
 * Public with a public constructor because Nexerelin creates it by name. Saved with the AI.
 */
public class BeneathNoticeConcern extends DiplomacyConcern {
    @Override public boolean generate(){
        Set<?> known=getExistingConcernItems();
        faction=null;
        for(String id:new TreeSet<>(Nations.occupied(null))){
            FactionAPI nation=sector().getFaction(id);
            if(nation!=null&&!known.contains(nation)&&BeneathNotice.barred(ai.getFactionId(),id)){faction=nation;break;}
        }
        if(faction==null)return false;
        priority.modifyFlat("base",1,StrategicAI.getString("statBase",true));
        return true;
    }
    @Override public boolean isValid(){return faction!=null&&BeneathNotice.barred(ai.getFactionId(),faction.getId());}
}
