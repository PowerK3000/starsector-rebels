package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.loading.FighterWingSpecAPI;
import com.fs.starfarer.api.loading.WingRole;
import java.util.*;

/**
 * One side's aircraft in one battle and the last run they flew. Saved with the battle; battles saved before it get a
 * full wing. A government has fighters only, kept in {@code broadswords} whatever type they are.
 */
final class AirWing {
    int sorties=AirRules.SORTIES;
    /** First battle day the next run may fly. */
    int ready;
    /** First battle day the fighters may fly again, to strafe or to meet an enemy run. Bombers do not tire them. */
    int rested;
    int broadswords=AirRules.FLIGHT, warthogs=AirRules.FLIGHT;
    /** The fighters' name and picture; null for the network's Broadswords. */
    String fighter, picture;
    Pass last;

    /** The interceptor a government's own faction is known for, or the Talon every navy flies. */
    static AirWing guard(FactionAPI faction){
        AirWing w=new AirWing();
        w.warthogs=0;w.sorties=AirRules.GUARD_SORTIES;w.ready=AirRules.GUARD_READY;w.fighter="Talon";w.picture="graphics/ships/talon/talon.png";
        try{
            var hull=Global.getSettings().getFighterWingSpec(pick(faction.getKnownFighters())).getVariant().getHullSpec();
            w.fighter=hull.getHullName();w.picture=hull.getSpriteName();
        }catch(RuntimeException ex){LocalBattle.LOG.warn("Rebels: no interceptor found for "+faction.getId()+", using Talons",ex);}
        return w;
    }
    private static String pick(Set<String> known){
        for(String id:new String[]{"thunder_wing","wasp_wing","talon_wing"})if(known.contains(id))return id;
        // A faction from another mod may fly only its own.
        for(String id:new TreeSet<>(known)){
            FighterWingSpecAPI spec=Global.getSettings().getFighterWingSpec(id);
            if(spec!=null&&spec.getRole()==WingRole.INTERCEPTOR)return id;
        }
        return "talon_wing";
    }

    /** Runs this side can fly in one battle. */
    int runs(){return fighter==null?AirRules.SORTIES:AirRules.GUARD_SORTIES;}
    int craft(boolean bombs){return bombs?warthogs:broadswords;}
    String name(boolean bombs){return bombs?"Warthog":fighter==null?"Broadsword":fighter;}
    /** Days until this kind can fly a run. */
    int wait(boolean bombs,int day){return AirRules.wait(day,bombs?ready:Math.max(ready,rested));}
    /** Fighters that can go up today to meet an enemy run. */
    int alert(int day){return AirRules.wait(day,rested)>0?0:broadswords;}

    void fly(Pass run){
        last=run;
        int left=run.flown-Integer.bitCount(run.down);
        if(run.bombs)warthogs=left;else{broadswords=left;rested=run.day+AirRules.REST;}
        sorties--;ready=run.day+AirRules.REST;
    }
    /** Fighters went up to meet an enemy run, and this many did not come back. */
    void meet(int day,int lost){broadswords=Math.max(0,broadswords-lost);rested=day+AirRules.REST;}

    /** A run as it happened, for the battle map to show once. */
    static final class Pass {
        final boolean bombs;
        final int day, flown, down;
        final String site;
        final long seed;
        /** Flown by the government. */
        boolean theirs;
        /** Fighters that came up to meet it, those of them shot down, and the part of {@code down} they shot down. */
        int foes, foesDown, duel;
        /** Pictures of the aircraft on this run and of those that met it; null for the network's own. */
        String ship, foe;
        boolean seen;
        /** Seconds already shown, so a redrawn screen picks the pass up where it was. */
        transient float shown;
        /** The player ordered it on this screen, so the screen should turn to the site. Cleared once it has. */
        transient boolean follow;
        Pass(boolean bombs,int day,String site,int flown,int down,long seed){
            this.bombs=bombs;this.day=day;this.site=site;this.flown=flown;this.down=down;this.seed=seed;
        }
        boolean showable(int today){return !seen&&today-day<=1;}
    }
}
