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
 *   UPAWard relief          condition: the cell leader takes food or supplies for civilians (a war, not in hiding).
 *   UPAWard reliefList      lists the two loads; the upaShip: pick row delivers them.
 *   UPAWard aid             condition: the chair can take arms or marines here this month.
 *   UPAWard garrison        condition: an official here can take garrison or relief aid this month.
 *   UPAWard trusted         condition: the market's faction is at worst Inhospitable toward the player (Nex's gate).
 *   UPAWard supply <who>    lists the deliveries one contact accepts as dialog options; who is opposition or garrison.
 *   UPAWard picked          condition: the selected option is one of those deliveries.
 *   UPAWard deliver         performs the selected delivery, then returns to the contact's options.
 *   UPAWard dissolvable     condition: the player's cell here can become a sleeper cell now.
 *   UPAWard standDownAsk    explains what a sleeper cell is and asks to confirm.
 *   UPAWard standDown       puts the cell to sleep, then returns to the contact's options.
 *   UPAWard fund            lists the council's funding options: allocations and a supply courier.
 *   UPAWard fundPicked      condition: the selected option is one of those.
 *   UPAWard orders          shows how the network runs and what the movement fights for, with the choices to change both.
 *   UPAWard orderPicked     condition: the selected option is one of those choices. ordersDo: makes it, shows them again.
 *   UPAWard raidOffer       condition: raids are on and the player's network answers here.
 *   UPAWard raid            opens the raid target picker for the network, then asks to confirm.
 *   UPAWard raidDo          launches the raid that was picked.
 *   UPAWard jobOffer        condition: the cell leader may have a job this month. job, jobYes, jobNo: hear, take, refuse it.
 *   UPAWard hubbed          condition: the base game's contact work option is on this leader. noWork: it has nothing to show.
 *   UPAWard suspended       condition: the player has suspended this leader's contact, so there is no work.
 *   UPAWard greet           the first thing the leader says on a call (upa.Talk).
 *   UPAWard job             lists this month's jobs. jobPicked/jobPick: the leader explains one, to take or go back.
 *   UPAWard govOffer, gov, govPicked/govPick, govYes, govNo: the same for the world's official (upa.GovJob). govFinish, govShort and
 *                           govTip <way> word one way to finish such a job; govEnded/govEnd acts on it.
 *   UPAWard jobReady        condition: a job is finished with this leader; puts the words for it in $upa_handover. jobDone: finishes it.
 *   UPAWard jobShort        condition: the player carries too little to finish it; puts the reason in $upa_shortage.
 *   UPAWard doubtAsked <CELL|GOV>  condition: that side has put its question (upa.DoubleAgent). doubtAnswer side truth|lie.
 *   UPAWard fundDo          performs it and shows the funding options again.
 *   UPAWard armsReady       condition: the player carries small arms this network can take; words them in $upa_arms. armsDo: hands them over.
 */
public class UPAWard extends BaseCommandPlugin {
    static final String SHIP="upaShip:", BACK="upaShipBack", FUND="upaFund:", ORDER="upaOrder:", AIM="aim:", RAID="upaRaidOpen", RAID_GO="upaRaidLaunch", JOB_YES="upaJobYes", JOB_NO="upaJobNo", JOB_PICK="upaJobPick:", JOB_LIST="upaJobList", JOB_FREE="upaJobYesFree", STAND_DOWN="upaChapterCloseYes",
        GOV_PICK="upaGovPick:", GOV_LIST="upaGovList", GOV_YES="upaGovYes", GOV_NO="upaGovNo", GOV_END="upaGovEnd_";
    private static final upa.JobSheet.Side CELL=new upa.JobSheet.Side(JOB_PICK,JOB_LIST,JOB_YES,JOB_NO), GOV=new upa.JobSheet.Side(GOV_PICK,GOV_LIST,GOV_YES,GOV_NO);

