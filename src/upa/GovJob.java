package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.impl.campaign.intel.contacts.ContactIntel;
import com.fs.starfarer.api.impl.campaign.missions.hub.HubMissionWithBarEvent;
import com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity;
import com.fs.starfarer.api.ui.*;
import com.fs.starfarer.api.util.Misc;
import java.awt.Color;
import java.util.*;
import static upa.Rebels.*;

/**
 * Work from the government of a restless world: the other half of {@link CellJob}, on the same mission system. One job a
 * month from the world's {@link Commissioner}; where the player keeps a cell too, {@link DoubleAgent} decides who has
 * noticed. What it earns the government is the reverse of
 * what a cell's job earns the movement. The class, field and constant names are in saves, so they are permanent.
 */
public class GovJob extends HubMissionWithBarEvent {
    enum Kind{SEARCH,WITNESS,ESCORT,SUPPLIER,PLANT,RINGLEADER,RELIEF}
    public enum Stage{WORK,RETURN,DONE,FAILED,OFF}
    static final String REF="$upagov_ref", LAST="$upagov_month", PLANTED="$upagov_planted";
    static final int DAYS=90;
    /** Loyalty a sealed-off district costs, on top of what the search is worth. Share of the pay it earns. Marines lost in a quiet search, at most. */
    static final float RESENTED=8, SHUT_PAY=.6f, SEARCH_LOSSES=.1f;
    /** Relief is slow to buy and slow to carry, and does more for Loyalty than any raid. */
    static final float RELIEF_SUPPORT=8;
    private static transient GovJob offer;

    Kind kind;
    MarketAPI home,target;
    int crates,marines;
    /** The ship to stop, once it has left. */
    CampaignFleetAPI prey;
    /** How the ship job ended, true when it went the government's way. Null while it is under way. */
    Boolean arrived;
    /** The district was shut rather than searched. */
    boolean shut;
    /** Why the job was called off, kept from the moment it was. Null otherwise, and on jobs saved before this. */
    String offWhy;
    /** Who held the target when the job was drawn up. Null on jobs without one, and on jobs saved before this. */
    String targetOwner;

    /** The other world this job still needs is lost by no act of the player. A caught ringleader needs it no longer. */
    boolean targetLost(){
        boolean needs=switch(kind){case SUPPLIER,RINGLEADER,WITNESS,ESCORT -> true;default -> false;};
        return needs&&currentStage==Stage.WORK&&arrived==null&&Lost.lost(target,targetOwner);
    }

    /** A class of its own and never a lambda, like CellJob.Check. arrived null: waits for the government that hired you to be gone. */
    static final class Check implements ConditionChecker {
        private final GovJob job;
        private final Boolean arrived;
        Check(GovJob job,Boolean arrived){this.job=job;this.arrived=arrived;}
        @Override public boolean conditionsMet(){
            if(arrived!=null)return arrived.equals(job.arrived);
            Politics v=job.home==null||data()==null?null:data().worlds.get(job.home.getId());
            return v==null||!job.home.isInEconomy()||!v.owner.equals(job.home.getFactionId())||!v.owner.equals(job.ruler)||job.targetLost();
        }
    }
    String ruler;

