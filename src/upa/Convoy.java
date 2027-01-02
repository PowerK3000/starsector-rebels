package upa;

import com.fs.starfarer.api.*;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.CampaignEventListener.FleetDespawnReason;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.FleetEventListener;
import com.fs.starfarer.api.impl.campaign.fleets.*;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.util.*;
import exerelin.campaign.AllianceManager;
import java.util.*;
import static upa.Rebels.*;

/**
 * Smugglers bringing arms to the rebels, and suppression fleets bringing troops to the government. Nexerelin sends both
 * to its own rebellions, which ours replace. Anyone can stop them on the way, the player included. Saved with its fleet.
 */
final class Convoy implements Script, FleetEventListener {
    /** On the fleet, so a second one of the kind isn't sent while the first is still out: the world's id and the side. */
    static final String KEY="$rebelsConvoy";
    private String world,customer;
    private boolean government,done;
    private int conflict;
    private float strength;
    /** Hired fighters aboard a smuggler run. 0 in fleets that set out before this, and in suppression fleets. */
    private int gunmen;
    private CampaignFleetAPI fleet;

    static void month(MarketAPI m,Politics v){
        if(!p.on("convoys")||!v.war||m.getStarSystem()==null)return;
        Random r=SpaceRules.dice(m.getId(),data().turn,1);
        for(boolean government:new boolean[]{false,true})
            if(r.nextFloat()<SpaceRules.CONVOY_CHANCE&&!out(m,government))send(m,v,government,r);
    }
    private static String tag(MarketAPI m,boolean government){return m.getId()+(government?"/government":"/rebels");}
    /** One of the kind is still on its way. Forgotten after a season, in case the fleet vanished without a word. */
    static boolean out(MarketAPI m,boolean government){return mem(m).getBoolean(KEY+(government?"Gov":"Reb"));}

