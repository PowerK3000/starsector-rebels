package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.fleets.*;
import com.fs.starfarer.api.impl.campaign.ids.*;
import java.util.*;
import static upa.Rebels.*;

/** Makes the rebels' ships and the government's answer to them. What the fleets then do belongs to whoever asked. */
final class Packs {
    /** On every rebel fleet that fights in space, the world it fights for. */
    static final String REBEL="$rebelsPack";
    /** On every government fleet sent after them. */
    static final String HUNTER="$rebelsHunter";
    private static final String[] NAMES={"Raiders","Armed Haulers","Converted Freighters","Old Patrol Boats","Salvagers","Volunteer Pilots"};
    private Packs(){}

    /** Civilian and pirate hulls in poor condition under the rebels' flag. Null when nothing could be put together. */
    static CampaignFleetAPI rebels(MarketAPI m,float fp,String name,Random r){
        hostile(m.getFactionId());
        FleetParamsV3 params=new FleetParamsV3(null,m.getLocationInHyperspace(),r.nextInt(3)==0?Factions.INDEPENDENT:Factions.PIRATES,.2f,
            FleetTypes.PATROL_SMALL,fp,fp*.1f,0,0,0,0,0);
        params.ignoreMarketFleetSizeMult=true;
        params.maxShipSize=2;
        CampaignFleetAPI f=FleetFactoryV3.createFleet(params);
        if(f==null||f.isEmpty())return null;
        RebelHulls.refit(f,r);
        f.setFaction(Uprising.RESISTANCE,true);
        f.setName(name==null?NAMES[r.nextInt(NAMES.length)]:name);
        var mind=f.getMemoryWithoutUpdate();
        mind.set(REBEL,m.getId());
        mind.set(MemFlags.FLEET_NO_MILITARY_RESPONSE,true);
        mind.set(MemFlags.MEMORY_KEY_NO_REP_IMPACT,true);
        return f;
    }
    /** A patrol of the ruler's own ships. */
    static CampaignFleetAPI hunters(MarketAPI m,float fp,String name){
        hostile(m.getFactionId());
        FleetParamsV3 params=new FleetParamsV3(m,FleetTypes.PATROL_MEDIUM,fp,0,fp*.1f,0,0,0,0);
        params.ignoreMarketFleetSizeMult=true;
        CampaignFleetAPI f=FleetFactoryV3.createFleet(params);
        if(f==null||f.isEmpty())return null;
        f.setName(name);
        var mind=f.getMemoryWithoutUpdate();
        mind.set(HUNTER,m.getId());
        mind.set(MemFlags.MEMORY_KEY_PATROL_FLEET,true);
        return f;
    }
    /** Mercenaries under the flag of whoever pays them. */
    static CampaignFleetAPI company(MarketAPI m,float fp,boolean government){
        hostile(m.getFactionId());
        FleetParamsV3 params=new FleetParamsV3(null,m.getLocationInHyperspace(),Factions.MERCENARY,.8f,FleetTypes.PATROL_LARGE,fp,0,fp*.1f,0,0,0,0);
        params.ignoreMarketFleetSizeMult=true;
        CampaignFleetAPI f=FleetFactoryV3.createFleet(params);
        if(f==null||f.isEmpty())return null;
        f.setFaction(government?m.getFactionId():Uprising.RESISTANCE,true);
        f.setName("Mercenary Company");
        var mind=f.getMemoryWithoutUpdate();
        mind.set(government?HUNTER:REBEL,m.getId());
        if(!government){mind.set(MemFlags.FLEET_NO_MILITARY_RESPONSE,true);mind.set(MemFlags.MEMORY_KEY_NO_REP_IMPACT,true);}
        return f;
    }
    /** Fleets only fight those they are at war with, and the rebels have no diplomacy of their own. */
    static void hostile(String owner){
        FactionAPI us=sector().getFaction(Uprising.RESISTANCE);
        if(us!=null&&!us.isHostileTo(owner))us.setRelationship(owner,-.75f);
    }
    /** The war this fleet belongs to, while that war is still going on. */
    static Politics war(String world){
        if(world==null||data()==null)return null;
        Politics v=data().worlds.get(world);
        MarketAPI m=sector().getEconomy().getMarket(world);
        return v!=null&&m!=null&&v.war&&v.owner.equals(m.getFactionId())?v:null;
    }
    /** The war in this system the rebels are doing best in, or null. */
    static MarketAPI front(StarSystemAPI system){
        if(system==null||data()==null||protectedSystem(system))return null;
        MarketAPI best=null;float most=-1;
        for(MarketAPI m:sector().getEconomy().getMarkets(system)){
            Politics v=war(m.getId());
            if(v!=null&&v.control>most){most=v.control;best=m;}
        }
        return best;
    }
    static void place(CampaignFleetAPI f,SectorEntityToken at,float spread,Random r){
        at.getContainingLocation().addEntity(f);
        double a=r.nextDouble()*Math.PI*2;
        f.setLocation(at.getLocation().x+(float)Math.cos(a)*spread,at.getLocation().y+(float)Math.sin(a)*spread);
    }
    static SectorEntityToken exit(StarSystemAPI system,SectorEntityToken near){
        SectorEntityToken best=null;float d=Float.MAX_VALUE;
        for(SectorEntityToken j:system.getJumpPoints()){
            float x=com.fs.starfarer.api.util.Misc.getDistance(j,near);
            if(x<d){d=x;best=j;}
        }
        return best;
    }
    static void log(String s){Global.getLogger(Packs.class).info("Rebels: "+s);}
}
