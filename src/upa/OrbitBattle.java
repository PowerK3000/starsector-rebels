package upa;

import com.fs.starfarer.api.*;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.*;
import com.fs.starfarer.api.impl.campaign.fleets.*;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.util.*;
import exerelin.campaign.intel.groundbattle.GroundBattleIntel;
import java.util.*;
import static upa.Rebels.*;

/**
 * The rebels' own fleet: many small flotillas of whatever flies, which gather out of the way, then go for the station
 * together. Real fleets fighting the base game's battles, so patrols can scatter them and the player can join either
 * side. If the station falls, the rising starts at once with their ships overhead. Saved as a script until it's over.
 */
final class OrbitBattle implements EveryFrameScript {
    enum Phase{GATHER,ATTACK,HOLD,DONE}
    static final String KEY="$rebelsOrbit";
    static final float GATHER_DAYS=6, ATTACK_DAYS=30, REACH=600, ARRIVED=1500;
    private static final String[] NAMES={"Armed Haulers","Mining Crews","Dock Workers' Squadron","Old Patrol Boats","Salvagers","Deserter Squadron","Volunteer Pilots","Converted Freighters","Home Guard","Free Traders"};
    private String world,owner;
    private int conflict;
    private Phase phase=Phase.GATHER;
    private float days,since,strength;
    private SectorEntityToken muster;
    private final List<CampaignFleetAPI> fleets=new ArrayList<>();

    /** The month's chance of a fleet. True when one sets out. */
    static boolean consider(MarketAPI m,Politics v){
        if(!p.on("orbit")||!v.war||GroundBattleIntel.getOngoing(m)!=null||Talks.holding(m)||!SpaceRules.orbitDue(v.age,v.control,data().turn,v.orbitTurn))return false;
        if(SpaceRules.dice(m.getId(),data().turn,3).nextFloat()>=SpaceRules.orbitChance(v.control))return false;
        return launch(m,v);
    }
    static Industry station(MarketAPI m){
        Industry i=Misc.getStationIndustry(m);
        return i!=null&&i.isFunctional()&&!i.isDisrupted()&&Misc.getStationFleet(m)!=null?i:null;
    }
    static boolean launch(MarketAPI m,Politics v){
        Underground u=Underground.leading(m,v);
        if(u==null||Underground.paused(u,v)||u.personnel.reserve<30||m.getStarSystem()==null||station(m)==null||mem(m).getBoolean(KEY))return false;
        OrbitBattle b=new OrbitBattle();
        b.world=m.getId();b.owner=v.owner;b.conflict=v.epoch;
        if(!b.raise(m,v))return false;
        v.orbitTurn=data().turn+1;
        mem(m).set(KEY,true,60);
        FactionAPI us=sector().getFaction(Uprising.RESISTANCE);
        if(!us.isHostileTo(v.owner))us.setRelationship(v.owner,-.75f);
        sector().addScript(b);
        Dispatch.event(v,"Rebel fleet gathering",m.getName()+" - Rebel ships are gathering near "+b.muster.getName()+" to attack the station.");
        return true;
    }
    private boolean raise(MarketAPI m,Politics v){
        StarSystemAPI system=m.getStarSystem();
        Random r=new Random();
        muster=quiet(system,m);
        List<SectorEntityToken> doors=new ArrayList<>(system.getJumpPoints());doors.add(muster);Anchorage.door(m,doors);
        List<String> names=new ArrayList<>(List.of(NAMES));Collections.shuffle(names,r);
        for(int i=0,n=SpaceRules.flotillas(v.control)+Anchorage.extra(m);i<n;i++){
            float fp=SpaceRules.flotilla(m.getSize(),r.nextFloat());
            // Civilian and pirate hulls in poor condition, a few deserters among them.
            FleetParamsV3 params=new FleetParamsV3(null,m.getLocationInHyperspace(),i%3==2?Factions.INDEPENDENT:Factions.PIRATES,.2f,
                FleetTypes.PATROL_SMALL,fp,fp*.2f,0,0,0,0,0);
            params.ignoreMarketFleetSizeMult=true;
            params.maxShipSize=m.getSize()>=6?3:2;
            CampaignFleetAPI f=FleetFactoryV3.createFleet(params);
            if(f==null||f.isEmpty())continue;
            RebelHulls.refit(f,r);
            f.setFaction(Uprising.RESISTANCE,true);
            f.setName(names.get(i%names.size()));
            var mind=f.getMemoryWithoutUpdate();
            mind.set(KEY,world);
            mind.set(MemFlags.FLEET_NO_MILITARY_RESPONSE,true);
            mind.set(MemFlags.MEMORY_KEY_NO_REP_IMPACT,true);
            SectorEntityToken door=doors.get(r.nextInt(doors.size()));
            system.addEntity(f);
            var at=Misc.getPointAtRadius(door.getLocation(),200+r.nextInt(600));
            f.setLocation(at.x,at.y);
            f.addAssignment(FleetAssignment.GO_TO_LOCATION,muster,GATHER_DAYS,"joining the fleet");
            f.addAssignment(FleetAssignment.ORBIT_AGGRESSIVE,muster,60,"waiting for the others");
            fleets.add(f);strength+=f.getFleetPoints();
        }
        return !fleets.isEmpty();
    }
    /** Somewhere to gather: the planet furthest from the world and from anyone living, or a way out of the system. */
    static SectorEntityToken quiet(StarSystemAPI system,MarketAPI m){
        SectorEntityToken best=null;float far=0;
        List<SectorEntityToken> places=new ArrayList<>(system.getPlanets());places.addAll(system.getJumpPoints());
        for(SectorEntityToken e:places){
            if(e instanceof PlanetAPI planet&&planet.isStar()||e.getMarket()!=null&&!e.getMarket().isPlanetConditionMarketOnly())continue;
            float d=Misc.getDistance(e,m.getPrimaryEntity());
            if(d>far){far=d;best=e;}
        }
        return best==null?system.getCenter():best;
    }

