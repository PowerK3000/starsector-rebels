package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.ui.*;
import com.fs.starfarer.api.util.Misc;
import java.awt.Color;
import exerelin.campaign.intel.groundbattle.plugins.MarketMapDrawer;
import exerelin.campaign.intel.groundbattle.dialog.AbilityDialogPlugin;
import exerelin.campaign.intel.groundbattle.plugins.AbilityPlugin;
import exerelin.utilities.NexUtilsGUI;
import exerelin.campaign.intel.groundbattle.*;
import exerelin.campaign.intel.rebellion.RebellionIntel;
import java.util.*;
import org.apache.log4j.Logger;
import static upa.Rebels.*;

/**
 * A ground battle between an official owner and formations raised by one underground administration.
 * Nex owns every combat roll. Local units are created through GroundBattleSide.createAndAllocateRebels with no
 * fleet and are never player units, so no cargo, disband reward or XP path can touch them.
 * Personnel are tracked by GroundUnit.id: committed == present() + casualties + dispersed at every turn boundary.
 * Dispersed fighters come from columns Nex destroyed in a rout with nowhere to fall back (Nex removes such a column
 * outright); half of them slip away, as Nex's own destroyUnit(0.5) recovery, and come home at the single release.
 *
 * Owner: warfare lane. Overrides below that block Nex player paths are part of the contract (INTEGRATION.md).
 */
public abstract class LocalBattle extends GroundBattleIntel {
 static final Logger LOG=Global.getLogger(LocalBattle.class);

 final String key;          // Underground.key of the supplying administration
 final String movement;     // display name of the movement
 final int epoch;           // Politics.epoch at launch; a replaced or newer record ends this battle
 final Set<String> locals=new HashSet<>();
 int committed, incoming;
 boolean reported;
 // Fighters from routed columns who slipped away; returned with the survivors at the single release. Zero in older
 // saves, which only means columns lost before this field existed stay counted as casualties.
 int dispersed;
 // The marine part of committed and dispersed, and the kits that went out as weapons. Zero in older saves, whose
 // fighters all fought as rebels and come home as militia.
 int marines, dispersedMarines, kitsOut;
 // Columns lost so far: destroyed in a rout while still holding personnel, or fought down to nobody. Instrumentation.
 int routLost, combatLost;
 // Fighters still in the field when the battle closed, for the settlement that follows in the same call.
 transient int stood;
 // Our live columns by id, to read a column's personnel at the moment Nex removed it. Transient: rebuilt from the
 // side's units after a load, when nothing can have vanished unseen.
 transient Map<String,GroundUnit> roster;
 // Places that started in nobody's hands: industry id to NeutralGround.OPEN, RISING or GOVERNMENT for who got there
 // first. Null in battles saved before there was open ground, which then have none.
 Map<String,Integer> open;
 // Objectives already affected by fighting in this battle. Lazily initialized on old saves.
 Set<String> damagedObjectives;
 // Formations raised so far, for field designations. Zero in saves that predate it, which only restarts numbering.
 int formations;
 // Control when the battle opened, so an attack that fails is judged from there and not from what the fighting did to
 // the bar. Zero in older saves, which use the bar as it stands.
 float opened;
 float opened(Politics v){return opened>0?opened:v.control;}
 // A Stronghold's aircraft in this battle. Null in older saves, which then start with a full wing.
 AirWing air;
 // The government's fighters. Null in older saves, which then start with a full flight.
 AirWing guard;

 LocalBattle(MarketAPI m,FactionAPI side,String key,String movement,int epoch){
    this(m,side,m.getFaction(),key,movement,epoch);
 }
 LocalBattle(MarketAPI m,FactionAPI attacker,FactionAPI defender,String key,String movement,int epoch){
    super(m,attacker,defender);
    this.key=key;this.movement=movement;this.epoch=epoch;
    // Settlement belongs to Rebels.conclude, not to Nex conquest, and peace between factions does not end it.
    setNoTransfer(true);setEndIfPeace(false);
 }

 // ---- Subclass contract (Uprising) ----
 /** True when the player leads the supplying movement and may issue orders. */
 abstract boolean commandable();
 /** dead fell in this turn; scattered slipped away from routed columns and will come home at the release. */
 abstract void reportTurn(int held,int sites,int dead,int scattered);
 /** Start of each daily turn, before anything else; lets the subclass keep its side modifiers current. */
 void beforeTurn(){}
 abstract void reportEnd(BattleOutcome result);
 void beforeNativeEnd(){}
 void afterNativeEnd(){}
 /** The network attacks in a rising and defends its sites in an underground assault. */
 boolean localAttacker(){return true;}
 boolean allowPlayerJoin(){return false;}
 GroundBattleSide localSide(){return getSide(localAttacker());}

