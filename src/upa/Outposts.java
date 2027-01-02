package upa;

import com.fs.starfarer.api.Script;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.CampaignEventListener.FleetDespawnReason;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.FleetEventListener;
import com.fs.starfarer.api.impl.campaign.fleets.FleetFactoryV3;
import com.fs.starfarer.api.impl.campaign.fleets.FleetParamsV3;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import java.util.*;
import static upa.Rebels.*;

/**
 * What the player's outposts (Nexerelin's) are used for on the side: supplying a rebel cell nearby out of the outpost's
 * storage, or renting berths to pirates. Either way word gets around, and in time a patrol comes to look. The single
 * instance is the Intel entry. This class, Deal and Inspection are saved by the game, so their names are permanent.
 */
public class Outposts extends BaseIntelPlugin {
    /**
     * Nexerelin's mark on a player outpost's market: PlayerOutpostIntel puts itself in the market's memory under this
     * key. The market belongs to the player's faction but is never "player owned", so that flag says nothing here.
     */
    static final String OUTPOST=exerelin.campaign.intel.PlayerOutpostIntel.MARKET_MEMORY_FLAG;
    static final float RANGE=10, BEHIND_EXPOSURE=15, PIRATE_EXPOSURE=10, COOLING=20;
    /** The most that leaves an outpost in a month. */
    static final int SUPPLIES=30, RIFLES=10, ARMAMENTS=5;
    static final int RENT=4000, RENTED=2, PIRATE_FLEETS=2;
    /** Control for the rebels, once a month for each war however many outposts send, and what the runners charge. */
    static final float SUPPLIED=2;
    static final int RUNNERS=5000, REAL_LOAD=60;
    /** Being caught: each time costs more than the last, and the outpost stays shut for a while. */
    static final int FINE=25_000, CLOSED=6;
    static final float CAUGHT=.05f, CAUGHT_MOST=.2f;

    static final class Deal {
        /** The world whose rebels this outpost supplies, or null. */
        String world;
        boolean pirates, patrol;
        float exposure;
        /** The turn until which nothing can be run from here, after a patrol found something. */
        int closed;
        /** The pirates berthing here. Null until the first of them arrive. */
        List<CampaignFleetAPI> ships;
        /** What happened last month, for the dialog and the Intel entry. */
        String last;
        /** Kept from when a patrol sets out, so it can still be answered for once the outpost is gone. */
        String name, hunter;
        boolean active(){return pirates||world!=null;}
        void back(String id){world=id;pirates=false;last=null;}
        void rent(){pirates=true;world=null;last=null;}
        void stop(){pirates=false;world=null;last=null;}
    }

    // ---- Engine-free ----
    /** A month's change in how much the authorities have heard. shipped: something left the outpost or a rent was paid. */
    static float heard(Deal d,boolean shipped){
        float change=d.pirates?PIRATE_EXPOSURE:d.world!=null&&shipped?BEHIND_EXPOSURE:-COOLING;
        return d.exposure=Math.max(0,Math.min(100,d.exposure+change));
    }
    static int load(int limit,float held,int room){return Math.max(0,Math.min(limit,Math.min((int)Math.max(0,held),room)));}
    /** Why a month passed without a shipment. Heavy armaments always go, so goods still in storage met a full store. */
    static String idle(boolean supplies,boolean rifles){
        return supplies||rifles?"The cell has no room for more "+(supplies&&rifles?"supplies or small arms":supplies?"supplies":"small arms")+"."
            :"Leave supplies, small arms or heavy armaments in storage.";
    }
    static String risk(float exposure){
        return exposure>=100?"A patrol is on its way or about to set out.":exposure>=60?"People are talking about the outpost.":exposure>0?"A few people have noticed.":"Nobody has noticed anything.";
    }