    public boolean isDone(){return phase==Phase.DONE;}
    public boolean runWhilePaused(){return false;}
    public void advance(float amount){
        if(phase==Phase.DONE)return;
        float d=sector().getClock().convertToDays(amount);
        days+=d;since+=d;
        if(since<.1f)return;
        since=0;
        MarketAPI m=sector().getEconomy().getMarket(world);
        Politics v=data().worlds.get(world);
        fleets.removeIf(f->!f.isAlive()||f.isEmpty());
        if(phase==Phase.HOLD){if(days>30||fleets.isEmpty())scatter(m);return;}
        if(m==null||v==null||!v.war||v.epoch!=conflict||!owner.equals(m.getFactionId())){scatter(m);return;}
        CampaignFleetAPI station=Misc.getStationFleet(m);
        // A station somebody else knocked out is theirs for the taking, but they have to be there to take it.
        if(phase==Phase.ATTACK&&station(m)==null&&nearest(m)<ARRIVED){won(m,v);return;}
        float left=0;for(CampaignFleetAPI f:fleets)left+=f.getFleetPoints();
        if(left<strength*.2f){lost(m,v,"Rebel fleet destroyed","The rebel fleet was destroyed fighting for the station.");return;}
        if(phase==Phase.GATHER){if(days>=GATHER_DAYS)attack(m,station);return;}
        if(days>ATTACK_DAYS){lost(m,v,"Rebel fleet driven off","The rebel fleet couldn't take the station and has scattered.");return;}
        if(station!=null)strike(station);
    }
    private void attack(MarketAPI m,CampaignFleetAPI station){
        phase=Phase.ATTACK;days=0;
        float hold=0;
        if(station!=null)for(var ship:station.getFleetData().getMembersListCopy())hold+=ship.getMemberStrength();
        Global.getLogger(OrbitBattle.class).info(String.format("Rebels: battle for orbit begins: %s, against a station of strength %.0f and patrols of %.0f",
            this,hold,com.fs.starfarer.api.impl.campaign.command.WarSimScript.getFactionStrength(m.getFaction(),m.getStarSystem())));
        for(CampaignFleetAPI f:fleets){
            f.clearAssignments();
            f.getMemoryWithoutUpdate().set(MemFlags.MEMORY_KEY_MAKE_AGGRESSIVE,true);
            f.addAssignment(FleetAssignment.ATTACK_LOCATION,m.getPrimaryEntity(),ATTACK_DAYS+5,"attacking the station at "+m.getName());
        }
    }
    /**
     * They go in together or not at all: one flotilla alone would be shot down, or its captain would think better of it.
     * Half of those left must be within reach, unless they have already waited long enough.
     */
    private void strike(CampaignFleetAPI station){
        List<CampaignFleetAPI> near=new ArrayList<>();int free=0;
        for(CampaignFleetAPI f:fleets){
            if(f.getBattle()!=null)continue;
            free++;
            if(f.getContainingLocation()==station.getContainingLocation()&&Misc.getDistance(f,station)<REACH)near.add(f);
        }
        if(near.isEmpty())return;
        BattleAPI battle=station.getBattle();
        if(battle==null){
            if(near.size()*2<free&&days<15)return;
            battle=Global.getFactory().createBattle(near.get(0),station);
        }
        for(CampaignFleetAPI f:near)if(f.getBattle()==null&&battle.canJoin(f))battle.join(f);
    }
    private void won(MarketAPI m,Politics v){
        phase=Phase.HOLD;days=0;
        for(CampaignFleetAPI f:fleets)if(f.getBattle()==null){
            f.clearAssignments();
            f.addAssignment(FleetAssignment.DEFEND_LOCATION,m.getPrimaryEntity(),35,"holding the orbit of "+m.getName());
        }
        v.control=Politics.cap(v.control+SpaceRules.ORBIT_WON);
        if(v.network)Laurels.award("rebels_orbit");
        v.orbitWon=data().turn+1;
        report("won");
        // The station decides the hour: whatever was planned for a later month begins today. Without anyone to arm it waits.
        Underground u=Underground.leading(m,v);
        boolean ready=u!=null&&u.available()>=Muster.SMALLEST;
        Dispatch.event(v,"Rebels win the station",m.getName()+" - The station has fallen to the rebel fleet. "
            +(ready?"The uprising is starting now.":"There aren't enough armed fighters below to rise with them."));
        if(!ready)return;
        launched().remove(m.getId());
        if(Uprising.launch(m,v))v.finalWarningTurn=0;
    }
    private void report(String result){Global.getLogger(OrbitBattle.class).info("Rebels: battle for orbit "+result+": "+this);}
    private void lost(MarketAPI m,Politics v,String title,String line){
        report(title);
        v.control=Politics.cap(v.control-SpaceRules.ORBIT_LOST);
        Underground u=Underground.leading(m,v);
        if(u!=null)u.personnel.lose(Math.round(u.personnel.reserve*SpaceRules.ORBIT_CREW));
        Dispatch.event(v,title,m.getName()+" - "+line);
        scatter(m);
    }
    private void scatter(MarketAPI m){
        phase=Phase.DONE;
        if(m!=null)mem(m).unset(KEY);
        for(CampaignFleetAPI f:fleets)if(f.isAlive()){
            f.clearAssignments();
            f.getMemoryWithoutUpdate().unset(MemFlags.MEMORY_KEY_MAKE_AGGRESSIVE);
            f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN,muster,60,"scattering");
        }
        fleets.clear();
    }
    @Override public String toString(){float left=0;int fighting=0;for(CampaignFleetAPI f:fleets){left+=f.getFleetPoints();if(f.getBattle()!=null)fighting++;}
        return world+" "+phase+" day "+Math.round(days)+", "+fleets.size()+" fleets, "+fighting+" fighting, "+Math.round(left)+" of "+Math.round(strength)+" points";}
    /** How far the closest flotilla is from the world. */
    private float nearest(MarketAPI m){
        float d=Float.MAX_VALUE;
        for(CampaignFleetAPI f:fleets)if(f.getContainingLocation()==m.getContainingLocation())d=Math.min(d,Misc.getDistance(f,m.getPrimaryEntity()));
        return d;
    }
}
