package upa;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import exerelin.campaign.SectorManager;
import exerelin.campaign.intel.groundbattle.GBUtils;
import exerelin.campaign.intel.groundbattle.GroundBattleIntel;
import exerelin.campaign.intel.invasion.RespawnInvasionIntel;
import exerelin.utilities.NexUtilsFaction;
import exerelin.utilities.NexUtilsMarket;
import java.util.*;
import static upa.Rebels.*;

/** The saved political memory of a faction that no longer owns a market. */
final class Remnants {
    static final class Record {
        String factionId;
        int fallMonth,lastProgressMonth;
        boolean faded;
        Set<String> formerWorlds=new LinkedHashSet<>();
        Record() {} // XStream
        Record(String id,int month,Collection<String> worlds) {
            factionId=id;fallMonth=lastProgressMonth=month;
            formerWorlds.addAll(worlds);
        }
    }

    static Map<String,Record> records() {
        State state=data();
        if(state.fallen==null)state.fallen=new LinkedHashMap<>(); // saves made before this feature
        return state.fallen;
    }

    static boolean enabled() { return p!=null&&p.on("remnants")&&data()!=null; }
    static boolean isFallen(String id) {
        Record record=enabled()?records().get(id):null;
        return record!=null&&!record.faded;
    }
    /** Its memory has died out: no new front forms in its name. */
    static boolean faded(String id) {
        Record record=enabled()?records().get(id):null;
        return record!=null&&record.faded;
    }
    static boolean formerWorld(String id,String marketId) {
        Record record=isFallen(id)?records().get(id):null;
        return record!=null&&record.formerWorlds!=null&&record.formerWorlds.contains(marketId);
    }

    /**
     * May this power back the opposition here? A state must be hostile to the owner. A fallen government need not be:
     * Nexerelin lifts its relations with everyone when it falls, and its loyalists fight on regardless.
     */
    static boolean opposed(String id,MarketAPI m) {
        return formerWorld(id,m.getId())||Nations.liberates(id,m.getFactionId())||sector().getFaction(id).isHostileTo(m.getFaction());
    }

    /** Once a month for every war, on the bars or on the ground: a front that holds half its world keeps the memory. */
    static void observe(MarketAPI m,Politics v,int month) {
        if(v.war&&v.origin!=null&&v.origin.equals(v.sponsor)&&RemnantRules.progressed(v.control))progress(v.origin,m.getId(),month);
    }

    static void progress(String id,String marketId,int month) {
        if(!formerWorld(id,marketId))return;
        Record record=records().get(id);
        record.lastProgressMonth=Math.max(record.lastProgressMonth,month);
    }

    /**
     * A front makes Nexerelin's comeback fleet's landing easier through Nexerelin's own garrison damage. It sets a floor
     * and never adds, so running it daily, or after an earlier battle, can't stack.
     */
    static void aidResurgence() {
        if(!enabled())return;
        for(RespawnInvasionIntel fleet:RespawnInvasionIntel.getOngoing()){
            MarketAPI target=fleet.getTarget();
            if(target==null||fleet.getFaction()==null||fleet.getOutcome()!=null)continue;
            String id=fleet.getFaction().getId();
            Politics front=data().worlds.get(target.getId());
            if(!RemnantRules.aidsResurgence(formerWorld(id,target.getId()),
                front!=null&&front.war&&id.equals(front.origin)&&id.equals(front.sponsor),true,
                GroundBattleIntel.getOngoing(target)!=null))continue;
            float ease=RemnantRules.eases(front.control);
            if(GBUtils.getGarrisonDamageMemory(target)<ease)GBUtils.setGarrisonDamageMemory(target,ease);
        }
    }

    /**
     * Who lost this world in a recent invasion, from Nexerelin's own mark. Needed because Nexerelin starts the unrest of
     * a conquest inside the transfer, and that replaces our record of the owner before the fall is looked at.
     */
    private static String taken(MarketAPI m) {
        return mem(m).getString(SectorManager.MEMORY_KEY_RECENTLY_CAPTURED);
    }

    /** Observe ownership before Rebels replaces a Politics record on transfer. */
    static void reconcile() {
        if(!enabled())return;
        State state=data();
        Map<String,Record> fallen=records();
        List<MarketAPI> all=markets();
        Set<String> live=new HashSet<>();
        // Nexerelin stages a comeback from a hidden base. That base is not a homeland, so it must not end the remnant.
        for(MarketAPI market:all)if(market.isInEconomy()&&!market.isHidden())live.add(market.getFactionId());
        // Ownership is authoritative for the comeback, regardless of whether a front or Nex won it.
        fallen.entrySet().removeIf(entry->{
            if(!RemnantRules.shouldClose(live.contains(entry.getKey())))return false;
            state.note("The government of "+sector().getFaction(entry.getKey()).getDisplayName()+" has returned.");
            return true;
        });
        for(Record record:fallen.values())
            if(!record.faded&&RemnantRules.expired(record.lastProgressMonth,state.turn)){
                record.faded=true;
                state.note("The movement to bring back the government of "+sector().getFaction(record.factionId).getDisplayName()+" has died out.");
            }
        Set<String> candidates=new LinkedHashSet<>();
        for(Politics politics:state.worlds.values())if(politics!=null)candidates.add(politics.owner);
        for(MarketAPI market:all){
            String original=NexUtilsMarket.getOriginalOwner(market);
            if(original!=null)candidates.add(original);
            String taken=taken(market);
            if(taken!=null)candidates.add(taken);
        }
        for(String id:candidates){
            if(sector().getFaction(id)==null||NexUtilsFaction.isPirateFaction(id)||!RemnantRules.shouldFall(
                    RemnantRules.eligibleFaction(id),live.contains(id),
                    SectorManager.isFactionAlive(id),fallen.containsKey(id))
                ||Arrays.asList(p.cfg.optString("excluded").split(" ")).contains(id))continue;
            Set<String> worlds=new LinkedHashSet<>();
            for(MarketAPI market:all){
                if(market.isHidden())continue;
                Politics prior=state.worlds.get(market.getId());
                if(RemnantRules.held(id,NexUtilsMarket.getOriginalOwner(market),prior==null?null:prior.owner,taken(market)))
                    worlds.add(market.getId());
            }
            if(worlds.isEmpty())continue;
            fallen.put(id,new Record(id,state.turn,worlds));
            state.note("The government of "+sector().getFaction(id).getDisplayName()+" has fallen, but there are still loyalists on its former worlds.");
        }
    }
}