    // ---- Talking to the official (rules.csv, UPAWard) ----
    static GovJob active(MarketAPI m){
        for(var i:sector().getIntelManager().getIntel(GovJob.class)){
            GovJob j=(GovJob)i;
            if(j.home==m&&!j.isEnding()&&!j.isEnded())return j;
        }
        return null;
    }
    public static boolean offered(MarketAPI m){
        if(m==null||data()==null||!p.on("missions")||!target(m)||m.getFaction().isPlayerFaction())return false;
        Politics v=data().worlds.get(m.getId());
        return v!=null&&v.truce<=0&&v.owner.equals(m.getFactionId())&&(v.war||!Underground.at(m).isEmpty())&&!DoubleAgent.blockedAt(m,"GOV")
            &&active(m)==null&&(!mem(m).contains(LAST)||mem(m).getInt(LAST)!=data().turn);
    }
    public static List<JobSheet.Offer> offers(MarketAPI m,PersonAPI official){
        withdraw();
        List<JobSheet.Offer> out=new ArrayList<>();
        List<Kind> kinds=new ArrayList<>(List.of(Kind.values()));Collections.shuffle(kinds,SpaceRules.dice(m.getId(),data().turn,8));
        for(Kind k:kinds){
            if(out.size()>=3)break;
            GovJob j=draft(m,official,k);
            if(j==null)continue;
            out.add(new JobSheet.Offer(k.name(),"Ask about the "+switch(k){case SEARCH->"safe house";case WITNESS->"witness";case ESCORT->"prison transport";case SUPPLIER->"arms shipment";
                case PLANT->"informer";case RINGLEADER->"ringleader";case RELIEF->"relief work";},
                j.say("gov_blurb_"+k),j.marks()));
            j.abort();
        }
        return out;
    }
    public static JobSheet.Details pick(MarketAPI m,PersonAPI official,String id){
        withdraw();
        for(Kind k:Kind.values())if(k.name().equals(id)){
            offer=draft(m,official,k);
            return offer==null?null:new JobSheet.Details(offer.say("gov_pitch_"+k),offer.marks(),m,offer.target,DAYS);
        }
        return null;
    }
    private static GovJob draft(MarketAPI m,PersonAPI official,Kind k){
        if(official==null)return null;
        GovJob j=new GovJob();
        j.kind=k;j.home=m;
        j.setMissionId("upagov");j.setGenRandom(SpaceRules.dice(m.getId(),data().turn,40+k.ordinal()));j.setPersonOverride(official);
        j.createAndAbortIfFailed(m,false);
        return j.isMissionCreationAborted()?null:j;
    }
    public static void withdraw(){if(offer!=null)offer.abort();offer=null;}
    public static void take(InteractionDialogAPI dialog,Map<String,MemoryAPI> memory){
        GovJob j=offer;offer=null;
        if(j==null)return;
        mem(j.home).set(LAST,data().turn);
        DoubleAgent.tookGovernmentWork(j.home);
        j.accept(dialog,memory);
    }

    /** What can be said to finish the job here: option id, its words, and why it has to wait (or null). */
    public record Finish(String id,String words,String missing,String tip){}
    /** Only the official who gave the job takes it back: a world can have several. */
    public static List<Finish> finishes(MarketAPI m,PersonAPI official){
        GovJob j=active(m);
        if(j==null||official==null||j.getPerson()!=official)return List.of();
        var cargo=Sanctuary.cargo();
        if(j.kind==Kind.PLANT){
            int n=(int)cargo.getCommodityQuantity(Gunmen.ID);
            return List.of(new Finish("PLANT","Hand over "+j.crates+" Gunmen",n<j.crates?"You have "+n+" Gunmen.":null,"They stay on "+m.getName()+" for good."));
        }
        if(j.kind==Kind.RELIEF){
            int food=(int)cargo.getCommodityQuantity(Commodities.FOOD),goods=(int)cargo.getSupplies();
            return List.of(new Finish("RELIEF","Hand over "+j.crates+" food and "+j.goods()+" supplies",
                food<j.crates||goods<j.goods()?"You're carrying "+food+" food and "+goods+" supplies.":null,null));
        }
        if(j.kind==Kind.RINGLEADER&&j.currentStage==Stage.RETURN)return List.of(new Finish("RINGLEADER","Hand over the ringleader",null,null));
        if(j.kind!=Kind.SEARCH)return List.of();
        int n=cargo.getMarines();
        return List.of(new Finish("SEARCH","Search for the safe house with "+j.marines+" marines",n<j.marines?"You have "+n+" marines.":null,
                "Some of your marines may be lost."),
            new Finish("SHUT","Have the district shut and every door opened",null,
                "No marines needed, for "+Math.round(100*SHUT_PAY)+"% of the pay. "+Bars.LOYALTY+" on "+m.getName()+" falls by "+Math.round(RESENTED)+"%, and people there will remember that you did it."));
    }
    public static void finish(MarketAPI m,PersonAPI official,String id,InteractionDialogAPI dialog,Map<String,MemoryAPI> memory){
        GovJob j=active(m);
        Finish f=finishes(m,official).stream().filter(x->x.id().equals(id)).findFirst().orElse(null);
        if(j==null||f==null||f.missing()!=null){dialog.getTextPanel().addPara(f==null||f.missing()==null?"There's nothing to finish here.":f.missing());return;}
        var cargo=Sanctuary.cargo();
        if(j.kind==Kind.PLANT){
            cargo.removeCommodity(Gunmen.ID,j.crates);
            // At least one whole month, however late in this one they are handed over.
            mem(m).set(PLANTED,data().turn+2);
        }else if(j.kind==Kind.RELIEF){cargo.removeCommodity(Commodities.FOOD,j.crates);cargo.removeSupplies(j.goods());}
        else if("SEARCH".equals(id)){
            int lost=Math.round(j.marines*SEARCH_LOSSES*new Random().nextFloat());
            if(lost>0){cargo.removeMarines(lost);AddRemoveCommodity.addCommodityLossText(Commodities.MARINES,lost,dialog.getTextPanel());}
        }else if("SHUT".equals(id)){
            j.shut=true;
            j.setCreditReward(Math.round(j.getCreditsReward()*SHUT_PAY/100f)*100);
        }
        dialog.getTextPanel().addPara(Talk.say(official,m,"gov_done_"+(j.shut?"SHUT":j.kind.name())));
        j.setCurrentStage(Stage.DONE,dialog,memory);
    }

