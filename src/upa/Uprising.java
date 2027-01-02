package upa;

import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import exerelin.campaign.intel.groundbattle.*;
import java.util.*;
import static upa.Rebels.*;

/**
 * The concrete open-rebellion battle. Started only from the month loop in Rebels.reportEconomyMonthEnd.
 * Its end produces exactly one settlement through Rebels.conclude, or none when authority passed elsewhere.
 * Every number it decides with lives in Muster, so the arithmetic is tested without the game.
 *
 * Owner: warfare lane. Static signatures are called from Rebels.java and are frozen (INTEGRATION.md).
 */
public class Uprising extends LocalBattle {
 /** Hidden non-territorial faction defined in data/world/factions and data/config/exerelinFactionConfig. */
 static final String RESISTANCE="rebels_resistance";
 /** Fallback label when an NPC movement has not yet chosen a name. Generic on purpose: never a hardcoded party. */
 static final String UNNAMED="the local resistance";
 /** Market memory: reserve size the last month a hopeless rising chose to keep building. Expires after 40 days. */
 static final String RESERVE_SEEN="$upa_risingReserveSeen";

 // Opening strength; monthly reinforcements refill the field up to it. Zero in older saves means no refills.
 int strength;
 // Part of the full garrison that stayed in barracks (standDown). Zero in older saves, whose whole garrison fought.
 float barracks;
 // Devastation this battle added to the record, so the settlement can net out the unrest Nex already charged.
 float wrought;
 // Objectives held at the last report, -1 before the first; picks the dispatch heading.
 int lastHeld=-1;
 // True when the battle ended because the field went quiet, so the end report can say "ceasefire".
 boolean ceasefire;
 // Consecutive daily turns with no objective changing hands and nobody falling. Zero in older saves, which only
 // restarts the count.
 int quiet;

 Uprising(MarketAPI m,FactionAPI side,String key,String movement,int epoch){super(m,side,key,movement,epoch);}

 // ---- Called from Rebels.java (CONTRACT) ----
 /** Our battle on this market while it is still being fought, or null. Rebels.target depends on it every month. */
 static Uprising ongoing(MarketAPI m){
    GroundBattleIntel battle=m==null?null:GroundBattleIntel.getOngoing(m);
    return battle instanceof Uprising&&battle.getOutcome()==null?(Uprising)battle:null;
 }
 static boolean engaged(MarketAPI m){
    GroundBattleIntel battle=m==null?null:GroundBattleIntel.getOngoing(m);
    return battle instanceof LocalBattle&&battle.getOutcome()==null;
 }

