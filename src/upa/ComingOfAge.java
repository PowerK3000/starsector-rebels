package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.EconomyTickListener;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import java.util.*;
import static upa.Rebels.*;

/**
 * When a freed nation stops being a newborn. It is counted whether or not the notice is switched on, because the
 * protection of newborns has to end some day either way.
 */
final class ComingOfAge implements EconomyTickListener {
    /** The mark of a real power, held for MONTHS in a row. Falling back to LOST_AT worlds or fewer undoes it. */
    static final int WORLDS=3, INDUSTRIES=4, MONTHS=6, LOST_AT=1;
    static final float STABILITY=5;

    static void install(){sector().getListenerManager().addListener(new ComingOfAge(),true);}

    static boolean ready(int worlds,int industries,boolean base,float stability){
        return worlds>=WORLDS&&industries>=INDUSTRIES&&base&&stability>=STABILITY;
    }
    /** One month. True in the month the nation comes of age. Pure but for the record. */
    static boolean step(Nations.Identity n,int worlds,int industries,boolean base,float stability){
        if(n.grown){
            if(worlds<=LOST_AT){n.grown=false;n.grownMonths=0;}
            return false;
        }
        if(!ready(worlds,industries,base,stability)){n.grownMonths=0;return false;}
        if(++n.grownMonths<MONTHS)return false;
        n.grown=true;
        return true;
    }

    static void month(){
        if(!Nations.on())return;
        Set<String> slots=new TreeSet<>();
        for(Nations.Identity n:Nations.identities().values())if(n!=null&&Nations.isSlot(n.slot))slots.add(n.slot);
        for(String slot:slots)try{
            Nations.Identity n=Nations.holder(slot);
            int worlds=0,industries=0;boolean base=false;float stability=0;
            for(MarketAPI m:markets()){
                if(m.isHidden()||!slot.equals(m.getFactionId()))continue;
                worlds++;stability+=m.getStabilityValue();
                for(var i:m.getIndustries())if(i.isIndustry()&&i.isFunctional())industries++;
                base|=m.hasIndustry(Industries.MILITARYBASE)||m.hasIndustry(Industries.HIGHCOMMAND);
            }
            // The stability mark is the average over its worlds: one fresh conquest does not send it back to the cradle.
            if(step(n,worlds,industries,base,worlds==0?0:stability/worlds)&&p.on("comingOfAge"))ComingOfAgeIntel.post(n,worlds);
        }catch(RuntimeException ex){
            Global.getLogger(ComingOfAge.class).error("Rebels: could not judge how far "+slot+" has grown",ex);
        }
    }

    @Override public void reportEconomyTick(int iterIndex){}
    @Override public void reportEconomyMonthEnd(){
        if(!sector().isInNewGameAdvance()&&data()!=null)month();
    }
}
