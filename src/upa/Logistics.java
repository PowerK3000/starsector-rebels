package upa;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.*;
import com.fs.starfarer.api.campaign.comm.*;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.impl.campaign.fleets.SupportFleetSpawner;
import com.fs.starfarer.api.impl.campaign.intel.misc.SupportFleetIntel;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.MiscCMD.SupportFleetType;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.MiscCMD.SupportFleetSize;
import com.fs.starfarer.api.util.Misc;
import exerelin.campaign.intel.specialforces.PlayerSpecialForcesIntel;
import static upa.Rebels.*;
import com.fs.starfarer.api.impl.campaign.fleets.RouteManager;
import com.fs.starfarer.api.impl.campaign.fleets.EconomyFleetRouteManager;
import com.fs.starfarer.api.impl.campaign.fleets.EconomyFleetAssignmentAI.EconomyRouteData;

final class Logistics {
 static boolean open(MarketAPI m){
    return target(m)&&founded()&&!m.getFaction().isHostileTo(Factions.PLAYER)&&!record(m).war&&m.getStabilityValue()>=4;
 }
 // Count completed legal outbound shipments only. Brokerage replaces regular dues.
 static void observeTrade(){
    for(var route:RouteManager.getInstance().getRoutesForSource(EconomyFleetRouteManager.SOURCE_ID)){
        if(route.getCurrent()==null||route.getCurrent().getId()!=EconomyFleetRouteManager.ROUTE_DST_UNLOAD
            ||!(route.getCustom() instanceof EconomyRouteData))continue;
        EconomyRouteData tx=(EconomyRouteData)route.getCustom();
        if(tx.smuggling||tx.from==null||tx.to==null||tx.cargoDeliver.isEmpty())continue;
        Politics v=data().worlds.get(tx.from.getId());
        if(v==null||!v.joined||!v.cargo.equals("brokerage")||v.tradeMonth==data().turn||v.lastPaid==data().turn
           ||!v.owner.equals(tx.from.getFactionId())||!open(tx.from)||!target(tx.to))continue;
        String key="$reb_route_"+route.getTimestamp()+"_"+route.getSeed();
        if(mem(tx.from).getBoolean(key))continue;
        int units=0;
        for(var item:tx.cargoDeliver)units+=Math.max(0,item.units);
        int amount=Math.min((int)p.n("dues"),units*3);
        if(amount<=0)continue;
        mem(tx.from).set(key,true,180f);
        v.tradeMonth=data().turn;v.deliveries++;v.income+=amount;data().paid+=amount;
        Sanctuary.cargo().getCredits().add(amount);
    }
 }
 // Compact dues (pay/Politics.yieldFor) were removed with unified Support: joined is cleared on load by
 // retireLegacyCompact() and migrate() and nothing sets it, so the hook could never pay. The joined field stays
 // because saves carry it; the remaining joined gates here and in Routes are inert until a ledger-backed compact.
 static boolean base(MarketAPI m){
    return m!=null&&m.isPlayerOwned()&&m.getStarSystem()!=null&&!protectedSystem(m.getStarSystem())&&!Misc.isStoryCritical(m)
        &&(m.hasCondition(Conditions.OUTPOST)||m.hasIndustry(Industries.SPACEPORT)||m.hasIndustry(Industries.MEGAPORT)||m.hasIndustry(Industries.WAYSTATION));
 }
 static String dispatch(MarketAPI m,boolean patrol){
    StarSystemAPI dest=sector().getPlayerFleet().getStarSystem();
    if(!base(m)&&!(open(m)&&record(m).joined))return "Origin unavailable.";
    if(dest==null||protectedSystem(dest)||dest==m.getStarSystem())return "Enter a different, unprotected destination system.";
    if(mem(m).getBoolean("$reb_convoy"))return "This base has already dispatched a fleet.";
    int price=patrol?120000:60000;
    if(Sanctuary.cargo().getCredits().get()<price)return "Insufficient credits.";
    SupportFleetType type=patrol?SupportFleetType.TASK_FORCE:SupportFleetType.RESUPPLY;
    var route=SupportFleetSpawner.addSupportFleetRoute(type,SupportFleetSize.SMALL,dest.getHyperspaceAnchor(),m,false);
    if(route==null)return "No suitable jump point.";
    sector().getIntelManager().addIntel(new SupportFleetIntel(route,dest,type,SupportFleetSize.SMALL),false);
    Sanctuary.cargo().getCredits().subtract(price);mem(m).set("$reb_convoy",true,120f);
    return "Dispatched to "+dest.getName()+". See fleet Intel.";
 }
 static String collect(MarketAPI m,boolean group){
    if(!open(m)||!record(m).joined||!Recovery.near(m.getPrimaryEntity()))return "Approach an active partner.";
    Politics v=record(m);if(v.stock<=0)return "No shipment available.";
    CargoAPI c=Sanctuary.cargo();
    if(group){
        c=null;
        for(IntelInfoPlugin intel:sector().getIntelManager().getIntel(PlayerSpecialForcesIntel.class)){
            PlayerSpecialForcesIntel task=(PlayerSpecialForcesIntel)intel;
            if(task.getRoute()==null)continue;
            CampaignFleetAPI f=task.getRoute().getActiveFleet();
            if(f!=null&&f.getBattle()==null&&Recovery.near(f)){c=f.getCargo();break;}
        }
        if(c==null)return "No deployed Nex task group within range.";
    }
    int room=switch(v.cargo){case "fuel"->c.getFreeFuelSpace();case "crew"->c.getFreeCrewSpace();default->(int)c.getSpaceLeft();};
    int n=Math.min(v.stock,room);if(n<=0)return "No capacity.";
    c.addCommodity(v.cargo,n);v.stock-=n;return "Delivered "+n+" "+v.cargo+".";
 }
}