    static int fine(int times){return FINE*Math.max(1,times);}
    static float standingLost(int times){return Math.min(CAUGHT_MOST,CAUGHT*Math.max(1,times));}
    /** Why nothing new can be run from an outpost, or null. closedFor: months the outpost stays shut. */
    static String shut(int closedFor,int owed){
        if(owed>0)return "You still owe "+owed+" credits in fines.";
        return closedFor>0?"The patrol is still watching this outpost. Wait "+Words.count(closedFor,"month","months")+".":null;
    }
    /** Why pirates can't rent here, or null. elsewhere: the systems of the other rented outposts. */
    static String noBerths(List<String> elsewhere,String system){
        if(elsewhere.size()>=RENTED)return "Pirates already rent from you at "+RENTED+" outposts. They won't use more than that.";
        return system!=null&&elsewhere.contains(system)?"Pirates already rent from you in this system.":null;
    }
    /** How much a shipment is worth to a war. */
    static int weight(int supplies,int rifles,int armaments){return supplies+3*rifles+5*armaments;}
    /** Whether a shipment moves Control: a real load, the war's first this month, and the runners paid. */
    static boolean moves(int weight,Integer last,int turn,float credits){
        return weight>=REAL_LOAD&&(last==null||last!=turn)&&credits>=RUNNERS;
    }
    static int missing(boolean rented,int alive){return rented?Math.max(0,PIRATE_FLEETS-alive):0;}
    /** Whether a market is one of Nexerelin's player outposts. */
    static boolean marked(MarketAPI m){
        return m!=null&&m.getPrimaryEntity()!=null&&Factions.PLAYER.equals(m.getFactionId())
            &&m.getMemoryWithoutUpdate().contains(OUTPOST);
    }

