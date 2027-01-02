package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.impl.campaign.missions.DelayedFleetEncounter;
import com.fs.starfarer.api.impl.campaign.missions.hub.HubMissionWithTriggers.*;
import com.fs.starfarer.api.util.Misc;
import exerelin.campaign.RevengeanceManager;
import java.util.*;
import static upa.Rebels.*;

/**
 * What a government does about a captain who arms its rebels. Every shipment, raid and job is remembered; enough of
 * them and a fleet comes looking. Nexerelin keeps its own score of open enemies, so it is told as well.
 */
final class Wrath {
    private Wrath(){}
    static void add(String faction,float points){
        if(p==null||!p.on("vengeance")||data()==null||faction==null||Factions.PLAYER.equals(faction)||Factions.INDEPENDENT.equals(faction)||points<=0)return;
        State s=data();
        if(s.wrath==null)s.wrath=new HashMap<>();
        float now=s.wrath.merge(faction,points,Float::sum);
        RevengeanceManager nex=RevengeanceManager.getManager();
        if(nex!=null)try{nex.addFactionPoints(faction,points/5);}
        catch(RuntimeException ex){Global.getLogger(Wrath.class).warn("Rebels: Nexerelin would not take the score",ex);}
        if(now>=SpaceRules.WRATH&&send(faction,now))s.wrath.put(faction,now-SpaceRules.WRATH);
    }
    /** Black-market sales count once a month on each world, however many crates they were split into. */
    static void market(com.fs.starfarer.api.campaign.econ.MarketAPI m){
        String key="$rebelsWrathMonth";
        if(mem(m).contains(key)&&mem(m).getInt(key)==data().turn)return;
        mem(m).set(key,data().turn);
        add(m.getFactionId(),SpaceRules.WRATH_MARKET);
    }
    /** Slowly forgotten. */
    static void month(){
        State s=data();
        if(s.wrath!=null)s.wrath.entrySet().removeIf(e->{e.setValue(e.getValue()-SpaceRules.WRATH_FADE);return e.getValue()<=0;});
    }
    /** The base game's own way of having a fleet catch up with somebody: somewhere in hyperspace, some weeks from now. */
    static boolean send(String faction,float points){
        DelayedFleetEncounter e=new DelayedFleetEncounter(new Random(),"upaWrath");
        e.setDelayVeryShort();
        e.setDoNotAbortWhenPlayerFleetTooStrong();
        e.setLocationInnerSector(true,faction);
        e.setEncounterInHyper();
        e.beginCreate();
        e.triggerCreateFleet(points>=2*SpaceRules.WRATH?FleetSize.LARGE:FleetSize.MEDIUM,FleetQuality.HIGHER,faction,FleetTypes.PATROL_LARGE,new org.lwjgl.util.vector.Vector2f());
        e.triggerSetAdjustStrengthBasedOnQuality(true,.75f);
        e.triggerSetStandardAggroInterceptFlags();
        e.triggerFleetSetName("Internal Security");
        e.triggerSetFleetGenericHailPermanent("UPAWrathHail");
        e.endCreate();
        say(Misc.ucFirst(Dispatch.power(faction))+" knows who has been arming its rebels.");
        return true;
    }
}
