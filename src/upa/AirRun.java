package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.Pair;
import exerelin.campaign.intel.groundbattle.*;
import exerelin.campaign.intel.groundbattle.GBDataManager.AbilityDef;
import exerelin.campaign.intel.groundbattle.plugins.AbilityPlugin;
import java.awt.Color;
import java.util.*;

/**
 * A strafing or bombing run as a Nexerelin battle ability: from a Stronghold for the network, which has both, or from
 * a military building for the government, which only strafes. Only LocalBattle adds it, so it is not in Nexerelin's
 * ability table and ordinary invasions never see it. It needs neither a fleet nor fuel; what limits it is AirWing.
 */
final class AirRun extends AbilityPlugin {
    static final String STRAFE="upa_strafing_run", BOMB="upa_bombing_run";
    /** Our two buttons. Listed in settings.json so the game loads them before a battle asks for one. */
    static final String STRAFE_ICON="graphics/upa/abilities/strafing_run.png", BOMB_ICON="graphics/upa/abilities/bombing_run.png";
    private final boolean bombs;
    private transient AbilityDef def;

    AirRun(GroundBattleSide side,boolean bombs){this.bombs=bombs;init(bombs?BOMB:STRAFE,side);}

    boolean bombs(){return bombs;}
    private LocalBattle battle(){return (LocalBattle)getIntel();}
    private boolean ours(){return side.isAttacker()==battle().localAttacker();}
    private AirWing wing(){return battle().wing(side.isAttacker());}
    private String one(){return wing().name(bombs);}
    private String many(){return one()+"s";}
    private AirWing enemy(){return battle().wing(!side.isAttacker());}
    /** Enemy fighters that would come up to meet a run ordered now. */
    private int foes(){return battle().flying(!side.isAttacker())?enemy().alert(getIntel().getTurnNum()):0;}

    @Override public AbilityDef getDef(){
        if(def==null){
            def=new AbilityDef(id);
            def.name=bombs?"Bombing Run":"Strafing Run";
            String own=ours()?null:wing().picture;
            def.icon=own!=null?own:bombs?BOMB_ICON:STRAFE_ICON;
            def.color=new Color(176,110,214);
            def.order=bombs?51:50;
        }
        return def;
    }
    static Pair<String,Map<String,Object>> no(String id,String why){
        Map<String,Object> params=new HashMap<>();params.put("desc",why);
        return new Pair<>(id,params);
    }
    /** Nexerelin's own reasons are about fleets in orbit and are not asked: these aircraft fly from under the city. */
    @Override public Pair<String,Map<String,Object>> getDisabledReason(PersonAPI user){
        if(!battle().flying(side.isAttacker()))return no("noStronghold",ours()?"Needs a Stronghold":"Needs a military base");
        if(user!=null&&user.isPlayer()&&!battle().hands(side.isAttacker()))return no("notInCommand","Your field commanders decide");
        AirWing w=wing();
        if(w.craft(bombs)<=0)return no("noCraft","No "+many()+" left");
        if(w.sorties<=0)return no("noSorties","No runs left in this battle");
        int days=w.wait(bombs,getIntel().getTurnNum());
        if(days>0)return no("cooldown","Ready in "+days+(days==1?" day":" days"));
        if(getTargetIndustries().isEmpty())return no("noTargets","No enemy troops in reach");
        return null;
    }
    @Override public boolean showIfDisabled(Pair<String,Map<String,Object>> why){return why==null||!"noStronghold".equals(why.one);}
    @Override public boolean targetsIndustry(){return true;}
    @Override public List<IndustryForBattle> getTargetIndustries(){
        return targets(getIntel(),side.isAttacker());
    }
    private List<GroundUnit> enemies(IndustryForBattle site){return enemies(site,side.isAttacker());}
    private float heavies(IndustryForBattle site){return heavies(site,side.isAttacker());}
    /** The chance for each aircraft to be shot down from the ground on a run over this site. */
    float risk(IndustryForBattle site){return risk(getIntel(),side.isAttacker(),site);}

