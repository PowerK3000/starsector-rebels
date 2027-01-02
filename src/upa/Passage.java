package upa;

import com.fs.starfarer.api.Script;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.CampaignEventListener.FleetDespawnReason;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.FleetEventListener;
import com.fs.starfarer.api.impl.campaign.fleets.*;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.util.*;
import java.util.*;
import static upa.Rebels.*;

/**
 * People leaving a world at war with somebody after them: captured rebels moved to another prison while a rebel pack
 * waits for the transport, and families of rebels running for a safe port with a patrol behind them. Real fleets, so
 * what happens in space decides the story, with or without the player. Saved with the fleet it watches.
 */
final class Passage implements Script, FleetEventListener {
    static final String KEY="$rebelsPassage";
    private String world,ruler,haven;
    private boolean prison,done;
    private int conflict;
    private float strength;
    private CampaignFleetAPI fleet;

    static void month(MarketAPI m,Politics v){
        if(!p.on("passages")||!v.war||m.getStarSystem()==null)return;
        Random r=SpaceRules.dice(m.getId(),data().turn,4);
        for(boolean prison:new boolean[]{true,false})
            if(r.nextFloat()<SpaceRules.PASSAGE_CHANCE&&!mem(m).getBoolean(flag(prison)))send(m,v,prison,r);
    }
    /** Where a transport from here would go, or null when none could leave. */
    static MarketAPI prison(MarketAPI m,Politics v){
        return m.getStarSystem()==null||Packs.exit(m.getStarSystem(),m.getPrimaryEntity())==null?null:haven(m,v,true);
    }
    private static String flag(boolean prison){return KEY+(prison?"Prison":"Families");}

