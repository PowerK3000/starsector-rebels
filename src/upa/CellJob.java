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
    enum Kind{PRISON,ARMS,PASSAGE,TRANSPORT,PAYROLL,RELAY,CACHE,HUNTER,FREIGHTER,SHUTTLE}
    public enum Stage{WORK,RETURN,DONE,FAILED,OFF}
    static final String REF="$upajob_ref", LAST="$upajob_month";
    static final int DAYS=90;
    private static transient CellJob offer;

    Kind kind;
    MarketAPI home,target;
    RaidDangerLevel danger;
    int crates;
    /** Marines it takes to rush the shuttle's pad, and what its ground crew wants to look away. 0 on every other job. */
    int guards,bribe;
    /** How far a stolen shuttle lowers the cell's exposure, and the share of the marines that may not come back. */
    static final int SHUTTLE_COVER=20;
    static final float SHUTTLE_LOSSES=.1f, BRIBE_SHARE=.4f;
    /** A gun run for rifles. False on jobs saved before small arms, which go on asking for heavy armaments. */
    boolean smallArms;
    /** True once the ship was stopped, false once it got away. */
    Boolean freed;
    /** The ship to stop, once it has left. */
    CampaignFleetAPI prey;
    /** The comm relay, or the place where the crates were hidden. */
    SectorEntityToken spot;
    /** The organizer in a Safe Passage. Null on every other job, and on jobs saved before they had a name. */
    PersonAPI passenger;
    /** The player carried them for nothing. */
    boolean waived;
    /** Why the job was called off, kept from the moment it was. Null otherwise, and on jobs saved before this. */
    String offWhy;
    /** Who held the target when the job was drawn up. Null on jobs without one, and on jobs saved before this. */
    String targetOwner;

    /**
     * The other world this job still needs is lost by no act of the player. Once the job is on its way home, or the
     * leader's own end is decided, that world no longer matters. A transport job's target is home, which is asked about anyway.
     */
    boolean targetLost(){
        boolean needs=switch(kind){case PRISON,PASSAGE,PAYROLL,FREIGHTER,SHUTTLE -> true;default -> false;};
        return needs&&currentStage==Stage.WORK&&freed==null&&Lost.lost(target,targetOwner);
    }

    /** A class of its own and never a lambda: the game saves these with the job, and a lambda comes back from a save as null. */
    static final class Check implements ConditionChecker {
        private final CellJob job;
        /** Waits for this end of the transport. Null: waits for the leader to be gone. */
        private final Boolean freed;
        Check(CellJob job,Boolean freed){this.job=job;this.freed=freed;}
        @Override public boolean conditionsMet(){
            return freed!=null?freed.equals(job.freed):job.home==null||!job.home.isInEconomy()||job.targetLost()||!Board.contact(job.home)
                // Somebody broke the relay before the recording was played.
                ||job.kind==Kind.RELAY&&job.currentStage==Stage.WORK&&(job.spot==null||!job.spot.isAlive());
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
            &&!DoubleAgent.blockedAt(m,"CELL")
            &&(!mem(m).contains(LAST)||mem(m).getInt(LAST)!=data().turn);
    }
    /** The jobs this leader has this month, the same however often the player asks. Nothing is held until one is picked. */
    public static List<JobSheet.Offer> offers(MarketAPI m){
        withdraw();
        List<JobSheet.Offer> out=new ArrayList<>();
        List<Kind> kinds=new ArrayList<>(List.of(Kind.values()));Collections.shuffle(kinds,SpaceRules.dice(m.getId(),data().turn,7));
        for(Kind k:kinds){
            // Two or three to choose from. A prison transport leaves this month or never, so that one is always listed.
            if(out.size()>=2&&k!=Kind.TRANSPORT&&SpaceRules.dice(m.getId(),data().turn,20+k.ordinal()).nextBoolean())continue;
            if(out.size()>=4&&k!=Kind.TRANSPORT)continue;
            CellJob j=draft(m,k);
            if(j==null)continue;
            out.add(new JobSheet.Offer(k.name(),"Ask about the "+switch(k){case PRISON->"prison";case ARMS->"guns";case PASSAGE->"organizer";case TRANSPORT->"prison transport";
                case PAYROLL->"payroll";case RELAY->"recording";case CACHE->"hidden crates";case HUNTER->"hunter";
                case FREIGHTER->"freighter";case SHUTTLE->"shuttle";},
                j.speak("blurb_"+j.line()),j.marks()));
            j.abort();
        }
        return out;
    }
    /** The person the held job would carry, or null. */
    public static PersonAPI offeredPassenger(){return offer==null?null:offer.passenger;}
    /** Holds one job from the list and returns how the leader puts it, with its figures, or null when it is gone. */
    public static JobSheet.Details pick(MarketAPI m,String id){
        withdraw();
        for(Kind k:Kind.values())if(k.name().equals(id)){
            offer=draft(m,k);
            return offer==null?null:new JobSheet.Details(offer.speak("pitch_"+offer.line()),offer.marks(),m,offer.target,DAYS);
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
    public static void take(InteractionDialogAPI dialog,Map<String,MemoryAPI> memory){take(dialog,memory,false);}
    /** free: the player tells the cell to keep its money. Only a passage can be given away. */
    public static void take(InteractionDialogAPI dialog,Map<String,MemoryAPI> memory,boolean free){
        CellJob j=offer;offer=null;
        if(j==null)return;
        mem(j.home).set(LAST,data().turn);
        if(free&&j.kind==Kind.PASSAGE){j.waived=true;j.setCreditReward(Integer.valueOf(0));}
        j.accept(dialog,memory);
    }
    /** True while a job here is waiting for heavy armaments, so the same crates can't be given away as a gift. */
    static boolean wantsArms(MarketAPI m){CellJob j=active(m);return j!=null&&j.kind==Kind.ARMS&&!j.smallArms;}
    /** Crates of small arms a gun run here is waiting for, so they are not handed over outside it. */
    public static int smallArmsOwed(MarketAPI m){CellJob j=active(m);return j!=null&&(j.kind==Kind.ARMS&&j.smallArms||j.kind==Kind.CACHE&&j.currentStage==Stage.RETURN)?j.crates:0;}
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
        return j!=null&&(j.kind==Kind.ARMS||j.kind==Kind.CACHE&&j.currentStage==Stage.RETURN)&&j.carried()<j.crates?"You're carrying "+j.carried()+".":null;
    }
    /** The line that ends a job where the leader is, or null while there is none. A gun run shows it from the start; see shortage. */
    public static String handover(MarketAPI m){
        CellJob j=active(m);
        if(j==null)return null;
        if(j.kind==Kind.ARMS)return "Hand over the "+j.crates+" "+j.goods();
        if(j.kind==Kind.CACHE&&j.currentStage==Stage.RETURN)return "Hand over the "+j.crates+" crates of small arms";
        if(j.kind==Kind.SHUTTLE&&j.currentStage==Stage.RETURN)return "Hand over the shuttle";
        return j.kind==Kind.PRISON&&j.currentStage==Stage.RETURN?"Bring in the freed prisoners":null;
    }
    public static String finish(MarketAPI m,InteractionDialogAPI dialog,Map<String,MemoryAPI> memory){
        CellJob j=active(m);
        if(j==null||handover(m)==null)return "There's nothing to hand over.";
        String missing=shortage(m);
        if(missing!=null)return "The job needs "+j.crates+" "+j.goods()+". "+missing;
        Underground u=Underground.player(m);
        if(j.kind==Kind.ARMS||j.kind==Kind.CACHE){
            Sanctuary.cargo().removeCommodity(j.goodsId(),j.crates);
            if(u!=null&&j.smallArms)Ledger.arm(u,j.crates,true,"Smuggled in");
            else if(u!=null)Ledger.equip(u,Ledger.Source.AID_DELIVERY,j.crates,"Smuggled in");
        }
        // With a shuttle of its own the cell can move people out ahead of a search.
        if(j.kind==Kind.SHUTTLE&&u!=null)u.exposure=Math.max(0,u.exposure-SHUTTLE_COVER);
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
                // Dice of their own, so the same face is offered however often the player asks this month. Nothing is registered.
                FactionAPI anybody=sector().getFaction(IND);
                if(anybody!=null)passenger=anybody.createRandomPerson(SpaceRules.dice(at.getId(),data().turn,90));
                if(passenger!=null)passenger.setId("upa_known_"+at.getId()+"_"+data().turn);
                if(rollProbability(.6f)){
                    triggerComplicationBegin(Stage.WORK,ComplicationSpawn.APPROACHING_OR_ENTERING,target.getStarSystem(),v.owner,
                        "the organizer","they","the organizer you took off "+at.getName(),0,true,ComplicationRepImpact.LOW,null);
                    triggerComplicationEnd(true);
                }
            }
            case PAYROLL -> {
                target=GovJob.court(at,v);
                if(target==null)return false;
                setCreditReward(CreditReward.HIGH);
                connectWithCustomCondition(Stage.WORK,Stage.DONE,new Check(this,true));
                connectWithCustomCondition(Stage.WORK,Stage.FAILED,new Check(this,false));
            }
            case RELAY -> {
                for(SectorEntityToken e:at.getStarSystem().getEntitiesWithTag(Tags.COMM_RELAY))if(v.owner.equals(e.getFaction().getId())){spot=e;break;}
                if(spot==null||!setEntityMissionRef(spot,REF))return false;
                makeImportant(spot,"$upajob_relay",Stage.WORK);
                connectWithMemoryFlag(Stage.WORK,Stage.DONE,spot,"$upajob_played");
                setCreditReward(CreditReward.LOW);
            }
            case CACHE -> {
                Underground u=Underground.player(at);
                if(u==null||u.frozen)return false;
                spot=spawnMissionNode(new LocData(EntityLocationType.HIDDEN_NOT_NEAR_STAR,null,at.getStarSystem()));
                if(spot==null||!setEntityMissionRef(spot,REF))return false;
                crates=8+4*at.getSize();smallArms=true;
                makeImportant(spot,"$upajob_cache",Stage.WORK);
                makeImportant(leader,"$upajob_deliver",Stage.RETURN);
                connectWithMemoryFlag(Stage.WORK,Stage.RETURN,spot,"$upajob_found");
                setCreditReward(CreditReward.LOW);
            }
            case FREIGHTER -> {
                Underground u=Underground.player(at);
                target=GovJob.court(at,v);
                if(u==null||u.frozen||target==null)return false;
                setCreditReward(CreditReward.AVERAGE);
                connectWithCustomCondition(Stage.WORK,Stage.DONE,new Check(this,true));
                connectWithCustomCondition(Stage.WORK,Stage.FAILED,new Check(this,false));
            }
            case SHUTTLE -> {
                target=GovJob.court(at,v);
                if(target==null||!setMarketMissionRef(target,REF))return false;
                guards=10+5*at.getSize();
                makeImportant(target,"$upajob_shuttle",Stage.WORK);
                makeImportant(leader,"$upajob_deliver",Stage.RETURN);
                connectWithMemoryFlag(Stage.WORK,Stage.RETURN,target,"$upajob_stolen");
                setCreditReward(CreditReward.AVERAGE);
                bribe=getRoundNumber(getCreditsReward()*BRIBE_SHARE);
            }
            case HUNTER -> {
                if(!p.on("passages"))return false;
                setCreditReward(CreditReward.HIGH);
                connectWithCustomCondition(Stage.WORK,Stage.DONE,new Check(this,true));
                connectWithCustomCondition(Stage.WORK,Stage.OFF,new Check(this,false));
            }
            case TRANSPORT -> {
                if(!v.war||!p.on("passages")||GovJob.active(at)!=null||mem(at).getBoolean(Passage.KEY+"Prison"))return false;
                target=at;
                setCreditReward(CreditReward.HIGH);
                connectWithCustomCondition(Stage.WORK,Stage.DONE,new Check(this,true));
                connectWithCustomCondition(Stage.WORK,Stage.OFF,new Check(this,false));
            }
        }
        targetOwner=target==null?null:target.getFactionId();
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
            case PASSAGE -> "graphics/icons/missions/extraction.png";case TRANSPORT -> "graphics/icons/missions/raid_smuggler_base.png";
            case PAYROLL -> "graphics/icons/missions/procurement.png";case RELAY -> "graphics/icons/missions/data_retrieval.png";
            case CACHE -> "graphics/icons/missions/dead_drop.png";case HUNTER -> "graphics/icons/missions/military_bounty.png";
            case FREIGHTER -> "graphics/icons/missions/procurement.png";case SHUTTLE -> "graphics/icons/missions/extraction.png";});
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
    static MarketAPI haven(MarketAPI m,Politics v){
        MarketAPI best=null;float near=Float.MAX_VALUE;
        for(MarketAPI o:markets()){
            if(o==m||o.isHidden()||!o.hasSpaceport()||o.getStarSystem()==null||o.getStarSystem()==m.getStarSystem()||o.getFactionId().equals(v.owner)
                ||o.getFaction().isHostileTo(Factions.PLAYER)||protectedSystem(o.getStarSystem()))continue;
            float d=Misc.getDistanceLY(o.getLocationInHyperspace(),m.getLocationInHyperspace());
            if(d<near){near=d;best=o;}
        }
        return best;
    }
    private String speak(String key){
        return Talk.say(home,key,"target",target==null?home.getName():target.getName(),"pay",Misc.getDGSCredits(getCreditsReward()),"crates",""+crates,
            "marines",kind==Kind.PRISON?Misc.getWithDGS(getMarinesRequiredForCustomObjective(target,danger)):kind==Kind.SHUTTLE?""+guards:"",
            "price",Misc.getDGSCredits(bribe));
    }
    /** Which of the leader's lines fit this job. */
    private String line(){return kind==Kind.ARMS&&smallArms?"ARMS_SMALL":kind.name();}
    private List<String> marks(){
        List<String> out=new ArrayList<>(List.of(Misc.getDGSCredits(getCreditsReward())));
        if(crates>0)out.add(""+crates);
        if(kind==Kind.PRISON)out.add(Misc.getWithDGS(getMarinesRequiredForCustomObjective(target,danger)));
        if(kind==Kind.SHUTTLE){out.add(""+guards);out.add(Misc.getDGSCredits(bribe));}
        if(target!=null&&target!=home)out.add(target.getName());
        return out;
    }
    private String gov(){return home.getFaction().getPersonNamePrefix();}

    // ---- Called off: nobody's fault, so it must not read as a failure ----
    @Override public void setCurrentStage(Object next,InteractionDialogAPI dialog,Map<String,MemoryAPI> memory){
        // Worked out before the stage moves, while what went wrong can still be told apart.
        if(next==Stage.OFF&&offWhy==null)offWhy=reasonOff();
        super.setCurrentStage(next,dialog,memory);
    }
    private String reasonOff(){
        try{
            boolean gone=home==null||!home.isInEconomy();
            if(!gone&&targetLost())return CalledOff.target(target==null?"the target world":target.getName(),Lost.gone(target));
            return CalledOff.cell(kind,home==null?"the port":home.getName(),gone,
                kind==Kind.RELAY&&currentStage==Stage.WORK&&(spot==null||!spot.isAlive()),!gone&&!Board.contact(home));
        }catch(RuntimeException ex){
            Global.getLogger(CellJob.class).error("Rebels: could not tell why a job was called off",ex);
            return CalledOff.UNKNOWN;
        }
    }
    private boolean calledOff(){return currentStage==Stage.OFF;}
    private String why(){return offWhy==null?CalledOff.UNKNOWN:offWhy;}
    @Override public String getPostfixForState(){return calledOff()?CalledOff.TITLE:super.getPostfixForState();}
    @Override public void addDescriptionForCurrentStage(TooltipMakerAPI info,float width,float height){
        if(calledOff())info.addPara(why(),10);else super.addDescriptionForCurrentStage(info,width,height);
    }
    @Override public String getBaseName(){
        return switch(kind){case PRISON -> "Prison Break";case ARMS -> "Gun Run";case PASSAGE -> "Safe Passage";case TRANSPORT -> "Stop the Transport";
            case PAYROLL -> "The Payroll";case RELAY -> "Loud and Clear";case CACHE -> "Dead Drop";case HUNTER -> "The Hunter";
            case FREIGHTER -> "The Freighter";case SHUTTLE -> "The Shuttle";};
    }
    @Override public void acceptImpl(InteractionDialogAPI dialog,Map<String,MemoryAPI> memory){
        // The transport leaves because it always would have: the job only means knowing about it, with nobody else lying in wait.
        if(kind==Kind.TRANSPORT&&!Passage.send(home,data().worlds.get(home.getId()),true,new Random(),false))freed=false;
        if(kind==Kind.PAYROLL||kind==Kind.HUNTER||kind==Kind.FREIGHTER){
            prey=Quarry.send(switch(kind){case HUNTER -> Quarry.Kind.HUNTER;case FREIGHTER -> Quarry.Kind.FREIGHTER;default -> Quarry.Kind.PAYROLL;},home,target,new Random());
            if(prey==null)setCurrentStage(Stage.OFF,dialog,memory);
        }
    }
    /** From the ship: beaten, landed, or (null) gone from the Sector without either, which is nobody's fault. */
    static void quarry(CampaignFleetAPI fleet,Boolean beaten){
        for(var i:sector().getIntelManager().getIntel(CellJob.class)){
            CellJob j=(CellJob)i;
            if(j.prey!=fleet||j.freed!=null||j.isEnding()||j.isEnded())continue;
            if(beaten==null)j.setCurrentStage(Stage.OFF,null,null);else j.freed=beaten;
        }
    }
    /** From rules.csv. crates: the hidden store is aboard. chase: everybody who heard the recording is looking for whoever played it. */
    @Override protected boolean callAction(String action,String ruleId,InteractionDialogAPI dialog,List<Misc.Token> params,Map<String,MemoryAPI> memoryMap){
        if("crates".equals(action)){
            Sanctuary.cargo().addCommodity(SmallArms.ID,crates);
            com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity.addCommodityGainText(SmallArms.ID,crates,dialog.getTextPanel());
            return true;
        }
        if("shuttleCheck".equals(action)){
            var options=dialog.getOptionPanel();
            if(Sanctuary.cargo().getMarines()<guards){
                options.setEnabled("upaShuttleMarines",false);options.setTooltip("upaShuttleMarines","You have "+Sanctuary.cargo().getMarines()+" marines.");
            }else options.setTooltip("upaShuttleMarines","Some of them may not come back.");
            if(Sanctuary.cargo().getCredits().get()<bribe){
                options.setEnabled("upaShuttlePay",false);options.setTooltip("upaShuttlePay","You don't have the credits.");
            }
            return true;
        }
        if("shuttleMarines".equals(action)){
            var cargo=Sanctuary.cargo();
            if(cargo.getMarines()<guards)return true;
            int lost=Math.round(guards*SHUTTLE_LOSSES*new Random().nextFloat());
            if(lost>0){cargo.removeMarines(lost);com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity.addCommodityLossText(Commodities.MARINES,lost,dialog.getTextPanel());}
            mem(target).set("$upajob_stolen",true);
            return true;
        }
        if("shuttlePay".equals(action)){
            var cargo=Sanctuary.cargo();
            if(cargo.getCredits().get()<bribe)return true;
            cargo.getCredits().subtract(bribe);
            com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity.addCreditsLossText(bribe,dialog.getTextPanel());
            mem(target).set("$upajob_stolen",true);
            return true;
        }
        if("chase".equals(action)){
            CampaignFleetAPI f=Packs.hunters(home,SpaceRules.passage(home.getSize(),true)*.7f,"Search Patrol");
            if(f!=null){
                Packs.place(f,home.getPrimaryEntity(),200,new Random());
                Misc.makeLowRepImpact(f,"upajob");
                f.getMemoryWithoutUpdate().set(MemFlags.MEMORY_KEY_MAKE_HOSTILE,true,20);
                f.addAssignment(FleetAssignment.INTERCEPT,sector().getPlayerFleet(),15,"looking for whoever played the recording");
                f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN,home.getPrimaryEntity(),60,"returning to "+home.getName());
            }
            return true;
        }
        return super.callAction(action,ruleId,dialog,params,memoryMap);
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
        // What the freighter carried goes into the cell's own depot.
        if(kind==Kind.FREIGHTER){
            Underground u=Underground.player(home);
            if(u!=null)Ledger.depositSupplies(u,Ledger.Source.AID_DELIVERY,10*home.getSize(),"Seized freighter");
        }
        // Stopping the transport already moved Control where it happened; the job makes it up or down to a job's worth here.
        if(v.war&&kind==Kind.TRANSPORT)v.control=Politics.cap(v.control+SpaceRules.transportMore(home.getSize(),true));
        if(v.war&&kind!=Kind.TRANSPORT){
            v.control=Politics.cap(v.control+SpaceRules.job(home.getSize()));
            Dispatch.event(v,switch(kind){case PRISON -> "Prison broken open";case ARMS -> "Guns smuggled in";case PAYROLL -> "Garrison goes unpaid";case RELAY -> "Everybody heard it";
                    case CACHE -> "Old stores recovered";case HUNTER -> "Hired hunter beaten";case FREIGHTER -> "Supply freighter seized";case SHUTTLE -> "Government shuttle stolen";default -> "Organizer gets away";},
                home.getName()+" - "+switch(kind){case PRISON -> "Rebels held on "+target.getName()+" are free and back with the movement.";
                    case ARMS -> "A shipment of guns got past the port inspectors.";
                    case PAYROLL -> "The garrison's pay never landed, and part of the garrison has stopped turning up.";
                    case RELAY -> "The recording played twice on every channel in the system before it was cut off.";
                    case CACHE -> "The movement has recovered the crates it hid years ago.";
                    case FREIGHTER -> "The garrison's supplies went to the rebels instead.";
                    case SHUTTLE -> "A government shuttle is gone from "+target.getName()+", and the rebels are flying it.";
                    case HUNTER -> "The captain the government hired to hunt rebel ships has been beaten.";default -> "An organizer wanted by the government has reached "+target.getName()+".";});
        }else if(!v.war)add(home,SpaceRules.JOB_SUPPORT);
        if(kind==Kind.PASSAGE&&passenger!=null)Known.record(home,passenger,waived,getCreditsReward());
        Wrath.add(v.owner,kind==Kind.ARMS?SpaceRules.WRATH_SHIPMENT:SpaceRules.WRATH_JOB);
        DoubleAgent.cellServed(home);
        Laurels.award("rebels_firstJob");
    }

    // ---- What the player reads ----
    @Override public void addDescriptionForNonEndStage(TooltipMakerAPI info,float width,float height){
        if(currentStage==Stage.RETURN&&kind==Kind.CACHE){info.addPara("Take the %s crates of small arms to the Cell Leader on "+home.getName()+".",10,Misc.getHighlightColor(),""+crates);return;}
        if(currentStage==Stage.RETURN&&kind==Kind.SHUTTLE){info.addPara("Take the shuttle back to the Cell Leader on "+home.getName()+".",10);return;}
        if(currentStage==Stage.RETURN){info.addPara("Take the freed prisoners back to the Cell Leader on "+home.getName()+".",10);return;}
        switch(kind){
            case PRISON -> {addStandardMarketDesc("Break the rebel prisoners out of confinement "+target.getOnOrAt(),target,info,10);addCustomRaidInfo(target,danger,info,10);}
            case ARMS -> info.addPara("Bring %s "+goods()+" to the Cell Leader on "+home.getName()+".",10,Misc.getHighlightColor(),""+crates);
            case PASSAGE -> {
                addStandardMarketDesc("Take the organizer to safety "+target.getOnOrAt(),target,info,10);
                if(passenger!=null){
                    info.addPara("Your passenger is %s.",10,Misc.getHighlightColor(),passenger.getNameString());
                    info.addImage(passenger.getPortraitSprite(),width,128,10);
                }
            }
            case TRANSPORT -> info.addPara("Stop the prison transport leaving "+home.getName()+" before it reaches another "+gov()+" world.",10);
            case PAYROLL -> info.addPara("The garrison's pay is being loaded at "+target.getName()+" and leaves for "+home.getName()+" within days. Stop the convoy before it lands.",10);
            case RELAY -> info.addPara("Play the Cell Leader's recording over the comm relay in the "+home.getStarSystem().getNameWithLowercaseType()+". Every patrol in the system will hear it too.",10);
            case CACHE -> info.addPara("Find the crates the movement hid at the edge of the "+home.getStarSystem().getNameWithLowercaseType()+" and bring them to the Cell Leader on "+home.getName()+".",10);
            case HUNTER -> info.addPara("Beat the captain the "+gov()+" hired to hunt rebel ships around "+home.getName()+". The contract runs for %s days.",10,Misc.getHighlightColor(),""+Quarry.HUNT_DAYS);
            case FREIGHTER -> info.addPara("A supply freighter is loading at "+target.getName()+" and leaves for "+home.getName()+" within days. Stop it before it lands.",10);
            case SHUTTLE -> {
                addStandardMarketDesc("Steal the government shuttle "+target.getOnOrAt(),target,info,10);
                info.addPara("Rush the pad with %s marines, or pay the ground crew %s.",10,Misc.getHighlightColor(),""+guards,Misc.getDGSCredits(bribe));
            }
        }
    }
    @Override public boolean addNextStepText(TooltipMakerAPI info,Color tc,float pad){
        if(calledOff()){info.addPara(why(),tc,pad);return true;}
        if(isSucceeded()||isFailed())return false;
        info.addPara(currentStage==Stage.RETURN?"Return to "+home.getName():switch(kind){
            case PRISON -> "Break the prisoners out "+target.getOnOrAt()+" "+target.getName();
            case ARMS -> "Bring "+crates+" "+goods()+" to "+home.getName();
            case PASSAGE -> "Take the organizer to "+target.getName();
            case TRANSPORT -> "Stop the prison transport leaving "+home.getName();
            case PAYROLL -> "Stop the paymaster's convoy from "+target.getName()+" before it lands on "+home.getName();
            case RELAY -> "Play the recording over the comm relay near "+home.getName();
            case CACHE -> "Find the hidden crates near "+home.getName();
            case HUNTER -> "Beat the hired hunter near "+home.getName();
            case FREIGHTER -> "Stop the supply freighter from "+target.getName()+" before it lands on "+home.getName();
            case SHUTTLE -> "Steal the shuttle "+target.getOnOrAt()+" "+target.getName();},tc,pad);
        return true;
    }
    @Override protected void updateInteractionDataImpl(){
        set("$upajob_danger",danger);
        set("$upajob_home",home.getName());
        if(kind==Kind.SHUTTLE){set("$upajob_marines",""+guards);set("$upajob_price",Misc.getDGSCredits(bribe));}
    }
    @Override public Set<String> getIntelTags(SectorMapAPI map){Set<String> s=super.getIntelTags(map);s.add("Rebels");return s;}
}
