package com.fs.starfarer.api.impl.campaign.rulecmd;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.campaign.rules.MemKeys;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.Misc.Token;
import java.util.*;

/**
 * Rebels' world-level actions, reached only through people in the comm directory (rules.csv). Rebels adds no
 * port-menu options: the underground chair (upa.Chair, memory flag $upa_chair) speaks for the player's council, and
 * any government official Nex counts as an admin post (Nex_IsBaseOfficial admin) accepts garrison and relief aid,
 * mirroring Nexerelin's own "I can help with your rebellion problem." A chapter is founded only by the Nex agent
 * order "Establish Local Presence" (upa.Establish). The interaction target stays the market's entity inside a person
 * conversation, so every op reads the market the same way; "back" repopulates the person's options.
 *   UPAWard available       condition: the player's organization keeps an underground council on this market.
 *   UPAWard open            opens the underground colony screen (ShadowColony; the drawn twin if it cannot
 *                           open), and shows the contact's portrait again when it closes.
 *   UPAWard aid             condition: the chair can take arms or marines here this month.
 *   UPAWard garrison        condition: an official here can take garrison or relief aid this month.
 *   UPAWard trusted         condition: the market's faction is at worst Inhospitable toward the player (Nex's gate).
 *   UPAWard supply <who>    lists the deliveries one contact accepts as dialog options; who is opposition or garrison.
 *   UPAWard picked          condition: the selected option is one of those deliveries.
 *   UPAWard deliver         performs the selected delivery, then returns to the contact's options.
 *   UPAWard dissolvable     condition: the player's chapter here can stand down now.
 *   UPAWard standDownAsk    explains what standing down means and asks to confirm.
 *   UPAWard standDown       stands the chapter down, then returns to the contact's options.
 *   UPAWard fund            lists the council's funding options: allocations, a supply courier, how it builds.
 *   UPAWard fundPicked      condition: the selected option is one of those.
 *   UPAWard raidOffer       condition: raids are on and the player's network answers here.
 *   UPAWard raid            opens the raid target picker for the network, then asks to confirm.
 *   UPAWard raidDo          launches the raid that was picked.
 *   UPAWard jobOffer        condition: the cell leader may have a job this month. job, jobYes, jobNo: hear, take, refuse it.
 *   UPAWard jobReady        condition: a job can be finished here; puts the words for it in $upa_handover. jobDone: finishes it.
 *   UPAWard fundDo          performs it and shows the funding options again.
 */
public class UPAWard extends BaseCommandPlugin {
    static final String SHIP="upaShip:", BACK="upaShipBack", FUND="upaFund:", RAID="upaRaidOpen", RAID_GO="upaRaidLaunch", JOB_YES="upaJobYes", JOB_NO="upaJobNo", STAND_DOWN="upaChapterCloseYes";