 // ---- Air runs ----
 /** Also puts the two runs among the network's abilities, once, in new battles and in those saved before they existed. */
 AirWing wing(){
    if(air==null)air=new AirWing();
    List<AbilityPlugin> known=localSide().getAbilities();
    if(known.stream().noneMatch(a->a instanceof AirRun)){
        known.add(new AirRun(localSide(),false));
        known.add(new AirRun(localSide(),true));
    }
    return air;
 }
 /** The government's fighters, and its strafing run among its abilities. */
 AirWing guard(){
    GroundBattleSide side=getSide(!localAttacker());
    if(guard==null)guard=AirWing.guard(side.getFaction());
    if(side.getAbilities().stream().noneMatch(a->a instanceof AirRun))side.getAbilities().add(new AirRun(side,false));
    return guard;
 }
 AirWing wing(boolean attacker){return attacker==localAttacker()?wing():guard();}
 /** Whether that side still has somewhere to fly from. */
 boolean flying(boolean attacker){return attacker==localAttacker()?stronghold():airbase();}
 private static boolean military(Industry i){
    var spec=i.getSpec();
    return spec.hasTag(Industries.TAG_PATROL)||spec.hasTag(Industries.TAG_MILITARY)||spec.hasTag(Industries.TAG_COMMAND);
 }
 /** Finished and not knocked out from outside. The few days' disruption that fighting itself brings does not count. */
 static boolean working(Industry i){return (!i.isBuilding()||i.isUpgrading())&&i.getDisruptedDays()<=WarEconomy.FIGHTING;}
 /** A military building the government still holds. Underground battles leave the ones above alone. */
 boolean airbase(){
    boolean here=false;
    for(IndustryForBattle site:getIndustries())if(military(site.getIndustry())){
        here=true;
        if(site.heldByAttacker!=localAttacker()&&working(site.getIndustry()))return true;
    }
    if(!here)for(Industry i:getMarket().getIndustries())if(military(i)&&working(i))return true;
    return false;
 }
 /** The site its fighters fly from, or null when it is not on this map. */
 IndustryForBattle airbaseSite(){
    for(IndustryForBattle site:getIndustries())
        if(military(site.getIndustry())&&site.heldByAttacker!=localAttacker()&&working(site.getIndustry()))return site;
    return null;
 }
 /** The network has one, and the government is not standing in it. */
 boolean stronghold(){
    Underground u=books();
    if(u==null||u.level(Facility.SAFE_HOUSES)<2)return false;
    IndustryForBattle site=strongholdSite();
    return site==null||site.heldByAttacker==localAttacker();
 }
 /** Its site when the fighting is underground; null on the surface. */
 IndustryForBattle strongholdSite(){
    for(IndustryForBattle site:getIndustries())if(site.getIndustry().getId().startsWith(UndergroundFacility.PREFIX+"safe_houses"))return site;
    return null;
 }
 /** True when the player gives the orders for the network's side; otherwise its section leaders send the aircraft. */
 boolean hands(){return allowPlayerJoin()?playerIsAttacker!=null&&playerIsAttacker==localAttacker():commandable();}
 boolean hands(boolean attacker){return attacker==localAttacker()?hands():allowPlayerJoin()&&playerIsAttacker!=null&&playerIsAttacker==attacker;}
 /**
  * The player may give this side orders but leaves it to its leaders: a network that runs itself, or a battle joined
  * without a single unit on the ground. Its aircraft must not sit idle because of that.
  */
 private boolean leaderless(boolean attacker){
    if(!allowPlayerJoin())return books()!=null&&books().automatic;
    for(GroundUnit unit:getPlayerData().getUnits())if(unit.isDeployed())return false;
    return true;
 }
 /** Either side's leaders send their aircraft just before they move their units. */
 @Override public void runAI(boolean attacker,boolean player){
    if(!player&&(!hands(attacker)||leaderless(attacker)))
        try{wing(attacker);AirRun.lead(this,getSide(attacker));}catch(RuntimeException ex){LOG.error("Rebels: air run order failed",ex);}
    super.runAI(attacker,player);
 }
 /** Turns the page to the site of a run the player has just ordered; Nexerelin restores this position when it redraws. */
 private void follow(float mapTop,float page,float window){
    AirWing.Pass run=null;
    for(AirWing w:new AirWing[]{wing(),guard()})if(w.last!=null&&w.last.follow){run=w.last;run.follow=false;}
    if(run==null)return;
    for(IndustryForBattle site:getIndustries())if(site.getIndustry().getId().equals(run.site)&&site.getGraphicalPosOnMap()!=null)
        lastScrollerPos=Math.max(0,Math.min(page-window,mapTop+site.getGraphicalPosOnMap().y-window/2));
 }
 /** The sites that shoot at that side's aircraft on a run over this one, for the battle map. */
 List<IndustryForBattle> gunners(boolean attacker,IndustryForBattle site){
    for(AbilityPlugin a:getSide(attacker).getAbilities())if(a instanceof AirRun)return ((AirRun)a).gunners(site);
    return List.of();
 }