 /**
  * Month end for an active political war that is not yet on the ground. Returns true if a battle started.
  * Every gate in INTEGRATION.md 2.3 is checked before anything is constructed; the readiness gate is
  * Muster.ready: the war has run a full month and the opposition either controls half the front or the war has
  * dragged on for three months. A tiny reserve can rise if it can field even one native formation.
  */
 static boolean consider(MarketAPI m,Politics v){
    // Nobody starts a battle while delegations are meeting (upa.Talks).
    if(Talks.holding(m))return false;
    if(p!=null&&p.on("groundWar")&&p.on("finalBattle"))return FinalBattle.consider(m,v);
    // With the switch off no warning stands, so switching it back on starts with a fresh one.
    if(v!=null)v.finalWarningTurn=0;
    return launch(m,v);
 }
 static boolean launch(MarketAPI m,Politics v){
    if(m==null||v==null||p==null||!p.on("groundWar")||data()==null)return false;
    if(!target(m)||GroundBattleIntel.getOngoing(m)!=null)return false;
    if(!v.war||v.nativeSide!=null||!v.owner.equals(m.getFactionId()))return false;
    if(objectives(m)==0)return false;
    // Without the military response script Nex's endBattle dereferences a null field.
    if(m.getFaction().getCustomBoolean(Factions.CUSTOM_NO_WAR_SIM))return false;
    FactionAPI side=attacker(m,v);
    if(side==null)return false;
    boolean player=founded()&&data().name.equals(v.cause);
    Underground u=player?Underground.player(m):v.cell==null?null:Underground.get(m.getId(),v.cell);
    if(!Muster.cooled(launched().get(m.getId()),data().turn))return false;
    if(!p.on("finalBattle")&&!Muster.ready(v.control,v.age)&&v.damage<Bars.RUIN&&v.control>0)return false;
    int available=u==null?0:u.available();
    if(available<Muster.SMALLEST){
        // A Reform movement that never fought and holds half the front settles without a column. The platform tag
        // replaced the old civic-against-the-rest comparison when the wings became one Support number.
        if(!v.fought&&"Reform".equals(v.platform)&&v.control>=Bars.RISE){
            v.victor="Ceasefire";
            v.finish("Reform",(int)p.n("truce"));
            Dispatch.close(v);Mobilization.release(m,v);settle(m,v);
        }else{
            data().note(m.getName()+" - The uprising collapsed before it started. There weren't enough armed fighters.");
            conclude(m,v,false);
        }
        return false;
    }

    String name=player?data().name:v.party==null||v.party.isEmpty()?UNNAMED:v.party;
    Uprising b=new Uprising(m,side,u.key(),name,v.epoch);
    GroundUnitDef rebel=GroundUnitDef.getUnitDef(GroundUnitDef.REBEL);
    float perFighter=rebel==null?0:rebel.strength/Math.max(1,rebel.personnel==null?1:rebel.personnel.mult);
    float damageTaken=rebel==null?1:rebel.damageTakenMult;
    float garrison;
    try{
        garrison=GBUtils.estimateTotalDefenderStrength(m,side,true)*Muster.loyal(v);
    }catch(RuntimeException ex){
        LOG.error("Rebels: could not estimate the garrison at "+m.getId()+"; the rising waits",ex);
        return false;
    }
    // Training is fixed at launch: the battle gets it as a side modifier below, and the waiting rule sees it too.
    int drill=u.level(Facility.TRAINING);
    // A movement does not throw its whole reserve at a garrison it cannot dent: it keeps recruiting until politics
    // forces a decision. Only NPC movements decide this way; a player-led rising launches at the readiness gate.
    // It waits only while the reserve is still growing; the last reserve it waited on is kept in market memory for
    // just over a month, so a stalled movement launches and nothing lingers in the save.
    float estimate=Float.NaN;
    try{estimate=Muster.estimate(u.armed().worth(Raids.units(m)),garrison,perFighter,damageTaken,Muster.training(drill));}
    catch(RuntimeException ex){
        // An unknown estimate never holds a rising back (Muster.hopeless).
        LOG.error("Rebels: could not weigh the rising at "+m.getId(),ex);
    }
    MemoryAPI mem=m.getMemoryWithoutUpdate();
    Object seen=mem.get(RESERVE_SEEN);
    if(!p.on("finalBattle")&&!player&&Muster.hopeless(estimate,v.control,v.damage,v.age)
        &&Muster.building(available,seen instanceof Integer?(Integer)seen:null)){
        mem.set(RESERVE_SEEN,available,40);
        LOG.info(String.format("Rebels: rising at %s keeps building: %d fighters against garrison %.0f, estimated R %.3f < %.2f (age %d)",
            m.getId(),available,garrison,estimate,Muster.HOPELESS_R,v.age));
        return false;
    }
    mem.unset(RESERVE_SEEN);

    // Past this point a battle exists. Any failure ends it as CANCELLED: personnel return, nothing settles.
    launched().put(m.getId(),data().turn);
    try{
        b.init();
        b.applyLocal();
        b.train(drill);b.overhead(v);b.defences();
    }catch(RuntimeException ex){
        // Nothing is registered yet: the half-built intel is simply dropped.
        LOG.error("Rebels: the rising at "+m.getId()+" could not be prepared",ex);
        return false;
    }
    try{
        b.start();
    }catch(RuntimeException ex){
        // start may have registered the intel, script or military response before failing; close all of them.
        LOG.error("Rebels: the rising at "+m.getId()+" could not start",ex);
        b.abort();
        return false;
    }
    int guards=v.guardAid+Muster.guards(v.control,garrison);
    int opening;
    try{
        b.standDown(Muster.loyal(v));
        if(guards>=2){
            var unit=b.getSide(false).createUnit(GroundUnitDef.MARINE,m.getFaction(),guards,null);
            unit.setLocation(b.getIndustries().get(0));
        }
        opening=Muster.showdown(available,v.control,v.damage);
    }catch(RuntimeException ex){
        LOG.error("Rebels: the guards at "+m.getId()+" could not be placed",ex);
        b.abort();
        return false;
    }
    int raised;
    try{
        raised=b.muster(opening);
    }catch(RuntimeException ex){
        LOG.error("Rebels: the rising at "+m.getId()+" could not muster",ex);
        raised=0;
    }
    if(raised<=0){
        // The guard unit, if any, ends with the cancelled battle; the aid stays booked for the next attempt.
        b.abort();
        return false;
    }
    // Only the log depends on this, so a failure to measure never stops a rising that is already in the streets.
    try{b.weigh(available,raised,guards,garrison,drill,v);}
    catch(RuntimeException ex){LOG.warn("Rebels: the rising at "+m.getId()+" could not be measured",ex);}
    v.fought=true;
    // Guards under two never take the field (a Nex unit needs two), so a smaller aid stays booked for the next rising.
    if(guards>=2)v.guardAid=0;
    b.strength=raised;b.opened=v.control;
    String msg=m.getName()+" - "+name+" has taken up arms. "+String.format("%,d",raised)+" fighters are in the streets."
        +(b.barracks>0?" About "+Math.round(100*Muster.loyal(v))+"% of the garrison will fight its own people.":"");
    data().note(msg);
    if(player)say(msg);
    return true;
 }