    // ---- The jobs ----
    @Override protected boolean create(MarketAPI at,boolean bar){
        PersonAPI official=getPerson();
        Politics v=data().worlds.get(at.getId());
        if(official==null||v==null||!setPersonMissionRef(official,REF))return false;
        ruler=v.owner;
        switch(kind){
            case SEARCH -> {
                if(Underground.at(at).isEmpty())return false;
                // No check on what the player owns: shutting the district finishes this without a single marine.
                marines=20+10*at.getSize();
                makeImportant(official,"$upagov_search",Stage.WORK);
                setCreditRewardWithBonus(CreditReward.AVERAGE,getRewardBonusForMarines(marines));
            }
            case SUPPLIER -> {
                if(Underground.at(at).isEmpty())return false;
                target=CellJob.haven(at,v);
                if(target==null)return false;
                setCreditReward(CreditReward.HIGH);
                connectWithCustomCondition(Stage.WORK,Stage.DONE,new Check(this,true));
                connectWithCustomCondition(Stage.WORK,Stage.FAILED,new Check(this,false));
            }
            case PLANT -> {
                if(Underground.at(at).isEmpty()||mem(at).contains(PLANTED))return false;
                crates=10+5*at.getSize();
                makeImportant(official,"$upagov_plant",Stage.WORK);
                setCreditReward(CreditReward.AVERAGE);
                setCreditReward(getRoundNumber(getCreditsReward()+1.5f*crates*Global.getSettings().getCommoditySpec(Gunmen.ID).getBasePrice()));
            }
            case RINGLEADER -> {
                target=CellJob.haven(at,v);
                if(target==null||!setMarketMissionRef(target,REF))return false;
                makeImportant(target,"$upagov_ringleader",Stage.WORK);
                makeImportant(official,"$upagov_return",Stage.RETURN);
                connectWithMemoryFlag(Stage.WORK,Stage.RETURN,target,"$upagov_caught");
                setCreditReward(CreditReward.HIGH);
                if(rollProbability(.6f)){
                    triggerComplicationBegin(Stage.RETURN,ComplicationSpawn.APPROACHING_OR_ENTERING,at.getStarSystem(),Factions.PIRATES,
                        "the ringleader","they","the ringleader you took off "+target.getName(),0,true,ComplicationRepImpact.LOW,null);
                    triggerComplicationEnd(true);
                }
            }
            case RELIEF -> {
                crates=60*at.getSize();
                makeImportant(official,"$upagov_relief",Stage.WORK);
                setCreditReward(CreditReward.LOW);
                setCreditReward(getRoundNumber(getCreditsReward()+1.1f*(crates*Global.getSettings().getCommoditySpec(Commodities.FOOD).getBasePrice()
                    +goods()*Global.getSettings().getCommoditySpec(Commodities.SUPPLIES).getBasePrice())));
            }
            case WITNESS -> {
                target=court(at,v);
                if(target==null||!setMarketMissionRef(target,REF))return false;
                makeImportant(target,"$upagov_court",Stage.WORK);
                connectWithMemoryFlag(Stage.WORK,Stage.DONE,target,"$upagov_landed");
                setCreditReward(CreditReward.AVERAGE);
                if(rollProbability(.6f)){
                    triggerComplicationBegin(Stage.WORK,ComplicationSpawn.APPROACHING_OR_ENTERING,target.getStarSystem(),Factions.PIRATES,
                        "the witness","they","the witness you took off "+at.getName(),0,true,ComplicationRepImpact.LOW,null);
                    triggerComplicationEnd(true);
                }
            }
            case ESCORT -> {
                if(!v.war||!p.on("passages")||mem(at).getBoolean(Passage.KEY+"Prison"))return false;
                target=Passage.prison(at,v);
                if(target==null)return false;
                setCreditReward(CreditReward.HIGH);
                connectWithCustomCondition(Stage.WORK,Stage.DONE,new Check(this,true));
                connectWithCustomCondition(Stage.WORK,Stage.FAILED,new Check(this,false));
            }
        }
        targetOwner=target==null?null:target.getFactionId();
        setStartingStage(Stage.WORK);
        setSuccessStage(Stage.DONE);
        addFailureStages(Stage.FAILED);
        addNoPenaltyFailureStages(Stage.OFF);
        setStageOnCustomCondition(Stage.OFF,new Check(this,null));
        setTimeLimit(Stage.FAILED,DAYS,null);
        setRepFactionChangesLow();
        setRepPersonChangesLow();
        setIconName(switch(kind){case SEARCH -> "graphics/icons/missions/jailbreak.png";case WITNESS -> "graphics/icons/missions/extraction.png";
            case ESCORT -> "graphics/icons/missions/raid_smuggler_base.png";case SUPPLIER -> "graphics/icons/missions/smuggle.png";case PLANT -> "graphics/icons/missions/security_codes.png";
            case RINGLEADER -> "graphics/icons/missions/finding_coureuse.png";case RELIEF -> "graphics/icons/missions/procurement.png";});
        return true;
    }
    private int goods(){return crates/6;}
    /** Another world of the same ruler, near and quiet, where a trial would be safe. */
    static MarketAPI court(MarketAPI m,Politics v){
        MarketAPI best=null;float near=Float.MAX_VALUE;
        for(MarketAPI o:markets()){
            if(o==m||o.isHidden()||!o.hasSpaceport()||o.getStarSystem()==null||o.getStarSystem()==m.getStarSystem()||!o.getFactionId().equals(v.owner)||protectedSystem(o.getStarSystem()))continue;
            Politics there=data().worlds.get(o.getId());
            if(there!=null&&there.war)continue;
            float d=Misc.getDistanceLY(o.getLocationInHyperspace(),m.getLocationInHyperspace());
            if(d<near){near=d;best=o;}
        }
        return best;
    }
    private String say(String key){
        return Talk.say(getPerson(),home,key,"target",target==null?home.getName():target.getName(),"pay",Misc.getDGSCredits(getCreditsReward()),
            "crates",""+crates,"goods",""+goods(),"marines",""+marines);
    }
    private List<String> marks(){
        List<String> out=new ArrayList<>(List.of(Misc.getDGSCredits(getCreditsReward())));
        if(crates>0)out.add(""+crates);
        if(kind==Kind.RELIEF)out.add(""+goods());
        if(marines>0)out.add(""+marines);
        if(target!=null)out.add(target.getName());
        return out;
    }
    @Override public String getBaseName(){
        return switch(kind){case SEARCH -> "Safe House";case WITNESS -> "State's Witness";case ESCORT -> "Guard the Transport";case SUPPLIER -> "The Supplier";
            case PLANT -> "The Plant";case RINGLEADER -> "The Ringleader";case RELIEF -> "Hearts and Minds";};
    }
    @Override public void acceptImpl(InteractionDialogAPI dialog,Map<String,MemoryAPI> memory){
        if(kind==Kind.ESCORT&&!Passage.send(home,data().worlds.get(home.getId()),true,new Random(),true))setCurrentStage(Stage.OFF,dialog,memory);
        if(kind==Kind.SUPPLIER){
            prey=Quarry.send(Quarry.Kind.SUPPLIER,home,target,new Random());
            if(prey==null)setCurrentStage(Stage.OFF,dialog,memory);
        }
    }
    /** From the ship: beaten, landed, or (null) gone from the Sector without either, which is nobody's fault. */
    static void quarry(CampaignFleetAPI fleet,Boolean beaten){
        for(var i:sector().getIntelManager().getIntel(GovJob.class)){
            GovJob j=(GovJob)i;
            if(j.prey!=fleet||j.arrived!=null||j.isEnding()||j.isEnded())continue;
            if(beaten==null){j.setCurrentStage(Stage.OFF,null,null);continue;}
            j.arrived=beaten;
            // What the ship carried is in rebel hands now.
            if(!beaten)for(Underground u:Underground.at(j.home)){Ledger.arm(u,SpaceRules.smuggledArms(j.home.getSize()),true,"Smugglers");break;}
        }
    }
    /** At each month end: the informer handed over with the Gunmen has had time to learn an address. */
    static void month(){
        try{
            for(MarketAPI m:markets()){
                if(!mem(m).contains(PLANTED)||mem(m).getInt(PLANTED)>data().turn)continue;
                mem(m).unset(PLANTED);
                if(Underground.at(m).isEmpty())continue;
                Underground.raid(m,"informer");
                // Raids pass over the player's own council, so an informer planted beside it is dealt with here.
                DoubleAgent.exposeCell(m,"informer");
                Politics v=record(m);
                if(v.war)v.control=Politics.cap(v.control-SpaceRules.job(m.getSize()));else add(m,-SpaceRules.JOB_SUPPORT);
                Dispatch.event(v,"Informer reports in",m.getName()+" - The police went to one address and found what they were looking for.");
            }
        }catch(RuntimeException ex){Global.getLogger(GovJob.class).error("Rebels: could not settle the informers",ex);}
        DoubleAgent.month();
    }
    /** From the transport, whichever way it ended. */
    static void transport(String world,boolean taken){
        for(var i:sector().getIntelManager().getIntel(GovJob.class)){
            GovJob j=(GovJob)i;
            if(j.kind==Kind.ESCORT&&j.home!=null&&world.equals(j.home.getId())&&j.arrived==null)j.arrived=!taken;
        }
    }
    /** The transport left the Sector without a fight or an arrival: nobody's fault, so the job is off. */
    static void gone(String world){
        for(var i:sector().getIntelManager().getIntel(GovJob.class)){
            GovJob j=(GovJob)i;
            if(j.kind==Kind.ESCORT&&j.home!=null&&world.equals(j.home.getId())&&j.arrived==null&&!j.isEnding()&&!j.isEnded())j.setCurrentStage(Stage.OFF,null,null);
        }
    }
    @Override protected void endSuccessImpl(InteractionDialogAPI dialog,Map<String,MemoryAPI> memory){
        PersonAPI official=getPerson();
        if(official!=null&&official.getMarket()==home){
            // The base game picks a contact's ordinary work by these. An official with none would be a contact with nothing to say.
            if(!official.hasTag(Tags.CONTACT_MILITARY)&&!official.hasTag(Tags.CONTACT_TRADE))official.addTag(Tags.CONTACT_MILITARY);
            ContactIntel.addPotentialContact(1f,official,home,dialog==null?null:dialog.getTextPanel());
        }
        Politics v=data().worlds.get(home.getId());
        if(v==null||!v.owner.equals(home.getFactionId()))return;
        if(kind==Kind.SEARCH)Underground.raid(home,"search");
        // A safe house found on this world may well be one of the player's own.
        DoubleAgent.governmentServed(home,kind==Kind.SEARCH);
        // The informer's part comes a month later; relief works on the people and never on the front.
        if(kind==Kind.PLANT)return;
        if(kind==Kind.RELIEF){add(home,-RELIEF_SUPPORT);Dispatch.event(v,"Relief handed out",home.getName()+" - Food and medicine were given out in the main square, under the flag.");return;}
        // The transport's arrival already moved Control by the passage's own amount; the job makes it up or down to a job's worth.
        if(v.war&&kind==Kind.ESCORT)v.control=Politics.cap(v.control-SpaceRules.transportMore(home.getSize(),false));
        if(v.war&&kind!=Kind.ESCORT){
            v.control=Politics.cap(v.control-SpaceRules.job(home.getSize()));
            Dispatch.event(v,switch(kind){case SEARCH -> "Safe house found";case SUPPLIER -> "Arms shipment stopped";case RINGLEADER -> "Ringleader brought back";default -> "Witness off the planet";},
                home.getName()+" - "+switch(kind){case SEARCH -> shut?"The police shut a whole district to find one house. They found it.":"The police found the safe house.";
                    case SUPPLIER -> "The ship bringing the rebels their guns never landed.";
                    case RINGLEADER -> "A Cell Leader found under another name on "+target.getName()+" is back, in custody.";default -> "Someone who knows names has reached "+target.getName()+" alive.";});
        }else if(!v.war)add(home,-SpaceRules.JOB_SUPPORT);
        // Loyalty is what Support leaves, so it is lost by adding to the other side.
        if(shut)add(home,RESENTED);
    }