    @Override
    public boolean execute(String ruleId,InteractionDialogAPI dialog,List<Token> params,Map<String,MemoryAPI> memoryMap){
        if(dialog==null||params==null||params.isEmpty())return false;
        SectorEntityToken entity=dialog.getInteractionTarget();
        MarketAPI market=entity==null?null:entity.getMarket();
        String op=params.get(0).getString(memoryMap);
        switch(op){
            case "available": return upa.Board.contact(market);
            case "aid": return upa.Board.aid(market)&&(!upa.Shipments.offers(market,upa.Shipments.OPPOSITION).isEmpty()||upa.Shipments.crowded(market)!=null||!upa.Shipments.blocked(market).isEmpty());
            case "garrison": return upa.Board.aid(market)&&!upa.Shipments.offers(market,upa.Shipments.GARRISON).isEmpty();
            case "trusted": return trusted(market);
            case "dissolvable": return upa.Board.dissolvable(market);
            case "standDownAsk": return standDownAsk(dialog,memoryMap,market);
            case "standDown": {
                boolean awake=upa.Board.dissolvable(market);
                dialog.getTextPanel().addPara(upa.Board.standDown(market),Misc.getHighlightColor());
                if(awake)dialog.getTextPanel().addPara(upa.Talk.say(market,"sleep"));
                FireAll.fire(null,dialog,memoryMap,"PopulateOptions");
                return true;
            }
            case "relief": return upa.Shipments.civilianDoor(market);
            case "reliefList": return relief(dialog,memoryMap,market);
            case "picked": return option(memoryMap).startsWith(SHIP);
            case "fundPicked": return option(memoryMap).startsWith(FUND);
            case "fund": return fund(dialog,memoryMap,market,null);
            case "fundDo": {
                upa.Underground u=!upa.Board.contact(market)?null:upa.Underground.playerAt(market);
                int before=u==null?0:u.fundCredits()+u.fundSupplies();
                String result=u==null?"There's no answer from the network.":upa.WardView.act(u,"ward:"+option(memoryMap).substring(FUND.length()));
                if(u!=null&&u.fundCredits()+u.fundSupplies()>before)dialog.getTextPanel().addPara(upa.Talk.say(market,"thanks_money"));
                return fund(dialog,memoryMap,market,result);
            }
            case "orderPicked": return option(memoryMap).startsWith(ORDER);
            case "orders": return orders(dialog,memoryMap,market,null);
            case "ordersDo": {
                String order=option(memoryMap).startsWith(ORDER)?option(memoryMap).substring(ORDER.length()):"";
                upa.Underground u=!upa.Board.contact(market)?null:upa.Underground.playerAt(market);
                String result=u==null?"There's no answer from the network."
                    :order.startsWith(AIM)?upa.WardView.setAim(order.substring(AIM.length())):upa.WardView.act(u,"ward:"+order);
                return orders(dialog,memoryMap,market,result);
            }
            case "jobOffer": return upa.CellJob.offered(market);
            case "hubbed": return upa.Chair.hubbed(market);
            case "suspended": return upa.Chair.suspended(market);
            case "noWork": refuse(dialog,memoryMap,upa.Talk.say(market,"jobs_none"));return true;
            case "job": {
                var jobs=upa.CellJob.offers(market);
                if(jobs.isEmpty()){refuse(dialog,memoryMap,upa.Talk.say(market,"jobs_none"));return false;}
                upa.JobSheet.list(dialog,CELL,jobs,JOB_LIST.equals(option(memoryMap))?null:upa.Talk.say(market,"jobs"));
                return true;
            }
            case "jobPicked": return option(memoryMap).startsWith(JOB_PICK);
            case "jobPick": {
                boolean ok=option(memoryMap).startsWith(JOB_PICK)&&upa.CellJob.offered(market);
                boolean others=ok&&upa.CellJob.offers(market).size()>1;
                var job=ok?upa.CellJob.pick(market,option(memoryMap).substring(JOB_PICK.length())):null;
                if(job==null){refuse(dialog,memoryMap,upa.Talk.say(market,"jobs_none"));return false;}
                upa.JobSheet.details(dialog,CELL,job,others);
                aside(dialog,upa.DoubleAgent.warning(null,market,"CELL"));
                passenger(dialog,market);
                return true;
            }
            case "govGreet": {
                dialog.getTextPanel().addPara(upa.Talk.say(person(entity),market,trusted(market)?"gov_greet":"gov_cold"));
                if(trusted(market))aside(dialog,upa.DoubleAgent.said(person(entity),market,"GOV"));
                return true;
            }
            case "doubtAsked": {
                String side=params.get(1).getString(memoryMap);
                return upa.DoubleAgent.askedAt(market,side)&&(!"GOV".equals(side)||trusted(market));
            }
            case "doubtAnswer": {
                String side=params.get(1).getString(memoryMap);
                dialog.getTextPanel().addPara(upa.DoubleAgent.reply(market,side,"truth".equals(params.get(2).getString(memoryMap)),person(entity)));
                FireAll.fire(null,dialog,memoryMap,"PopulateOptions");
                return true;
            }
            case "govOffer": return trusted(market)&&upa.GovJob.offered(market);
            case "gov": {
                var jobs=upa.GovJob.offers(market,person(entity));
                if(jobs.isEmpty()){refuse(dialog,memoryMap,upa.Talk.say(person(entity),market,"gov_jobs_none"));return false;}
                upa.JobSheet.list(dialog,GOV,jobs,GOV_LIST.equals(option(memoryMap))?null:upa.Talk.say(person(entity),market,"gov_jobs"));
                return true;
            }
            case "govPicked": return option(memoryMap).startsWith(GOV_PICK);
            case "govPick": {
                boolean ok=option(memoryMap).startsWith(GOV_PICK)&&trusted(market)&&upa.GovJob.offered(market);
                boolean others=ok&&upa.GovJob.offers(market,person(entity)).size()>1;
                var job=ok?upa.GovJob.pick(market,person(entity),option(memoryMap).substring(GOV_PICK.length())):null;
                if(job==null){refuse(dialog,memoryMap,upa.Talk.say(person(entity),market,"gov_jobs_none"));return false;}
                upa.JobSheet.details(dialog,GOV,job,others);
                aside(dialog,upa.DoubleAgent.warning(person(entity),market,"GOV"));
                return true;
            }
            case "govYes": {
                upa.JobSheet.done(dialog);
                dialog.getTextPanel().addPara(upa.Talk.say(person(entity),market,"gov_job_yes"));
                upa.GovJob.take(dialog,memoryMap);
                FireAll.fire(null,dialog,memoryMap,"PopulateOptions");
                return true;
            }
            case "govNo": upa.JobSheet.done(dialog);upa.GovJob.withdraw();FireAll.fire(null,dialog,memoryMap,"PopulateOptions");return true;
            case "govFinish": case "govShort": case "govTip": {
                // One row in rules.csv per way to finish a job, so each stands above "Cut the comm link".
                String id=params.get(1).getString(memoryMap);
                for(var way:upa.GovJob.finishes(market,person(entity)))if(way.id().equals(id)){
                    if(op.equals("govFinish")){memoryMap.get(MemKeys.LOCAL).set("$upa_gov"+id,way.words(),0);return true;}
                    String why=op.equals("govShort")?way.missing():way.missing()==null?way.tip():null;
                    if(why!=null)memoryMap.get(MemKeys.LOCAL).set("$upa_govWhy"+id,why,0);
                    return why!=null;
                }
                return false;
            }
            case "govEnded": return option(memoryMap).startsWith(GOV_END);
            case "govEnd": {
                upa.GovJob.finish(market,person(entity),option(memoryMap).substring(GOV_END.length()),dialog,memoryMap);
                FireAll.fire(null,dialog,memoryMap,"PopulateOptions");
                return true;
            }
            case "greet": {
                dialog.getTextPanel().addPara(upa.Talk.greet(market));
                aside(dialog,upa.DoubleAgent.said(null,market,"CELL"));
                return true;
            }
            case "jobYes": upa.JobSheet.done(dialog);dialog.getTextPanel().addPara(upa.Talk.say(market,"job_yes"));upa.CellJob.take(dialog,memoryMap);FireAll.fire(null,dialog,memoryMap,"PopulateOptions");return true;
            case "jobYesFree": upa.JobSheet.done(dialog);dialog.getTextPanel().addPara(upa.Talk.say(market,"passenger_free"));upa.CellJob.take(dialog,memoryMap,true);FireAll.fire(null,dialog,memoryMap,"PopulateOptions");return true;
            case "knownGreet": dialog.getTextPanel().addPara(upa.Known.greet(market,person(entity)));return true;
            case "jobNo": upa.JobSheet.done(dialog);upa.CellJob.withdraw();FireAll.fire(null,dialog,memoryMap,"PopulateOptions");return true;
            case "jobReady": {
                String line=upa.CellJob.handover(market);
                if(line==null)return false;
                // An option's words come from the job itself; the row in rules.csv decides where it stands.
                memoryMap.get(MemKeys.LOCAL).set("$upa_handover",line,0);
                return true;
            }
            case "jobShort": {
                String reason=upa.CellJob.shortage(market);
                if(reason==null)return false;
                memoryMap.get(MemKeys.LOCAL).set("$upa_shortage",reason,0);
                return true;
            }
            case "jobDone": dialog.getTextPanel().addPara(upa.CellJob.finish(market,dialog,memoryMap));FireAll.fire(null,dialog,memoryMap,"PopulateOptions");return true;
            case "armsReady": {
                String line=!upa.Board.contact(market)?null:upa.SmallArms.option(market,upa.CellJob.smallArmsOwed(market));
                if(line==null)return false;
                memoryMap.get(MemKeys.LOCAL).set("$upa_arms",line,0);
                return true;
            }
            case "armsDo": {
                String result=!upa.Board.contact(market)?"There's no answer from the network."
                    :upa.SmallArms.handOver(market,upa.CellJob.smallArmsOwed(market));
                dialog.getTextPanel().addPara(result,Misc.getHighlightColor());
                FireAll.fire(null,dialog,memoryMap,"PopulateOptions");
                return true;
            }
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
                if(report.contains("delivered to civilians"))dialog.getTextPanel().addPara("\"They'll eat this week. Thank you.\"");
                if(report.contains("delivered to the movement"))dialog.getTextPanel().addPara(upa.Talk.say(market,report.contains("Gunmen")?"thanks_gunmen":report.contains("marines")?"thanks_marines":"thanks_arms"));
                FireAll.fire(null,dialog,memoryMap,"PopulateOptions");
                return true;
            }
            default:
                Global.getLogger(UPAWard.class).warn("Rebels: unknown UPAWard operation "+op+" in rule "+ruleId);
                return false;
        }
    }

    /** Who the passage on offer would carry, with a face, and the choice to carry them for nothing. */
    private static void passenger(InteractionDialogAPI dialog,MarketAPI market){
        var who=upa.CellJob.offeredPassenger();
        if(who==null)return;
        dialog.getTextPanel().addPara(upa.Talk.say(market,"passenger","who",who.getNameString()));
        var picture=dialog.getTextPanel().beginTooltip();
        picture.addImage(who.getPortraitSprite(),128,5);
        dialog.getTextPanel().addTooltip();
        var options=dialog.getOptionPanel();
        options.addOption("Accept, and tell them to keep the money",JOB_FREE);
        options.setTooltip(JOB_FREE,"No pay for this one. The passenger will remember it.");
    }

    /** A further line, when there is one. */
    private static void aside(InteractionDialogAPI dialog,String text){if(text!=null)dialog.getTextPanel().addPara(text);}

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
    /** Whoever the player is talking to. */
    private static com.fs.starfarer.api.characters.PersonAPI person(SectorEntityToken entity){return entity==null?null:entity.getActivePerson();}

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
        String crowded=opposition?upa.Shipments.crowded(market):null;
        List<String[]> blocked=opposition?upa.Shipments.blocked(market):List.of();
        if(offers.isEmpty()&&blocked.isEmpty()){refuse(dialog,memoryMap,crowded!=null?crowded:"There is nothing to arrange this month.");return false;}
        var text=dialog.getTextPanel();
        text.addPara(upa.Shipments.sizes(market));
        if(opposition)text.addPara("One consignment a month. Supporting the movement costs standing with "
            +market.getFaction().getDisplayNameWithArticle()+".");
        else text.addPara("The authorities can accept one consignment this month.");
        if(crowded!=null)text.addPara(crowded);
        var options=dialog.getOptionPanel();
        options.clearOptions();
        for(String[] o:offers){
            options.addOption(o[1],SHIP+o[0]);
            String note=upa.Shipments.note(o[0]);
            if(note!=null)options.setTooltip(SHIP+o[0],note);
        }
        for(String[] o:blocked){
            options.addOption(o[1],SHIP+o[0]);
            options.setEnabled(SHIP+o[0],false);
            options.setTooltip(SHIP+o[0],o[2]);
        }
        options.addOption("Back",BACK);
        options.setShortcut(BACK,org.lwjgl.input.Keyboard.KEY_ESCAPE,false,false,false,true);
        return true;
    }

    /** Food and supplies for the people on the world, given through the cell leader. */
    private boolean relief(InteractionDialogAPI dialog,Map<String,MemoryAPI> memoryMap,MarketAPI market){
        List<String[]> loads=upa.Shipments.relief(market);
        if(loads.isEmpty()){refuse(dialog,memoryMap,"There is nothing to arrange this month.");return false;}
        dialog.getTextPanel().addPara("\"It goes to families, not to us. Food or supplies, thirty at a time.\"");
        dialog.getTextPanel().addPara("One delivery a month.");
        var options=dialog.getOptionPanel();
        options.clearOptions();
        for(String[] o:loads){
            options.addOption(o[1],SHIP+o[0]);
            if(o[2]!=null){options.setEnabled(SHIP+o[0],false);options.setTooltip(SHIP+o[0],o[2]);}
        }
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
        text.addPara("The network fund holds "+String.format("%,d",u.fundCredits())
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
        options.addOption(send>0?"Hand over "+send+" supplies":"Hand over supplies",courier);
        if(send<=0){options.setEnabled(courier,false);options.setTooltip(courier,cargo.getSupplies()<1?"Your fleet carries no supplies.":"The depot is full.");}
        options.addOption("Back",BACK);
        options.setShortcut(BACK,org.lwjgl.input.Keyboard.KEY_ESCAPE,false,false,false,true);
        return true;
    }

    /** Who runs the network here, and what the whole movement fights for. result: the last choice's report. */
    private boolean orders(InteractionDialogAPI dialog,Map<String,MemoryAPI> memoryMap,MarketAPI market,String result){
        upa.Underground u=market==null||!upa.Board.contact(market)?null:upa.Underground.playerAt(market);
        if(u==null){refuse(dialog,memoryMap,"There's no answer from the network.");return false;}
        boolean independence=upa.WardView.INDEPENDENCE.equals(upa.WardView.aim());
        var text=dialog.getTextPanel();
        if(result!=null&&!result.isBlank())text.addPara(result,Misc.getHighlightColor());
        else{
            text.addPara(upa.WardView.runBy(u));
            text.addPara("The movement is fighting for "+(independence?"independence":"reform")
                +". That counts for every world where you have a cell, and you can change it at any time.");
            text.addPara(upa.WardView.aimLine(upa.WardView.INDEPENDENCE));
            text.addPara(upa.WardView.aimLine(upa.WardView.REFORM));
        }
        var options=dialog.getOptionPanel();
        options.clearOptions();
        String change=ORDER+(u.isAutomatic()?"auto:off":"auto:on");
        options.addOption(u.isAutomatic()?"Take direct control":"Delegate to the network",change);
        String refusal=upa.WardView.handBackRefusal(u);
        options.setTooltip(change,refusal!=null?refusal:upa.WardView.policy(!u.isAutomatic()));
        if(refusal!=null){options.setEnabled(change,false);text.addPara(refusal,Misc.getGrayColor());}
        String other=independence?upa.WardView.REFORM:upa.WardView.INDEPENDENCE, aim=ORDER+AIM+other;
        options.addOption(independence?"Settle for reform":"Fight for independence",aim);
        options.setTooltip(aim,upa.WardView.aimLine(other));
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
     * A sleeper cell can only be woken by a new Establish Local Presence order, so it gets the same two-step
     * confirmation native actions use. "Back" reuses the shared upaShipBack row, which repopulates the options.
     */
    private boolean standDownAsk(InteractionDialogAPI dialog,Map<String,MemoryAPI> memoryMap,MarketAPI market){
        if(!upa.Board.dissolvable(market)){refuse(dialog,memoryMap,"There is no cell here that can go to sleep now.");return false;}
        dialog.getTextPanel().addPara("A sleeper cell costs nothing and does nothing. You stop paying its 750 credits a month, and it stops influencing local politics. "
            +"Your people stay in place, and so do the network's money, stores, facilities and fighters, but it won't build, recruit or raid until you wake it. "
            +"That takes another Establish Local Presence order or a meeting in the bar, six months from now at the earliest.");
        var options=dialog.getOptionPanel();
        options.clearOptions();
        options.addOption("Put the cell to sleep",STAND_DOWN);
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