 // ---- Read model for presentation (CONTRACT) ----
 Underground books(){return Underground.byKey(key);}
 /** The current political record of this conflict, or null if it was replaced, settled or handed off. */
 Politics front(){
    Politics v=data()==null?null:data().worlds.get(getMarket().getId());
    return v!=null&&v.war&&v.epoch==epoch?v:null;
 }
 String movement(){return movement;}
 List<GroundUnit> localUnits(){
    List<GroundUnit> out=new ArrayList<>();
    for(GroundUnit u:localSide().getUnits())if(locals.contains(u.id))out.add(u);
    return out;
 }
 int present(){int n=0;for(GroundUnit u:localUnits())n+=u.getPersonnelCount();return n;}
 int committed(){return committed;}
 // Derived, not accumulated: bombardment between turns also kills locals.
 int casualties(){return Muster.casualties(committed,present(),dispersed);}
 /** Fighters who would come home if the battle ended now. */
 int survivors(){return present()+dispersed;}

 private Map<String,GroundUnit> roster(){
    if(roster==null){
        roster=new HashMap<>();
        for(GroundUnit u:localUnits())roster.put(u.id,u);
    }
    return roster;
 }
 /**
  * Finds our columns Nex removed since the last sweep. A column removed with personnel left was destroyed in a rout
  * (Nex destroys a broken column below minimum size or with no held site to fall back to); its recoverable share is
  * booked as dispersed. A column removed empty was fought down. Returns the personnel newly dispersed.
  */
 int sweep(){
    Map<String,GroundUnit> live=roster();
    if(live.isEmpty())return 0;
    Set<GroundUnit> onField=Collections.newSetFromMap(new IdentityHashMap<>());
    onField.addAll(localSide().getUnits());
    int scattered=0;
    for(Iterator<Map.Entry<String,GroundUnit>> it=live.entrySet().iterator();it.hasNext();){
        GroundUnit u=it.next().getValue();
        if(onField.contains(u))continue;
        it.remove();
        int left=Math.max(0,u.getPersonnelCount());
        if(left>0){
            routLost++;
            int back=Muster.recovered(left);
            // Never more than the books can still account for, so the conservation identity cannot go negative.
            back=Math.min(back,Math.max(0,committed-present()-dispersed));
            dispersed+=back;scattered+=back;
            if(regular(u))dispersedMarines+=back;
            LOG.info("Rebels: "+u.getName()+" at "+getMarket().getId()+" broke with nowhere to fall back; "+back+" of "+left+" slipped away");
        }else combatLost++;
    }
    return scattered;
 }

 /** Our own Nexerelin unit, in groundBattleDefs.json. The id is in saves. */
 static final String INSURGENT="upa_insurgent";
 /** Insurgents, marines on foot and weapon crews, as against the militia, who fight as Nexerelin's rebels. */
 private static boolean regular(GroundUnit u){
    return GroundUnitDef.MARINE.equals(u.getUnitDefId())||GroundUnitDef.HEAVY.equals(u.getUnitDefId())||INSURGENT.equals(u.getUnitDefId());
 }
 /** What a set of units really holds, read off the units themselves so a rounding inside Nex cannot reach the books. */
 private static RaidRules.Force force(Collection<GroundUnit> units){
    int militia=0,marines=0,weapons=0;
    for(GroundUnit g:units){
        if(!regular(g)){militia+=g.getPersonnelCount();continue;}
        marines+=g.getPersonnelCount();
        if(GroundUnitDef.HEAVY.equals(g.getUnitDefId()))weapons+=g.getEquipmentCount();
    }
    return new RaidRules.Force(militia,marines,weapons);
 }

 /** Adapts the administration to the engine-free muster books. Never stored, so nothing extra is saved. */
 static Muster.Books ledger(Underground u){
    return new Muster.Books(){
        public int available(){return u.available();}
        public boolean commit(int n){return u.commit(n);}
        public int release(int n,int survivors){return u.release(n,survivors);}
    };
 }
 /** The same books for one muster or one ending, where the battle knows which of its people were marines. */
 private Muster.Books ledger(Underground u,RaidRules.Force f){
    return new Muster.Books(){
        public int available(){return u.available();}
        public boolean commit(int n){return n==f.people()&&u.deploy(f);}
        public int release(int n,int survivors){
            return u.release(n,survivors,marines,f.marines()+dispersedMarines,kitsOut,f.weapons());
        }
    };
 }
 /** Raises marines or heavy weapons in formations of Nexerelin's average size, beside the militia at the same sites. */
 final void raise(GroundBattleSide side,String type,int count){
    if(count<=0)return;
    GroundUnitDef def=GroundUnitDef.getUnitDef(type);
    if(def==null)throw new IllegalStateException("Nexerelin has no unit "+type);
    int formations=Math.max(1,count/Math.max(1,getUnitSize().getAverageSizeForType(def)));
    // Nex sends rebels to the least defended sites first; the rest of the rising goes in with them.
    List<IndustryForBattle> sites=new ArrayList<>(getIndustries());
    sites.sort(Collections.reverseOrder(GroundBattleSide.PRIORITY_SORT));
    for(int i=0;i<formations;i++){
        int n=count/formations+(i<count%formations?1:0);
        side.createUnit(type,side.getFaction(),n,null).setLocation(sites.get(i%sites.size()));
    }
 }

