package upa;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.EconomyTickListener;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.util.Misc;
import exerelin.campaign.AllianceManager;
import exerelin.campaign.DiplomacyManager;
import exerelin.campaign.fleets.InvasionFleetManager;
import exerelin.utilities.NexConfig;
import java.util.*;
import upa.LeadRules.Decision;
import static upa.Rebels.*;

/**
 * The game side of {@link LeadRules}. A nation the player led to freedom offers its government; the decisions use
 * the base game's industries and Nexerelin's diplomacy and fleets. Nothing here reads or writes the player's own
 * faction or colonies, except to keep them out of every list of targets.
 */
public final class Leadership implements EveryFrameScript,EconomyTickListener {
    static final String KEY="rebels.lead", RELIEF_MOD="upa_lead_relief";
    private transient float days;

    static void install(){
        Leadership watch=new Leadership();
        sector().getListenerManager().addListener(watch,true);
        sector().addTransientScript(watch);
        sweep();
    }

    @SuppressWarnings("unchecked")
    static Map<String,LeadRules.Office> offices(){
        Map<String,LeadRules.Office> all=(Map<String,LeadRules.Office>)sector().getPersistentData().get(KEY);
        if(all==null){all=new LinkedHashMap<>();sector().getPersistentData().put(KEY,all);}
        return all;
    }
    static boolean on(){return p!=null&&p.on("leadership")&&Nations.on();}

    /** Home worlds whose government the player turned down, left or lost. It does not ask again. */
    @SuppressWarnings("unchecked")
    static Set<String> refused(){
        Set<String> all=(Set<String>)sector().getPersistentData().get(KEY+".refused");
        if(all==null){all=new HashSet<>();sector().getPersistentData().put(KEY+".refused",all);}
        return all;
    }
    static void refuse(String home){refused().add(home);}

    /** The worlds a nation holds. A colony of the player's is never one of them. */
    static List<MarketAPI> worlds(String slot){
        List<MarketAPI> out=new ArrayList<>();
        for(MarketAPI m:markets())if(slot.equals(m.getFactionId())&&!m.isPlayerOwned()&&!m.isHidden())out.add(m);
        return out;
    }
    private static int size(List<MarketAPI> worlds){
        int n=0;for(MarketAPI m:worlds)n+=m.getSize();return n;
    }
    /** Its home world while it holds it, else the largest it has. */
    static MarketAPI capital(LeadRules.Office o){
        MarketAPI best=null;
        for(MarketAPI m:worlds(o.slot)){
            if(m.getId().equals(o.home))return m;
            if(best==null||m.getSize()>best.getSize())best=m;
        }
        return best;
    }
    /** The nation the player founded on this world, while the slot is still that nation's. */
    private static Nations.Identity founded(String home,String slot){
        Nations.Identity n=Nations.identities().get(home);
        return n!=null&&n.led&&slot.equals(n.slot)?n:null;
    }

    /** Ends offices whose nation is gone, offers new ones and keeps the relief on the right worlds. */
    static void sweep(){
        if(data()==null)return;
        try{
            for(var entry:new ArrayList<>(offices().entrySet())){
                LeadRules.Office o=entry.getValue();
                String why=!on()?"Leading a nation is switched off.":founded(o.home,o.slot)==null||worlds(o.slot).isEmpty()
                    ?"The nation no longer holds a world.":null;
                if(why==null)continue;
                govern(o,false);
                relief(o,false);
                offices().remove(entry.getKey());
                LeadIntel.close(o.slot,why);
            }
            if(!on())return;
            for(var entry:Nations.identities().entrySet()){
                Nations.Identity n=entry.getValue();
                if(n==null||!n.led||n.slot==null||n.slot.isEmpty()||offices().containsKey(n.slot)||refused().contains(entry.getKey()))continue;
                MarketAPI home=sector().getEconomy().getMarket(entry.getKey());
                if(home==null||!n.slot.equals(home.getFactionId())||home.isPlayerOwned())continue;
                offices().put(n.slot,new LeadRules.Office(n.slot,entry.getKey()));
                LeadIntel.open(n.slot);
            }
            for(LeadRules.Office o:offices().values())relief(o,LeadRules.relieved(o,data().turn));
        }catch(RuntimeException ex){
            Global.getLogger(Leadership.class).error("Rebels: could not check the nations the player leads",ex);
        }
    }