 /**
  * Sends home the part of the garrison that will not fire on its own people (Muster.loyal). The loyal part is formed
  * again by Nexerelin's own method, so it keeps ordinary formation sizes and guards the same sites first.
  */
 private void standDown(float share){
    if(!(share<1))return;
    GroundBattleSide side=getSide(false);
    java.util.Map<String,Integer> loyal=new java.util.LinkedHashMap<>();
    for(GroundUnit unit:new java.util.ArrayList<>(side.getUnits())){
        // Partisans who joined the defence chose to fight; only the garrison itself thins out.
        if(GroundUnitDef.REBEL.equals(unit.getUnitDefId()))continue;
        loyal.merge(unit.getUnitDefId(),unit.getSize(),Integer::sum);
        unit.setLocation(null);side.getUnits().remove(unit);
    }
    for(var e:loyal.entrySet())side.createUnits(e.getKey(),Math.round(e.getValue()*share));
    side.allocateDefenders();
    barracks=(1-Math.min(1,Math.max(0,GBUtils.getGarrisonDamageMemory(getMarket()))))*(1-share);
 }
 /**
  * Nexerelin sets the garrison's damage from the soldiers still in the field, as if everyone else had died. Those who
  * stayed in barracks are alive and return to their posts, under whichever government the battle left.
  */
 @Override void afterNativeEnd(){
    super.afterNativeEnd();
    if(barracks<=0||getOutcome()==BattleOutcome.DESTROYED)return;
    MarketAPI m=getMarket();
    GBUtils.setGarrisonDamageMemory(m,Math.max(0,GBUtils.getGarrisonDamageMemory(m)-barracks));
    barracks=0;
 }

 /**
  * Logs the fighting-value ratio R of the columns just raised, militia, marines and weapons as Nex counts them,
  * against the garrison it generated (attack and effective health, site defence, guards and every bonus included).
  */
 private void weigh(int available,int opening,int guards,float garrison,int drill,Politics v){
    float defAttack=0,defHealth=0,base=0,held=0;
    for(GroundUnit g:getSide(false).getUnits()){
        float a=g.getAttackStrength(), taken=g.getAdjustedDamageTaken(1), str=g.getBaseStrength();
        defAttack+=a;
        if(taken>0&&Float.isFinite(taken))defHealth+=str/taken;
        base+=str;
        IndustryForBattle at=g.getLocation();
        held+=str*(at!=null&&!at.heldByAttacker?at.getPlugin().getStrengthMult():1);
    }
    float attack=0,health=0;
    int regulars=0,weapons=0;
    for(GroundUnit g:localUnits()){
        float taken=g.getAdjustedDamageTaken(1);
        attack+=g.getAttackStrength();
        if(taken>0&&Float.isFinite(taken))health+=g.getBaseStrength()/taken;
        if(!GroundUnitDef.REBEL.equals(g.getUnitDefId()))regulars+=g.getPersonnelCount();
        weapons+=g.getEquipmentCount();
    }
    float perAttack=attack/Math.max(1,opening),perHealth=health/Math.max(1,opening);
    float r=Muster.ratio(opening,perAttack,perHealth,defAttack,defHealth);
    // Only the log depends on the measurement, so an unmeasurable field is reported and the rising goes ahead.
    if(!Float.isFinite(r))LOG.warn(String.format("Rebels: fighting value at %s not measurable (rebel %.3f/%.3f, garrison %.1f/%.1f)",
        getMarket().getId(),perAttack,perHealth,defAttack,defHealth));
    LOG.info(String.format("Rebels: rising at %s launch: garrison estimate G %.0f, defenders attack %.1f health %.1f"
        +" (site defence x%.2f, guards %d), rebel per fighter attack %.3f health %.3f (training %d, x%.2f),"
        +" reserve %d, opening %d (%d marines, %d weapons) at R %.2f, control %.0f, damage %.0f",
        getMarket().getId(),garrison,defAttack,defHealth,base>0?held/base:1f,guards,perAttack,perHealth,drill,Muster.training(drill),
        available,opening,regulars,weapons,r,v.control,v.damage));
 }