 /**
  * Raises up to requested personnel from the administration: militia through the native rebel allocation path, marines
  * and heavy weapons as Nexerelin's own units.
  * Returns the number deployed. Units Nex created are kept only if the administration commits exactly their
  * personnel; otherwise every one of them is removed again, so a failed muster leaves no trace on either side.
  */
 int muster(int requested){
    if(reported||getOutcome()!=null)return 0;
    Underground u=books();
    if(u==null){LOG.warn("Rebels: no administration "+key+" to muster for at "+getMarket().getId());return 0;}
    int n=Muster.request(requested,u.available());
    if(n<Muster.SMALLEST)return 0;
    GroundBattleSide side=localSide();
    // Identity snapshot: Nex may add defector rebels to this side too, and only the units created here are ours.
    Set<GroundUnit> before=Collections.newSetFromMap(new IdentityHashMap<>());
    before.addAll(side.getUnits());
    List<GroundUnit> fresh=new ArrayList<>();
    try{
        RaidRules.Force f=u.armed().trim(n);
        // Fewer than two militia make no rebel unit at all; they stay in the reserve.
        if(f.militia()>=Muster.SMALLEST){
            if(localAttacker())side.createAndAllocateRebels(f.militia(),side.getFaction());
            // Nex's rebel path always works for the attacker; the defence is spread over the sites the same way.
            else raise(side,GroundUnitDef.REBEL,f.militia());
        }
        int foot=f.marines()-RaidRules.CREW_PER_WEAPON*f.weapons(), ours=Personnel.part(u.personnel.insurgents,u.personnel.marines,foot);
        raise(side,INSURGENT,ours);
        raise(side,GroundUnitDef.MARINE,foot-ours);
        raise(side,GroundUnitDef.HEAVY,f.weapons());
    }catch(RuntimeException ex){
        LOG.error("Rebels: muster of "+n+" failed at "+getMarket().getId(),ex);
    }
    for(GroundUnit g:new ArrayList<>(side.getUnits()))if(!before.contains(g))fresh.add(g);
    Map<String,Integer> added=new LinkedHashMap<>();
    boolean foreign=false;
    for(GroundUnit g:fresh){
        added.put(g.id,g.getPersonnelCount());
        // The rebel path creates fleetless non-player units. Anything else could reach cargo; refuse the muster.
        if(g.isPlayer()||g.getFleet()!=null||getPlayerData().getUnits().contains(g))foreign=true;
    }
    if(foreign)LOG.error("Rebels: Nex returned a player or fleet unit for a local muster at "+getMarket().getId());
    RaidRules.Force raised=force(fresh);
    int total=fresh.isEmpty()||foreign?0:Muster.enlist(ledger(u,raised),locals,added,n);
    if(total==0){
        for(GroundUnit g:fresh)g.removeUnit(false);
        return 0;
    }
    committed+=total;
    marines+=raised.marines();kitsOut+=raised.weapons()*RaidRules.KITS_PER_WEAPON;
    for(GroundUnit g:fresh){g.setName(Muster.designation(++formations)+(GroundUnitDef.HEAVY.equals(g.getUnitDefId())?" (heavy)":INSURGENT.equals(g.getUnitDefId())?" (Insurgents)":regular(g)?" (marines)":""));roster().put(g.id,g);}
    NeutralGround.start(this);
    NeutralGround.clear(this,fresh);
    return total;
 }

 /**
  * Sets a destination for one local unit. Null when accepted, otherwise the reason as a field report.
  * Mirrors the conditions under which Nex's own AI would move the unit, and refunds a previous order first so
  * re-tasking a column never spends its movement twice.
  */
 String order(GroundUnit unit,IndustryForBattle target){
    if(getOutcome()!=null||reported)return "The fighting is over.";
    if(!commandable())return "Your field commanders are running this battle. You can't give them orders.";
    if(unit==null||!locals.contains(unit.id)||!localSide().getUnits().contains(unit))return "That column is gone.";
    if(target==null||!getIndustries().contains(target))return "That objective is no longer on the map.";
    String name=unit.getName();
    if(unit.getLocation()==null)return name+" is in hiding and can't be reached.";
    if(target==unit.getLocation())return name+" is already fighting there.";
    if(unit.isWithdrawing())return name+" is falling back.";
    if(unit.isReorganizing())return name+" is regrouping after heavy losses.";
    if(unit.isAttackPrevented())return name+" is pinned down.";
    if(unit.getMorale()<GroundBattleAI.MIN_MORALE_TO_REDEPLOY)return name+" is too shaken to advance.";
    IndustryForBattle previous=unit.getDestination();
    if(previous!=null)unit.cancelMove();
    if(localSide().getMovementPointsRemaining()<unit.getDeployCost()){
        if(previous!=null)unit.setDestination(previous);
        return "There aren't enough movement points left to move "+name+" today.";
    }
    unit.setDestination(target);
    return null;
 }

