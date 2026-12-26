package upa;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.*;
import com.fs.starfarer.api.impl.campaign.fleets.*;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.util.Misc;
import static upa.Rebels.*;

class Mobilization {
    static void start(MarketAPI m,Politics v){
        Council.organize(m,v);
        // Fixed once at the outbreak: Underground.leading, Rebels.settle and Federation.successor all read v.cause.
        v.cause=Council.playerLeads(m,v)?data().name:v.party;
        v.security=m.getStabilityValue();
        v.defected=false;v.ally=null;v.reserve=null;
        for(MarketAPI other:markets()){
            if(!target(other)||other.getFactionId().equals(v.owner)||other.getFactionId().equals(v.sponsor))continue;
            if(m.getFaction().getRelationship(other.getFactionId())>=.5f&&Misc.getDistanceLY(m.getPrimaryEntity(),other.getPrimaryEntity())<15){
                v.ally=other.getFactionId();break;
            }
        }
        new Dispatch(m,v,false);new Dispatch(m,v,true);
        var params=new FleetParamsV3(m,m.getLocationInHyperspace(),v.owner,null,FleetTypes.PATROL_SMALL,
                5*m.getSize(),0,0,0,0,0,0);
        CampaignFleetAPI f=FleetFactoryV3.createFleet(params);
        if(f==null||f.isEmpty())return;
        f.setName(m.getName()+" reserves");
        f.getMemoryWithoutUpdate().set("$rebelsGuard",m.getId());
        m.getStarSystem().addEntity(f);f.setLocation(m.getPrimaryEntity().getLocation().x,m.getPrimaryEntity().getLocation().y);
        f.addAssignment(FleetAssignment.DEFEND_LOCATION,m.getPrimaryEntity(),560,"securing "+m.getName());
        f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN,m.getPrimaryEntity(),45);
        v.reserve=f.getId();
    }
    static CampaignFleetAPI guard(MarketAPI m,Politics v){
        if(v.reserve==null||m.getStarSystem()==null)return null;
        for(var f:m.getStarSystem().getFleets())if(v.reserve.equals(f.getId())&&m.getId().equals(f.getMemoryWithoutUpdate().getString("$rebelsGuard"))&&f.getBattle()==null&&!Misc.isStoryCritical(f.getMemoryWithoutUpdate()))return f;
        return null;
    }
    static void before(MarketAPI m,Politics v){
        if(v.ally!=null&&m.getFaction().getRelationship(v.ally)<.5f)v.ally=null;
        if(v.sponsor!=null&&!Remnants.opposed(v.sponsor,m))v.sponsor=null;
        var f=guard(m,v);
        // A flat monthly chance once Control passes Bars.DEFECTION: the old (loyalty+rapport)/140 read a number the
        // player could not see, and defection is now a story event triggered from the Control bar alone.
        if(!v.defected&&v.control>=Bars.DEFECTION&&f!=null&&v.sponsor!=null&&data().rng.nextFloat()<Bars.DEFECTION_CHANCE){
            f.setFaction(v.sponsor,true);f.setName(m.getName()+" volunteers");
            f.clearAssignments();f.addAssignment(FleetAssignment.PATROL_SYSTEM,m.getPrimaryEntity(),60);
            f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN,m.getPrimaryEntity(),45);
            v.defected=true;v.control=Politics.cap(v.control+6);
            data().note(m.getName()+" reserves pledged their support to "+v.leader+".");
            Dispatch.publish(v,"Defection of the reserves");
        }
        Council.month(m,v);
    }
    static void release(MarketAPI m,Politics v){
        var f=guard(m,v);
        if(f!=null){f.clearAssignments();f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN,m.getPrimaryEntity(),25);}
        v.reserve=null;
    }
}
