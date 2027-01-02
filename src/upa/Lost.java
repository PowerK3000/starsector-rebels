package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.ColonyPlayerHostileActListener;
import com.fs.starfarer.api.impl.campaign.ids.Conditions;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.MarketCMD.TempData;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.Nex_MarketCMD.TempDataInvasion;
import exerelin.campaign.InvasionRound.InvasionRoundResult;
import exerelin.utilities.InvasionListener;
import java.util.List;

/**
 * A job's other world can be lost. It calls the job off unless the player did it, so this also remembers, on the world
 * itself, that the player bombarded, raided or took it.
 */
public final class Lost implements ColonyPlayerHostileActListener,InvasionListener {
    /** In market memory, which is in saves. */
    static final String HIT="$upa_playerHit";

    public static void install(){
        Global.getSector().getListenerManager().addListener(new Lost(),true);
    }
    /** Destroyed, collapsed or out of the economy. */
    static boolean gone(MarketAPI world){
        return world==null||!world.isInEconomy()||world.hasCondition(Conditions.DECIVILIZED);
    }
    /** Gone or in other hands, by no act of the player. owner null: saved before owners were kept, so hands are not compared. */
    static boolean lost(MarketAPI world,String owner){
        if(!gone(world)&&(owner==null||owner.equals(world.getFactionId())))return false;
        return world==null||!world.getMemoryWithoutUpdate().getBoolean(HIT);
    }
    /** Remembered for as long as the longest of these jobs runs. */
    private static void mark(MarketAPI world){
        if(world!=null)world.getMemoryWithoutUpdate().set(HIT,true,GovJob.DAYS);
    }

    @Override public void reportRaidForValuablesFinishedBeforeCargoShown(InteractionDialogAPI dialog,MarketAPI market,TempData data,CargoAPI cargo){mark(market);}
    @Override public void reportRaidToDisruptFinished(InteractionDialogAPI dialog,MarketAPI market,TempData data,Industry industry){mark(market);}
    @Override public void reportTacticalBombardmentFinished(InteractionDialogAPI dialog,MarketAPI market,TempData data){mark(market);}
    @Override public void reportSaturationBombardmentFinished(InteractionDialogAPI dialog,MarketAPI market,TempData data){mark(market);}
    @Override public void reportMarketTransfered(MarketAPI market,FactionAPI newOwner,FactionAPI oldOwner,boolean playerInvolved,
            boolean isCapture,List<String> factionsToNotify,float repChangeStrength){
        if(playerInvolved&&isCapture)mark(market);
    }
    @Override public void reportInvadeLoot(InteractionDialogAPI dialog,MarketAPI market,TempDataInvasion data,CargoAPI cargo){}
    @Override public void reportInvasionRound(InvasionRoundResult result,CampaignFleetAPI fleet,MarketAPI defender,float attack,float defence){}
    @Override public void reportInvasionFinished(CampaignFleetAPI fleet,FactionAPI attacker,MarketAPI market,float rounds,boolean success){}
}