 // ---- Nex paths that must never treat this as a player or conquest battle ----
 @Override public void playerJoinBattle(boolean attacker,boolean repChange){
    if(allowPlayerJoin())super.playerJoinBattle(attacker,repChange);
 }
 // ---- The world's orbital station ----
 // Nexerelin takes the defender for the owner of the world, so in an assault underground it had the government's own
 // station keep the government's fleets away from the fight.
 /** The attacker owns the world's active station: a government assault. */
 boolean stationAttacks(){return !localAttacker()&&super.hasStationFleet();}
 @Override public boolean hasStationFleet(){return localAttacker()&&super.hasStationFleet();}
 @Override public boolean fleetCanSupport(CampaignFleetAPI f,boolean attacker){
    return (attacker||!stationAttacks())&&super.fleetCanSupport(f,attacker);
 }
 @Override public void initPlugins(){
    super.initPlugins();
    addOtherPlugin(new BattleModifiers());
 }
 /** Fortifications the government still holds and can use, the heavier first; null underground or when they have fallen. */
 IndustryForBattle fort(){
    IndustryForBattle found=null;
    for(IndustryForBattle site:getIndustries()){
        String id=site.getIndustry().getId();boolean heavy=Industries.HEAVYBATTERIES.equals(id);
        if((heavy||Industries.GROUNDDEFENSES.equals(id))&&site.heldByAttacker!=localAttacker()&&working(site.getIndustry())&&(found==null||heavy))found=site;
    }
    return found;
 }
 /** Cover for whoever defends: walls on the surface, hidden rooms below. Set again each day, so it falls with its site. */
 void defences(){
    KeySites.apply(this);
    NeutralGround.apply(this);
    if(localAttacker()){
        IndustryForBattle fort=fort();
        getSide(false).getDamageTakenMod().modifyMult("upa_fortified",Muster.fortified(fort==null?0:Industries.HEAVYBATTERIES.equals(fort.getIndustry().getId())?2:1),"Fortified positions");
        return;
    }
    GroundBattleSide side=localSide();
    Underground u=books();IndustryForBattle site=strongholdSite();
    int level=u==null||site!=null&&site.heldByAttacker?0:u.level(Facility.SAFE_HOUSES);
    side.getDamageTakenMod().modifyMult("upa_cover",Muster.cover(level),"Hidden exits");
    side.getMoraleDamTakenMod().modifyMult("upa_local_morale",Muster.CORNERED,"Fighting on home ground");
 }
 @Override public boolean isFleetInRange(CampaignFleetAPI f){
    return f!=null&&(allowPlayerJoin()||!f.isPlayerFleet())&&super.isFleetInRange(f);
 }
 // Fleets may support either side; no invasion may land troops into a battle it cannot settle.
 @Override public Boolean getSideToSupport(FactionAPI faction,boolean fleetOnly){
    if(!fleetOnly&&!allowPlayerJoin())return null;
    return super.getSideToSupport(faction,allowPlayerJoin()?fleetOnly:true);
 }
 @Override public void handleTransfer(){}
 @Override protected void endRebellionIfNeeded(){}

 /**
  * The single end of this battle: Nex's own bookkeeping, then exactly one release of personnel, then at most one
  * settlement. A failure inside Nex must not strand the fighters or leave a battle that never ends.
  */
 @Override public void endBattle(BattleOutcome result){
    if(reported||getOutcome()!=null)return;
    reported=true;
    sweep();
    int survivors=survivors();
    stood=present();
    RaidRules.Force standing=force(localUnits());
    // A rising is not an invasion. Nex raises the market's invasion fail streak on a defender victory (and may then
    // post a conquest mission for the hidden faction) and clears it on an attacker victory. Hide the streak while
    // Nex closes the battle so the increment starts from zero and cannot reach the mission roll, then put the
    // market's real invasion history back exactly as it was.
    MemoryAPI mem=getMarket().getMemoryWithoutUpdate();
    boolean hadStreak=mem.contains(GBConstants.MEMKEY_INVASION_FAIL_STREAK);
    Object streak=hadStreak?mem.get(GBConstants.MEMKEY_INVASION_FAIL_STREAK):null;
    mem.unset(GBConstants.MEMKEY_INVASION_FAIL_STREAK);
    try{
        beforeNativeEnd();
        super.endBattle(result);
    }catch(RuntimeException ex){
        LOG.error("Rebels: Nex could not close the battle at "+getMarket().getId()+" ("+result+")",ex);
        if(!isEnding()&&!isEnded())endAfterDelay();
    }finally{
        afterNativeEnd();
        if(hadStreak)mem.set(GBConstants.MEMKEY_INVASION_FAIL_STREAK,streak);
        else mem.unset(GBConstants.MEMKEY_INVASION_FAIL_STREAK);
    }
    Underground u=books();
    int home=0;
    if(u!=null)home=Muster.close(ledger(u,standing),committed,survivors);
    else if(committed>0)LOG.warn("Rebels: administration "+key+" is gone; "+committed+" fighters cannot report back");
    LOG.info("Rebels: battle "+getMarket().getId()+" ended "+result+" on day "+turnNum+": committed "+committed+", home "+home
        +" (in the field "+(survivors-dispersed)+", dispersed "+dispersed+"), columns lost to rout "+routLost+", to combat "+combatLost);
    reportEnd(result);
 }