    // ---- Called off: nobody's fault, so it must not read as a failure ----
    @Override public void setCurrentStage(Object next,InteractionDialogAPI dialog,Map<String,MemoryAPI> memory){
        if(next==Stage.OFF&&offWhy==null)offWhy=reasonOff();
        super.setCurrentStage(next,dialog,memory);
    }
    private String reasonOff(){
        try{
            boolean gone=home==null||!home.isInEconomy();
            boolean turned=!gone&&ruler!=null&&!ruler.equals(home.getFactionId());
            if(!gone&&!turned&&targetLost())return CalledOff.target(target==null?"the target world":target.getName(),Lost.gone(target));
            return CalledOff.government(kind,home==null?"the port":home.getName(),gone,turned);
        }catch(RuntimeException ex){
            Global.getLogger(GovJob.class).error("Rebels: could not tell why a job was called off",ex);
            return CalledOff.UNKNOWN;
        }
    }
    private boolean calledOff(){return currentStage==Stage.OFF;}
    private String why(){return offWhy==null?CalledOff.UNKNOWN:offWhy;}
    @Override public String getPostfixForState(){return calledOff()?CalledOff.TITLE:super.getPostfixForState();}
    @Override public void addDescriptionForCurrentStage(TooltipMakerAPI info,float width,float height){
        if(calledOff())info.addPara(why(),10);else super.addDescriptionForCurrentStage(info,width,height);
    }