 /**
  * Side stats owned solely by this uprising: cover on both sides, the home-ground morale effect on the rising only.
  * Ordinary invasions and the global damage setting stay untouched. Idempotent, so it also brings battles saved
  * with the older symmetric morale modifier onto the current rule.
  */
 void applyLocal(){
    float scale=getUnitSize().damMult;
    for(boolean rising:new boolean[]{true,false}){
        GroundBattleSide force=getSide(rising);
        force.getDamageTakenMod().modifyMult("upa_local_cover",Muster.attrition(scale),"Prepared positions");
        if(rising)force.getMoraleDamTakenMod().modifyMult("upa_local_morale",Muster.shock(true),"Fighting on home ground");
        else force.getMoraleDamTakenMod().unmodifyMult("upa_local_morale");
    }
 }
 /**
  * Training as battle quality: the rising's side deals more damage, x(1 + 0.15 per Training level). Applied
  * once at launch and kept by the battle's own side stats; deliberately not part of applyLocal, which beforeTurn
  * re-runs every day, so battles already in progress (and saved before unified Support) keep their old modifiers.
  */
 /** Won in space first: the network's ships are over the city when the rising starts. Good for the month it was won and the next. */
 void overhead(Politics v){
    if(v.orbitWon>0&&data().turn-(v.orbitWon-1)<=1)getSide(true).getDamageDealtMod().modifyMult("upa_orbit",SpaceRules.ORBIT_EDGE,"Holding the orbit");
 }
 void train(int level){
    float mult=Muster.training(level);
    if(mult>1)getSide(true).getDamageDealtMod().modifyMult("upa_training",mult,"Training");
 }
 /** Battles started before 62240a9 never had local modifiers and keep native rules; later ones follow the current rule. */
 @Override void beforeTurn(){
    if(getSide(true).getDamageTakenMod().getMultBonuses().containsKey("upa_local_cover"))applyLocal();
 }

 /** Ends a battle that could not get going. Safe whether or not it was registered. */
 void abort(){
    if(getOutcome()==null&&!reported)endBattle(BattleOutcome.CANCELLED);
 }

 /** Battle objectives Nex would build for this market: no population, nothing hidden, no stations. */
 static int objectives(MarketAPI m){
    int n=0;
    for(Industry ind:m.getIndustries()){
        if(Industries.POPULATION.equals(ind.getId())||ind.isHidden())continue;
        if(ind.getSpec()!=null&&ind.getSpec().hasTag(Industries.TAG_STATION))continue;
        n++;
    }
    return n;
 }

 /**
  * Month end while engaged: apply arrears when the supplying council's bill went unpaid this month, and call up the
  * next wave from the reserve. Never settles; the battle alone decides the conflict. Field pay is part of the
  * council's one monthly bill (Underground.fighterPay counts committed fighters), so nothing is spent
  * here; Rebels runs Underground.month first in the engaged path, so this month's unpaid marker is already set.
  */
 static void month(MarketAPI m,Politics v){
    if(UndergroundAssault.ongoing(m)!=null){UndergroundAssault.month(m,v);return;}
    Uprising b=ongoing(m);
    if(b==null||b.reported||b.front()!=v)return;
    Underground u=b.books();
    if(u==null)return;
    int present=b.present();
    if(present>0&&data()!=null&&u.unpaidTurn==data().turn){
        v.control=Muster.arrears(v.control);
        Dispatch.field(v,"Fighters unpaid","The networks at "+m.getName()+" could not pay "+String.format("%,d",present)
            +" fighters this month. They are still holding their positions, but discipline is slipping and the"
            +" networks are losing public support.");
        String msg=m.getName()+" - "+b.movement+" cannot pay its fighters.";
        data().note(msg);
        if(u.command())say(msg);
    }
    // Set, not add: one wave per month, sized at month end and raised on the next daily turn.
    b.incoming=Muster.reinforce(u.available(),present,b.strength);
 }

