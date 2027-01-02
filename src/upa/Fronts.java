package upa;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.SubmarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.util.Misc;
import exerelin.campaign.intel.rebellion.RebellionIntel;
import static upa.Rebels.*;

/**
 * Count each lost hull at its nearest eligible active front only, and credit the opposition for arms, rifles,
 * marines and supplies the player sells on a black market where Rebels runs the politics.
 */
final class Fronts extends BaseCampaignEventListener {
 /**
  * Black-market trade aid, Nex's rule on Rebels' worlds: only the black market helps, and only the rebels. Each
  * credited unit is taken out of the black market's own cargo and booked into the receiving council, so the aid is a
  * real hand-over (the single ledger) and the units cannot be bought back to sell again. Markets with their own Nex
  * rebellion are skipped because Nex's RebellionIntel already credits trade there; Rebels never runs on them.
  * Contained: a failure here is logged and the trade stands, because a listener exception would break the dialog.
  */
 public void reportPlayerMarketTransaction(PlayerMarketTransaction t){
    try{blackMarketAid(t);}
    catch(RuntimeException ex){
        String where=t==null||t.getMarket()==null?"?":t.getMarket().getId();
        Global.getLogger(Fronts.class).error("Rebels: black-market trade aid failed at "+where,ex);
    }
 }
 private static void blackMarketAid(PlayerMarketTransaction t){
    if(t==null||data()==null)return;
    MarketAPI m=t.getMarket();
    SubmarketAPI sub=t.getSubmarket();
    if(m==null||sub==null||sub.getPlugin()==null)return;
    // Both tests, as Nex makes them: the submarket must be one Nex counts (only the black market in 0.12.3d) and
    // its plugin must be a black market, which is what makes the sale help the rebels rather than the government.
    if(!RebellionIntel.ALLOWED_SUBMARKETS.contains(sub.getSpecId())||!sub.getPlugin().isBlackMarket())return;
    if(RebellionIntel.isOngoing(m)||!Board.aid(m))return;
    Politics v=data().worlds.get(m.getId());
    if(v==null)return;
    Underground u=tradeTarget(Shipments.receiver(m,v),Underground.get(m.getId(),Underground.movementOf(v)));
    if(u==null)return;
    CargoAPI cargo=sub.getCargo();
    if(cargo==null)return;

    // Marines join the one shared crowd, so they are bounded by the free part of it on this world (every council's
    // enlisted counted). Armaments are bounded so kits never outnumber the whole willing crowd. Supplies are bounded
    // by the depot's free storage. Whatever exceeds a bound is not credited and stays for sale.
    int crowd=Underground.crowd(Muster.willing(Politics.cap(Politics.fin(v.support)),m.getSize()));
    int freeCrowd=Math.max(0,crowd-Underground.enlisted(Underground.at(m)));
    int crateRoom=Math.max(0,crowd-Math.max(0,u.kits))/2;

    int marines=take(cargo,t,Commodities.MARINES,freeCrowd);
    if(marines>0)Ledger.volunteers(u,marines);
    int crates=take(cargo,t,Commodities.HAND_WEAPONS,crateRoom);
    if(crates>0)Ledger.equip(u,crates);
    int supplies=take(cargo,t,Commodities.SUPPLIES,Ledger.room(u));
    if(supplies>0){
        int got=Ledger.depositSupplies(u,Ledger.Source.FLEET_CARGO,supplies,"Black-market sale");
        // room() was read just above, so this only trips if storage changed in between; the rest goes back on sale.
        if(got<supplies)cargo.addCommodity(Commodities.SUPPLIES,supplies-got);
        supplies=got;
    }
    // Rifles have a rack of their own and wait there for recruits.
    int rifles=take(cargo,t,SmallArms.ID,Ledger.rack(u));
    if(rifles>0)Ledger.arm(u,rifles,false,"Black-market sale");
    if(marines+crates+supplies+rifles==0)return;

    float points=marines*RebellionIntel.VALUE_MARINES+crates*RebellionIntel.VALUE_WEAPONS+(supplies+rifles)*RebellionIntel.VALUE_SUPPLIES;
    float applied=v.addTradeAid(points,m.getSize());
    if(applied>0)Wrath.market(m);
    String goods=goods(marines,crates,supplies,rifles);
    if(applied>0&&v.war)Dispatch.publish(v,"Black-market arms reached the rebels");
    say(goods,points,applied,v,m.getSize());
 }
 /**
  * The council a black-market sale supplies, or null when none may. The player's own council never takes a sale:
  * the market has just paid the player for the goods, so booking them into a council the player commands would give
  * the player both the price and the goods (minted value). The player hands goods to their own council unpaid,
  * through its chair. Shipments.receiver names the player's council outside a war whenever a chapter exists (and
  * in a war declared in the organization's name), so the world's own opposition party takes the sale instead when
  * it keeps a council. A council gone to ground after a change of masters takes nothing: the goods would be seized.
  */
 static Underground tradeTarget(Underground receiver,Underground party){
    for(Underground u:new Underground[]{receiver,party})if(u!=null&&!u.command()&&!u.frozen)return u;
    return null;
 }
 /** Removes the credited units of one commodity from the black market's cargo and returns how many were taken. */
 private static int take(CargoAPI cargo,PlayerMarketTransaction t,String id,int bound){
    int n=Politics.tradeCredit(t.getQuantitySold(id),t.getQuantityBought(id),cargo.getCommodityQuantity(id),bound);
    if(n>0)cargo.removeCommodity(id,n);
    return n;
 }
 private static String goods(int marines,int crates,int supplies,int rifles){
    var parts=new java.util.ArrayList<String>();
    if(marines>0)parts.add(Words.count(marines,"marine","marines"));
    if(crates>0)parts.add(Words.count(crates,"heavy armament","heavy armaments"));
    if(supplies>0)parts.add(supplies+" supplies");
    if(rifles>0)parts.add(Words.count(rifles,"crate of small arms","crates of small arms"));
    return String.join(", ",parts);
 }
 /** One small line in the trade dialog, styled like Nex's own "Modified ... strength" line. */
 private static void say(String goods,float points,float applied,Politics v,int size){
    InteractionDialogAPI dialog=sector().getCampaignUI().getCurrentInteractionDialog();
    if(dialog==null||dialog.getTextPanel()==null)return;
    String pts=String.format("%.1f",points);
    String tail=applied>0?"the rebels act on it this month."
        :v.intervention==v.month+1?String.format("%.1f banked until next month.",v.tradeAid)
        :String.format("%.1f of %.0f banked.",v.tradeAid,Politics.tradeFloor(size));
    dialog.getTextPanel().setFontSmallInsignia();
    LabelAPI label=dialog.getTextPanel().addPara("The underground took "+goods+" off the black market: rebel aid +"+pts+"; "+tail);
    label.setHighlight(goods,pts);
    label.setHighlightColors(Misc.getHighlightColor(),Misc.getHighlightColor());
    dialog.getTextPanel().setFontInsignia();
 }
 public void reportFleetDespawned(CampaignFleetAPI fleet,FleetDespawnReason reason,Object param){
    if(data()!=null&&fleet!=null&&reason==FleetDespawnReason.DESTROYED_BY_BATTLE)Council.loss(fleet);
 }
 Fronts(){super(false);}
 public void reportBattleOccurred(CampaignFleetAPI winner,BattleAPI battle){
    if(battle==null||data()==null||battle.getSnapshotBothSides()==null)return;
    for(CampaignFleetAPI fleet:battle.getSnapshotBothSides()){
        if(fleet==null||fleet.getStarSystem()==null||protectedSystem(fleet.getStarSystem())||Misc.isStoryCritical(fleet.getMemoryWithoutUpdate()))continue;
        String fid=fleet.getFaction().getId();
        if(java.util.Arrays.asList(p.cfg.optString("excluded").split(" ")).contains(fid))continue;
        Politics active=null;float closest=4000;
        for(MarketAPI m:sector().getEconomy().getMarkets(fleet.getStarSystem())){
            Politics a=data().worlds.get(m.getId());
            if(a==null||!a.war||!a.owner.equals(m.getFactionId())||!target(m))continue;
            float distance=Misc.getDistance(fleet,m.getPrimaryEntity());
            if(distance<closest){closest=distance;active=a;}
        }
        if(active==null)continue;
        int fp=0;for(var member:Misc.getSnapshotMembersLost(fleet))fp+=member.getFleetPointCost();
        if(fp==0)continue;
        boolean trade=Misc.isTrader(fleet);
        int impact=Math.min(15,Math.max(1,Math.round(fp/12f)));
        active.damage=Politics.cap(active.damage+impact*(trade?2:1));
        active.losses+=fp;
        if(!trade)active.control=Politics.cap(active.control+((fid.equals(active.owner)||fid.equals(active.ally))?impact:fid.equals(active.sponsor)||fleet.getMemoryWithoutUpdate().contains(Packs.REBEL)?-impact:0));
        Dispatch.publish(active,trade?"Merchant shipping lost":"Fleet losses");
    }
 }
}
