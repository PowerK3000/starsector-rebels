package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.impl.campaign.missions.hub.HubMissionWithBarEvent;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.MarketCMD.RaidDangerLevel;
import com.fs.starfarer.api.ui.*;
import com.fs.starfarer.api.util.Misc;
import java.awt.Color;
import java.util.*;
import static upa.Rebels.*;

/**
 * Work from a cell leader, on the base game's own mission system: intel, raids, passengers and payment behave as in
 * any contact's mission. One job a month from each leader. What it earns the movement is worth more than the money.
 */
public class CellJob extends HubMissionWithBarEvent {
    enum Kind{PRISON,ARMS,PASSAGE,TRANSPORT}
    public enum Stage{WORK,RETURN,DONE,FAILED,OFF}
    static final String REF="$upajob_ref", LAST="$upajob_month";
    static final int DAYS=90;
    private static transient CellJob offer;

    Kind kind;
    MarketAPI home,target;
    RaidDangerLevel danger;
    int crates;
    Boolean freed;

    // ---- Talking to the leader (rules.csv, UPAWard) ----
    static CellJob active(MarketAPI m){
        for(var i:sector().getIntelManager().getIntel(CellJob.class)){
            CellJob j=(CellJob)i;
            if(j.home==m&&!j.isEnding()&&!j.isEnded())return j;
        }
        return null;
    }
    public static boolean offered(MarketAPI m){
        return p.on("missions")&&Board.contact(m)&&target(m)&&!Underground.paused(Underground.player(m))&&active(m)==null
            &&(!mem(m).contains(LAST)||mem(m).getInt(LAST)!=data().turn);
    }
    /** What the leader needs this month, or null when there is nothing. The same answer however often the player asks. */
    public static String ask(MarketAPI m){
        withdraw();
        PersonAPI leader=Chair.of(m);
        if(leader==null)return null;
        Random r=SpaceRules.dice(m.getId(),data().turn,7);
        List<Kind> kinds=new ArrayList<>(List.of(Kind.values()));Collections.shuffle(kinds,r);
        for(Kind k:kinds){
            CellJob j=new CellJob();
            j.kind=k;j.home=m;
            j.setMissionId("upajob");j.setGenRandom(r);j.setPersonOverride(leader);
            j.createAndAbortIfFailed(m,false);
            if(j.isMissionCreationAborted())continue;
            offer=j;
            return j.pitch();
        }
        return null;
    }
    public static void withdraw(){if(offer!=null)offer.abort();offer=null;}
    public static void take(InteractionDialogAPI dialog,Map<String,MemoryAPI> memory){
        CellJob j=offer;offer=null;
        if(j==null)return;
        mem(j.home).set(LAST,data().turn);
        j.accept(dialog,memory);
    }
    /** The line that ends a job where the leader is, or null while there is nothing to hand over. */
    public static String handover(MarketAPI m){
        CellJob j=active(m);
        if(j==null)return null;
        if(j.kind==Kind.ARMS&&Sanctuary.cargo().getCommodityQuantity(Commodities.HAND_WEAPONS)>=j.crates)return "Hand over the "+j.crates+" heavy armaments";
        return j.kind==Kind.PRISON&&j.currentStage==Stage.RETURN?"Bring in the freed prisoners":null;
    }
    public static String finish(MarketAPI m,InteractionDialogAPI dialog,Map<String,MemoryAPI> memory){
        CellJob j=active(m);
        if(j==null||handover(m)==null)return "There's nothing to hand over.";
        Underground u=Underground.player(m);
        if(j.kind==Kind.ARMS){
            Sanctuary.cargo().removeCommodity(Commodities.HAND_WEAPONS,j.crates);
            if(u!=null)Ledger.equip(u,Ledger.Source.AID_DELIVERY,j.crates,"Smuggled in");
        }
        j.setCurrentStage(Stage.DONE,dialog,memory);
        return j.kind==Kind.ARMS?"\"That's all of it. We'll have these out of the crates by morning.\"":"\"I didn't think I would see any of them again. Thank you.\"";
    }

