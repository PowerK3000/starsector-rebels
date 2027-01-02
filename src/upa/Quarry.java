package upa;

import com.fs.starfarer.api.Script;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.CampaignEventListener.FleetDespawnReason;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.FleetEventListener;
import com.fs.starfarer.api.impl.campaign.fleets.FleetFactoryV3;
import com.fs.starfarer.api.impl.campaign.fleets.FleetParamsV3;
import com.fs.starfarer.api.impl.campaign.ids.FleetTypes;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;
import com.fs.starfarer.api.util.Misc;
import java.util.Random;
import static upa.Rebels.*;

/**
 * A fleet somebody has been hired to stop, for either side. It tells the job how it ended: beaten, home safe, or gone.
 * Names of fields are in saves, so they are permanent.
 */
public final class Quarry implements FleetEventListener,Script {
    enum Kind{SUPPLIER,PAYROLL,HUNTER,FREIGHTER}
    static final int HUNT_DAYS=75;
    private CampaignFleetAPI fleet;
    private float strength;
    private boolean done;

    /** The fleet on its way, or null when it could not be put together. from: where it sets out, unused by a hunter. */
    static CampaignFleetAPI send(Kind kind,MarketAPI home,MarketAPI from,Random r){
        float fp=SpaceRules.passage(home.getSize(),true);
        SectorEntityToken there=home.getPrimaryEntity(),start=from==null?there:from.getPrimaryEntity();
        CampaignFleetAPI f=switch(kind){
            case SUPPLIER -> Packs.rebels(home,fp*.8f,"Arms Smugglers",r);
            case PAYROLL -> Packs.hunters(home,fp,"Paymaster's Convoy");
            case HUNTER -> Packs.company(home,fp*1.3f,true);
            case FREIGHTER -> freighter(home,fp);};
        if(f==null)return null;
        Quarry q=new Quarry();q.fleet=f;q.strength=f.getFleetPoints();
        f.addEventListener(q);
        if(kind!=Kind.SUPPLIER)Misc.makeLowRepImpact(f,"upa_quarry");
        Misc.makeImportant(f,"upa_quarry");
        if(kind==Kind.HUNTER){
            f.setName("Hired Hunter");
            Packs.place(f,there,900,r);
            f.addAssignment(FleetAssignment.PATROL_SYSTEM,there,HUNT_DAYS,"clearing the shipping lanes");
            f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN,there,30,"going home, paid");
            return f;
        }
        f.getMemoryWithoutUpdate().set(MemFlags.MEMORY_KEY_MAKE_NON_AGGRESSIVE,true);
        if(kind==Kind.SUPPLIER)f.getCargo().addCommodity(SmallArms.ID,10+5*home.getSize());
        if(kind==Kind.FREIGHTER)f.getCargo().addSupplies(20*home.getSize());
        Packs.place(f,start,60,r);
        f.addAssignment(FleetAssignment.ORBIT_PASSIVE,start,4+r.nextInt(3),"loading at "+from.getName());
        f.addAssignment(FleetAssignment.GO_TO_LOCATION,there,120,switch(kind){case SUPPLIER -> "smuggling arms to ";case FREIGHTER -> "carrying supplies to ";default -> "taking the garrison's pay to ";}+home.getName());
        f.addAssignment(FleetAssignment.ORBIT_PASSIVE,there,1,"unloading at "+home.getName(),q);
        f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN,there,30,"unloading at "+home.getName());
        return f;
    }
    /** The ruler's own freighter with a light escort. Null when nothing could be put together. */
    private static CampaignFleetAPI freighter(MarketAPI home,float fp){
        Packs.hostile(home.getFactionId());
        FleetParamsV3 params=new FleetParamsV3(null,home.getLocationInHyperspace(),home.getFactionId(),null,FleetTypes.TRADE,fp*.6f,fp*.6f,0,0,0,0,0);
        params.ignoreMarketFleetSizeMult=true;
        CampaignFleetAPI f=FleetFactoryV3.createFleet(params);
        if(f==null||f.isEmpty())return null;
        f.setName("Supply Freighter");
        return f;
    }
    private void end(Boolean beaten){
        if(done)return;
        done=true;
        Misc.makeUnimportant(fleet,"upa_quarry");
        GovJob.quarry(fleet,beaten);CellJob.quarry(fleet,beaten);
    }
    /** Arrived. */
    public void run(){end(false);}
    public void reportFleetDespawnedToListener(CampaignFleetAPI f,FleetDespawnReason reason,Object param){
        if(f==fleet)end((reason==FleetDespawnReason.DESTROYED_BY_BATTLE||reason==FleetDespawnReason.NO_MEMBERS)&&!(param instanceof BattleAPI b&&!b.isPlayerInvolved())?Boolean.TRUE:null);
    }
    public void reportBattleOccurred(CampaignFleetAPI f,CampaignFleetAPI winner,BattleAPI battle){
        if(done||f!=fleet||fleet.getFleetPoints()>=strength*SpaceRules.TURN_BACK)return;
        // Somebody else got there first: nothing to pay for, and nobody to blame.
        end(battle==null||battle.isPlayerInvolved()?Boolean.TRUE:null);
        fleet.clearAssignments();
        Misc.giveStandardReturnToSourceAssignments(fleet);
    }
}