    // ---- The books ----
    static Map<String,Deal> deals(){
        State s=data();
        if(s.outposts==null)s.outposts=new LinkedHashMap<>();
        return s.outposts;
    }
    static Deal deal(MarketAPI outpost){return deals().computeIfAbsent(outpost.getId(),id->new Deal());}
    /** The outpost's market, or null once it has been dismantled or lost. */
    static MarketAPI outpost(String id){
        MarketAPI m=sector().getEconomy().getMarket(id);
        return marked(m)?m:null;
    }
    /** Is a pirate renting an outpost in this system? Lawless brings the ships. */
    static boolean pirates(StarSystemAPI system){
        State s=data();
        if(system==null||s==null||s.outposts==null||!on())return false;
        for(var e:s.outposts.entrySet()){
            if(!e.getValue().pirates)continue;
            MarketAPI m=outpost(e.getKey());
            if(m!=null&&m.getStarSystem()==system)return true;
        }
        return false;
    }
    static boolean on(){return p!=null&&p.on("outposts");}
    /** Why nothing new can be run from this outpost now, or null. */
    static String shut(Deal d){return shut(d.closed-data().turn,data().outpostFine);}
    static String noBerths(MarketAPI m){
        List<String> elsewhere=new ArrayList<>();
        for(var e:deals().entrySet()){
            if(e.getKey().equals(m.getId())||!e.getValue().pirates)continue;
            MarketAPI o=outpost(e.getKey());
            if(o!=null)elsewhere.add(o.getStarSystem()==null?"":o.getStarSystem().getId());
        }
        return noBerths(elsewhere,m.getStarSystem()==null?null:m.getStarSystem().getId());
    }
    /** Brings the berths' pirates in while the outpost is rented, and sends them home when it is not. */
    static void tenants(MarketAPI m,Deal d){
        if(d.ships!=null)d.ships.removeIf(f->f==null||!f.isAlive());
        boolean rented=m!=null&&d.pirates&&on();
        if(!rented){
            if(d.ships!=null)for(CampaignFleetAPI f:d.ships)leave(f);
            d.ships=null;
            return;
        }
        if(d.ships==null)d.ships=new ArrayList<>();
        SectorEntityToken berth=m.getPrimaryEntity();
        for(int n=missing(true,d.ships.size());n>0;n--){
            FleetParamsV3 params=new FleetParamsV3(null,m.getLocationInHyperspace(),Factions.PIRATES,null,FleetTypes.PATROL_SMALL,40,5,0,0,0,0,0);
            CampaignFleetAPI f=FleetFactoryV3.createFleet(params);
            if(f==null||f.isEmpty()){LocalBattle.LOG.warn("Rebels: no pirate fleet could be made for "+m.getName());return;}
            f.setName("Berthed Pirates");
            // They are paying customers: they leave the player alone and hunt everyone else.
            f.getMemoryWithoutUpdate().set(MemFlags.MEMORY_KEY_PIRATE,true);
            f.getMemoryWithoutUpdate().set(MemFlags.MEMORY_KEY_MAKE_NON_HOSTILE,true);
            berth.getContainingLocation().addEntity(f);
            f.setLocation(berth.getLocation().x,berth.getLocation().y);
            f.addAssignment(FleetAssignment.PATROL_SYSTEM,berth,10_000,"raiding out of "+m.getName());
            d.ships.add(f);
        }
    }
    private static void leave(CampaignFleetAPI f){
        f.clearAssignments();
        if(f.getContainingLocation() instanceof StarSystemAPI system)
            f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN,system.getCenter(),30,"leaving");
        else f.despawn();
    }
    /** What is still owed for being caught comes out of the fleet's credits as they arrive. */
    private static void collect(State s){
        if(s.outpostFine<=0)return;
        var credits=Sanctuary.cargo().getCredits();
        int paid=(int)Math.min(s.outpostFine,Math.max(0,credits.get()));
        if(paid<=0)return;
        credits.subtract(paid);s.outpostFine-=paid;
        say("Paid "+Misc.getWithDGS(paid)+" credits of your smuggling fines.");
    }
    /** The cell an outpost can supply on this world: the player's own, or in a war whoever leads the rising. */
    static Underground receiver(MarketAPI world){
        if(world==null||!target(world))return null;
        Underground own=Underground.player(world);
        if(own!=null)return own;
        Politics v=data().worlds.get(world.getId());
        return v!=null&&v.war?Underground.leading(world,v):null;
    }
    /** The nearest worlds with somebody to supply, closest first. */
    static List<MarketAPI> near(MarketAPI outpost,int most){
        List<MarketAPI> out=new ArrayList<>();
        for(MarketAPI m:markets())if(m!=outpost&&receiver(m)!=null&&distance(outpost,m)<=RANGE)out.add(m);
        out.sort(Comparator.comparingDouble(m->distance(outpost,m)));
        return out.size()>most?out.subList(0,most):out;
    }
    private static float distance(MarketAPI a,MarketAPI b){return Misc.getDistanceLY(a.getLocationInHyperspace(),b.getLocationInHyperspace());}

    // ---- The month ----
    static void month(){
        State s=data();
        if(s==null||s.outposts==null)return;
        collect(s);
        if(!on()){for(Deal d:s.outposts.values())tenants(null,d);return;}
        for(var e:new ArrayList<>(s.outposts.entrySet())){
            MarketAPI m=outpost(e.getKey());
            Deal d=e.getValue();
            if(m==null){
                if(d.patrol)dismantled(d);
                tenants(null,d);s.outposts.remove(e.getKey());continue;
            }
            tenants(m,d);
            boolean done=d.pirates?rent(m,d):d.world!=null&&supply(m,d);
            if(heard(d,done)>=100&&d.active()&&!d.patrol)d.patrol=inspect(m,d);
        }
    }
    private static boolean rent(MarketAPI m,Deal d){
        Sanctuary.cargo().getCredits().add(RENT);
        tell(d,m.getName()+" - The pirates paid "+Misc.getWithDGS(RENT)+" credits for their berths.");
        return true;
    }
    private static boolean supply(MarketAPI m,Deal d){
        MarketAPI world=sector().getEconomy().getMarket(d.world);
        Underground u=receiver(world);
        if(u==null){
            d.stop();
            tell(d,m.getName()+" - There is nobody left to supply, so the shipments have stopped.");
            return false;
        }
        if(u.frozen){d.last="The cell is in hiding and took nothing this month.";return false;}
        var storage=m.getSubmarket(Submarkets.SUBMARKET_STORAGE);
        if(storage==null){d.last="The outpost has no storage.";return false;}
        CargoAPI c=storage.getCargo();
        int supplies=load(SUPPLIES,c.getCommodityQuantity(Commodities.SUPPLIES),Ledger.room(u));
        int rifles=load(RIFLES,c.getCommodityQuantity(SmallArms.ID),Ledger.rack(u));
        int arms=load(ARMAMENTS,c.getCommodityQuantity(Commodities.HAND_WEAPONS),ARMAMENTS);
        if(supplies+rifles+arms==0){
            d.last="Nothing went out to "+world.getName()+". "+idle(c.getCommodityQuantity(Commodities.SUPPLIES)>=1,c.getCommodityQuantity(SmallArms.ID)>=1);
            return false;
        }
        if(supplies>0){c.removeCommodity(Commodities.SUPPLIES,supplies);Ledger.depositSupplies(u,Ledger.Source.AID_DELIVERY,supplies,"From "+m.getName());}
        if(rifles>0){c.removeCommodity(SmallArms.ID,rifles);Ledger.arm(u,rifles,false,"From "+m.getName());}
        if(arms>0){c.removeCommodity(Commodities.HAND_WEAPONS,arms);Ledger.equip(u,Ledger.Source.AID_DELIVERY,arms,"From "+m.getName());}
        List<String> sent=new ArrayList<>();
        if(supplies>0)sent.add(Words.count(supplies,"supply","supplies"));
        if(rifles>0)sent.add(Words.count(rifles,"crate of small arms","crates of small arms"));
        if(arms>0)sent.add(Words.count(arms,"crate of heavy armaments","crates of heavy armaments"));
        String line=m.getName()+" - Sent "+String.join(", ",sent)+" to "+world.getName()+".";
        Politics v=data().worlds.get(world.getId());
        State s=data();
        if(s.outpostAided==null)s.outpostAided=new HashMap<>();
        var credits=Sanctuary.cargo().getCredits();
        boolean counts=v!=null&&v.war&&moves(weight(supplies,rifles,arms),s.outpostAided.get(world.getId()),s.turn,credits.get());
        if(counts){credits.subtract(RUNNERS);line+=" The runners took "+Misc.getWithDGS(RUNNERS)+" credits.";}
        tell(d,line);
        if(counts){
            s.outpostAided.put(world.getId(),s.turn);
            v.control=Politics.cap(v.control+SUPPLIED);
            Dispatch.event(v,"Shipment from an outpost",world.getName()+" - A shipment from a hidden outpost has reached the rebels.");
        }
        return true;
    }
    private static void tell(Deal d,String line){d.last=line;data().note(line);say(line);}

    // ---- The patrol ----
    /** Whose patrol: the government of the world being supplied, or for pirates whoever is nearest and hunts them. */
    private static MarketAPI base(MarketAPI m,Deal d){
        MarketAPI world=d.world==null?null:sector().getEconomy().getMarket(d.world),best=null;
        float near=Float.MAX_VALUE;
        for(MarketAPI o:markets()){
            if(o.isHidden()||o.isPlayerOwned()||o.getFaction().isPlayerFaction()||!o.hasSpaceport()||o.getStarSystem()==null)continue;
            if(world!=null?!o.getFactionId().equals(world.getFactionId()):!o.getFaction().isHostileTo(Factions.PIRATES)||!Misc.isMilitary(o))continue;
            float far=distance(m,o);
            if(far<near){near=far;best=o;}
        }
        return best;
    }
    private static boolean inspect(MarketAPI m,Deal d){
        MarketAPI from=base(m,d);
        if(from==null)return false;
        FleetParamsV3 params=new FleetParamsV3(from,from.getLocationInHyperspace(),from.getFactionId(),null,FleetTypes.PATROL_MEDIUM,60,6,6,0,0,0,0);
        CampaignFleetAPI f=FleetFactoryV3.createFleet(params);
        if(f==null||f.isEmpty())return false;
        Inspection look=new Inspection();
        look.rented=d.pirates;
        look.outpost=m.getId();look.fleet=f;look.strength=f.getFleetPoints();
        f.setName("Inspection Patrol");
        f.addEventListener(look);
        SectorEntityToken home=from.getPrimaryEntity(),there=m.getPrimaryEntity();
        from.getContainingLocation().addEntity(f);f.setLocation(home.getLocation().x,home.getLocation().y);
        f.addAssignment(FleetAssignment.ORBIT_PASSIVE,home,3,"preparing at "+from.getName());
        f.addAssignment(FleetAssignment.GO_TO_LOCATION,there,120,"going to inspect "+m.getName());
        f.addAssignment(FleetAssignment.ORBIT_PASSIVE,there,2,"searching "+m.getName(),look);
        f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN,home,120,"returning to "+from.getName());
        d.name=m.getName();d.hunter=from.getFactionId();
        tell(d,m.getName()+" - A patrol has left "+from.getName()+" to inspect the outpost.");
        return true;
    }
    /** The price of being found out: the arrangement ends, a fine is owed and the hunter's government thinks less of the player. */
    private static void caught(Deal d,String found,FactionAPI hunter){
        d.stop();d.patrol=false;d.exposure=0;
        State s=data();
        s.outpostCaught++;
        int owed=fine(s.outpostCaught);
        s.outpostFine+=owed;d.closed=s.turn+CLOSED;
        if(hunter!=null)hunter.adjustRelationship(Factions.PLAYER,-standingLost(s.outpostCaught));
        tell(d,found+" You are fined "+Misc.getWithDGS(owed)+" credits"
            +(hunter==null?".":" and lost standing with "+hunter.getDisplayNameWithArticle()+"."));
        collect(s);
    }
    /** Taking the outpost apart once a patrol has set out for it hides nothing. */
    private static void dismantled(Deal d){
        caught(d,(d.name==null?"Your outpost":d.name)+" - The outpost is gone, but the authorities already knew what was run from it.",
            d.hunter==null?null:sector().getFaction(d.hunter));
    }
    /** One patrol on its way. Saved with its fleet. */
    static final class Inspection implements Script, FleetEventListener {
        private String outpost;
        private CampaignFleetAPI fleet;
        private float strength;
        private boolean done;
        /** What it left to look for. Changing the arrangement on the way does not change that. */
        private boolean rented;

        private Deal deal(){return data()==null||data().outposts==null?null:data().outposts.get(outpost);}
        /** Arrived. */
        public void run(){
            if(done)return;
            done=true;
            Deal d=deal();MarketAPI m=outpost(outpost);
            if(d==null)return;
            if(m==null){if(d.patrol)dismantled(d);return;}
            d.patrol=false;
            // A patrol that was drawn away finds nothing. Ending the arrangement while it flew changes nothing.
            if(fleet==null||!fleet.isAlive()||fleet.getContainingLocation()!=m.getPrimaryEntity().getContainingLocation()
                ||Misc.getDistance(fleet,m.getPrimaryEntity())>1000){d.exposure=50;return;}
            var storage=m.getSubmarket(Submarkets.SUBMARKET_STORAGE);
            if(!rented&&storage!=null)for(String id:new String[]{Commodities.SUPPLIES,SmallArms.ID,Commodities.HAND_WEAPONS})
                storage.getCargo().removeCommodity(id,storage.getCargo().getCommodityQuantity(id));
            tenants(null,d);
            caught(d,m.getName()+(rented?" - The patrol found where the pirates had been berthing."
                :" - The patrol found the shipments and took the supplies and arms in storage."),fleet.getFaction());
        }
        private void gone(boolean beaten){
            if(done)return;
            done=true;
            Deal d=deal();
            if(d==null)return;
            MarketAPI m=outpost(outpost);
            if(!beaten&&m==null&&d.patrol){dismantled(d);return;}
            d.patrol=false;d.exposure=beaten?30:60;
            if(beaten&&m!=null)tell(d,m.getName()+" - The inspection patrol never arrived.");
        }
        public void reportFleetDespawnedToListener(CampaignFleetAPI f,FleetDespawnReason reason,Object param){
            if(f==fleet)gone(reason==FleetDespawnReason.DESTROYED_BY_BATTLE||reason==FleetDespawnReason.NO_MEMBERS);
        }
        public void reportBattleOccurred(CampaignFleetAPI f,CampaignFleetAPI winner,BattleAPI battle){
            if(done||f!=fleet||fleet.getFleetPoints()>=strength*SpaceRules.TURN_BACK)return;
            gone(true);
            fleet.clearAssignments();
            Misc.giveStandardReturnToSourceAssignments(fleet);
        }
    }

    // ---- The Intel entry ----
    static void install(){
        var manager=sector().getIntelManager();
        if(manager.getFirstIntel(Outposts.class)==null)manager.addIntel(new Outposts(),true);
    }
    /** What this outpost is doing, for the dialog and the Intel entry. */
    static String doing(Deal d){
        if(d.pirates)return "Pirates rent berths here for "+Misc.getWithDGS(RENT)+" credits a month.";
        MarketAPI world=d.world==null?null:sector().getEconomy().getMarket(d.world);
        return world==null?"Nothing is being run from here.":"Supplying the rebels on "+world.getName()+" from storage.";
    }
    private static List<String> running(){
        List<String> ids=new ArrayList<>();
        if(data()!=null&&data().outposts!=null)for(var e:data().outposts.entrySet())if(e.getValue().active()&&outpost(e.getKey())!=null)ids.add(e.getKey());
        return ids;
    }
    @Override public boolean isHidden(){return super.isHidden()||running().isEmpty();}
    @Override protected String getName(){return "Outpost Arrangements";}
    @Override public String getIcon(){return "graphics/icons/markets/dust_storm.png";}
    @Override public Set<String> getIntelTags(SectorMapAPI map){Set<String> tags=super.getIntelTags(map);tags.add("Rebels");return tags;}
    @Override public SectorEntityToken getMapLocation(SectorMapAPI map){
        List<String> ids=running();
        return ids.isEmpty()?null:outpost(ids.get(0)).getPrimaryEntity();
    }
    @Override public void createSmallDescription(TooltipMakerAPI t,float width,float height){
        for(String id:running()){
            Deal d=data().outposts.get(id);
            t.addPara(outpost(id).getName(),Misc.getHighlightColor(),10);
            t.addPara(doing(d),3);
            if(d.last!=null)t.addPara(d.last,3);
            t.addPara(risk(d.exposure),Misc.getGrayColor(),3);
        }
    }
}
