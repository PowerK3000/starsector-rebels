package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.Conditions;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import exerelin.campaign.CovertOpsManager;
import exerelin.campaign.intel.agents.AgentOrdersDialog;
import exerelin.campaign.intel.agents.CovertActionIntel;
import java.awt.Color;
import static upa.Rebels.*;

/**
 * An agent order with no end date: while an agent holds it, the player's network on that world runs itself. Aborting
 * it, dismissing the agent, taking direct control or losing the chapter puts the network back under the player's orders.
 * Cells that already ran themselves keep doing so without an agent; only handing control back takes one.
 * The class name is in saves, so it is permanent.
 */
public class RunCell extends CovertActionIntel {
    public static final String DEF="upaRun", NAME="Run the Local Network";
    /** Days always left on the clock, far more than one frame can use, so the order never completes. */
    static final float HOLD=30;

    /** This order is what has the network running itself. False for a queued order, which must change nothing. */
    boolean holding;
    boolean released;

    /** Why an order can no longer be held. */
    enum Lapse{AGENT,WORLD,CHAPTER,RECALLED,TAKEN}

    /** The first reason the order has to end, or null while it can go on. recalled: the player took direct control back. */
    static Lapse lapse(boolean agentThere,boolean worldThere,boolean chapterOpen,boolean recalled,boolean otherHolder){
        if(!agentThere)return Lapse.AGENT;
        if(!worldThere)return Lapse.WORLD;
        if(!chapterOpen)return Lapse.CHAPTER;
        if(recalled)return Lapse.RECALLED;
        return otherHolder?Lapse.TAKEN:null;
    }

    private static boolean standing(MarketAPI m){
        return m!=null&&m.isInEconomy()&&!m.isPlanetConditionMarketOnly()&&!m.hasCondition(Conditions.DECIVILIZED);
    }
    /** A chapter the player can leave someone in charge of. A sleeper cell has none. */
    private static boolean open(MarketAPI m){
        if(!standing(m)||data()==null||Underground.player(m)==null)return false;
        Politics v=data().worlds.get(m.getId());
        return v!=null&&v.network;
    }
    /** The order running the network on this world, or null. */
    public static RunCell holder(String market){
        // No sector: the engine-free trials, where nobody can hold an order.
        if(Global.getSector()==null||market==null)return null;
        CovertOpsManager manager=CovertOpsManager.getManager();
        if(manager==null)return null;
        for(CovertActionIntel a:manager.getOngoingCovertActionsOfType(RunCell.class)){
            if(a instanceof RunCell r&&r.holding&&!r.released&&!r.isEnded()&&!r.isEnding()&&r.market!=null&&market.equals(r.market.getId()))return r;
        }
        return null;
    }
    /** The agent in charge on this world, for screens to name; null when nobody is. */
    public static String keeper(String market){
        RunCell r=holder(market);
        return r==null||r.agent==null?null:r.agent.getAgent().getNameString();
    }

    private Lapse lapsed(){
        Underground u=market==null?null:Underground.player(market);
        RunCell other=market==null?null:holder(market.getId());
        return lapse(agent!=null&&!agent.isDeadOrDismissed()&&agent.getMarket()==market,standing(market),
            u!=null&&open(market),holding&&u!=null&&!u.automatic,other!=null&&other!=this);
    }
    private void take(){
        Underground u=Underground.player(market);
        if(u==null)return;
        holding=true;
        u.delegate(true);
    }

    @Override public String getDefId(){return DEF;}
    @Override public void activate(){
        super.activate();
        // Taken at once because the game is usually paused here. A refusal is left to the next advance to abort.
        if(lapsed()==null)take();
    }
    @Override public void advanceImpl(float amount){
        if(!released&&result==null){
            Lapse why=lapsed();
            if(why!=null){
                boolean was=holding;
                String where=market==null?null:market.getName();
                abort();
                // Recalling is the player's own act and needs no notice.
                if(was&&why!=Lapse.RECALLED&&where!=null)say(where+" - nobody is running the network now. It takes your orders again.");
                return;
            }
            if(!holding)take();
            daysRemaining=Math.max(daysRemaining,HOLD);
        }
        super.advanceImpl(amount);
    }
    /** Every way out comes through here, some of them twice. */
    @Override public void abort(){
        if(released)return;
        released=true;
        if(holding){
            holding=false;
            Underground u=market==null?null:Underground.player(market);
            if(u!=null)u.delegate(false);
        }
        super.abort();
    }
    @Override protected void onSuccess(){}
    @Override protected void onFailure(){}
    @Override public boolean canRepeat(){return false;}
    // Nothing is rolled, and odds would come with an offer to spend a story point on them.
    @Override public boolean showSuccessChance(){return false;}
    // The order's own rules decide when it ends, whoever rules the world.
    @Override public boolean allowOwnMarket(){return true;}
    @Override public boolean allowAlliedMarket(){return true;}

    @Override public boolean dialogCanShowAction(AgentOrdersDialog d){return d.canConductLocalActions()&&open(market);}
    @Override public boolean dialogCanActionProceed(AgentOrdersDialog d){return open(market)&&holder(market.getId())==null;}
    @Override public void dialogInitAction(AgentOrdersDialog d){super.dialogInitAction(d);dialogPrintActionInfo(d);}
    /** Replaces the game's lines about success chance and duration, none of which apply. */
    @Override public void dialogPrintActionInfo(AgentOrdersDialog d){
        String keeper=market==null?null:keeper(market.getId());
        if(keeper!=null){d.getText().addPara(keeper+" is already running the network here.");return;}
        d.getText().addPara("The agent stays on "+market.getName()+" and the network runs itself. It costs nothing and lasts until you abort the order.");
        d.getText().addPara("Aborting it, or dismissing the agent, puts the network back under your direct control.");
        d.getText().addPara("Any order queued after this one waits until then.");
    }
    @Override public void addCurrentActionPara(TooltipMakerAPI t,float pad){
        t.addPara("Running the network on "+market.getName()+" until you abort the order. The days below never run out.",pad);
    }
    @Override public void addCurrentActionBullet(TooltipMakerAPI t,Color color,float pad){
        t.addPara(NAME+" - "+market.getName(),color,pad);
    }
}