 // ---- Native UI: the command panel lives in BattleOrders (presentation lane) ----
 /**
  * Our own intro instead of Nex's: Nex's reads as an invasion ("ground forces of ... are invading") and prints the
  * technical unit-size line. Kept from Nex: both banners, the turn bar and the view selector, so the industry map,
  * log and help pages still work. Join buttons are never drawn here at all.
  */
 @Override public void generateIntro(CustomPanelAPI panel,TooltipMakerAPI info,float width,float pad){
    wing();guard();
    MarketAPI m=getMarket();
    FactionAPI owner=getSide(false).getFaction(), rising=getSide(true).getFaction();
    info.addImages(width,128,pad,pad,rising.getLogo(),owner.getLogo());
    Color hl=Misc.getHighlightColor();
    String name=movement==null||movement.isEmpty()?"The local resistance":Misc.ucFirst(movement);
    String ownerName=owner.getDisplayNameWithArticle();
    String place=m.getName()+(m.getContainingLocation()==null?"":", "+m.getContainingLocation().getNameWithLowercaseType());
    LabelAPI intro=info.addPara(allowPlayerJoin()
        ?getOutcome()==null?"Security forces are attacking the underground network on %s.":"The underground battle on %s is over."
        :getOutcome()==null?"%s has taken up arms against %s on %s. The underground networks are fighting with their own reserve."
        :"%s took up arms against %s on %s. The fighting is over.",pad,hl,allowPlayerJoin()?place:name,ownerName,place);
    intro.setHighlightColors(rising.getBaseUIColor(),owner.getBaseUIColor(),hl);
    if(getOutcome()==null){
        // One side, one choice: Nex drops these too once the player is in.
        if(allowPlayerJoin()&&playerIsAttacker==null&&isPlayerInRange()){
            // Nobody can lead security forces against a network of their own.
            if(books()==null||!books().command())info.addButton("Join security forces",BUTTON_JOIN_ATTACKER,width,24,4);
            info.addButton("Defend the network",BUTTON_JOIN_DEFENDER,width,24,4);
        }
        float barHeight=18, barWidth=240;
        CustomPanelAPI row=panel.createCustomPanel(width,barHeight,null);
        TooltipMakerAPI day=row.createUIElement(100,barHeight,false);
        day.addPara("Day %s",0,hl,String.valueOf(turnNum));
        row.addUIElement(day).inTL(0,0);
        float elapsed=interval.getElapsed(), length=Math.max(.001f,interval.getIntervalDuration());
        TooltipMakerAPI bar=row.createUIElement(barWidth,barHeight,false);
        exerelin.campaign.ui.ProgressBar.addBarLTR(bar,String.format("%.0f hours to the next report",Math.max(0,length-elapsed)*24),
            Alignment.MID,null,barWidth,barHeight,1,1,elapsed/length*100,0,null,Misc.getGrayColor(),Color.black,Misc.getDarkPlayerColor());
        row.addUIElement(bar).rightOfTop(day,0);
        info.addCustom(row,pad);

    }
    FactionAPI fc=getFactionForUIColors();
    Color base=fc.getBaseUIColor(), bg=fc.getDarkUIColor(), bright=fc.getBrightUIColor();
    CustomPanelAPI buttons=panel.createCustomPanel(width,24,null);
    TooltipMakerAPI prev=null;
    String[] ids={"btnViewUnits","btnViewAbilities","btnViewInfo","btnViewLog","btnViewHelp"};
    ViewMode[] modes={ViewMode.UNITS,ViewMode.ABILITIES,ViewMode.INFO,ViewMode.LOG,ViewMode.HELP};
    for(int i=0;i<ids.length;i++)prev=generateViewModeButton(buttons,ids[i],modes[i],base,bg,bright,prev);
    info.addCustom(buttons,3);
    // Nex fills this tab itself once the player has joined; an uprising never has a player roster, so it is filled here.
    if(!allowPlayerJoin()&&viewMode==ViewMode.UNITS&&getOutcome()==null)generateUnitDisplay(info,panel,width,pad);
 }
 /**
  * Nexerelin's page describes an invasion: a winning rising "has conquered" its own world and holds no markets, and a
  * government that clears the tunnels conquers a world it already rules.
  */
 @Override public void generatePostBattleDisplay(CustomPanelAPI outer,TooltipMakerAPI info,float width,float height){
    MarketAPI m=getMarket();
    FactionAPI owner=getSide(!localAttacker()).getFaction();
    Color hl=Misc.getHighlightColor();
    info.addImages(width,128,3,3,getSide(true).getFaction().getLogo(),getSide(false).getFaction().getLogo());
    BattleOutcome o=getOutcome();
    boolean decided=o==BattleOutcome.ATTACKER_VICTORY||o==BattleOutcome.DEFENDER_VICTORY;
    if(decided){
        boolean local=(o==BattleOutcome.ATTACKER_VICTORY)==localAttacker();
        String force=owner.getPersonNamePrefix()+" forces", name=movement==null||movement.isEmpty()?"The local resistance":Misc.ucFirst(movement);
        if(localAttacker()&&local)info.addPara("%s has won the battle for %s. The %s there have surrendered.",10,hl,name,m.getName(),force);
        else if(localAttacker())info.addPara("The %s have put down the uprising on %s.",10,hl,force,m.getName());
        else if(local)info.addPara("%s has held its facilities under %s and driven out the %s.",10,hl,name,m.getName(),force);
        else info.addPara("The %s have cleared the underground facilities on %s.",10,hl,force,m.getName());
    }else info.addPara(o==BattleOutcome.CANCELLED?"The battle on %s was called off.":"The battle on %s is over.",10,hl,m.getName());
    Politics now=Rebels.data().worlds.get(m.getId());
    if(decided&&(now==null||!now.war))info.addPara("%s is now under %s.",10,m.getFaction().getBaseUIColor(),m.getName(),m.getFaction().getDisplayNameWithArticle());
    if(o!=BattleOutcome.CANCELLED&&playerIsAttacker!=null){
        info.addPara("Your surviving troops have returned to your fleet, or to storage here if it was out of range.",10);
        if(getPlayerData().getLoot()!=null)info.showCargo(getPlayerData().getLoot(),10,true,10);
    }
 }
 @Override public void generateUnitDisplay(TooltipMakerAPI info,CustomPanelAPI outer,float width,float pad){
    if(allowPlayerJoin()){super.generateUnitDisplay(info,outer,width,pad);return;}
    if(!unitPanelPlugins.isEmpty()||getOutcome()!=null)return;
    var side=localSide();
    int total=side.getMovementPointsPerTurn().getModifiedInt();
    int available=side.getMovementPointsRemaining();
    info.addPara("Movement points  %s / %s     Deployed  %s     Casualties  %s",pad,Misc.getHighlightColor(),
        ""+available,""+total,""+present(),""+casualties());
    if(commandable()){
        info.addPara("Drag a column to a site or select Move. Unassigned columns follow their field commanders.",4);
        var units=localUnits();
        int across=Math.max(1,(int)((width-12)/(GroundUnit.PANEL_WIDTH+GroundUnit.PADDING_X)));
        int rows=(units.size()+across-1)/across;
        if(rows==0)return;
        var grid=outer.createCustomPanel(width,rows*(GroundUnit.PANEL_HEIGHT+GroundUnit.PADDING_X),null);
        List<CustomPanelAPI> cards=new ArrayList<>();
        for(var unit:units){
            var card=unit.createUnitCard(grid,false);
            NexUtilsGUI.placeElementInRows(grid,card,cards,across,GroundUnit.PADDING_X);
            cards.add(card);
        }
        info.addCustom(grid,6);
    }
 }
 @Override public void generateIndustryDisplay(TooltipMakerAPI info,CustomPanelAPI panel,float width){
    if(getOutcome()!=null||!Global.getSettings().getBoolean("nex_useGroundBattleIndustryMap")){
        super.generateIndustryDisplay(info,panel,width);return;
    }
    float top=info.getHeightSoFar()+10;
    MarketMapDrawer map=AirShow.map(this,panel,width-12);
    map.init();
    info.addCustom(map.getPanel(),10);
    follow(top,info.getHeightSoFar(),panel.getPosition().getHeight());
    for(var plugin:unitPanelPlugins.values())plugin.addListener(map.getPanelPlugin());
 }
 @Override public void generateAbilityDisplay(TooltipMakerAPI info,CustomPanelAPI outer,float width,float pad){
    if(allowPlayerJoin()){super.generateAbilityDisplay(info,outer,width,pad);return;}
    List<AirRun> runs=new ArrayList<>();
    for(AbilityPlugin a:localSide().getAbilities())if(a instanceof AirRun&&a.showIfDisabled(a.getDisabledReason(null)))runs.add((AirRun)a);
    if(hands()&&!runs.isEmpty()){
        info.addSectionHeading("Stronghold aircraft",Alignment.MID,pad);
        CustomPanelAPI row=outer.createCustomPanel(width,AbilityPlugin.PANEL_HEIGHT,null);
        List<CustomPanelAPI> cards=new ArrayList<>();
        int across=Math.max(1,(int)(width/(AbilityPlugin.PANEL_WIDTH+GroundUnit.PADDING_X)));
        for(AirRun run:runs){
            CustomPanelAPI card=run.createAbilityCard(row);
            NexUtilsGUI.placeElementInRows(row,card,cards,across,3);
            cards.add(card);
        }
        info.addCustom(row,6);
    }
    if(airbase()&&guard().broadswords>0){
        int up=guard().alert(getTurnNum()), all=guard().broadswords;
        info.addSectionHeading("Government aircraft",Alignment.MID,pad);
        info.addPara("%s "+guard().name(false)+(all==1?"":"s")+(up<=0?" resting after a flight.":guard().sorties>0?" ready to strafe or to meet our aircraft.":" ready to meet our aircraft.")
            +" Taking the military base grounds them.",6,Misc.getHighlightColor(),""+all);
    }
    info.addSectionHeading("Field support",Alignment.MID,pad);
    info.addPara("Your field commanders handle support. You can't use your fleet's resources here.",6);
    for(AbilityPlugin ability:getSide(true).getAbilities()){
        if(ability instanceof AirRun&&(hands()||!runs.contains(ability)))continue;
        var def=ability.getDef();
        var row=info.beginImageWithText(def.icon==null?"graphics/icons/skills/planetary_ops.png":def.icon,32);
        row.addPara(def.name,Misc.getHighlightColor(),5);
        info.addImageWithText(6);
        info.addTooltipToPrevious(AbilityPlugin.getAbilityTooltip(ability),TooltipMakerAPI.TooltipLocation.BELOW);
    }
 }
 @Override public void buttonPressConfirmed(Object id,IntelUIAPI ui){
    if(allowPlayerJoin()&&getOutcome()==null){
        // A joined player's units, abilities and move buttons are all drawn by Nex, so Nex answers them too.
        boolean join=id==BUTTON_JOIN_ATTACKER||id==BUTTON_JOIN_DEFENDER;
        if(join?playerIsAttacker==null:playerIsAttacker!=null){super.buttonPressConfirmed(id,ui);return;}
    }
    if(BattleOrders.press(this,id,ui))return;
    if(id instanceof AirRun){
        if(hands()&&getOutcome()==null&&ui!=null){saveScrollerPos();ui.showDialog(getMarket().getPrimaryEntity(),new AbilityDialogPlugin((AirRun)id,ui));}
        return;
    }
    if(id instanceof ViewMode)super.buttonPressConfirmed(id,ui);
 }
 /** The hidden resistance faction is bookkeeping, not a power the player should be able to filter intel by. */
 @Override public Set<String> getIntelTags(com.fs.starfarer.api.ui.SectorMapAPI map){
    Set<String> tags=super.getIntelTags(map);
    if(tags!=null){tags.remove(Uprising.RESISTANCE);tags.add("Rebels");}
    return tags;
 }
 /** False when this battle no longer has authority: record replaced or settled, owner changed, native handoff. */
 boolean valid(){
    MarketAPI m=getMarket();
    return front()!=null&&m.getFactionId().equals(getSide(false).getFaction().getId())&&!RebellionIntel.isOngoing(m);
 }
 // Daily, at the start of each Nex turn: drop authority first, then reinforce, resolve and report.
 @Override public void advanceTurn(boolean force){
    if(getOutcome()!=null)return;
    if(!valid()){endBattle(BattleOutcome.OTHER);return;}
    beforeTurn();defences();
    wing();guard();
    // Anything lost between turns (bombardment, abilities) is booked before this turn's count starts.
    int between=sweep();
    if(incoming>0){int wave=incoming;incoming=0;muster(wave);}
    int before=present();
    super.advanceTurn(force);
    if(getOutcome()!=null)return;
    int during=sweep(), scattered=during+between;
    NeutralGround.day(this);
    int held=0;
    if(damagedObjectives==null)damagedObjectives=new HashSet<>();
    for(IndustryForBattle loc:getIndustries()){
        if(loc.heldByAttacker&&!loc.isContested())held++;
        var ind=loc.getIndustry();
        if(ind!=null&&(loc.isContested()||loc.heldByAttacker)&&WarEconomy.active(getMarket(),front())
            &&damagedObjectives.add(ind.getId()))WarEconomy.disrupt(ind);
    }
    // before was counted after the between-turn sweep, so only this turn's scattered fighters leave it alive.
    int dead=Math.max(0,before-present()-during);
    trace(held,dead,scattered);
    reportTurn(held,NeutralGround.counted(this),dead,scattered);
 }

 /** Every turn at debug level, otherwise every TRACE_EVERY turns at info: enough to read a battle, not flood the log. */
 static final int TRACE_EVERY=5;
 private void trace(int held,int dead,int scattered){
    boolean debug=LOG.isDebugEnabled();
    if(!debug&&turnNum%TRACE_EVERY!=0)return;
    String line=String.format("Rebels: battle %s day %d held %d/%d rising %d (morale %.2f) garrison %d units (morale %.2f)"
        +" fell %d scattered %d; columns lost to rout %d, to combat %d; committed %d dispersed %d",
        getMarket().getId(),turnNum,held,getIndustries().size(),present(),morale(true),getSide(false).getUnits().size(),
        morale(false),dead,scattered,routLost,combatLost,committed,dispersed);
    if(debug)LOG.debug(line);else LOG.info(line);
 }
 /** Average morale of our columns (rising) or of the whole garrison; NaN when the side has no units. */
 float morale(boolean rising){
    float sum=0;int n=0;
    for(GroundUnit u:rising?localUnits():getSide(false).getUnits()){sum+=u.getMorale();n++;}
    return n==0?Float.NaN:sum/n;
 }
}