    // ---- The jobs ----
    @Override protected boolean create(MarketAPI at,boolean bar){
        PersonAPI leader=getPerson();
        Politics v=data().worlds.get(at.getId());
        if(leader==null||v==null||!setPersonMissionRef(leader,REF))return false;
        switch(kind){
            case PRISON -> {
                target=prison(at,v);
                if(target==null||!setMarketMissionRef(target,REF))return false;
                danger=target.getSize()<=4?RaidDangerLevel.LOW:target.getSize()<=5?RaidDangerLevel.MEDIUM:RaidDangerLevel.HIGH;
                int marines=getMarinesRequiredForCustomObjective(target,danger);
                if(!isOkToOfferMissionRequiringMarines(marines))return false;
                makeImportant(target,"$upajob_prison",Stage.WORK);
                makeImportant(leader,"$upajob_return",Stage.RETURN);
                connectWithMemoryFlag(Stage.WORK,Stage.RETURN,target,"$upajob_freed");
                setCreditRewardWithBonus(CreditReward.AVERAGE,getRewardBonusForMarines(marines));
            }
            case ARMS -> {
                crates=10+5*at.getSize();
                Underground u=Underground.player(at);
                if(u==null||u.frozen)return false;
                makeImportant(leader,"$upajob_deliver",Stage.WORK);
                float price=Global.getSettings().getCommoditySpec(Commodities.HAND_WEAPONS).getBasePrice();
                setCreditReward(getRoundNumber(crates*price*1.6f));
            }
            case PASSAGE -> {
                target=haven(at,v);
                if(target==null||!setMarketMissionRef(target,REF))return false;
                makeImportant(target,"$upajob_haven",Stage.WORK);
                connectWithMemoryFlag(Stage.WORK,Stage.DONE,target,"$upajob_landed");
                setCreditReward(CreditReward.AVERAGE);
                if(rollProbability(.6f)){
                    triggerComplicationBegin(Stage.WORK,ComplicationSpawn.APPROACHING_OR_ENTERING,target.getStarSystem(),v.owner,
                        "the organizer","they","the organizer you took off "+at.getName(),0,true,ComplicationRepImpact.LOW,null);
                    triggerComplicationEnd(true);
                }
            }
            case TRANSPORT -> {
                if(!v.war||!p.on("passages")||mem(at).getBoolean(Passage.KEY+"Prison"))return false;
                target=at;
                setCreditReward(CreditReward.HIGH);
                connectWithCustomCondition(Stage.WORK,Stage.DONE,()->Boolean.TRUE.equals(freed));
                connectWithCustomCondition(Stage.WORK,Stage.OFF,()->Boolean.FALSE.equals(freed));
            }
        }
        setStartingStage(Stage.WORK);
        setSuccessStage(Stage.DONE);
        addFailureStages(Stage.FAILED);
        addNoPenaltyFailureStages(Stage.OFF);
        // Nothing left to do once the leader is gone: the world changed hands, or the network there was broken up.
        setStageOnCustomCondition(Stage.OFF,()->home==null||!home.isInEconomy()||!Board.contact(home));
        setTimeLimit(Stage.FAILED,DAYS,null,Stage.RETURN);
        setRepFactionChangesNone();
        setRepPersonChangesLow();
        setIconName(switch(kind){case PRISON -> "graphics/icons/missions/jailbreak.png";case ARMS -> "graphics/icons/missions/smuggle.png";
            case PASSAGE -> "graphics/icons/missions/extraction.png";case TRANSPORT -> "graphics/icons/missions/raid_smuggler_base.png";});
        return true;
    }
    /** Another world of the ruler close by, or this one when there is none. Never one at war, where Nexerelin would refuse the raid. */
    private static MarketAPI prison(MarketAPI m,Politics v){
        MarketAPI best=null;float near=20;
        for(MarketAPI o:markets()){
            if(o==m||o.isHidden()||o.getSize()<4||o.getStarSystem()==null||!o.getFactionId().equals(v.owner)||protectedSystem(o.getStarSystem())||Misc.isStoryCritical(o)||foreignBattle(o))continue;
            float d=Misc.getDistanceLY(o.getLocationInHyperspace(),m.getLocationInHyperspace());
            if(d<near){near=d;best=o;}
        }
        return best==null&&!Uprising.engaged(m)?m:best;
    }
    private static MarketAPI haven(MarketAPI m,Politics v){
        MarketAPI best=null;float near=Float.MAX_VALUE;
        for(MarketAPI o:markets()){
            if(o==m||o.isHidden()||!o.hasSpaceport()||o.getStarSystem()==null||o.getStarSystem()==m.getStarSystem()||o.getFactionId().equals(v.owner)
                ||o.getFaction().isHostileTo(Factions.PLAYER)||protectedSystem(o.getStarSystem()))continue;
            float d=Misc.getDistanceLY(o.getLocationInHyperspace(),m.getLocationInHyperspace());
            if(d<near){near=d;best=o;}
        }
        return best;
    }
    private String pitch(){
        String pay=Misc.getDGSCredits(getCreditsReward());
        return switch(kind){
            case PRISON -> "\"Some of our people are in a prison on "+target.getName()+". They'll be moved deeper into "+gov()+" space soon, and then we won't get them back. You'd need about "
                +Misc.getWithDGS(getMarinesRequiredForCustomObjective(target,danger))+" marines to break them out. We can pay "+pay+".\"";
            case ARMS -> "\"We have more volunteers than guns. Bring me "+crates+" heavy armaments and don't let the port inspectors see them. We'll pay "+pay+", which is more than they're worth.\"";
            case PASSAGE -> "\"One of our organizers has been named. They have to be off this world tonight. Take them to "+target.getName()+" and we'll pay "+pay+". Security will be looking for the ship.\"";
            case TRANSPORT -> "\"They're about to ship our prisoners offworld, and we have nothing that could stop a transport under guard. You do. We'll tell you when it leaves. The pay is "+pay+".\"";
        };
    }
    private String gov(){return home.getFaction().getPersonNamePrefix();}
    @Override public String getBaseName(){
        return switch(kind){case PRISON -> "Prison Break";case ARMS -> "Gun Run";case PASSAGE -> "Safe Passage";case TRANSPORT -> "Stop the Transport";};
    }
    @Override public void acceptImpl(InteractionDialogAPI dialog,Map<String,MemoryAPI> memory){
        // The transport leaves because it always would have: the job only means knowing about it, with nobody else lying in wait.
        if(kind==Kind.TRANSPORT&&!Passage.send(home,data().worlds.get(home.getId()),true,new Random(),false))freed=false;
    }
    /** From the transport, whichever way it ended. */
    static void transport(String world,boolean taken){
        for(var i:sector().getIntelManager().getIntel(CellJob.class)){
            CellJob j=(CellJob)i;
            if(j.kind==Kind.TRANSPORT&&j.home!=null&&world.equals(j.home.getId())&&j.freed==null)j.freed=taken;
        }
    }
    @Override protected void endSuccessImpl(InteractionDialogAPI dialog,Map<String,MemoryAPI> memory){
        Politics v=data().worlds.get(home.getId());
        if(v==null||!v.owner.equals(home.getFactionId()))return;
        if(kind==Kind.PRISON){
            Underground u=Underground.player(home);
            int room=Underground.crowd(Muster.willing(Politics.cap(Politics.fin(v.support)),home.getSize()))-Underground.enlisted(Underground.at(home));
            if(u!=null)Ledger.join(u,Math.max(0,Math.min(room,SpaceRules.prisoners(home.getSize()))),false,"Freed prisoners");
        }
        // Stopping the transport already moved Control where it happened.
        if(v.war&&kind!=Kind.TRANSPORT){
            v.control=Politics.cap(v.control+SpaceRules.JOB_CONTROL);
            Dispatch.event(v,switch(kind){case PRISON -> "Prison broken open";case ARMS -> "Guns smuggled in";default -> "Organizer gets away";},
                home.getName()+" - "+switch(kind){case PRISON -> "Rebels held on "+target.getName()+" are free and back with the movement.";
                    case ARMS -> "A shipment of guns got past the port inspectors.";default -> "An organizer wanted by the government has reached "+target.getName()+".";});
        }else if(!v.war)add(home,SpaceRules.JOB_SUPPORT);
        Wrath.add(v.owner,kind==Kind.ARMS?SpaceRules.WRATH_SHIPMENT:SpaceRules.WRATH_JOB);
        Laurels.award("rebels_firstJob");
    }

