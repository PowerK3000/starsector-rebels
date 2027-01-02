package upa;
import com.fs.starfarer.api.*;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.*;
import com.fs.starfarer.api.campaign.listeners.EconomyTickListener;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.impl.campaign.econ.RecentUnrest;
import com.fs.starfarer.api.util.Misc;
import exerelin.campaign.DiplomacyManager;
import exerelin.campaign.SectorManager;
import exerelin.campaign.intel.agents.*;
import exerelin.campaign.intel.groundbattle.GroundBattleIntel;
import exerelin.campaign.intel.rebellion.*;
import exerelin.utilities.*;
import java.util.*;

public class Rebels extends BaseModPlugin implements EveryFrameScript,EconomyTickListener,AgentActionListener {
 static final String KEY="rebels.v02", COND="upa_sym",IND=Factions.INDEPENDENT;
 static final Set<String> RESERVED=new HashSet<>(Arrays.asList("yesod orthrus nomios qaras sindria volturn umbra nortia cruor".split(" ")));
 static Model p;
 static final Set<CovertActionIntel> bridgedInstigations=Collections.newSetFromMap(new WeakHashMap<CovertActionIntel,Boolean>());
 transient Sanctuary.Charge charge;
 float days;
 public static class State {
    String name="",summary="No settlements yet.";
    Map<String,Politics> worlds=new LinkedHashMap<>();
    // Nation identities persist across conquest so a liberated world can reclaim its name and flag.
    Map<String,Nations.Identity> nations=new LinkedHashMap<>();
    Map<String,Remnants.Record> fallen=new LinkedHashMap<>();
    Random rng;
    int grants,expenses; String objective;
    boolean foundingPending;
    String foundingCrest;
    Integer foundingColour; // No longer read: the underground is always red. Kept so that older saves load.
    int turn,paid,wars,settled;
    /** Quiet months at the start, fixed when the campaign's record is made. Null in older saves, which keep their six. */
    Integer grace;
    /** The one notice about a restless world nearby has been sent. */
    boolean toldRestless;
    Recovery recovery=new Recovery();
    ArrayList<String> news=new ArrayList<>();
    // Underground administrations keyed by Underground.key(market id, movement id). They outlive Politics records,
    // which Federation.transfer replaces on conquest. Saves from before 0.2 deserialize these as null; use cells().
    Map<String,Underground> cells=new LinkedHashMap<>();
    // Month of the last ground-battle launch per market id, owned by Uprising for its cooldown.
    Map<String,Integer> launched=new HashMap<>();
    // Credits moved from the organization's books into underground funds (allocations and diverted grants/dues).
    int allocated;
    // Pairs of nation slots already given their one welcome for having broken from the same ruler.
    // Null in saves from before the Alliance, which creates it when needed.
    Set<String> weldedPairs=new HashSet<>();
    // Nexerelin's id of the United Persean Alliance. Players may rename an alliance, so its name does not identify it.
    String unitedId;
    /** Month each war event was last told, by its id in war_events.csv. Null in older saves; WarNews creates it. */
    Map<String,Integer> told;
    /** Worlds carrying a war event's effect until the next month end. Null in older saves; WarEffects creates it. */
    ArrayList<String> touched;
    /** How much each government holds against the player for helping its rebels. Null in older saves; Wrath creates it. */
    Map<String,Float> wrath;
    /** The player's hired Gunmen and what they have learned. Null in older saves; Gunmen creates it. */
    Gunmen.Band gunmen;
    /** Every war this campaign has seen, oldest first. Null in older saves; Chronicle creates it. */
    ArrayList<Chronicle.Entry> chronicle;
    /** What each player outpost is used for, by its market id. Null in older saves; Outposts creates it. */
    Map<String,Outposts.Deal> outposts;
    /** Times a patrol has caught an outpost, and the fines not yet paid. */
    int outpostCaught, outpostFine;
    /** The last turn an outpost shipment moved Control, by world. Null in older saves. */
    Map<String,Integer> outpostAided;
    void note(String s){news.add(0,"Month "+turn+"  "+s);if(news.size()>24)news.remove(news.size()-1);}
 }
 static SectorAPI sector(){return Global.getSector();}
 static State data(){return (State)sector().getPersistentData().get(KEY);}
 static final int OLD_GRACE=6;
 /** Month ends this campaign stays quiet for. */
 static int grace(){State s=data();return s==null||s.grace==null?OLD_GRACE:s.grace;}
 static boolean founded(){return data()!=null&&data().name!=null&&!data().name.isEmpty();}
 static MemoryAPI mem(MarketAPI m){return m.getMemoryWithoutUpdate();}
 static void say(String s){sector().getCampaignUI().addMessage("Rebels - "+s);}
 /**
  * Systems the base game's story needs. The setting opens them to rebellions and what comes with those; worlds the base
  * game itself marks as story critical stay out of it either way.
  */
 static boolean protectedSystem(StarSystemAPI sys){return sys==null||p.on("storyWorlds")&&storySystem(sys);}
 static boolean storySystem(StarSystemAPI sys){
    if(sys==null)return true;
    for(String id:RESERVED){MarketAPI m=sector().getEconomy().getMarket(id);if(m!=null&&m.getStarSystem()==sys)return true;}
    return false;
 }
 static boolean target(MarketAPI m){return eligible(m)&&!RebellionIntel.isOngoing(m)&&!foreignBattle(m);}
 // A Nex invasion or another mod's ground battle owns the market until it ends, exactly like a native rebellion.
 // Our own uprising must not suspend its record, or the month loop would settle the conflict a second time.
 static boolean foreignBattle(MarketAPI m){
    GroundBattleIntel battle=m==null?null:GroundBattleIntel.getOngoing(m);
    return battle!=null&&!(battle instanceof LocalBattle);
 }
 static Map<String,Underground> cells(){State s=data();if(s.cells==null)s.cells=new LinkedHashMap<>();return s.cells;}
 static Map<String,Integer> launched(){State s=data();if(s.launched==null)s.launched=new HashMap<>();return s.launched;}
 static boolean eligible(MarketAPI m){
    return p.on("movement")&&m!=null&&m.isInEconomy()&&!m.isHidden()&&m.getSize()>=3&&m.getPrimaryEntity()!=null
     &&m.getStarSystem()!=null&&m.getStarSystem().getHyperspaceAnchor()!=null&&!m.isPlayerOwned()&&!m.getFaction().isPlayerFaction()
     &&!protectedSystem(m.getStarSystem())&&!Misc.isStoryCritical(m)
     &&!Arrays.asList(p.cfg.optString("excluded").split(" ")).contains(m.getFactionId())
     &&!m.hasCondition(Conditions.DECIVILIZED)&&!NexUtilsFaction.isPirateFaction(m.getFactionId())
     &&NexUtilsMarket.shouldTargetForInvasions(m,0);
 }
 static Politics record(MarketAPI m){
    Politics a=data().worlds.get(m.getId());
    // Lazy guard for anything that reaches a record before onGameLoad's migration pass; idempotent and cheap.
    if(a!=null&&a.migrate())Global.getLogger(Rebels.class).info("Rebels: migrated support at "+m.getId()+" on first use");
    if(a!=null&&!a.owner.equals(m.getFactionId())){
        if(a.war){Chronicle.end(m.getId(),a,"Intervention suspended");Dispatch.close(a);Mobilization.release(m,a);data().settled++;}
        Politics old=a;
        a=Federation.transfer(a,m.getFactionId());data().worlds.put(m.getId(),a);
        // Administrations are keyed by market and movement, so they survive the replacement and reconcile here once.
        Underground.transferred(m,old,a);
    }
    if(a==null){
        a=new Politics(m.getFactionId());data().worlds.put(m.getId(),a);
    }
    return a;
 }
 /** The world's Support, 0-100: the one number every chapter, agent and event reads. */
 static float x(MarketAPI m){return record(m).support;}
 /** Sets Support outright (clamped 0-100); non-finite input is refused rather than written into the save. */
 static void set(MarketAPI m,float amount){
    if(!Float.isFinite(amount))throw new IllegalArgumentException("Support must be finite: "+amount);
    Politics a=record(m);a.support=Politics.cap(amount);sync(m,a);
 }
 /** Moves Support by delta, clamped 0-100. The path for every agent, port and counter-operation effect. */
 static void add(MarketAPI m,float delta){set(m,x(m)+delta);}
 /** True when the player's organization leads this world's rising, as fixed by Mobilization.start in v.cause. */
 static boolean led(Politics v){return v!=null&&founded()&&v.cause!=null&&v.cause.equals(data().name);}
 static void sync(MarketAPI m,Politics a){
    if(a!=null&&(a.war||a.damage>=Bars.DAMAGE_STEP||a.support>=Politics.VISIBLE)){
        if(!m.hasCondition(COND))m.addCondition(COND);
        if(m.getCondition(COND)!=null)m.getCondition(COND).setSurveyed(true);
        Sympathizers.refresh(m);
    }else if(m.hasCondition(COND))m.removeCondition(COND);
 }
 static List<MarketAPI> markets(){
    List<MarketAPI> all=new ArrayList<>(sector().getEconomy().getMarketsCopy());
    all.sort(Comparator.comparing(MarketAPI::getId));return all;
 }
 public void onApplicationLoad()throws Exception{p=new Model(Global.getSettings().loadJSON("data/config/upa.json","upa_rebels"));Art.applySpecs();if(p.on("nations"))Art.loadNations();SupplyMovement.register();WarNews.load();Talk.load();}
 /**
  * Pushes the fighter-pool knobs into Muster: fairFight from upa.json and Nex's ground-battle garrison multiplier,
  * so the rebel pool scales with the same garrisons Nex will field. Run at game load rather than application load,
  * because Nex may read its own config after our onApplicationLoad; nothing reads the pool before a game is loaded.
  * A bad value falls back to the default and is logged, never thrown.
  */
 static void tune(){
    float fair=p==null?Muster.FAIR_FIGHT:(float)p.cfg.optDouble("fairFight",Muster.FAIR_FIGHT);
    float mult=NexConfig.groundBattleGarrisonSizeMult;
    if(!Muster.configure(fair,mult))
        Global.getLogger(Rebels.class).warn("Rebels: invalid fairFight "+fair+" or Nex garrison multiplier "+mult+"; using defaults");
 }
 private transient ArmsTrade.Keeper arms;
 private transient Contraband.Papers papers;
 /** Before the game runs its opening months, so the first shops the player sees already carry rifles. */
 @Override public void onNewGameAfterEconomyLoad(){ArmsTrade.reconcile();}
 @Override public void onNewGame(){
        if(exerelin.campaign.ExerelinSetupData.getInstance().corvusMode)return;
        // UAF also ships this CSV row. Override only the original, after spreadsheet merging.
        Map<String,exerelin.world.industry.bonus.BonusGen> table=exerelin.world.NexMarketBuilder.getBonusesById();
        String id="population_upsize";
        exerelin.world.industry.bonus.BonusGen previous=table.get(id);
        if(previous!=null && previous.getClass()==exerelin.world.industry.bonus.PopulationUpsize.class){
            SafePopulationUpsize safe=new SafePopulationUpsize();
            safe.init(id,previous.getName());
            table.put(id,safe);
            Global.getLogger(Rebels.class).info("Rebels enabled population guard for Nex random core");
        }
    }
    public void onGameLoad(boolean fresh){
    RaidPlanner.forget();
    if(Global.getSettings().getModManager().isModEnabled("lunalib"))Menu.install();
    if(data()==null){
        State s=new State();s.grace=(int)p.n("grace");s.rng=new Random(sector().getSeedString().hashCode());sector().getPersistentData().put(KEY,s);
    }
    CellJob.restore();
    Concord.install();Lawless.install();Raiders.install();Rumor.install();
    sector().getListenerManager().addListener(this,true);
    sector().getListenerManager().addListener(new Outsiders(),true);
    sector().addTransientScript(this);
    sector().addTransientListener(new Fronts());
    arms=new ArmsTrade.Keeper();
    sector().addTransientScript(arms);
    papers=new Contraband.Papers();
    sector().addTransientListener(papers);sector().addTransientScript(papers);
    sector().getListenerManager().addListener(papers,true);
    var hired=new Gunmen.Keeper();
    sector().addTransientListener(hired);sector().addTransientScript(hired);
    sector().getListenerManager().addListener(hired,true);
    sector().getGenericPlugins().addPlugin(hired,true);
    charge=new Sanctuary.Charge();
    Sanctuary.staff(Sanctuary.home());
    tune();
    // Both run with their switches off too: empty slots must never respawn, and the Independents must not stay in an
    // alliance whose war rule nobody keeps any more.
    Nations.restore();
    Alliance.onLoad();
    Remnants.reconcile();
    // Unified Support: fold every pre-schema-2 record's wings into support before sync or anything else reads it.
    int migrated=0;
    for(Politics v:data().worlds.values())if(v!=null&&v.migrate())migrated++;
    if(migrated>0)Global.getLogger(Rebels.class).info("Rebels: migrated "+migrated+" records to unified support");
    // Fold the nine underground facilities into four and refund work that can no longer finish. Idempotent.
    int folded=0;
    for(Underground u:cells().values())if(u!=null&&u.migrate())folded++;
    if(folded>0)Global.getLogger(Rebels.class).info("Rebels: folded facilities of "+folded+" underground councils into the four");
    for(MarketAPI m:markets()){Concord.reconcile(m,RebellionIntel.getOngoingEvent(m));sync(m,target(m)?record(m):null);}
    cells();launched();
    // Underground chairs live in the comm directory as vanilla persons. Old saves get theirs here on first load, and
    // a chair left on a world that is no longer a valid contact (Nex took it over, the movement left) is removed.
    Founding.restore();
    Insurgent.begin();
    for(MarketAPI m:markets()){Chair.sync(m);Traits.sync(m);}
    Chair.sweep();
    // Return personnel committed to battles that no longer exist (for example a removed intel) exactly once.
    Uprising.reconcileAll();
    // Underground ghost colonies exist only while their screen is open; remove any a crash left behind.
    ShadowColony.sweepAll();
    if(p.on("hq"))data().recovery.place();
    // Board.install also retires the old second Sanctuary entry (Refit), so it runs whether or not hq is on.
    Board.install();
    Chronicle.install();
    War.install();
    HomeUnrest.install();Leadership.install();
    Outposts.install();Lost.install();ComingOfAge.install();FrontierRush.install();BeneathNotice.install();
    Global.getLogger(Rebels.class).info("Rebels ready. Month "+data().turn+" constituencies "+data().worlds.size());
 }
 /**
  * The underground screen's ghost colony must never reach a save. Its close path removes it, but that removal logs
  * and continues on failure, so a ghost could outlive its visit; sweep it (and any administrator pointing at it) here,
  * before the game writes the sector. A failure is logged and the save proceeds: refusing to save would cost more.
  */
 @Override public void beforeGameSave(){
    if(papers!=null)papers.expire();
    try{ShadowColony.beforeSave();}
    catch(RuntimeException ex){Global.getLogger(Rebels.class).error("Rebels: could not sweep underground ghosts before saving",ex);}
 }
 @Override public void afterGameSave(){if(arms!=null)arms.wiped();}
 @Override public void onGameSaveFailed(){if(arms!=null)arms.wiped();}
 public void advance(float dt){
    if(sector().isInNewGameAdvance())return;
    days+=sector().getClock().convertToDays(dt);
    if(p.on("hq"))charge.advance(dt,days>=1);
    if(days<1)return;days%=1;
    if(p.on("nations"))Nations.reconcile();
    if(p.on("hq"))data().recovery.scan();
    Concord.install();
    Remnants.reconcile();
    Remnants.aidResurgence();
    Founding.adopt();
    OldCell.check();
    if(founded())Logistics.observeTrade();
    ArmsTrade.reconcile();
    for(MarketAPI m:markets()){
        Concord.reconcile(m,RebellionIntel.getOngoingEvent(m));
        Politics v=data().worlds.get(m.getId());
        if(v!=null&&!v.owner.equals(m.getFactionId())){
            record(m);sync(m,null);
        }else if(m.hasCondition(COND)&&!target(m))sync(m,null);
        // Daily, so a chair appears or leaves within a day of a takeover, a conquest or a newly opened underground.
        Chair.sync(m);Traits.sync(m);
        Lawless.trade(m);
    }
    Chair.sweep();
    RuinWarning.sync();
    Restless.check();
 }
 public boolean runWhilePaused(){return false;}
 public boolean isDone(){return false;}
 public void reportEconomyTick(int i){Raids.tick();}
 public void reportAgentAction(CovertActionIntel action){
    // Nex constructs some NPC actions directly. Its success path sees our null creator result and
    // returns without reputation or intel, but execute() still reports the completed action here.
    if(Concord.unified()&&action instanceof InstigateRebellion&&!(action instanceof Instigate)
        &&action.getResult()!=null&&action.getResult().isSuccessful()){
        if(!bridgedInstigations.add(action))return;
        MarketAPI m=action.getMarket();
        if(data()!=null&&eligible(m)){
            float delta=(15+data().rng.nextInt(11))*action.getEffectMultForLevel();
            add(m,delta);Concord.prime(record(m));
            if(action.isPlayerInvolved())say(m.getName()+" - Loyalty "+Bars.loyaltyPct(x(m))+" after the agent's operation.");
        }
        // Nex's failure handler performs the same detected-reputation adjustment and report
        // as its success handler. The action's result remains SUCCESS for the report.
        ((InstigateRebellion)action).onFailure();
        return;
    }
    if(action instanceof CounterMovement && !((CounterMovement)action).claim())return;
    if(action instanceof CounterInsurgency&&action.getResult()!=null&&action.getResult().isSuccessful()
        &&target(action.getMarket()))add(action.getMarket(),-p.n("counter"));
    // Only player agents run CounterInsurgency in Nex, so this is the player's operation, not a government one:
    // it exposes other movements' networks on that world and never the player's own administration.
    if(data()!=null&&action instanceof CounterInsurgency&&action.getResult()!=null&&action.getResult().isSuccessful()
        &&target(action.getMarket())){
        int hit=Underground.raid(action.getMarket(),"informant");
        if(hit>0){
            String msg=action.getMarket().getName()+" - our agents exposed "+(hit==1?"a rival underground network":hit+" rival underground networks")
                +" to the security services.";
            data().note(msg);
            if(founded())say(msg);
        }
    }
 }
 public void reportEconomyMonthEnd(){
    if(sector().isInNewGameAdvance()||!p.on("movement"))return;
    State s=data();s.turn++;WarEffects.expire();Wrath.month();for(MarketAPI m:markets())Refugees.leave(m);Remnants.reconcile();if(s.turn<=grace()){
        // Political simulation waits for grace, but a conflict settled during it still has an aftermath.
        for(MarketAPI m:markets()){
            Politics v=s.worlds.get(m.getId());
            // A world's own clock stands still in these months, and the one delivery a month is counted by it.
            if(v!=null&&target(m)){v.intervention=0;Underground.standDown(m,v);Underground.settlement(Underground.at(m),v,s.turn,s.rng);}
        }
        if(p.on("alliance")&&p.on("nations"))Alliance.month();
        CellJob.announce();GovJob.month();
        return;
    }
    long start=System.nanoTime();
    List<MarketAPI> all=markets(),list=new ArrayList<>();
    int active=0;
    for(MarketAPI m:all){
        Concord.reconcile(m,RebellionIntel.getOngoingEvent(m));
        if(!target(m)){
            Politics suspended=s.worlds.get(m.getId());
            if(suspended!=null&&suspended.war){
                Dispatch.close(suspended);Mobilization.release(m,suspended);
                suspended.war=false;suspended.finalWarningTurn=0;suspended.truce=(int)p.n("truce");suspended.sponsor=null;suspended.ally=null;
                suspended.result="Intervention suspended";suspended.response="Ceasefire";s.settled++;
                s.note(m.getName()+" - the local conflict has been superseded.");
                Chronicle.end(m.getId(),suspended,suspended.result);
            }
            sync(m,null);Chair.sync(m);continue;
        }
        list.add(m);if(record(m).war)active++;
    }
    if(founded()){
        List<Politics> engaged=new ArrayList<>(), peaceful=new ArrayList<>();
        for(MarketAPI m:list){
            Politics v=record(m);
            if(!v.network)continue;
            if(v.war||Uprising.engaged(m))engaged.add(v);
            else peaceful.add(v);
        }
        int paid=0, suspended=0;
        float avail=Sanctuary.cargo().getCredits().get();
        for(Politics v:engaged)if(avail>=750){avail-=750;paid+=750;}
        for(Politics v:peaceful){
            if(avail>=750){avail-=750;paid+=750;}
            else{v.network=false;suspended++;}
        }
        if(paid>0){Sanctuary.cargo().getCredits().subtract(paid);s.expenses+=paid;}
        if(suspended>0)s.note(suspended==1?"A cell you could not pay is now a sleeper cell.":suspended+" cells you could not pay are now sleeper cells.");
    }
    if(founded())for(MarketAPI base:all)Routes.operate(base);
    Collections.shuffle(list,s.rng);
    Map<MarketAPI,float[]> flows=new HashMap<>();
    for(MarketAPI m:list){
        float pressure=0,contact=0;
        for(MarketAPI src:list)if(src!=m){
            Politics v=record(src);
            if(v.support<Politics.VISIBLE)continue;
            float w=Math.max(0,1-Misc.getDistanceLY(src.getPrimaryEntity(),m.getPrimaryEntity())/p.n("rangeLY"));
            if(v.owner.equals(m.getFactionId()))pressure=Math.max(pressure,w*(v.war?1.5f:.6f));
            // Contact flows only from worlds where the player runs a chapter, in proportion to their Support;
            // Politics.step applies it only where the player also has a chapter.
            if(founded()&&v.network)contact=Math.max(contact,w*v.support/100f);
        }
        flows.put(m,new float[]{pressure,contact});
    }
    for(MarketAPI m:list){
        if(!target(m))continue;
        Politics v=record(m);boolean was=v.war;
        float[] flow=flows.get(m);
        float stability=m.getStabilityValue();
        if(sector().getMemoryWithoutUpdate().getBoolean("$askoniaStandoff"))stability=Math.min(10,stability+1);
        Federation.assess(m,v);
        if(v.sponsor!=null&&!Remnants.opposed(v.sponsor,m)){
            v.sponsor=v.recognized=null;v.fund=0;
        }
        if(v.ally!=null&&m.getFaction().getRelationship(v.ally)<.5f)v.ally=null;
        if(was&&v.war&&Uprising.engaged(m)){
            // The ground battle alone decides this conflict until it ends. Politics.step would otherwise
            // finish the war and settle it a second time. Patronage and the administration keep running.
            Mobilization.before(m,v);
            // After Council.month, as in the stepping path, so it reads the same age a stepped month would.
            v.hold();
            // The council's month first: it pays the one bill (field fighters included) and records an unpaid month,
            // which Uprising.month then turns into arrears on the battlefield.
            Underground.month(m,v,s.turn);
            Uprising.month(m,v);
            Remnants.observe(m,v,s.turn);
            sync(m,v);
            continue;
        }
        if(was)Mobilization.before(m,v);
        v.showdown=p.on("groundWar");
        v.aim=led(v)?s.objective:null;
        v.step(s.rng,stability,flow[0],flow[1],p.on("automatic")&&!Concord.blocked(v,active,(int)p.n("maxWars")),Math.min(.015f,p.n("rate")*80/Math.max(1,list.size())),(int)p.n("truce"));
        Traits.month(m,v,was);
        if(v.support>=Politics.ORGANIZED||v.war)Council.organize(m,v);
        if(!was&&v.war){
            if(p.on("finalBattle"))launched().remove(m.getId());
            active++;s.wars++;
            for(MarketAPI q:list)if(!q.getFactionId().equals(v.owner)&&q.getFaction().isHostileTo(m.getFaction())
                &&Misc.getDistanceLY(q.getPrimaryEntity(),m.getPrimaryEntity())<15&&s.rng.nextFloat()<.3f){
                v.sponsor=q.getFactionId();break;
            }
            if(v.origin!=null&&(Council.source(m,v.origin)!=null||Remnants.formerWorld(v.origin,m.getId()))
                &&Remnants.opposed(v.origin,m)&&!OldRulerTruce.holds(v.origin,v.owner))v.sponsor=v.origin;
            if(v.sponsor==null)v.sponsor=Nations.liberator(m);
            String msg=m.getName()+" entered civil war"+(v.sponsor==null?".":" with support from "+Dispatch.power(v.sponsor)+".");
            Mobilization.start(m,v);s.note(msg);say(msg);Chronicle.begin(m,v);
        }
        if(was&&v.war){
            Remnants.observe(m,v,s.turn);
            Dispatch.month(m,v);
        }
        if(was&&!v.war){active--;Dispatch.close(v);Mobilization.release(m,v);settle(m,v);}
        if(v.war&&v.sponsor!=null&&!Remnants.opposed(v.sponsor,m))v.sponsor=null;
        if(!target(m)){sync(m,null);continue;}
        sync(m,v);
        // Compact dues (Logistics.pay) were retired with unified Support; the month runs straight after sync.
        Underground.month(m,v,s.turn);
        if(v.war&&!OrbitBattle.consider(m,v)){Uprising.consider(m,v);if(!v.war)active--;else if(!Raids.on())Sabotage.month(m,v);}
        if(v.war){Convoy.month(m,v);Lawless.month(m,v);Passage.month(m,v);Raiders.month(m,v);Refugees.month(m,v);Contractors.month(m,v);}
        // In peace as well as war. Replaces sabotage; does nothing with the switch off.
        Raids.month(m,v,s.turn);
    }
    if(p.on("alliance")&&p.on("nations"))Alliance.month();
    CellJob.announce();GovJob.month();
    Outposts.month();
    Chronicle.sweep();
    Global.getLogger(Rebels.class).info("Rebels month "+s.turn+" active "+active+" elapsed us "+(System.nanoTime()-start)/1000);
 }
 /** Sole settlement entry for a conflict decided on the ground. False when another path already closed it. */
 static boolean conclude(MarketAPI m,Politics v,boolean opposition){
    if(m==null||v==null||!v.war||data().worlds.get(m.getId())!=v||!v.owner.equals(m.getFactionId()))return false;
    v.control=opposition?100:0;
    v.victor=opposition?"Opposition":"Government";
    v.finish(opposition&&v.damage>=Bars.RUIN?"Fragmentation":opposition?v.oppositionSettlement():"Government victory",(int)p.n("truce"));
    Dispatch.close(v);Mobilization.release(m,v);
    settle(m,v);
    return true;
 }
 static boolean concludeUndergroundGovernment(MarketAPI m,Politics v,Underground u){
    if(m==null||v==null||!v.war||data().worlds.get(m.getId())!=v||!v.owner.equals(m.getFactionId()))return false;
    if(u!=null){u.damageAllFacilities();v.undergroundDefeat=true;v.defeatedNetwork=u.key();}
    return conclude(m,v,false);
 }
 static boolean reformIfBlocked(Politics v,boolean invasionsEnabled,boolean canInvade){
    if(invasionsEnabled&&canInvade)return false;
    v.free=false;v.reform=true;v.result="Reform";
    return true;
 }
 static void settle(MarketAPI m,Politics v){
    v.result=Politics.ending(v.result);
    boolean ruin="Fragmentation".equals(v.result)&&v.damage>=Bars.RUIN;
    if(!target(m)||!m.getFactionId().equals(v.owner)){
        if(m!=null)Chronicle.end(m.getId(),v,v.result);
        if(m!=null&&data().worlds.get(m.getId())==v)sync(m,null);
        return;
    }
    State s=data();
    // The player's objective decides the settlement only when the player's organization led the rising.
    boolean led=led(v);
    if("Opposition".equals(v.victor)&&v.network&&"Independence".equals(s.objective)&&led&&v.damage<Bars.RUIN){
        v.free=true;v.reform=false;v.result="Independence";
    }
    if("Opposition".equals(v.victor)&&v.network&&"Reform".equals(s.objective)&&led&&v.damage<Bars.FRACTURE){
        v.free=false;v.reform=true;v.result="Reform";
    }
    if(ruin&&Collapse.permitted(m)){
        s.settled++;
        s.summary=Collapse.enact(m);
        Chronicle.end(m.getId(),v,v.result);
        s.note(s.summary);say(s.summary);
        return;
    }
    if(v.victor.equals("Government")&&v.party!=null)Council.succeed(m,v,"the defeat of the uprising");
    String next=Federation.successor(v,m);
    boolean nation=false;
    if(p.on("nations")&&v.free&&"Independence".equals(v.result)&&IND.equals(next)){
        next=Nations.successor(m,v);
        nation=!IND.equals(next);
    }
    // A nation's own home world, or an independent one with no nation left to become: the winners change the government, not the flag.
    if(v.free&&"Independence".equals(v.result)&&next.equals(v.owner)){v.free=false;v.reform=true;v.result="Reform";nation=false;}
    if(v.free&&!next.equals(v.owner)){
        if(!reformIfBlocked(v,NexConfig.enableInvasions,NexConfig.enableInvasions&&NexUtilsMarket.canBeInvaded(m,false))){
            boolean named=nation&&Nations.prepare(m,next);
            float infamy=nation?DiplomacyManager.getBadboy(sector().getFaction(next)):0;
            boolean born=nation&&NationIntel.reserve(next);
            // A nation's own news replaces Nexerelin's notice, which says the old ruler handed the world over.
            SectorManager.transferMarket(m,sector().getFaction(next),m.getFaction(),false,false,new ArrayList<>(),0,nation);
            if(born&&!next.equals(m.getFactionId()))NationIntel.release(next);
            if(nation&&!next.equals(m.getFactionId()))Nations.withdraw(m,named);
            if(nation&&next.equals(m.getFactionId())){
                // Nexerelin counts every captured world as aggression. A people freeing itself is not a conqueror.
                DiplomacyManager.setBadboy(sector().getFaction(next),infamy);
                Nations.transferred(m,next);
                SectorManager.factionRespawned(sector().getFaction(next),m);
                String story=Nations.news(m);
                if(born)NationIntel.announce(m,next,story==null?m.getName()+" is now independent.":story);
                Nations.garrison(m,v);
                if(led)Laurels.award("rebels_nation");
            }
            // A world that went back to an old flag is wanted back too. The player picks their own wars.
            else if(next.equals(m.getFactionId())&&!Factions.PLAYER.equals(next)&&!Factions.PLAYER.equals(v.owner))Nations.grudge(next,v);
            if(!m.getFactionId().equals(v.owner)){v.freshGarrison();Siege.expect(m,v.owner);}
            v.owner=m.getFactionId();s.worlds.put(m.getId(),v);
            if(next.equals(v.owner)&&next.equals(v.origin))v.result="Reunification";
            if(!next.equals(v.owner)){v.free=false;v.result="Transfer blocked";}
        }
    }
    if(v.earnsRecognition()&&founded()){
        sector().getFaction(v.recognized).adjustRelationship(Factions.PLAYER,.02f);
        s.note(Misc.ucFirst(Dispatch.power(v.recognized))+" acknowledges "+s.name+" at "+m.getName()+".");
    }
    if(v.result.startsWith("Government")){v.joined=false;v.network=false;v.depot=0;v.order=null;v.stock=0;}
    v.prevailed=Politics.prevailed(v.result,v.victor,led?s.objective:v.platform);
    // The player's cell closes like any other that has won, but only where it led; elsewhere it is the player's choice.
    if(v.prevailed&&led)Laurels.award("rebels_liberator");
    if(v.prevailed&&led){v.network=false;v.stoodDown=s.turn+1;}
    if(v.damage>=Bars.DAMAGE_STEP)RecentUnrest.get(m).add((int)(v.damage/Bars.DAMAGE_STEP),"Civil war damage");
    if(v.reform)RecentUnrest.get(m).counter(1,"Political settlement");
    // Fragmentation is told as the story event it is; every other result keeps the plain settlement line.
    s.settled++;s.summary="Fragmentation".equals(v.result)?m.getName()+" falls apart: the winners couldn't keep the districts together."
        :(nation&&next.equals(m.getFactionId())&&Nations.news(m)!=null?Nations.news(m):m.getName()+" - "+v.result+".")+(v.damage>=Bars.DAMAGE_STEP?" Reconstruction under way.":"");
    sync(m,target(m)&&m.getFactionId().equals(v.owner)?v:null);
    Chronicle.end(m.getId(),v,v.result);
    s.note(s.summary);say(s.summary);
 }
}