 /**
  * Game load: personnel committed to battles that no longer exist return home exactly once, as survivors.
  * Losses are never invented; anything still accounted for by a live battle stays committed.
  */
 static void reconcileAll(){
    if(data()==null)return;
    Map<String,Integer> field=new HashMap<>();
    for(GroundBattleIntel g:GroundBattleIntel.getOngoing())
        if(g instanceof LocalBattle&&!((LocalBattle)g).reported)field.merge(((LocalBattle)g).key,((LocalBattle)g).committed,Integer::sum);
    for(Underground u:new ArrayList<>(cells().values())){
        int live=field.getOrDefault(u.key(),0);
        int orphan=Muster.orphaned(u.personnel.committed,live);
        if(live>u.personnel.committed)
            LOG.warn("Rebels: "+u.key()+" has "+live+" fighters in battle but only "+u.personnel.committed+" on its books");
        if(orphan<=0)continue;
        int back=Muster.close(ledger(u),orphan,orphan);
        LOG.info("Rebels: "+back+" of "+orphan+" fighters returned to "+u.key()+" from a battle that no longer exists");
    }
 }

 /**
  * Restoration uses the original owner; everything else the hidden resistance faction; null means do not launch.
  * Known effect: Nex's DiplomacyBrain treats every ongoing GroundBattleIntel as an offensive, so a restoration rising
  * blocks a ceasefire between the original owner and the defender while it lasts (at most Muster.MAX_DAYS). That
  * is accepted: the original owner is openly backing an armed rising against the defender.
  */
 static FactionAPI attacker(MarketAPI m,Politics v){
    if(m==null||v==null)return null;
    FactionAPI defender=m.getFaction();
    if(defender==null)return null;
    FactionAPI side=null;
    if(v.origin!=null&&v.origin.equals(v.sponsor)&&"Independence".equals(v.platform)){
        FactionAPI origin=sector().getFaction(v.origin);
        if(origin!=null&&!origin.isPlayerFaction()&&origin.isHostileTo(defender))side=origin;
    }
    if(side==null)side=sector().getFaction(RESISTANCE);
    if(side==null||side.isPlayerFaction()||side.getId().equals(defender.getId()))return null;
    return side;
 }

 // ---- LocalBattle contract ----
 @Override boolean commandable(){
    Underground u=books();
    Politics v=front();
    return u!=null&&u.command()&&founded()&&v!=null&&v.network;
 }

 /** One daily turn: control drifts toward the share of objectives held, bloodshed adds devastation. */
 @Override void reportTurn(int held,int sites,int dead,int scattered){
    Politics v=front();
    if(v==null)return;
    int field=present();
    float before=v.control;
    v.control=Muster.control(v.control,held,sites);
    float prior=v.damage;
    v.damage=Politics.cap(v.damage+Muster.damage(dead,field+dead));
    wrought+=v.damage-prior;
    String why=v.control>before+.01f?"Uprising gains ground":v.control<before-.01f?"Security forces regain ground":"Fighting on the ground";
    if(lastHeld>=0&&held>lastHeld)why="Objectives taken";
    else if(lastHeld>=0&&held<lastHeld)why="Objectives lost";
    // Our own standoff test: the first report always counts as a change, after that only lost ground or blood does.
    quiet=Muster.quiet(quiet,lastHeld<0||held!=lastHeld||dead>0||scattered>0);
    lastHeld=held;
    Dispatch.field(v,why,report(held,sites,dead,scattered,field));
    // Use the objective clock exclusively. Nex movement activity is not a political ceasefire.
    if(Muster.exhausted(turnNum,quiet)){
        ceasefire=true;
        endBattle(BattleOutcome.OTHER);
    }
 }

