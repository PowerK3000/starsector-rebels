package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.impl.campaign.intel.contacts.ContactIntel;
import com.fs.starfarer.api.impl.campaign.intel.contacts.ContactIntel.ContactState;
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
    /** A gun run for rifles. False on jobs saved before small arms, which go on asking for heavy armaments. */
    boolean smallArms;
    Boolean freed;

    /** A class of its own and never a lambda: the game saves these with the job, and a lambda comes back from a save as null. */
    static final class Check implements ConditionChecker {
        private final CellJob job;
        /** Waits for this end of the transport. Null: waits for the leader to be gone. */
        private final Boolean freed;
        Check(CellJob job,Boolean freed){this.job=job;this.freed=freed;}
        @Override public boolean conditionsMet(){
            return freed!=null?freed.equals(job.freed):job.home==null||!job.home.isInEconomy()||!Board.contact(job.home);
        }
    }
    /** Jobs saved by version 0.3.0 test builds lost their checks, which crashed the game on the next frame. */
    static void restore(){
        for(var i:sector().getIntelManager().getIntel(CellJob.class)){
            CellJob j=(CellJob)i;
            for(StageConnection c:j.connections)if(c.checker==null)c.checker=new Check(j,c.from==null?null:Boolean.valueOf(c.to==Stage.DONE));
        }
    }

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
    /** One line of the job list: which job, the words of the option, and what its tooltip adds. */
    public record Offer(String id,String label,String tip){}
    /** The jobs this leader has this month, the same however often the player asks. Nothing is held until one is picked. */
    public static List<Offer> offers(MarketAPI m){
        withdraw();
        List<Offer> out=new ArrayList<>();
        List<Kind> kinds=new ArrayList<>(List.of(Kind.values()));Collections.shuffle(kinds,SpaceRules.dice(m.getId(),data().turn,7));
        for(Kind k:kinds){
            // Two or three to choose from. A prison transport leaves this month or never, so that one is always listed.
            if(out.size()>=2&&k!=Kind.TRANSPORT&&SpaceRules.dice(m.getId(),data().turn,20+k.ordinal()).nextBoolean())continue;
            CellJob j=draft(m,k);
            if(j==null)continue;
            out.add(new Offer(k.name(),j.getBaseName()+": "+j.summary()+" ("+Misc.getDGSCredits(j.getCreditsReward())+")","You have "+DAYS+" days to do it."));
            j.abort();
        }
        return out;
    }
    /** Holds one job from the list and returns how the leader puts it, or null when it is gone. */
    public static String pick(MarketAPI m,String id){
        withdraw();
        for(Kind k:Kind.values())if(k.name().equals(id)){
            offer=draft(m,k);
            return offer==null?null:offer.pitch();
        }
        return null;
    }
    private static CellJob draft(MarketAPI m,Kind k){
        PersonAPI leader=Chair.of(m);
        if(leader==null)return null;
        CellJob j=new CellJob();
        j.kind=k;j.home=m;
        // Dice of its own for every kind, so a job is the same one in the list and once picked.
        j.setMissionId("upajob");j.setGenRandom(SpaceRules.dice(m.getId(),data().turn,30+k.ordinal()));j.setPersonOverride(leader);
        j.createAndAbortIfFailed(m,false);
        return j.isMissionCreationAborted()?null:j;
    }
    boolean returning(){return currentStage==Stage.RETURN;}
    public static void withdraw(){if(offer!=null)offer.abort();offer=null;}
    public static void take(InteractionDialogAPI dialog,Map<String,MemoryAPI> memory){
        CellJob j=offer;offer=null;
        if(j==null)return;
        mem(j.home).set(LAST,data().turn);
        j.accept(dialog,memory);
    }
    /** True while a job here is waiting for heavy armaments, so the same crates can't be given away as a gift. */
    static boolean wantsArms(MarketAPI m){CellJob j=active(m);return j!=null&&j.kind==Kind.ARMS&&!j.smallArms;}
    /** Crates of small arms a gun run here is waiting for, so they are not handed over outside it. */
    public static int smallArmsOwed(MarketAPI m){CellJob j=active(m);return j!=null&&j.kind==Kind.ARMS&&j.smallArms?j.crates:0;}
    /**
     * What a gun run pays. Heavy armaments: 1.6 times their value. Rifles cost far less, so theirs is their value plus
     * the same profit as a run of as many heavy crates.
     */
    static float pay(int crates,float heavy,float small,boolean rifles){
        return crates*(rifles?small+.6f*heavy:1.6f*heavy);
    }
    private String goods(){return smallArms?"crates of small arms":"heavy armaments";}
    private String goodsId(){return smallArms?SmallArms.ID:Commodities.HAND_WEAPONS;}
    private int carried(){return (int)Sanctuary.cargo().getCommodityQuantity(goodsId());}
    /** Why the hand-over has to wait, or null when it can go ahead. */
    public static String shortage(MarketAPI m){
        CellJob j=active(m);
        return j!=null&&j.kind==Kind.ARMS&&j.carried()<j.crates?"You're carrying "+j.carried()+".":null;
    }
    /** The line that ends a job where the leader is, or null while there is none. A gun run shows it from the start; see shortage. */
    public static String handover(MarketAPI m){
        CellJob j=active(m);
        if(j==null)return null;
        if(j.kind==Kind.ARMS)return "Hand over the "+j.crates+" "+j.goods();
        return j.kind==Kind.PRISON&&j.currentStage==Stage.RETURN?"Bring in the freed prisoners":null;
    }
    public static String finish(MarketAPI m,InteractionDialogAPI dialog,Map<String,MemoryAPI> memory){
        CellJob j=active(m);
        if(j==null||handover(m)==null)return "There's nothing to hand over.";
        String missing=shortage(m);
        if(missing!=null)return "The job needs "+j.crates+" "+j.goods()+". "+missing;
        Underground u=Underground.player(m);
        if(j.kind==Kind.ARMS){
            Sanctuary.cargo().removeCommodity(j.goodsId(),j.crates);
            if(u!=null&&j.smallArms)Ledger.stackSupplies(u,j.crates,"Small arms smuggled in");
            else if(u!=null)Ledger.equip(u,Ledger.Source.AID_DELIVERY,j.crates,"Smuggled in");
        }
        j.setCurrentStage(Stage.DONE,dialog,memory);
        return Talk.say(m,"done_"+j.line());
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
                smallArms=SmallArms.preferred(u.personnel.marines);
                float heavy=Global.getSettings().getCommoditySpec(Commodities.HAND_WEAPONS).getBasePrice();
                float small=Global.getSettings().getCommoditySpec(SmallArms.ID).getBasePrice();
                setCreditReward(getRoundNumber(pay(crates,heavy,small,smallArms)));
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
                connectWithCustomCondition(Stage.WORK,Stage.DONE,new Check(this,true));
                connectWithCustomCondition(Stage.WORK,Stage.OFF,new Check(this,false));
            }
        }
        setStartingStage(Stage.WORK);
        setSuccessStage(Stage.DONE);
        addFailureStages(Stage.FAILED);
        addNoPenaltyFailureStages(Stage.OFF);
        // Nothing left to do once the leader is gone: the world changed hands, or the network there was broken up.
        setStageOnCustomCondition(Stage.OFF,new Check(this,null));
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
        return Talk.say(home,"pitch_"+line(),"target",target==null?home.getName():target.getName(),"pay",Misc.getDGSCredits(getCreditsReward()),"crates",""+crates,
            "marines",kind==Kind.PRISON?Misc.getWithDGS(getMarinesRequiredForCustomObjective(target,danger)):"");
    }
    /** Which of the leader's lines fit this job. */
    private String line(){return kind==Kind.ARMS&&smallArms?"ARMS_SMALL":kind.name();}
    private String summary(){
        return switch(kind){case PRISON -> "free the prisoners on "+target.getName();case ARMS -> "bring "+crates+" "+goods();
            case PASSAGE -> "take a passenger to "+target.getName();case TRANSPORT -> "stop a prison transport";};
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
    private static final String TOLD="$upa_told_of_work";
    private static final float TOLD_DAYS=120;
    /** Checked monthly: each developed contact with a job open says so once. Suspended contacts stay quiet. */
    static void announce(){
        try{
            for(ContactIntel c:Chair.cards()){
                if(c.getState()!=ContactState.NON_PRIORITY&&c.getState()!=ContactState.PRIORITY)continue;
                MarketAPI m=Chair.home(c);
                if(m==null||!offered(m)||offers(m).isEmpty())continue;
                // One word is enough: an offer left standing is mentioned again only after a while.
                var memory=c.getPerson().getMemoryWithoutUpdate();
                if(memory.getBoolean(TOLD))continue;
                memory.set(TOLD,true,TOLD_DAYS);
                say(c.getPerson().getNameString()+" on "+m.getName()+" has work, if you're passing.");
            }
        }catch(RuntimeException ex){
            Global.getLogger(CellJob.class).error("Rebels: could not report work from contacts",ex);
        }
    }
    @Override protected void endSuccessImpl(InteractionDialogAPI dialog,Map<String,MemoryAPI> memory){
        // The leader seated now, not the one the job was drawn up with: nobody who has left the port becomes a contact.
        // The dialog is null when a job ends out in space, and the base game then posts the card as a message.
        PersonAPI leader=Chair.of(home);
        if(leader!=null)leader.getMemoryWithoutUpdate().unset(TOLD);
        if(leader!=null)ContactIntel.addPotentialContact(1f,leader,home,dialog==null?null:dialog.getTextPanel());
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
        if(currentStage==Stage.RETURN){info.addPara("Take the freed prisoners back to the Cell Leader on "+home.getName()+".",10);return;}
        switch(kind){
            case PRISON -> {addStandardMarketDesc("Break the rebel prisoners out of confinement "+target.getOnOrAt(),target,info,10);addCustomRaidInfo(target,danger,info,10);}
            case ARMS -> info.addPara("Bring %s "+goods()+" to the Cell Leader on "+home.getName()+".",10,Misc.getHighlightColor(),""+crates);
            case PASSAGE -> addStandardMarketDesc("Take the organizer to safety "+target.getOnOrAt(),target,info,10);
            case TRANSPORT -> info.addPara("Stop the prison transport leaving "+home.getName()+" before it reaches another "+gov()+" world.",10);
        }
    }
    @Override public boolean addNextStepText(TooltipMakerAPI info,Color tc,float pad){
        info.addPara(currentStage==Stage.RETURN?"Return to "+home.getName():switch(kind){
            case PRISON -> "Break the prisoners out "+target.getOnOrAt()+" "+target.getName();
            case ARMS -> "Bring "+crates+" "+goods()+" to "+home.getName();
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