    private static void relief(LeadRules.Office o,boolean paid){
        for(MarketAPI m:markets()){
            String mod=RELIEF_MOD+"_"+o.slot;
            if(paid&&o.slot.equals(m.getFactionId())&&!m.isPlayerOwned())m.getStability().modifyFlat(mod,LeadRules.RELIEF,"National relief");
            else m.getStability().unmodifyFlat(mod);
        }
    }
    /** The nation's page in the faction list says who heads it. */
    private static void govern(LeadRules.Office o,boolean governs){
        Nations.Identity n=founded(o.home,o.slot);
        if(n==null||n.governed==governs)return;
        n.governed=governs;
        Nations.reconcile();
    }

    static void accept(LeadRules.Office o){
        LeadRules.accept(o,size(worlds(o.slot)));
        govern(o,true);
    }
    static void decline(LeadRules.Office o){
        o.leading=false;o.declined=true;o.reliefUntil=0;
        refuse(o.home);
        govern(o,false);
        relief(o,false);
        offices().remove(o.slot);
        LeadIntel.close(o.slot,"You do not hold office there.");
    }

    /** The next thing the council would build on a world for this decision, or null when there is nothing left. */
    static String build(MarketAPI m,Decision d){
        if(d==Decision.ECONOMY)return !m.hasIndustry(Industries.WAYSTATION)?Industries.WAYSTATION
            :!m.hasIndustry(Industries.LIGHTINDUSTRY)&&Misc.getNumIndustries(m)<Misc.getMaxIndustries(m)?Industries.LIGHTINDUSTRY:null;
        if(!m.hasIndustry(Industries.GROUNDDEFENSES)&&!m.hasIndustry(Industries.HEAVYBATTERIES))return Industries.GROUNDDEFENSES;
        if(!m.hasIndustry(Industries.PATROLHQ)&&!m.hasIndustry(Industries.MILITARYBASE)&&!m.hasIndustry(Industries.HIGHCOMMAND))return Industries.PATROLHQ;
        for(Industry i:m.getIndustries())if(i.getSpec().hasTag(Industries.TAG_STATION))return null;
        return Industries.ORBITALSTATION;
    }

    /** Governments a decision can be aimed at. Never the player, nor one holding a colony the player runs. */
    static List<FactionAPI> targets(LeadRules.Office o,Decision d){
        FactionAPI nation=sector().getFaction(o.slot);
        Set<String> ids=new TreeSet<>(),mine=new HashSet<>();
        for(MarketAPI m:markets()){
            if(m.isHidden())continue;
            if(m.isPlayerOwned())mine.add(m.getFactionId());
            else ids.add(m.getFactionId());
        }
        ids.removeAll(mine);
        ids.remove(o.slot);ids.remove(Factions.PLAYER);ids.remove(Factions.PIRATES);ids.remove(Factions.LUDDIC_PATH);ids.remove(Uprising.RESISTANCE);
        String ruler=Nations.ruler(o.slot);
        List<FactionAPI> out=new ArrayList<>();
        String employer=Misc.getCommissionFactionId();
        for(String id:ids){
            FactionAPI f=sector().getFaction(id);
            if(f==null||nation==null||!LeadRules.aims(d,nation.getRelationship(id))
                ||!LeadRules.spares(d,AllianceManager.areFactionsAllied(o.slot,id),id.equals(employer)))continue;
            if(id.equals(ruler))out.add(0,f);else out.add(f);
        }
        return out;
    }

