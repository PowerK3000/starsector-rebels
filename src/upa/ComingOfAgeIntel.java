package upa;

import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import java.util.Set;
import static upa.Rebels.*;

/** The notice that a freed nation has grown into a real power. Saved by the game, so its name is permanent. */
public class ComingOfAgeIntel extends BaseIntelPlugin {
    private static final String[] NUMBERS={"no","one","two","three","four","five","six","seven","eight","nine","ten","eleven","twelve"};
    private final String slot, article;
    private final int worlds;

    private ComingOfAgeIntel(String slot,String article,int worlds){this.slot=slot;this.article=article;this.worlds=worlds;}

    static String body(String article,int worlds){
        String count=worlds>=0&&worlds<NUMBERS.length?NUMBERS[worlds]:String.valueOf(worlds);
        return "Few people expected "+article+" to last a year. It now governs "+count+" worlds, and captains have stopped asking whose flag that is.";
    }
    static void post(Nations.Identity nation,int worlds){
        ComingOfAgeIntel intel=new ComingOfAgeIntel(nation.slot,nation.article,worlds);
        sector().getIntelManager().addIntel(intel);
        intel.endAfterDelay(90);
        // The delay only counts down while something advances the report.
        sector().addScript(intel);
    }

    @Override protected String getName(){return "A new power in the Sector";}
    @Override public String getIcon(){return "graphics/icons/markets/established_polity.png";}
    @Override public Set<String> getIntelTags(SectorMapAPI map){
        Set<String> tags=super.getIntelTags(map);tags.add("Rebels");tags.add(slot);return tags;
    }
    @Override protected void addBulletPoints(TooltipMakerAPI info,ListInfoMode mode,boolean isUpdate,java.awt.Color tc,float initPad){
        bullet(info);
        info.addPara(body(article,worlds),tc,initPad);
        unindent(info);
    }
    @Override public void createSmallDescription(TooltipMakerAPI info,float width,float height){
        info.addPara(body(article,worlds),Misc.getTextColor(),10);
    }
}