    // ---- What the player reads ----
    @Override public void addDescriptionForNonEndStage(TooltipMakerAPI info,float width,float height){
        if(currentStage==Stage.RETURN){info.addPara("Take the freed prisoners back to the cell leader on "+home.getName()+".",10);return;}
        switch(kind){
            case PRISON -> {addStandardMarketDesc("Break the rebel prisoners out of confinement "+target.getOnOrAt(),target,info,10);addCustomRaidInfo(target,danger,info,10);}
            case ARMS -> info.addPara("Bring %s heavy armaments to the cell leader on "+home.getName()+".",10,Misc.getHighlightColor(),""+crates);
            case PASSAGE -> addStandardMarketDesc("Take the organizer to safety "+target.getOnOrAt(),target,info,10);
            case TRANSPORT -> info.addPara("Stop the prison transport leaving "+home.getName()+" before it reaches another "+gov()+" world.",10);
        }
    }
    @Override public boolean addNextStepText(TooltipMakerAPI info,Color tc,float pad){
        info.addPara(currentStage==Stage.RETURN?"Return to "+home.getName():switch(kind){
            case PRISON -> "Break the prisoners out "+target.getOnOrAt()+" "+target.getName();
            case ARMS -> "Bring "+crates+" heavy armaments to "+home.getName();
            case PASSAGE -> "Take the organizer to "+target.getName();
            case TRANSPORT -> "Stop the prison transport leaving "+home.getName();},tc,pad);
        return true;
    }
    @Override protected void updateInteractionDataImpl(){
        set("$upajob_danger",danger);
        set("$upajob_home",home.getName());
    }
    @Override public Set<String> getIntelTags(SectorMapAPI map){Set<String> s=super.getIntelTags(map);s.add("Rebels");return s;}
}