    // ---- What a run meets, in any Nexerelin battle: also used by CarrierRun ----
    static List<IndustryForBattle> targets(GroundBattleIntel battle,boolean attacker){
        List<IndustryForBattle> out=new ArrayList<>();
        for(IndustryForBattle site:battle.getIndustries())if(!enemies(site,attacker).isEmpty())out.add(site);
        return out;
    }
    static List<GroundUnit> enemies(IndustryForBattle site,boolean attacker){
        List<GroundUnit> out=new ArrayList<>();
        for(GroundUnit u:site.getUnits())if(u.isAttacker()!=attacker&&u.getSize()>0)out.add(u);
        return out;
    }
    /** Heavy units still able to shoot, by what is left of them. One that is reorganizing is not at its guns. */
    private static float heavies(IndustryForBattle site,boolean attacker){
        float n=0;
        for(GroundUnit u:enemies(site,attacker))
            if(GroundUnitDef.HEAVY.equals(u.getUnitDefId())&&!u.isReorganizing())n+=u.getNumUnitEquivalents();
        return n;
    }
    /** What the guns of one site add over the target; 0 when it has none, they are knocked out, or they are on this side. */
    private static float cover(IndustryForBattle guns,IndustryForBattle target,boolean attacker){
        if(guns.heldByAttacker==attacker||!LocalBattle.working(guns.getIndustry()))return 0;
        // Read off Nexerelin's own table, so a defensive building another mod adds in the same way counts too.
        // A Planetary Shield carries the same tags and has no guns.
        if(!defenses(guns))return 0;
        return AirRules.cover(batteries(guns),guns==target,guns.isContested());
    }
    static boolean defenses(IndustryForBattle site){
        var tags=site.getPlugin().getDef();
        return tags!=null&&tags.hasTag("noBombard")&&!tags.hasTag("preventBombardmentSuper")&&LocalBattle.working(site.getIndustry());
    }
    static boolean batteries(IndustryForBattle site){
        var tags=site.getPlugin().getDef();
        return tags!=null&&tags.hasTag(GBConstants.TAG_PREVENT_BOMBARDMENT)&&!tags.hasTag("preventBombardmentSuper");
    }
    /** The site whose defenses do most to cover the target, or null. They do not add up. */
    private static IndustryForBattle battery(GroundBattleIntel battle,IndustryForBattle target,boolean attacker){
        IndustryForBattle best=null;float most=0;
        for(IndustryForBattle site:battle.getIndustries()){float c=cover(site,target,attacker);if(c>most){most=c;best=site;}}
        return best;
    }
    static float risk(GroundBattleIntel battle,boolean attacker,IndustryForBattle site){
        IndustryForBattle guns=battery(battle,site,attacker);
        return AirRules.risk(heavies(site,attacker),guns==null?0:cover(guns,site,attacker));
    }
    /** The sites that fire on a run over this one, for the battle map. */
    List<IndustryForBattle> gunners(IndustryForBattle site){
        List<IndustryForBattle> out=new ArrayList<>();
        if(heavies(site)>0)out.add(site);
        IndustryForBattle guns=battery(getIntel(),site,side.isAttacker());
        if(guns!=null&&!out.contains(guns))out.add(guns);
        return out;
    }

