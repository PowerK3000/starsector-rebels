package upa;

import exerelin.campaign.intel.groundbattle.dialog.*;
import com.fs.starfarer.api.ui.*;

import exerelin.campaign.intel.groundbattle.GroundUnit;
import exerelin.campaign.intel.groundbattle.IndustryForBattle;

import java.util.*;

/** Native card clicks and map drops share a single destination validator. */
final class BattleOrders {
 private BattleOrders(){}

 /** Selection value of Order.objective: choose (or release) a formation rather than send it anywhere. */
 static final int SELECT=-1;
 private static final float ROW=22, ART_W=64, ART_H=32;

 /** Button id for one order. Its own type, so no Nex button handler can mistake it for a unit or loot pair. */
 static final class Order {
    final String unit;   // GroundUnit.id
    final int objective; // index into LocalBattle.getIndustries(), or SELECT
    Order(String unit,int objective){this.unit=unit;this.objective=objective;}
    @Override public boolean equals(Object o){
        return o instanceof Order&&((Order)o).objective==objective&&Objects.equals(((Order)o).unit,unit);
    }
    @Override public int hashCode(){return Objects.hash(unit,objective);}
 }

 static void move(LocalBattle b,GroundUnit unit,IndustryForBattle site,IntelUIAPI ui){
    if(b==null||unit==null||site==null||!b.commandable())return;
    String refusal=b.order(unit,site);
    if(refusal==null)unit.updateActionText();
    else com.fs.starfarer.api.Global.getSector().getCampaignUI().addMessage(refusal);
    if(ui!=null){b.saveScrollerPos();ui.updateUIForItem(b);}
 }
 static boolean press(LocalBattle b,Object id,IntelUIAPI ui){
    if(!(id instanceof Order||id instanceof GroundUnit||id instanceof GroundUnit.UnitQuickMoveHax))return false;
    if(b==null||!b.commandable()||b.getOutcome()!=null||ui==null)return true;
    GroundUnit unit=id instanceof GroundUnit u?u:id instanceof GroundUnit.UnitQuickMoveHax q?q.unit:null;
    if(id instanceof Order o){
        for(var u:b.localUnits())if(u.id.equals(o.unit))unit=u;
        if(o.objective>=0&&o.objective<b.getIndustries().size()){
            move(b,unit,b.getIndustries().get(o.objective),ui);return true;
        }
    }
    if(unit==null||!b.localUnits().contains(unit)||unit.getLocation()==null)return true;
    b.saveScrollerPos();
    ui.showDialog(b.getMarket().getPrimaryEntity(),new Destination(b,unit,ui));
    return true;
 }
 /** Only Nex's ground destination picker. No transition to the fleet management menu. */
 private static final class Destination extends UnitOrderDialogPlugin {
    final LocalBattle battle;
    Destination(LocalBattle battle,GroundUnit u,IntelUIAPI screen){
        super(battle,u,screen);this.battle=battle;setQuickMove(true);
    }
    @Override protected void selectMoveOrDeployDestination(boolean deploy){
        if(deploy||!battle.commandable()){leave(false);return;}
        var picker=new GBIndustryPickerDialogDelegate(battle,getIFBs()){
            @Override protected String getHeaderString(){return "Orders for "+unit.getName();}
            @Override public void customDialogConfirm(){
                var target=selectedIndustry;
                leave(false);
                move(Destination.this.battle,unit,target,ui);
            }
            @Override public void customDialogCancel(){leave(false);}
        };
        int[] dims=picker.getWantedDimensions();
        dialog.showCustomDialog(dims[0]+16,dims[1]+dims[4],picker);
    }
    @Override public void optionSelected(String text,Object data){leave(false);}
 }
}

