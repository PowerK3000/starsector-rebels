package upa;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.fleets.DisposableFleetManager;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.util.Misc;
import java.util.*;
import static upa.Rebels.*;

/**
 * Rebel ships in the system of a war, preying on the ruler's traders and patrols, and the hunting parties sent after
 * them. The base game's own spawner for fleets the player can come across, one for each side. What they do to each
 * other reaches the war through Fronts, like any other battle there. Saved by the game as one of its scripts.
 */
public class Raiders extends DisposableFleetManager {
    private boolean government;

    static void install(){
        boolean rebels=false,hunters=false;
        for(EveryFrameScript s:sector().getScripts())if(s instanceof Raiders r){if(r.government)hunters=true;else rebels=true;}
        if(!rebels)sector().addScript(new Raiders());
        if(!hunters){Raiders h=new Raiders();h.government=true;sector().addScript(h);}
    }
    @Override protected String getSpawnId(){return government?"upa_hunters":"upa_raiders";}
    @Override protected int getDesiredNumFleetsForSpawnLocation(){
        MarketAPI m=p!=null&&p.on("raiders")?Packs.front(currSpawnLoc):null;
        if(m==null)return 0;
        float control=data().worlds.get(m.getId()).control;
        return government?SpaceRules.hunters(control):SpaceRules.raiders(control);
    }
    @Override protected CampaignFleetAPI spawnFleetImpl(){
        MarketAPI m=Packs.front(currSpawnLoc);
        if(m==null||!p.on("raiders"))return null;
        Random r=new Random();
        float control=data().worlds.get(m.getId()).control,fp=SpaceRules.pack(m.getSize(),control,r.nextFloat());
        CampaignFleetAPI f=government?Packs.hunters(m,fp*SpaceRules.HUNTER_EDGE,"Hunting Party"):Packs.rebels(m,fp,null,r);
        if(f==null)return null;
        setLocationAndOrders(f,.1f,.1f);
        return f;
    }
    @Override protected String getActionInsideText(StarSystemAPI system,CampaignFleetAPI f){return government?"hunting rebel ships":"raiding "+name(system)+" shipping";}
    @Override protected String getActionOutsideText(StarSystemAPI system,CampaignFleetAPI f){return getActionInsideText(system,f);}
    private String name(StarSystemAPI system){
        MarketAPI m=Packs.front(system);
        return m==null?"government":m.getFaction().getPersonNamePrefix();
    }
    // ---- A patrol that changes sides ----
    /**
     * A real patrol the player could be looking at goes over to the rebels. Its ships move to a new fleet, because the
     * old one still takes orders from the base that sent it. Nothing happens where no patrol is out.
     */
    static void month(MarketAPI m,Politics v){
        if(!p.on("raiders")||m.getStarSystem()==null)return;
        if(SpaceRules.dice(m.getId(),data().turn,5).nextFloat()>=SpaceRules.defection(v.control))return;
        for(CampaignFleetAPI f:m.getStarSystem().getFleets()){
            var mind=f.getMemoryWithoutUpdate();
            if(f.isPlayerFleet()||f.isStationMode()||f.getBattle()!=null||!f.getFaction().getId().equals(v.owner)
                ||!mind.getBoolean(MemFlags.MEMORY_KEY_PATROL_FLEET)||mind.contains(Packs.HUNTER)
                ||mind.getBoolean(MemFlags.MEMORY_KEY_MISSION_IMPORTANT)||f.getFleetPoints()<8)continue;
            defect(m,v,f);
            return;
        }
    }
    static void defect(MarketAPI m,Politics v,CampaignFleetAPI from){
        CampaignFleetAPI f=com.fs.starfarer.api.impl.campaign.fleets.FleetFactoryV3.createEmptyFleet(Uprising.RESISTANCE,FleetTypes.PATROL_MEDIUM,null);
        for(var ship:from.getFleetData().getMembersListCopy()){
            var captain=ship.getCaptain();
            boolean flag=ship.isFlagship();
            from.getFleetData().removeFleetMember(ship);
            f.getFleetData().addFleetMember(ship);
            if(captain!=null&&!captain.isDefault()){f.getFleetData().addOfficer(captain);ship.setCaptain(captain);}
            if(flag&&captain!=null)f.setCommander(captain);
        }
        f.getFleetData().ensureHasFlagship();
        Packs.hostile(v.owner);
        f.setName("Deserters");
        f.getMemoryWithoutUpdate().set(Packs.REBEL,m.getId());
        f.getMemoryWithoutUpdate().set(MemFlags.MEMORY_KEY_NO_REP_IMPACT,true);
        from.getContainingLocation().addEntity(f);
        f.setLocation(from.getLocation().x,from.getLocation().y);
        SectorEntityToken hide=OrbitBattle.quiet(m.getStarSystem(),m);
        f.addAssignment(FleetAssignment.GO_TO_LOCATION,hide,20,"joining the rebels");
        f.addAssignment(FleetAssignment.RAID_SYSTEM,hide,60,"raiding "+m.getFaction().getPersonNamePrefix()+" shipping");
        f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN,hide,60,"going into hiding");
        from.despawn(com.fs.starfarer.api.campaign.CampaignEventListener.FleetDespawnReason.OTHER,null);
        v.control=Politics.cap(v.control+SpaceRules.DEFECTION);
        Dispatch.event(v,"Patrol changes sides",m.getName()+" - A patrol has gone over to the rebels and taken its ships along.");
    }
}