    /** Why this decision cannot be taken, or null. */
    static String blocked(LeadRules.Office o,Decision d){
        String why=LeadRules.blocked(o,d,data().turn);
        if(why!=null)return why;
        MarketAPI home=capital(o);
        if(home==null)return "The nation holds no world.";
        if((d==Decision.WAR||d==Decision.PEACE)&&AllianceManager.getFactionAlliance(o.slot)!=null)
            return "The nation is in an alliance. War and peace are settled with its allies.";
        if((d==Decision.DEFENCES||d==Decision.ECONOMY)&&build(home,d)==null)return "There is nothing more to build on "+home.getName()+".";
        if((d==Decision.RAID||d==Decision.INVASION)&&!NexConfig.enableInvasions)return "Invasions are switched off in Nexerelin.";
        if(d.aimed&&targets(o,d).isEmpty())return "There is no government this could be aimed at.";
        return null;
    }

    /** Carries out one decision. Returns what happened; the treasury is charged only when something did. */
    static String decide(LeadRules.Office o,Decision d,String target){
        if(blocked(o,d)!=null)return blocked(o,d);
        FactionAPI nation=sector().getFaction(o.slot);
        MarketAPI home=capital(o);
        FactionAPI other=null;
        if(d.aimed){
            for(FactionAPI f:targets(o,d))if(f.getId().equals(target))other=f;
            if(other==null)return "That is no longer possible.";
        }
        String done;
        switch(d){
            case DEFENCES,ECONOMY -> {
                String id=build(home,d);
                home.addIndustry(id);
                Industry built=home.getIndustry(id);
                built.startBuilding();
                done="Work has begun on "+built.getCurrentName()+" at "+home.getName()+".";
            }
            case RELIEF -> done="Relief is being paid. Stability rises by "+LeadRules.RELIEF+" for "+LeadRules.RELIEF_MONTHS+" months.";
            case ENVOY -> {
                DiplomacyManager.adjustRelations(nation,other,LeadRules.ENVOY,null,null,null);
                done="Your envoy has been received by "+other.getDisplayNameWithArticle()+".";
            }
            case PEACE -> {
                nation.setRelationship(other.getId(),LeadRules.PEACE_AT);
                done="Peace has been made with "+other.getDisplayNameWithArticle()+".";
            }
            case WAR -> {
                nation.setRelationship(other.getId(),LeadRules.WAR_AT);
                // Declaring war gives up whatever notice the other side was not paying.
                BeneathNotice.provoke(nation.getId(),other.getId());
                done="War has been declared on "+other.getDisplayNameWithArticle()+".";
            }
            default -> {
                boolean raid=d==Decision.RAID;
                var fleet=InvasionFleetManager.getManager().generateInvasionOrRaidFleet(nation,other,
                    raid?InvasionFleetManager.EventType.RAID:InvasionFleetManager.EventType.INVASION,null);
                if(fleet==null)return "The nation's ports can't mount this expedition yet. A military base on one of its worlds would help.";
                done=(raid?"A raid":"An invasion")+" against "+other.getDisplayNameWithArticle()+" is being prepared.";
            }
        }
        LeadRules.spend(o,d,data().turn,done);
        relief(o,LeadRules.relieved(o,data().turn));
        return done;
    }

    static void month(){
        sweep();
        if(!on())return;
        for(LeadRules.Office o:offices().values())if(o.leading){
            LeadRules.collect(o,size(worlds(o.slot)));
            LeadIntel.tell(o.slot,"Your council is waiting for a decision.");
        }
    }

    @Override public void advance(float amount){
        days+=sector().getClock().convertToDays(amount);
        if(days<1)return;
        days%=1;
        sweep();
    }
    @Override public boolean isDone(){return false;}
    @Override public boolean runWhilePaused(){return false;}
    @Override public void reportEconomyTick(int iterIndex){}
    @Override public void reportEconomyMonthEnd(){
        if(!sector().isInNewGameAdvance()&&data()!=null)month();
    }
}