    @Override public void activate(InteractionDialogAPI dialog,PersonAPI user){
        if(target==null||getDisabledReason(user)!=null)return;
        IndustryForBattle site=target;
        AirWing w=wing();
        long seed=Misc.genRandomSeed();
        Random r=new Random(seed);
        int flown=w.craft(bombs), day=getIntel().getTurnNum(), foes=foes();
        // Fighters meet the run on the way in; only what gets past them flies on into the ground fire.
        int duel=AirRules.down(flown,AirRules.duel(flown,foes,bombs?AirRules.BOMBER_HIT:AirRules.FIGHTER_HIT),r);
        int foesDown=AirRules.down(foes,AirRules.duel(foes,flown,bombs?AirRules.BOMBER_GUNS:AirRules.FIGHTER_HIT),r);
        int down=duel|AirRules.down(flown,risk(site),r), lost=Integer.bitCount(down);
        float share=AirRules.share(flown,lost);
        var run=new AirWing.Pass(bombs,day,site.getIndustry().getId(),flown,down,seed);
        run.theirs=!ours();run.ship=bombs?null:w.picture;
        run.follow=user!=null&&user.isPlayer();
        if(foes>0){run.foes=foes;run.foesDown=foesDown;run.duel=duel;run.foe=enemy().picture;enemy().meet(day,Integer.bitCount(foesDown));}
        w.fly(run);
        report(site,user,run);
        GroundBattleRoundResolve resolve=new GroundBattleRoundResolve(getIntel());
        for(GroundUnit u:enemies(site)){
            resolve.inflictUnitLosses(u,AirRules.kills(u.getSize(),bombs?AirRules.BOMB_KILLS:AirRules.STRAFE_KILLS,share,r.nextFloat()));
            if(u.getSize()<=0){u.destroyUnit(0);continue;}
            u.modifyMorale(-share*(bombs?AirRules.BOMB_MORALE:AirRules.STRAFE_MORALE));
            // Nexerelin adds a day each time it is asked, and it asks again itself at the end of the turn.
            if(!u.isReorganizing())resolve.checkReorganize(u);
        }
        getIntel().reportAbilityUsed(this,side,user);
        getIntel().reapply();
        target=null;
    }
    private void report(IndustryForBattle site,PersonAPI user,AirWing.Pass run){
        int flown=run.flown, lost=Integer.bitCount(run.down), beaten=Integer.bitCount(run.foesDown);
        String fate=lost==0?flown==1?"It came back.":"All "+flown+" came back."
            :lost==flown?flown==1?"It was shot down.":"All "+flown+" were shot down."
            :lost+" of "+flown+(lost==1?" was":" were")+" shot down.";
        if(run.foes>0)fate+=" "+run.foes+" "+enemy().name(false)+(run.foes==1?"":"s")+" met "+(flown==1?"it":"them")+" on the way in"
            +(beaten==0?".":", and "+beaten+(beaten==1?" was":" were")+" shot down.");
        // A rising has no commander of its own, and Nexerelin's log needs a name.
        PersonAPI leader=user!=null?user:side.getFaction().createRandomPerson();
        logActivation(leader).params.put("extraDesc",fate);
        LocalBattle.LOG.info("Rebels: "+getDef().name+" at "+getIntel().getMarket().getId()+" on "+site.getIndustry().getId()
            +(run.theirs?" by the government":"")+", day "+getIntel().getTurnNum()+(run.foes>0?", met by "+run.foes+" and beat "+beaten+", lost to them "+Integer.bitCount(run.duel):"")+", risk "+Math.round(100*risk(site))+"%, lost "+lost+" of "+flown);
    }

    // ---- Section leaders ----
    private transient IndustryForBattle choice;
    private float consider(){
        choice=null;float best=0, most=0;
        for(IndustryForBattle site:getTargetIndustries()){
            // Aircraft support columns that are fighting; softening a site nobody is attacking is wasted by the time they come.
            if(!site.isContested())continue;
            float risk=risk(site), all=0, shaky=0;
            for(GroundUnit u:enemies(site)){
                float strength=Math.max(0,u.getBaseStrength());
                all+=strength;
                if(!u.isReorganizing()&&u.getMorale()-AirRules.STRAFE_MORALE<GBConstants.REORGANIZE_AT_MORALE)shaky+=strength;
            }
            if(!(all>0))continue;
            float want=AirRules.appeal(bombs,risk,shaky/all,heavies(site),wing().craft(bombs),foes()), value=all*(1-risk);
            if(want>best||want>0&&want==best&&value>most){best=want;most=value;choice=site;}
        }
        return best;
    }
    /**
     * Orders the better of the two runs, if either is worth it. Not left to Nexerelin's own choice of ability: with no
     * fleets overhead it ranks Fire Support first, which then finds no fleet to fire, and the turn's choice is gone.
     */
    static void lead(LocalBattle battle,GroundBattleSide side){
        // A government whose fighters may be needed against bombers keeps them back unless a run would break something.
        AirWing enemy=battle.wing(!side.isAttacker());
        boolean hold=side.isAttacker()!=battle.localAttacker()&&battle.stronghold()&&enemy.sorties>0&&enemy.warthogs>0;
        AirRun best=null;float most=hold?AirRules.HOLD:WORTH;
        for(AbilityPlugin a:side.getAbilities()){
            if(!(a instanceof AirRun run)||run.getDisabledReason(null)!=null)continue;
            float want=run.consider();
            if(want>=most){most=want;best=run;}
        }
        if(best==null)return;
        best.setTarget(best.choice);
        best.activate(null,null);
    }
    /** Nexerelin's own mark for an ability worth using. */
    private static final float WORTH=5;
    @Override public float getAIUsePriority(GroundBattleAI ai){return 0;}

