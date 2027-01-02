package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.PlayerMarketTransaction;
import com.fs.starfarer.api.campaign.listeners.ColonyInteractionListener;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.intel.bar.PortsideBarData;
import com.fs.starfarer.api.impl.campaign.intel.bar.PortsideBarEvent;
import com.fs.starfarer.api.impl.campaign.intel.bar.events.BaseBarEventWithPerson;
import com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity;
import com.fs.starfarer.api.util.Misc;
import exerelin.campaign.CovertOpsManager;
import java.util.List;
import java.util.Map;
import static upa.Rebels.*;

/**
 * Somebody in the bar of a restless world who will take the player to the people there: the other way into a cell,
 * without an agent or a failure roll. One standing event serves every such world. It is put in the bar's own list and
 * always shown, because the random rumors turn up too rarely to be a way in. Saved by the game, so the class and its
 * fields keep their names.
 */
public class Contact extends BaseBarEventWithPerson {
    private enum Choice{YES,LEAVE}

    static void install(){
        PortsideBarData bars=PortsideBarData.getInstance();
        if(bars==null){Global.getLogger(Contact.class).error("Rebels: no bar list, so nobody can offer a cell in person");return;}
        Global.getSector().getListenerManager().addListener(new Door(),true);
        for(PortsideBarEvent e:bars.getEvents())if(e instanceof Contact)return;
        bars.addEvent(new Contact());
    }

    /**
     * The game keeps each bar's list of who is there for some weeks, so a world that became restless since the last
     * visit would not show the contact. Docking there adds it to the kept list; nobody else in the bar changes.
     */
    static final class Door implements ColonyInteractionListener {
        @Override public void reportPlayerOpenedMarket(MarketAPI m){if(offered(m))unhide(m.getMemoryWithoutUpdate());}
        @Override public void reportPlayerClosedMarket(MarketAPI m){}
        @Override public void reportPlayerOpenedMarketAndCargoUpdated(MarketAPI m){}
        @Override public void reportPlayerMarketTransaction(PlayerMarketTransaction transaction){}
    }
    /** The base game's key for a bar's kept list (BarCMD). No list yet means the bar will be drawn up fresh. */
    static final String KEPT="$BarCMD_shownEvents",ID="upa_contact";
    @SuppressWarnings("unchecked")
    static void unhide(MemoryAPI market){
        if(market.get(KEPT) instanceof List<?> list&&!list.contains(ID))((List<String>)list).add(ID);
    }

    /** The agent order's own limits: restless, no war or recovery, no working cell, and a sleeper cell's wait served. */
    static boolean open(Politics v,String faction){
        return v!=null&&v.owner!=null&&v.owner.equals(faction)&&Bars.loyalty(v)<=Bars.loyalty(Politics.ORGANIZED)
            &&!v.war&&v.truce==0&&!v.network&&Establish.rested(v);
    }
    static boolean offered(MarketAPI m){
        return m!=null&&p!=null&&data()!=null&&target(m)&&open(data().worlds.get(m.getId()),m.getFactionId());
    }
    /** What the agent order costs, so the two ways in never drift apart. */
    private static int price(){
        return (int)CovertOpsManager.getDef("upaSeed").baseCost;
    }

    @Override public String getBarEventId(){return ID;}
    @Override public boolean isAlwaysShow(){return true;}
    /** Not the base rule, which would tie this one event to the first bar it was seen in. */
    @Override public boolean shouldShowAtMarket(MarketAPI m){return offered(m);}

    @Override public void addPromptAndOption(InteractionDialogAPI d,Map<String,MemoryAPI> memory){
        super.addPromptAndOption(d,memory);
        regen(d.getInteractionTarget().getMarket());
        d.getTextPanel().addPara("A "+getManOrWoman()+" in a dock jacket keeps looking over at you, then at the door.");
        d.getOptionPanel().addOption("Ask the "+getManOrWoman()+" in the dock jacket what "+getHeOrShe()+" wants",this);
    }
    @Override public void init(InteractionDialogAPI d,Map<String,MemoryAPI> memory){
        super.init(d,memory);
        done=false;
        MarketAPI at=d.getInteractionTarget().getMarket();
        regen(at);
        d.getVisualPanel().showPersonInfo(person,true);
        String cost=Misc.getDGSCredits(price());
        text.addPara("\"Some of us on "+at.getName()+" are done with "+at.getFaction().getDisplayNameWithArticle()
            +". We've got people. We don't have money.\" "+Misc.ucFirst(getHeOrShe())+" turns "+getHisOrHer()+" cup around. \""+cost+" gets us started. Are you in?\"");
        text.addPara(Bars.lowerSeed((int)p.n("seed")));
        options.clearOptions();
        options.addOption("Put up "+cost,Choice.YES);
        if(Sanctuary.cargo().getCredits().get()<price()){
            options.setEnabled(Choice.YES,false);options.setTooltip(Choice.YES,"You don't have enough credits.");
        }
        options.addOption("Leave",Choice.LEAVE);
        options.setShortcut(Choice.LEAVE,org.lwjgl.input.Keyboard.KEY_ESCAPE,false,false,false,true);
    }
    @Override public void optionSelected(String line,Object id){
        if(!(id instanceof Choice c))return;
        options.clearOptions();
        done=true;
        if(c==Choice.LEAVE){noContinue=true;return;}
        if(!offered(market)||Sanctuary.cargo().getCredits().get()<price()){
            text.addPara(Misc.ucFirst(getHeOrShe())+" looks at the door again. \"Forget I said anything.\"");
            return;
        }
        int cost=price();
        Sanctuary.cargo().getCredits().subtract(cost);
        AddRemoveCommodity.addCreditsLossText(cost,text);
        Establish.open(market);
        text.addPara(Misc.ucFirst(getHeOrShe())+" counts it, then counts it again. \"Call for the Cell Leader on the comms. And you didn't get my name.\"");
    }
}
