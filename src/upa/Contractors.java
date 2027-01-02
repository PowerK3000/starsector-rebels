package upa;

import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.CampaignEventListener.FleetDespawnReason;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.FleetEventListener;
import com.fs.starfarer.api.impl.campaign.ids.*;
import java.util.*;
import static upa.Rebels.*;

/**
 * A mercenary company hired by either side of a war for one contract. The side that pays gains Control when the
 * company arrives, and loses it again when somebody destroys the company. Saved with the fleet it watches.
 */
final class Contractors implements FleetEventListener {
    static final String KEY="$rebelsContract";
    private String world;
    private boolean government,done;
    private int conflict;
    private float strength;

    static void month(MarketAPI m,Politics v){
        if(!p.on("mercenaries")||!v.war||m.getStarSystem()==null)return;
        Random r=SpaceRules.dice(m.getId(),data().turn,8);
        for(boolean government:new boolean[]{true,false})
            if(r.nextFloat()<SpaceRules.HIRE_CHANCE&&!mem(m).getBoolean(flag(government)))hire(m,v,government,r);
    }
    private static String flag(boolean government){return KEY+(government?"Gov":"Reb");}
    static boolean hire(MarketAPI m,Politics v,boolean government,Random r){
        Underground u=Underground.leading(m,v);
        // The player spends their own organization's money, so only the others hire by themselves.
        if(government?v.control<SpaceRules.HIRE_GOVERNMENT:v.control<SpaceRules.HIRE_REBELS||u==null||u.command()||u.credits<2*SpaceRules.HIRE_COST)return false;
        float fp=SpaceRules.company(m.getSize());
        CampaignFleetAPI f=Packs.company(m,fp,government);
        if(f==null)return false;
        if(!government&&!Ledger.spendCredits(u,Ledger.Use.RECRUITMENT,SpaceRules.HIRE_COST,"Mercenaries"))return false;
        Contractors c=new Contractors();
        c.world=m.getId();c.government=government;c.conflict=v.epoch;c.strength=f.getFleetPoints();
        f.addEventListener(c);
        SectorEntityToken here=m.getPrimaryEntity(),hide=OrbitBattle.quiet(m.getStarSystem(),m);
        Packs.place(f,government?here:hide,300,r);
        f.addAssignment(government?FleetAssignment.PATROL_SYSTEM:FleetAssignment.RAID_SYSTEM,government?here:hide,SpaceRules.HIRE_DAYS,government?"under contract to the government":"under contract to the rebels");
        f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN,government?here:hide,60,"leaving at the end of a contract");
        mem(m).set(flag(government),true,SpaceRules.HIRE_DAYS*2);
        v.control=Politics.cap(v.control+(government?-1:1)*SpaceRules.HIRE_SWING);
        Dispatch.event(v,government?"Government hires mercenaries":"Rebels hire mercenaries",m.getName()+" - "
            +(government?"The government has paid a mercenary company to patrol the system.":"The rebels have found the money for a mercenary company."));
        return true;
    }
    private void beaten(){
        if(done)return;
        done=true;
        Politics v=Packs.war(world);
        if(v==null||v.epoch!=conflict)return;
        v.control=Politics.cap(v.control+(government?1:-1)*SpaceRules.HIRE_SWING);
        Dispatch.event(v,"Mercenaries beaten",sector().getEconomy().getMarket(world).getName()+" - The mercenaries working for the "+(government?"government":"rebels")+" have been beaten and are leaving.");
    }
    public void reportFleetDespawnedToListener(CampaignFleetAPI f,FleetDespawnReason reason,Object param){
        if(reason==FleetDespawnReason.DESTROYED_BY_BATTLE||reason==FleetDespawnReason.NO_MEMBERS)beaten();
    }
    public void reportBattleOccurred(CampaignFleetAPI f,CampaignFleetAPI winner,BattleAPI battle){
        if(done||f.getFleetPoints()>=strength*SpaceRules.TURN_BACK)return;
        beaten();
        f.clearAssignments();
        f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN,Packs.exit((StarSystemAPI)f.getContainingLocation(),f),60,"leaving after a defeat");
    }
}