    @Override
    public boolean execute(String ruleId,InteractionDialogAPI dialog,List<Token> params,Map<String,MemoryAPI> memoryMap){
        if(dialog==null||params==null||params.isEmpty())return false;
        SectorEntityToken entity=dialog.getInteractionTarget();
        MarketAPI market=entity==null?null:entity.getMarket();
        String op=params.get(0).getString(memoryMap);
        switch(op){
            case "available": return upa.Board.contact(market);
            case "aid": return upa.Board.aid(market)&&!upa.Shipments.offers(market,upa.Shipments.OPPOSITION).isEmpty();
            case "garrison": return upa.Board.aid(market)&&!upa.Shipments.offers(market,upa.Shipments.GARRISON).isEmpty();
            case "trusted": return trusted(market);
            case "dissolvable": return upa.Board.dissolvable(market);
            case "standDownAsk": return standDownAsk(dialog,memoryMap,market);
            case "standDown": {
                dialog.getTextPanel().addPara(upa.Board.standDown(market),Misc.getHighlightColor());
                FireAll.fire(null,dialog,memoryMap,"PopulateOptions");
                return true;
            }
            case "picked": return option(memoryMap).startsWith(SHIP);
            case "fundPicked": return option(memoryMap).startsWith(FUND);
            case "fund": return fund(dialog,memoryMap,market,null);
            case "fundDo": {
                upa.Underground u=!upa.Board.contact(market)?null:upa.Underground.playerAt(market);
                String result=u==null?"There's no answer from the network.":upa.WardView.act(u,"ward:"+option(memoryMap).substring(FUND.length()));
                return fund(dialog,memoryMap,market,result);
            }
            case "jobOffer": return upa.CellJob.offered(market);
            case "job": {
                String pitch=upa.CellJob.ask(market);
                if(pitch==null){refuse(dialog,memoryMap,"\"Nothing this month. Come back later.\"");return false;}
                dialog.getTextPanel().addPara(pitch);
                var options=dialog.getOptionPanel();
                options.clearOptions();
                options.addOption("Take the job",JOB_YES);
                options.addOption("Not now",JOB_NO);
                options.setShortcut(JOB_NO,org.lwjgl.input.Keyboard.KEY_ESCAPE,false,false,false,true);
                return true;
            }
            case "jobYes": upa.CellJob.take(dialog,memoryMap);FireAll.fire(null,dialog,memoryMap,"PopulateOptions");return true;
            case "jobNo": upa.CellJob.withdraw();FireAll.fire(null,dialog,memoryMap,"PopulateOptions");return true;
            case "jobReady": {
                String line=upa.CellJob.handover(market);
                if(line==null)return false;
                // An option's words come from the job itself; the row in rules.csv decides where it stands.
                memoryMap.get(MemKeys.LOCAL).set("$upa_handover",line,0);
                return true;
            }
            case "jobDone": dialog.getTextPanel().addPara(upa.CellJob.finish(market,dialog,memoryMap));FireAll.fire(null,dialog,memoryMap,"PopulateOptions");return true;
            case "raidOffer": return upa.RaidPlanner.offered(market);
            case "raid": return raid(dialog,memoryMap,market);
            case "raidDo": {
                dialog.getTextPanel().addPara(upa.RaidPlanner.launch(market),Misc.getHighlightColor());
                FireAll.fire(null,dialog,memoryMap,"PopulateOptions");
                return true;
            }
            case "open": return open(dialog,memoryMap,market);
            case "supply": {
                if(params.size()<2){
                    Global.getLogger(UPAWard.class).error("Rebels: UPAWard supply needs opposition or garrison in rule "+ruleId);
                    refuse(dialog,memoryMap,"There is nothing to arrange this month.");
                    return false;
                }
                String who=params.get(1).getString(memoryMap);
                if(!upa.Shipments.OPPOSITION.equals(who)&&!upa.Shipments.GARRISON.equals(who)){
                    Global.getLogger(UPAWard.class).error("Rebels: unknown UPAWard supply audience "+who+" in rule "+ruleId);
                    refuse(dialog,memoryMap,"There is nothing to arrange this month.");
                    return false;
                }
                return supply(dialog,memoryMap,market,who);
            }
            case "deliver": {
                if(!option(memoryMap).startsWith(SHIP)){refuse(dialog,memoryMap,"Delivery unavailable.");return false;}
                String report=upa.Shipments.deliverAt(market,option(memoryMap).substring(SHIP.length()));
                dialog.getTextPanel().addPara(report,Misc.getHighlightColor());
                FireAll.fire(null,dialog,memoryMap,"PopulateOptions");
                return true;
            }
            default:
                Global.getLogger(UPAWard.class).warn("Rebels: unknown UPAWard operation "+op+" in rule "+ruleId);
                return false;
        }
    }

    private static String option(Map<String,MemoryAPI> memoryMap){
        MemoryAPI local=memoryMap==null?null:memoryMap.get(MemKeys.LOCAL);
        String o=local==null?null:local.getString("$option");
        return o==null?"":o;
    }

    private boolean open(final InteractionDialogAPI dialog,final Map<String,MemoryAPI> memoryMap,MarketAPI market){
        if(market==null||!upa.Board.contact(market)){
            refuse(dialog,memoryMap,"There's no answer from the network.");
            return false;
        }
        Runnable back=()->{
            // The colony screen replaces the visual panel. Inside a comm-directory conversation the chair's portrait
            // must come back before the options repopulate, exactly as the vanilla ShowPersonVisual command shows it.
            if(entity(dialog)!=null&&entity(dialog).getActivePerson()!=null){
                try{new ShowPersonVisual().execute(null,dialog,new ArrayList<>(),memoryMap);}
                catch(RuntimeException ex){Global.getLogger(UPAWard.class).error("Rebels: could not restore the contact's portrait",ex);}
            }
            FireAll.fire(null,dialog,memoryMap,"PopulateOptions");
        };
        // The real colony screen for the underground; the drawn twin is the fallback if it cannot open.
        if(!upa.ShadowColony.open(dialog,market,back))upa.CouncilDialog.open(dialog,market,back);
        return true;
    }

    private static SectorEntityToken entity(InteractionDialogAPI dialog){return dialog==null?null:dialog.getInteractionTarget();}

    /** Nex's own gate for helping a government (Nex_RebellionActions.enoughRepToSupply): at worst Inhospitable. */
    private static boolean trusted(MarketAPI market){
        return market!=null&&market.getFaction().isAtWorst(Factions.PLAYER,RepLevel.INHOSPITABLE);
    }

    /**
     * The deliveries one contact accepts, as dialog options with a short briefing, the way Nexerelin's own rebellion
     * support reads. who: Shipments.OPPOSITION for the chair, Shipments.GARRISON for an official.
     */
    private boolean supply(InteractionDialogAPI dialog,Map<String,MemoryAPI> memoryMap,MarketAPI market,String who){
        boolean opposition=upa.Shipments.OPPOSITION.equals(who);
        if(!opposition&&!trusted(market)){refuse(dialog,memoryMap,"\"We don't need your kind of help.\"");return false;}
        List<String[]> offers=upa.Shipments.offers(market,who);
        if(offers.isEmpty()){refuse(dialog,memoryMap,"There is nothing to arrange this month.");return false;}
        var text=dialog.getTextPanel();
        if(opposition)text.addPara("One consignment a month. Supporting the opposition costs standing with "
            +market.getFaction().getDisplayNameWithArticle()+".");
        else text.addPara("The authorities can accept one consignment this month.");
        var options=dialog.getOptionPanel();
        options.clearOptions();
        for(String[] o:offers)options.addOption(o[1],SHIP+o[0]);
        options.addOption("Back",BACK);
        options.setShortcut(BACK,org.lwjgl.input.Keyboard.KEY_ESCAPE,false,false,false,true);
        return true;
    }