 String report(int held,int sites,int dead,int scattered,int field){
    String place=getMarket().getName();
    StringBuilder s=new StringBuilder();
    s.append("Day ").append(turnNum).append(" at ").append(place).append(": ").append(movement)
     .append(held==0?" holds none of the ":" holds "+held+" of the ").append(sites).append(sites==1?" key site. ":" key sites. ");
    if(dead>0)s.append(String.format("%,d",dead)).append(dead==1?" fighter fell":" fighters fell").append(" since the last report. ");
    if(scattered>0)s.append("A broken column scattered; ").append(String.format("%,d",scattered))
     .append(scattered==1?" fighter slipped":" fighters slipped").append(" back into the underground. ");
    s.append(String.format("%,d",field)).append(field==1?" remains in the field.":" remain in the field.");
    return s.toString();
 }

 /** The single outcome mapping. A won rising settles through Rebels.conclude; everything else leaves the war standing. */
 @Override void reportEnd(BattleOutcome result){
    MarketAPI m=getMarket();
    Politics v=front();
    Boolean opposition=Muster.settlement(result==null?null:result.name());
    String place=m.getName(), days=turnNum==1?"one day":turnNum+" days";
    if(v!=null&&ceasefire){
        launched().put(m.getId(),data().turn);
        int held=0;
        for(var site:getIndustries())if(site.heldByAttacker&&!site.isContested())held++;
        v.control=Muster.control(v.control,held,NeutralGround.counted(this));
    }
    if(v!=null&&opposition==null&&p.on("finalBattle")){
        launched().put(m.getId(),data().turn);
        v.finalWarningTurn=0;
    }
    // Only a winning attacker ends the war. A government that throws the rising back gains Control, and
    // the movement goes underground again with whoever came home.
    if(opposition!=null&&v!=null&&!FinalBattleRules.ends(opposition,p.on("finalBattle"))){
        launched().put(m.getId(),data().turn);v.finalWarningTurn=0;
        v.damage=Politics.cap(v.damage-Muster.offset(wrought,recentUnrest));
        // The fighting can push Control past the fixed price of a defeat. Settling back up is then the survivors, not the defeat.
        float fought=v.control;v.control=FinalBattleRules.repelled(opened(v),false);
        String news=place+" - Security forces threw back "+movement+" after "+days+" of fighting.";
        data().note(news);
        // No message of our own: the battle's intel entry pops up with the same news.
        Dispatch.field(v,v.control>fought?"The survivors regroup":"Uprising thrown back",news);
        return;
    }
    if(v!=null&&FinalBattleRules.ends(opposition,p.on("finalBattle"))){
        // Nex already charged recent unrest for this fighting; Rebels.settle would charge it again from damage.
        v.damage=Politics.cap(v.damage-Muster.offset(wrought,recentUnrest));
        data().note(place+" - "+(opposition?movement+" has won after "+days+" of fighting."
            :"Security forces have defeated "+movement+" after "+days+" of fighting."));
        // Nexerelin makes half the column that won the world's new garrison (GroundBattleIntel.endBattle).
        v.veterans=opposition?stood/2:0;
        if(!Rebels.conclude(m,v,opposition))
            LOG.warn("Rebels: battle at "+m.getId()+" ended "+result+" but the conflict was already closed");
        // Any other settlement leaves them in the reserve; a later victory must not count them again.
        v.veterans=0;
        return;
    }
    String line;
    if(result==BattleOutcome.CANCELLED)line=movement+" called off the uprising before any fighting started.";
    else if(ceasefire)line="The fighting has died down into an armed ceasefire.";
    else if(result==BattleOutcome.DESTROYED)line="The settlement is gone. The fighting is over.";
    else if(v==null)line="The fighting has ended, and so has the conflict behind it.";
    else line="The fighting has ended without a decision.";
    data().note(place+" - "+line);
 }

 // ---- Intel presentation: an uprising report, not an invasion ----
 @Override protected String getName(){return getSmallDescriptionTitle();}
 @Override public String getSmallDescriptionTitle(){
    String title="Uprising at "+getMarket().getName();
    BattleOutcome o=getOutcome();
    if(o==null)return title;
    return title+" - "+switch(o){
        case ATTACKER_VICTORY -> "Uprising won";
        case DEFENDER_VICTORY -> "Uprising thrown back";
        case CANCELLED -> "Called off";
        default -> ceasefire?"Ceasefire":"Over";
    };
 }
 @Override public String getIcon(){return "graphics/icons/markets/recent_unrest.png";}
}

