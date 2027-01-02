package upa;

import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import java.util.*;
import static upa.Rebels.*;

/**
 * One Intel entry saying how the free nations feel about each other and why. It holds nothing: every line is worked
 * out when it is read. Public and named for good, because the game saves it.
 */
public class AllianceBoard extends BaseIntelPlugin {
    static void install(){
        var manager=sector().getIntelManager();
        if(manager.getFirstIntel(AllianceBoard.class)==null)manager.addIntel(new AllianceBoard(),true);
    }
    @Override public boolean isHidden(){return !Alliance.enabled();}
    @Override protected String getName(){return "Among the free nations";}
    @Override public String getIcon(){return "graphics/icons/intel/peace.png";}
    @Override public Set<String> getIntelTags(SectorMapAPI map){Set<String> tags=super.getIntelTags(map);tags.add("Rebels");return tags;}
    @Override public void createSmallDescription(TooltipMakerAPI t,float width,float height){
        List<String> lines=Alliance.leanings();
        if(lines.isEmpty())t.addPara("Fewer than two free nations are standing. There is nobody to ally with yet.",8);
        for(String line:lines)t.addPara(line,8);
        t.addPara("Nations decide this for themselves. Your standing with them, and wars that put them on one side, can move it.",10);
    }
}
