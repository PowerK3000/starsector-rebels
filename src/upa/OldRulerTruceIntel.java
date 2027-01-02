package upa;

import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import java.util.Set;
import static upa.Rebels.*;

/** The truce in the player's intel, with its end date, a second notice a month before it, and how it ended. Saved. */
public class OldRulerTruceIntel extends BaseIntelPlugin {
    static final float WARNING_DAYS=30;
    private static final long DAY=24L*60*60*1000;
    private final String slot, nation, ruler, world;
    private final long from;
    private boolean warned;
    /** Null while the truce runs. */
    private String outcome;

    private OldRulerTruceIntel(String slot,String nation,String ruler,String world,long from){
        this.slot=slot;this.nation=nation;this.ruler=ruler;this.world=world;this.from=from;
    }
    static void post(Nations.Identity n,String ruler){
        var power=sector().getFaction(ruler);
        OldRulerTruceIntel intel=new OldRulerTruceIntel(n.slot,n.article,power.getDisplayNameWithArticle(),n.world,n.truceFrom);
        sector().getIntelManager().addIntel(intel);
        // It has to advance to warn and to close itself.
        sector().addScript(intel);
    }

    static String body(String ruler,String nation,String world,String date){
        return Misc.ucFirst(ruler)+" is worn out from the war for "+world+". It will not declare war on "+nation
            +" or attack it until "+date+". Neither side has given anything up.";
    }
    static String warning(String ruler){return "The truce ends in one month. "+Misc.ucFirst(ruler)+" will then be free to come back for what it lost.";}
    static String over(){return "The truce has run out.";}
    static String ended(){return "The truce has ended.";}
    static String broken(String nation){return Misc.ucFirst(nation)+" attacked first, and the truce is over.";}

    private String text(){
        if(outcome!=null)return outcome;
        String date=sector().getClock().createClock(from+(long)OldRulerTruce.days()*DAY).getDateString();
        return warned?warning(ruler)+" The date is "+date+".":body(ruler,nation,world,date);
    }

    @Override protected void advanceImpl(float amount){
        if(outcome!=null||data()==null)return;
        Nations.Identity n=Nations.holder(slot);
        boolean alive=Nations.occupied(null).contains(slot);
        String end=ending(n,nation,from,alive);
        if(end!=null){
            // A dead nation's truce dies with it.
            if(!alive&&n!=null&&n.truceFrom!=null&&n.truceFrom==from)n.truceFrom=null;
            close(end);
        }else if(!warned&&OldRulerTruce.left(from)<=WARNING_DAYS){warned=true;sendUpdateIfPlayerHasIntel(null,false);}
    }
    /** What to say now the truce that began at this time is finished. Null while it runs. */
    static String ending(Nations.Identity n,String nation,long from,boolean alive){
        if(!OldRulerTruce.on())return over();
        if(n!=null&&n.broke!=null&&n.broke==from)return broken(nation);
        if(OldRulerTruce.left(from)<=0)return over();
        // Gone, or the slot or the identity has started over.
        return !alive||n==null||n.truceFrom==null||n.truceFrom!=from?ended():null;
    }
    private void close(String how){
        outcome=how;
        sendUpdateIfPlayerHasIntel(null,false);
        endAfterDelay(30);
    }

    @Override protected String getName(){return "Truce: "+Misc.ucFirst(nation)+" and "+ruler;}
    @Override public Set<String> getIntelTags(SectorMapAPI map){
        Set<String> tags=super.getIntelTags(map);tags.add("Rebels");tags.add(slot);return tags;
    }
    @Override public String getIcon(){return sector().getFaction(slot).getCrest();}
    @Override protected void addBulletPoints(TooltipMakerAPI info,ListInfoMode mode,boolean isUpdate,java.awt.Color tc,float initPad){
        bullet(info);
        info.addPara(text(),tc,initPad);
        unindent(info);
    }
    @Override public void createSmallDescription(TooltipMakerAPI info,float width,float height){
        info.addPara(text(),Misc.getTextColor(),10);
    }
}