    static boolean send(MarketAPI m,Politics v,boolean government,Random r){
        MarketAPI from=source(m,v,government,r);
        if(from==null)return false;
        String flag=government?from.getFactionId():v.sponsor!=null&&v.sponsor.equals(from.getFactionId())&&!from.getFaction().isHostileTo(m.getFaction())
            ?from.getFactionId():Factions.INDEPENDENT;
        float fp=SpaceRules.convoy(m.getSize(),government);
        FleetParamsV3 params=new FleetParamsV3(from,from.getLocationInHyperspace(),flag,null,
            government?"nex_suppressionFleet":FleetTypes.TRADE_SMUGGLER,government?fp*.85f:fp*.4f,government?fp*.05f:fp*.35f,fp*.05f,government?fp*.1f:0,0,0,0);
        params.ignoreMarketFleetSizeMult=true;
        CampaignFleetAPI f=FleetFactoryV3.createFleet(params);
        if(f==null||f.isEmpty())return false;
        Convoy c=new Convoy();
        c.world=m.getId();c.customer=v.owner;c.government=government;c.conflict=v.epoch;c.fleet=f;c.strength=f.getFleetPoints();
        f.setName(government?"Suppression Fleet":"Smugglers");
        var mind=f.getMemoryWithoutUpdate();
        mind.set(KEY,tag(m,government));
        if(!government){mind.set(MemFlags.MEMORY_KEY_SMUGGLER,true);Misc.makeLowRepImpact(f,"smuggler");}
        f.getCargo().addCommodity(government?Commodities.MARINES:Commodities.HAND_WEAPONS,government?20*m.getSize():SpaceRules.smuggledArms(m.getSize()));
        if(!government){
            c.gunmen=SpaceRules.smuggledGunmen(m.getSize());
            f.getCargo().addCommodity(Gunmen.ID,c.gunmen);
        }
        f.addEventListener(c);
        SectorEntityToken home=from.getPrimaryEntity(),there=m.getPrimaryEntity();
        from.getContainingLocation().addEntity(f);f.setLocation(home.getLocation().x,home.getLocation().y);
        String what=government?"bringing troops to ":"smuggling arms to ";
        f.addAssignment(FleetAssignment.ORBIT_PASSIVE,home,2+r.nextInt(4),"loading at "+from.getName());
        f.addAssignment(FleetAssignment.GO_TO_LOCATION,there,150,what+m.getName());
        f.addAssignment(FleetAssignment.ORBIT_PASSIVE,there,2,government?"landing troops on "+m.getName():"unloading at "+m.getName(),c);
        f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN,home,150,"returning to "+from.getName());
        mem(m).set(KEY+(government?"Gov":"Reb"),true,120);
        Dispatch.event(v,government?"Suppression fleet sent":"Smugglers on the way",m.getName()+" - "
            +(government?"A suppression fleet is leaving "+from.getName()+" with troops for the garrison.":"Smugglers are leaving "+from.getName()+" with arms for the rebels."));
        return true;
    }
    /** Closer and larger ports first, as Nexerelin weighs them. Troops come from the ruler and its allies; arms from the patron or any open port. */
    private static MarketAPI source(MarketAPI m,Politics v,boolean government,Random r){
        WeightedRandomPicker<MarketAPI> picker=new WeightedRandomPicker<>(r);
        for(MarketAPI o:markets()){
            if(o==m||o.isHidden()||!o.hasSpaceport()||o.isPlayerOwned()||o.getFaction().isPlayerFaction()||o.getStarSystem()==null||o.getStarSystem()==m.getStarSystem())continue;
            Politics there=data().worlds.get(o.getId());
            if(there!=null&&there.war)continue;
            String id=o.getFactionId();
            float w=o.getSize()*20000/Math.max(5000,Misc.getDistance(o.getLocationInHyperspace(),m.getLocationInHyperspace()));
            if(government){
                if(!id.equals(v.owner)&&!AllianceManager.areFactionsAllied(id,v.owner))continue;
                if(!id.equals(v.owner))w/=2;
                if(Misc.isMilitary(o))w*=2;
            }else{
                if(id.equals(v.owner)||AllianceManager.areFactionsAllied(id,v.owner)||o.getFaction().isHostileTo(Factions.INDEPENDENT)&&!id.equals(v.sponsor))continue;
                if(id.equals(v.sponsor))w*=3;
            }
            picker.add(o,w);
        }
        return picker.pick();
    }
    private Politics war(){
        Politics v=data()==null?null:data().worlds.get(world);
        MarketAPI m=sector().getEconomy().getMarket(world);
        return v!=null&&m!=null&&v.war&&v.epoch==conflict&&customer.equals(m.getFactionId())?v:null;
    }
    /** Arrived. */
    public void run(){
        if(done)return;
        Politics v=war();
        MarketAPI m=sector().getEconomy().getMarket(world);
        if(v==null||fleet==null||!fleet.isAlive()||Misc.getDistance(fleet,m.getPrimaryEntity())>1000){finish();return;}
        finish();
        v.control=Politics.cap(v.control+(government?-1:1)*SpaceRules.CONVOY_SWING);
        if(government){
            fleet.getCargo().removeMarines(fleet.getCargo().getMarines());
            Dispatch.event(v,"Suppression fleet arrived",m.getName()+" - Fresh troops have landed to help the garrison.");
            return;
        }
        fleet.getCargo().removeCommodity(Commodities.HAND_WEAPONS,fleet.getCargo().getCommodityQuantity(Commodities.HAND_WEAPONS));
        fleet.getCargo().removeCommodity(Gunmen.ID,fleet.getCargo().getCommodityQuantity(Gunmen.ID));
        Underground u=Underground.leading(m,v);
        int hired=0;
        if(u!=null&&!u.frozen){
            int free=SpaceRules.hidden(gunmen,Muster.willing(Politics.cap(Politics.fin(v.support)),m.getSize()),Underground.enlisted(Underground.at(m)));
            hired=free>0?Ledger.hire(u,free,0,Ledger.Source.AID_DELIVERY,"Gunmen brought by smugglers"):0;
            Ledger.equip(u,Ledger.Source.AID_DELIVERY,SpaceRules.smuggledArms(m.getSize()),"Smugglers");
            Ledger.depositSupplies(u,Ledger.Source.AID_DELIVERY,Math.min(Ledger.room(u),SpaceRules.smuggledSupplies(m.getSize())),"Smugglers");
        }
        Dispatch.event(v,"Smugglers got through",m.getName()+" - Smugglers have landed arms and supplies for the rebels."
            +(hired>0?" "+Words.count(hired,"hired gunman","hired Gunmen")+" came with them.":""));
    }
    private void finish(){
        done=true;
        MarketAPI m=sector().getEconomy().getMarket(world);
        if(m!=null)mem(m).unset(KEY+(government?"Gov":"Reb"));
    }
    private void beaten(){
        if(done)return;
        Politics v=war();
        finish();
        if(v==null)return;
        MarketAPI m=sector().getEconomy().getMarket(world);
        v.control=Politics.cap(v.control+(government?1:-1)*SpaceRules.CONVOY_SWING);
        Dispatch.event(v,government?"Suppression fleet beaten":"Smugglers stopped",m.getName()+" - "
            +(government?"The suppression fleet was beaten before it could land.":"The smugglers were stopped before they could land."));
    }
    public void reportFleetDespawnedToListener(CampaignFleetAPI f,FleetDespawnReason reason,Object param){
        if(f!=fleet)return;
        if(reason==FleetDespawnReason.DESTROYED_BY_BATTLE||reason==FleetDespawnReason.NO_MEMBERS)beaten();
        else if(!done)finish();
    }
    public void reportBattleOccurred(CampaignFleetAPI f,CampaignFleetAPI winner,BattleAPI battle){
        if(done||f!=fleet||fleet.getFleetPoints()>=strength*SpaceRules.TURN_BACK)return;
        beaten();
        fleet.clearAssignments();
        Misc.giveStandardReturnToSourceAssignments(fleet);
    }
}