    /** The council's funding options, offered by its chair, in the plain dialog style. result: the last action's report. */
    private boolean fund(InteractionDialogAPI dialog,Map<String,MemoryAPI> memoryMap,MarketAPI market,String result){
        upa.Underground u=market==null||!upa.Board.contact(market)?null:upa.Underground.playerAt(market);
        if(u==null){refuse(dialog,memoryMap,"There's no answer from the network.");return false;}
        var text=dialog.getTextPanel();
        if(result!=null&&!result.isBlank())text.addPara(result,Misc.getHighlightColor());
        else text.addPara(upa.WardView.policy(u.isAutomatic()));
        text.addPara("The local fund holds "+String.format("%,d",u.fundCredits())
            +" credits. The depot holds "+u.fundSupplies()+" supplies.");
        var options=dialog.getOptionPanel();
        options.clearOptions();
        var cargo=Global.getSector().getPlayerFleet().getCargo();
        for(int g:new int[]{5000,25000}){
            String id=FUND+"allocate:"+g;
            options.addOption("Hand over "+String.format("%,d",g)+" credits",id);
            if(cargo.getCredits().get()<g){options.setEnabled(id,false);options.setTooltip(id,"You don't have the credits.");}
        }
        int send=Math.min(30,Math.min((int)cargo.getSupplies(),u.freeStorage()));
        String courier=FUND+"deliver:"+Math.max(1,send);
        options.addOption(send>0?"Unload "+send+" supplies into the hidden depot":"Unload supplies into the hidden depot",courier);
        if(send<=0){options.setEnabled(courier,false);options.setTooltip(courier,cargo.getSupplies()<1?"Your fleet carries no supplies.":"The depot is full.");}
        String change=FUND+(u.isAutomatic()?"auto:off":"auto:on");
        options.addOption(u.isAutomatic()?"Take direct control":"Delegate to the network",change);
        options.setTooltip(change,upa.WardView.policy(!u.isAutomatic()));
        options.addOption("Back",BACK);
        options.setShortcut(BACK,org.lwjgl.input.Keyboard.KEY_ESCAPE,false,false,false,true);
        return true;
    }

    /** The network's raid: vanilla's target picker, then a confirmation. "Back" reuses the shared upaShipBack row. */
    private boolean raid(InteractionDialogAPI dialog,Map<String,MemoryAPI> memoryMap,MarketAPI market){
        String refusal=upa.RaidPlanner.open(dialog,market,()->{
            var options=dialog.getOptionPanel();
            options.clearOptions();
            options.addOption("Launch the raid",RAID_GO);
            options.addOption("Choose other objectives",RAID);
            options.addOption("Never mind",BACK);
            options.setShortcut(BACK,org.lwjgl.input.Keyboard.KEY_ESCAPE,false,false,false,true);
        },()->FireAll.fire(null,dialog,memoryMap,"PopulateOptions"));
        if(refusal==null)return true;
        refuse(dialog,memoryMap,refusal);
        return false;
    }

    /**
     * Standing down cannot be undone except by a new Establish Local Presence order, so it gets the same two-step
     * confirmation native actions use. "Back" reuses the shared upaShipBack row, which repopulates the options.
     */
    private boolean standDownAsk(InteractionDialogAPI dialog,Map<String,MemoryAPI> memoryMap,MarketAPI market){
        if(!upa.Board.dissolvable(market)){refuse(dialog,memoryMap,"There is no cell here that can stand down now.");return false;}
        dialog.getTextPanel().addPara("If the cell stands down, you stop paying its 750 credits a month and it stops influencing local politics. "
            +"Your sympathizers stay, and the underground network keeps its fund, stores, facilities and fighters, but it won't build, recruit or raid until there is a cell here again. "
            +"For that you'd need another Establish Local Presence order.");
        var options=dialog.getOptionPanel();
        options.clearOptions();
        options.addOption("Stand down the cell",STAND_DOWN);
        options.addOption("Back",BACK);
        options.setShortcut(BACK,org.lwjgl.input.Keyboard.KEY_ESCAPE,false,false,false,true);
        return true;
    }

    /** Explains a failed contact and restores the contact's options, so the dialog is never left without options. */
    private static void refuse(InteractionDialogAPI dialog,Map<String,MemoryAPI> memoryMap,String text){
        dialog.getTextPanel().addPara(text);
        FireAll.fire(null,dialog,memoryMap,"PopulateOptions");
    }
}