    // ---- Text ----
    @Override public void dialogAddIntro(InteractionDialogAPI dialog){
        var text=dialog.getTextPanel();
        text.addPara(bombs?"The ground crews are loading bombs onto the Warthogs. The pilots only need a target."
            :"The "+many()+" are fuelled and their guns are loaded. The pilots only need a target.");
        TooltipMakerAPI t=text.beginTooltip();
        generateTooltip(t);
        t.addPara("Chance for each "+one()+" to be shot down from the ground:",10);
        t.setBulletedListMode("    ");
        for(IndustryForBattle site:getTargetIndustries()){
            float risk=risk(site);
            t.addPara(Words.literal(site.getName())+": %s",3,risk>=.3f?Misc.getNegativeHighlightColor():Misc.getHighlightColor(),Math.round(100*risk)+"%");
        }
        t.setBulletedListMode(null);
        text.addTooltip();
    }
    @Override public void generateTooltip(TooltipMakerAPI t){
        Color h=Misc.getHighlightColor();
        float full=wing().craft(bombs)/(float)AirRules.FLIGHT;
        t.addPara(bombs?"Old Warthogs with bombs bolted under the wings, sent in low over a single target."
            :"Low passes with machine guns over the enemy's positions. Few troops hold their ground for long.",0);
        if(bombs)t.addPara("Every enemy unit on the target loses about %s of its troops and %s morale.",10,h,
            pct(full*AirRules.BOMB_KILLS),pct(full*AirRules.BOMB_MORALE));
        else t.addPara("Every enemy unit on the target loses %s morale and about %s of its troops.",10,h,
            pct(full*AirRules.STRAFE_MORALE),pct(full*AirRules.STRAFE_KILLS));
        t.addPara("Ground defenses cover the whole planet, and heavy units on the target shoot back. Every aircraft lost weakens the runs that follow.",10);
        AirWing w=wing();
        int foes=foes();
        if(foes>0)t.addPara("%s enemy "+enemy().name(false)+(foes==1?" is":"s are")+" ready to meet this run. Each "+one()+" has about a %s chance of being shot down by "+(foes==1?"it":"them")+".",10,
            Misc.getNegativeHighlightColor(),""+foes,pct(AirRules.duel(w.craft(bombs),foes,bombs?AirRules.BOMBER_HIT:AirRules.FIGHTER_HIT)));
        if(!bombs)t.addPara("Fighters that stay back can meet an enemy run. After any flight they need two days.",10);
        if(ours())t.addPara("%s of %s "+many()+" ready. %s of %s runs left, shared with the "+(bombs?"Broadswords":"Warthogs")+", two days apart.",10,h,
            ""+w.craft(bombs),""+AirRules.FLIGHT,""+Math.max(0,w.sorties),""+w.runs());
        else t.addPara("%s of %s "+many()+" ready. They fly one strafing run in a battle, from the third day.",10,h,
            ""+w.craft(bombs),""+AirRules.FLIGHT);
    }
    static String pct(float x){return Math.round(100*x)+"%";}
}
