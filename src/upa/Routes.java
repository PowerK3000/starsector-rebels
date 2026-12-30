package upa;
import com.fs.starfarer.api.Script;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.fleets.*;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.util.Misc;
import static upa.Rebels.*;

final class Routes implements Script {
    String from,to,kind,owner,customer,shipment,arrivalSystem;
    int amount;
    static int load(int stock,float distance,float range){
        return distance>range?0:Math.min(30,Math.max(0,stock));
    }
    static boolean hub(MarketAPI m){
        return m!=null&&m==Sanctuary.home()&&Logistics.base(m)&&Misc.getStorageCargo(m)!=null
          &&(m.hasFunctionalIndustry(Industries.SPACEPORT)||m.hasFunctionalIndustry(Industries.MEGAPORT));
    }
    CampaignFleetAPI fleet;
    int conflict;
    boolean done;
    static boolean usable(MarketAPI m){
        return m!=null&&(Logistics.base(m)||Logistics.open(m)&&record(m).joined);
    }
    static void operate(MarketAPI m){
        if(!founded()||!usable(m))return;
        Politics home=record(m);
        if(home.order==null||home.destination==null||home.nextTrip>data().turn)return;
        MarketAPI dest=sector().getEconomy().getMarket(home.destination);
        if(!usable(dest)||m==dest||m.getFaction().isHostileTo(dest.getFaction())){home.order=null;return;}
        boolean escort=home.order.equals("guard");
        int fee=escort?12000:2500;
        if(Sanctuary.cargo().getCredits().get()<fee)return;
        if("depot".equals(home.order)){
            if(!hub(dest)||!home.joined||home.stock<=0||Misc.getDistanceLY(m.getPrimaryEntity(),dest.getPrimaryEntity())>p.n("rangeLY"))return;
        }else if(!escort){
            var food=m.getCommodityData(Commodities.FOOD);
            if(food.getMaxSupply()<=food.getMaxDemand())return;
        }
        if(send(m,dest,home.order,record(dest),true)){
            home.nextTrip=data().turn+(escort?4:3);
            Sanctuary.cargo().getCredits().subtract(fee);data().expenses+=fee;
        }
    }
    static boolean send(MarketAPI m,MarketAPI dest,String kind,Politics v,boolean player){
        if(m==null||dest==null||m==dest||m.getStarSystem()==null||dest.getStarSystem()==null
            ||protectedSystem(m.getStarSystem())||protectedSystem(dest.getStarSystem())
            ||Misc.isStoryCritical(m)||Misc.isStoryCritical(dest))return false;
        boolean shipment="depot".equals(kind);
        boolean cargo=shipment||kind.equals("aid")||kind.equals("trade");
        String fid=player?Factions.PLAYER:m.getFactionId();
        FleetParamsV3 params=new FleetParamsV3(m,m.getLocationInHyperspace(),player?IND:fid,null,
            cargo?FleetTypes.TRADE_SMALL:FleetTypes.PATROL_MEDIUM,cargo?12:player?35:65,cargo?15:0,5,0,0,0,0);
        CampaignFleetAPI f=FleetFactoryV3.createFleet(params);
        if(f==null||f.isEmpty())return false;
        if(player)f.setFaction(fid,true);
        f.setName((player?data().name:m.getName())+(cargo?" supply convoy":" expeditionary group"));
        if(cargo&&!shipment)f.getCargo().addCommodity(kind.equals("aid")?Commodities.SUPPLIES:Commodities.FOOD,30);
        SectorEntityToken origin=m.getPrimaryEntity(),target=dest.getPrimaryEntity();
        Routes mission=new Routes();
        if(shipment){
            Politics home=record(m);
            int units=load(home.stock,Misc.getDistanceLY(origin,target),p.n("rangeLY"));
            if(units==0||!hub(dest)||!home.joined)return false;
            mission.shipment=home.cargo;mission.amount=units;mission.arrivalSystem=dest.getStarSystem().getId();
            f.getCargo().addCommodity(home.cargo,units);
            home.stock-=units;
        }
        m.getStarSystem().addEntity(f);f.setLocation(origin.getLocation().x,origin.getLocation().y);
        mission.from=m.getId();mission.to=dest.getId();mission.kind=kind;mission.fleet=f;
        mission.owner=m.getFactionId();mission.customer=dest.getFactionId();mission.conflict=v.epoch;
        f.addAssignment(FleetAssignment.GO_TO_LOCATION,target,60,"bound for "+dest.getName(),mission);
        if(!cargo)f.addAssignment(FleetAssignment.PATROL_SYSTEM,target,45,"patrolling near "+dest.getName());
        f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN,origin,90);
        data().note(f.getName()+" departed for "+dest.getName()+".");
        return true;
    }
    public void run(){
        if(done)return;done=true;
        MarketAPI m=sector().getEconomy().getMarket(from),dest=sector().getEconomy().getMarket(to);
        if(m==null||dest==null||!owner.equals(m.getFactionId())||!customer.equals(dest.getFactionId())
            ||fleet==null||!fleet.isAlive()||fleet.getStarSystem()!=dest.getStarSystem()
            ||Misc.getDistance(fleet,dest.getPrimaryEntity())>1000)return;
        if(kind.equals("depot")){
            if(!hub(dest)||!record(m).joined||!usable(m)||!arrivalSystem.equals(dest.getStarSystem().getId()))return;
            int delivered=Math.min(amount,(int)fleet.getCargo().getCommodityQuantity(shipment));
            if(delivered<=0)return;
            fleet.getCargo().removeCommodity(shipment,delivered);
            Misc.getStorageCargo(dest).addCommodity(shipment,delivered);
            data().note("Sanctuary received "+delivered+" "+shipment+" from "+m.getName()+".");
            return;
        }
        if(kind.equals("trade")||kind.equals("guard")){
            if(!usable(m)||!usable(dest)||!founded()||m.getFaction().isHostileTo(dest.getFaction()))return;
            if(kind.equals("trade")){
                int units=Math.min(30,(int)fleet.getCargo().getCommodityQuantity(Commodities.FOOD));
                fleet.getCargo().removeCommodity(Commodities.FOOD,units);
                int pay=units*200;
                Sanctuary.cargo().getCredits().add(pay);data().paid+=pay;record(m).income+=pay;
                data().note(dest.getName()+" accepted "+units+" food for "+pay+" credits.");
            }
            return;
        }
        Politics v=data().worlds.get(to);
        if(!target(m)||!target(dest)||v==null||!v.war||v.epoch!=conflict)return;
        boolean defense=kind.equals("reinforcement");
        if(!owner.equals(defense?v.ally:v.sponsor))return;
        // The sponsor's own test: a Liberator or a fallen government pays for a rising without being at open war.
        if(defense?dest.getFaction().getRelationship(owner)<.5f:!Remnants.opposed(owner,dest))return;
        if(kind.equals("aid")){
            int n=Math.min(30,(int)fleet.getCargo().getSupplies());
            fleet.getCargo().removeSupplies(n);
            v.control=Politics.cap(v.control+n/10f);
            // Each unloaded unit lands once, in the leading underground's stores (the AID_DELIVERY source). Units it
            // cannot hold are consumed by the fighting. They are no longer parked in Politics.depot: that chapter
            // depot lost its only outlet when the Board world page was retired, so crediting it hid supplies the
            // player could never reach. Board.install folds any legacy depot into the player's council once.
            Underground lead=Underground.leading(dest,v);
            if(lead!=null&&!lead.frozen)Ledger.depositSupplies(lead,Ledger.Source.AID_DELIVERY,Math.min(n,Ledger.room(lead)),"Backer's aid convoy");
        }else v.control=Politics.cap(v.control+(defense?-6:6));
        Dispatch.publish(v,kind.equals("aid")?"Supplies delivered":"Expedition arrived");
        data().note(m.getName()+" forces reached "+dest.getName()+".");
    }
}