    // ---- What the player reads ----
    private String task(){
        return switch(kind){
            case SEARCH -> "Find the safe house on "+home.getName();
            case SUPPLIER -> "Stop the arms smugglers from "+target.getName()+" before they land on "+home.getName();
            case PLANT -> "Bring "+crates+" Gunmen to "+home.getName();
            case RINGLEADER -> currentStage==Stage.RETURN?"Take the ringleader to "+home.getName():"Find the ringleader on "+target.getName();
            case RELIEF -> "Bring "+crates+" food and "+goods()+" supplies to "+home.getName();
            case WITNESS -> "Take the witness to "+target.getName();
            case ESCORT -> "See the prison transport from "+home.getName()+" safely to "+target.getName();};
    }
    @Override public void addDescriptionForNonEndStage(TooltipMakerAPI info,float width,float height){
        Color h=Misc.getHighlightColor();
        switch(kind){
            case SEARCH -> info.addPara("Return to "+getPerson().getNameString()+" on "+home.getName()+" with %s marines, or have the police shut the district instead.",10,h,""+marines);
            case SUPPLIER -> info.addPara("Smugglers are loading guns at "+target.getName()+" and will head for "+home.getName()+" within days. Stop them before they land.",10);
            case PLANT -> info.addPara("Bring %s Gunmen to "+getPerson().getNameString()+" on "+home.getName()+". The rebels will hire them, and one will be reporting to the police.",10,h,""+crates);
            case RINGLEADER -> {
                if(currentStage==Stage.RETURN)info.addPara("Take the ringleader back to "+getPerson().getNameString()+" on "+home.getName()+".",10);
                else addStandardMarketDesc("Find the ringleader living under another name "+target.getOnOrAt(),target,info,10);
            }
            case RELIEF -> info.addPara("Bring %s food and %s supplies to "+getPerson().getNameString()+" on "+home.getName()+", to be handed out in public.",10,h,""+crates,""+goods());
            case WITNESS -> addStandardMarketDesc("Take the witness to trial "+target.getOnOrAt(),target,info,10);
            case ESCORT -> info.addPara("Rebels will be waiting for the prison transport leaving "+home.getName()+". See that it reaches "+target.getName()+".",10);
        }
    }
    @Override public boolean addNextStepText(TooltipMakerAPI info,Color tc,float pad){
        if(calledOff()){info.addPara(why(),tc,pad);return true;}
        if(isSucceeded()||isFailed())return false;
        info.addPara(task(),tc,pad);return true;
    }
    @Override protected void updateInteractionDataImpl(){set("$upagov_home",home.getName());}
    @Override public Set<String> getIntelTags(SectorMapAPI map){Set<String> s=super.getIntelTags(map);s.add("Rebels");return s;}
}