    static boolean send(MarketAPI m,Politics v,boolean prison,Random r){return send(m,v,prison,r,true);}
    /** Without pursuers when somebody has been told to deal with it alone. */
    static boolean send(MarketAPI m,Politics v,boolean prison,Random r,boolean pursued){
        MarketAPI to=haven(m,v,prison);
        SectorEntityToken from=m.getPrimaryEntity(),door=Packs.exit(m.getStarSystem(),from);
        if(to==null||door==null)return false;
        float fp=SpaceRules.passage(m.getSize(),prison);
        // Prisoners go in troop transports under guard; families in whatever liners and freighters would take them.
        FleetParamsV3 params=new FleetParamsV3(m,m.getLocationInHyperspace(),prison?v.owner:Factions.INDEPENDENT,prison?null:.3f,
            prison?FleetTypes.PATROL_MEDIUM:FleetTypes.TRADE_LINER,prison?fp*.7f:fp*.15f,prison?0:fp*.2f,0,prison?fp*.3f:0,prison?0:fp*.65f,0,0);
        params.ignoreMarketFleetSizeMult=true;
        CampaignFleetAPI f=FleetFactoryV3.createFleet(params);
        if(f==null||f.isEmpty())return false;
        Passage c=new Passage();
        c.world=m.getId();c.ruler=v.owner;c.haven=to.getId();c.prison=prison;c.conflict=v.epoch;c.fleet=f;c.strength=f.getFleetPoints();
        f.setName(prison?"Prison Transport":"Evacuation Ships");
        if(!prison)f.setFaction(Uprising.RESISTANCE,true);
        var mind=f.getMemoryWithoutUpdate();
        mind.set(KEY,world(m,prison));
        // They run from a fight whatever the odds, and are worth pointing out to somebody who is following the war.
        mind.set(MemFlags.MEMORY_KEY_AVOID_PLAYER_SLOWLY,!prison);
        mind.set(MemFlags.MEMORY_KEY_MAKE_NON_AGGRESSIVE,true);
        f.addEventListener(c);
        Packs.place(f,from,50,r);
        f.addAssignment(FleetAssignment.ORBIT_PASSIVE,from,2+r.nextInt(2),prison?"loading prisoners":"taking people aboard");
        f.addAssignment(FleetAssignment.GO_TO_LOCATION,to.getPrimaryEntity(),120,(prison?"taking prisoners to ":"taking families to ")+to.getName());
        f.addAssignment(FleetAssignment.ORBIT_PASSIVE,to.getPrimaryEntity(),1,"docking at "+to.getName(),c);
        f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN,to.getPrimaryEntity(),30,"docking at "+to.getName());
        // The pursuers. The rebels lie in wait at the way out; the patrol leaves from the world behind the families.
        // Every other time the ambush is a heavy one, or the patrol is slow to leave.
        boolean luck=r.nextBoolean();
        CampaignFleetAPI after=!pursued?null:prison?Packs.rebels(m,c.strength*(luck?SpaceRules.HEAVY_AMBUSH:SpaceRules.AMBUSH),null,r):Packs.hunters(m,c.strength*SpaceRules.PURSUIT,"Pursuit Patrol");
        if(after!=null){
            Packs.place(after,prison?door:from,prison?700:200,r);
            after.getMemoryWithoutUpdate().set(MemFlags.MEMORY_KEY_MAKE_AGGRESSIVE,true,40);
            if(!prison)after.addAssignment(FleetAssignment.ORBIT_PASSIVE,from,luck?SpaceRules.PURSUIT_LATE:SpaceRules.PURSUIT_READY,"getting under way");
            after.addAssignment(FleetAssignment.INTERCEPT,f,40,prison?"waiting for the prison transport":"chasing the evacuation ships");
            after.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN,prison?OrbitBattle.quiet(m.getStarSystem(),m):from,60,prison?"going into hiding":"returning to "+m.getName());
        }
        mem(m).set(flag(prison),true,150);
        Dispatch.event(v,prison?"Prisoners being moved":"Rebel families leaving",m.getName()+" - "
            +(prison?"Captured rebels are being moved to "+to.getName()+". "+(pursued?"Their friends know which way the transport is going.":"")
                    :"Families of rebel fighters are leaving for "+to.getName()+", and a patrol is going after them."));
        return true;
    }
    private static String world(MarketAPI m,boolean prison){return m.getId()+(prison?"/prison":"/families");}
    /** The nearest port that would take them: another of the ruler's worlds for prisoners, one out of its reach for families. */
    private static MarketAPI haven(MarketAPI m,Politics v,boolean prison){
        MarketAPI best=null;float near=Float.MAX_VALUE;
        for(MarketAPI o:markets()){
            if(o==m||o.isHidden()||!o.hasSpaceport()||o.getStarSystem()==null||o.getStarSystem()==m.getStarSystem())continue;
            Politics there=data().worlds.get(o.getId());
            if(there!=null&&there.war)continue;
            if(prison?!o.getFactionId().equals(v.owner):o.getFactionId().equals(v.owner)||exerelin.campaign.AllianceManager.areFactionsAllied(o.getFactionId(),v.owner)
                ||Factions.PIRATES.equals(o.getFactionId())||Factions.LUDDIC_PATH.equals(o.getFactionId()))continue;
            float d=Misc.getDistance(o.getLocationInHyperspace(),m.getLocationInHyperspace());
            if(d<near){near=d;best=o;}
        }
        return best;
    }
    private Politics war(){
        Politics v=Packs.war(world);
        return v!=null&&v.epoch==conflict&&ruler.equals(v.owner)?v:null;
    }
    /** Arrived. */
    public void run(){
        if(done)return;
        Politics v=war();
        finish();log("arrived");
        if(prison){CellJob.transport(world,false);GovJob.transport(world,false);}
        MarketAPI m=sector().getEconomy().getMarket(world),to=sector().getEconomy().getMarket(haven);
        if(v==null||to==null||fleet==null||!fleet.isAlive())return;
        v.control=Politics.cap(v.control+SpaceRules.passage(!prison));
        if(!prison)Refugees.arrive(to,m);
        Dispatch.event(v,prison?"Prisoners delivered":"Rebel families safe",m.getName()+" - "
            +(prison?"The captured rebels have reached a prison on "+to.getName()+".":"The families have landed at "+to.getName()+". The government has lost its hold over their relatives."));
    }
    private void log(String end){Packs.log((prison?"prison transport":"evacuation")+" from "+world+" "+end);}
    private void finish(){
        done=true;
        MarketAPI m=sector().getEconomy().getMarket(world);
        if(m!=null)mem(m).unset(flag(prison));
    }
    private void taken(){
        if(done)return;
        Politics v=war();
        finish();log("caught");
        if(prison){CellJob.transport(world,true);GovJob.transport(world,true);}
        if(v==null)return;
        MarketAPI m=sector().getEconomy().getMarket(world);
        v.control=Politics.cap(v.control+SpaceRules.passage(prison));
        String free="";
        if(prison){
            Underground u=Underground.leading(m,v);
            if(u!=null&&!Underground.paused(u,v)){
                int room=Underground.crowd(Muster.willing(Politics.cap(Politics.fin(v.support)),m.getSize()))-Underground.enlisted(Underground.at(m));
                int n=Ledger.join(u,Math.max(0,Math.min(room,SpaceRules.prisoners(m.getSize()))),false,"Freed prisoners");
                if(n>0&&u.command())free=" "+n+" of them have joined your fighters.";
            }
        }
        Dispatch.event(v,prison?"Prisoners freed":"Rebel families caught",m.getName()+" - "
            +(prison?"The prison transport never arrived. The rebels aboard are free."+free:"The patrol caught the evacuation ships. The families are in custody."));
    }
    public void reportFleetDespawnedToListener(CampaignFleetAPI f,FleetDespawnReason reason,Object param){
        if(f!=fleet)return;
        if(reason==FleetDespawnReason.DESTROYED_BY_BATTLE||reason==FleetDespawnReason.NO_MEMBERS)taken();
        else if(!done){finish();log("gone, "+reason);if(prison){CellJob.transport(world,false);GovJob.gone(world);}}
    }
    public void reportBattleOccurred(CampaignFleetAPI f,CampaignFleetAPI winner,BattleAPI battle){
        if(done||f!=fleet||fleet.getFleetPoints()>=strength*SpaceRules.TURN_BACK)return;
        taken();
        fleet.clearAssignments();
        Misc.giveStandardReturnToSourceAssignments(fleet);
    }
}
