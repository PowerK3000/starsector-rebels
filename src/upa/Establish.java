package upa;
import com.fs.starfarer.api.campaign.RepLevel;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import exerelin.campaign.intel.agents.*;
import java.awt.Color;
import static upa.Rebels.*;
/**
 * Nex agent "Establish Local Presence" (and, through Support, "Support Local Movement"). The class names are saved in
 * Nex intel, so they never change. A chapter comes from this order, with its time, success chance and detection risk
 * (agentConfig.json), or from meeting somebody in a bar (Contact). Rebels adds no port-menu options.
 * On success it opens the chapter and its underground council, raises the world's one Support number and seats the
 * underground chair in the comm directory. Support only raises Support where a chapter is already open.
 */
public class Establish extends CovertActionIntel {
    public String getDefId(){return "upaSeed";}
    protected boolean seed(){return true;}
    boolean valid(){return continuing();}
    /**
     * Establish needs a world with no chapter yet. It tests the chapter flag, never Support: a world that already
     * has Support (from Support agents, contact flow or a stood-down chapter) must still be able to found one.
     * Support needs an open chapter and room below the threshold.
     */
    boolean continuing(){
        if(!target(market) || (!seed()&&!founded()))return false;
        Politics v=record(market);
        return !v.war && v.truce==0 && market.getFaction()==targetFaction
            && (seed() ? !v.network && rested(v) : v.network && v.support<p.n("threshold"));
    }
    /** Months a stood-down world must wait before a new cell; stops +15 Support farming. */
    static final int REFOUND_MONTHS=6;
    static boolean rested(Politics v){return v.stoodDown<=0||data().turn-(v.stoodDown-1)>=REFOUND_MONTHS;}
    public boolean allowOwnMarket(){return false;}
    public boolean canRepeat(){return !seed() && valid();}
    public boolean dialogCanShowAction(AgentOrdersDialog d){return d.canConductLocalActions() && valid();}
    public boolean dialogCanActionProceed(AgentOrdersDialog d){return valid();}
    public void dialogInitAction(AgentOrdersDialog d){super.dialogInitAction(d);dialogPrintActionInfo(d);}
    public void dialogPrintActionInfo(AgentOrdersDialog d){
        d.getText().addPara("Local loyalty - "+market.getName()+" ("+Bars.loyaltyPct(x(market))+")");
        d.getText().addPara(seed()?Bars.lowerSeed((int)p.n("seed")):Bars.lowerRange((int)p.n("aidMin"),(int)p.n("aidMax")));
        super.dialogPrintActionInfo(d);
    }
    public void addCurrentActionPara(TooltipMakerAPI t,float pad){t.addPara(getDef().name,pad);}
    public void addCurrentActionBullet(TooltipMakerAPI t,Color color,float pad){
        t.addPara(getDef().name+" - "+Words.count(Math.round(daysRemaining),"day","days"),color,pad);
    }
    public void advanceImpl(float amount){
        if(result==null && !continuing() && canAbort()){abort();return;}
        super.advanceImpl(amount);
    }
    public void onSuccess(){
        if(continuing()){
            if(seed())open(market);
            else{
                int min=(int)p.n("aidMin"),max=(int)p.n("aidMax");
                // Model guarantees aidMin <= aidMax, so the bound is at least 1. The save's RNG keeps results reproducible.
                add(market,min+data().rng.nextInt(max-min+1));
                say(market.getName()+" - "+Bars.LOYALTY+" "+Bars.loyaltyPct(x(market))+".");
            }
        }
        adjustRepIfDetected(RepLevel.HOSTILE,null);reportEvent();
    }
    /** Opens or wakes the player's cell on a world: what a successful order and a meeting in a bar (Contact) both do. */
    static void open(MarketAPI market){
        record(market).network=true;
        // A new cell takes the player's orders. One woken from sleep keeps whoever was running it.
        boolean fresh=Underground.player(market)==null;
        Underground cell=Underground.open(market,Underground.PLAYER);
        if(fresh)cell.delegate(false);
        add(market,p.n("seed"));
        say(market.getName()+" - "+Bars.LOYALTY+" "+Bars.loyaltyPct(x(market))+".");
        Founding.firstCell();
        Laurels.award("rebels_firstCell");
        // The chair is how the player reaches the new council, so it is seated now rather than on the next day.
        Chair.sync(market);
        if(!cell.automatic)say(market.getName()+" - the new cell takes your orders. To leave an agent in charge, give one the order "+RunCell.NAME+".");
    }
    public void onFailure(){adjustRepIfDetected(RepLevel.HOSTILE,null);reportEvent();}
}


