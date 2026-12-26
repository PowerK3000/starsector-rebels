package upa;

import java.util.Map;
import java.util.Set;

/**
 * Engine-free arithmetic of a local uprising: who may be raised, how a daily battle turn moves the political
 * front, when a quiet field becomes a ceasefire and which outcomes settle the conflict. LocalBattle and Uprising
 * make every such decision through these functions, so tests/BattleTrial can check them without the game.
 * No Starsector or Nexerelin type may appear here.
 */
final class Muster {
    private Muster(){}

    /** Nex createAndAllocateRebels creates no unit at all from fewer than two personnel. */
    static final int SMALLEST=2;
    /**
     * Readiness to take the war onto the streets: the political war must have run one full month, and then
     * either the opposition controls at least half the front or the war has dragged on for three months.
     */
    static final int MIN_AGE=1, MATURE_AGE=3;
    static final float CONTROL_TO_RISE=Bars.RISE;
    /** Months between launches at one market, so a failed or called-off rising cannot repeat every month. */
    static final int COOLDOWN=6;
    /** Share of the gap between political control and the battlefield share closed per daily turn. */
    static final float CONTROL_STEP=.2f;
    /** Battle reports never reach 0 or 100: only Rebels.conclude may decide the conflict. */
    static final float CONTROL_MIN=1, CONTROL_MAX=99;
    /** Devastation per daily turn of open fighting, plus bloodshed relative to the forces engaged. */
    static final float WEAR=.25f, BLOOD=15f, TURN_DAMAGE_CAP=2.5f;
    /** Engaged headcount below which casualty ratios are not amplified further. */
    static final int ENGAGED_FLOOR=40;
    /** Rebels.settle adds one point of recent unrest per 25 devastation; Nex charges its own at battle end. */
    static final int DAMAGE_PER_UNREST=25;
    /**
     * Control lost in a month when the supplying council's one monthly bill goes unpaid (Underground.unpaidTurn). Field
     * pay itself is part of that bill (Underground.PER_FIGHTER per committed fighter).
     */
    static final float ARREARS=3;

    /**
     * Fighting-value ratio R = (rising attack x rising effective health) / (defender attack x defender effective
     * health), all measured with Nex's own unit stats at launch (see ratio). It includes held-site defence
     * (1/strengthMult on damage taken), the rebels' 0.6 damage taken, garrison guards and every attack bonus,
     * Training included, so it is the square-law balance of the two forces. Unified Support retired the opening cap
     * at R 1.25: the size of a rising is now set by Support, the Depot and Recruitment before launch, so R is only
     * measured and logged at launch, and it still drives the waiting rule below.
     *
     * An NPC rising whose whole reserve would reach less than this estimated R keeps building instead of launching,
     * unless politics forces the issue (see hopeless). Scratch simulation of Nex's round rules (lane B, 5 fixtures x
     * 50 seeds) shows no rising win at R<=0.6 on any fixture, so a launch this far below parity only burns the
     * reserve. 0.25 is "far below", not "slightly below".
     */
    static final float HOPELESS_R=.25f;
    /** War age in months after which even a hopeless NPC rising launches, so the war reaches a decision on the ground. */
    static final int PATIENCE=12;
    /**
     * Waiting only makes sense while the reserve is actually growing. A hopeless rising waits again only if its
     * reserve grew by at least this share since the last month it waited; once recruitment stalls it launches.
     */
    static final float BUILD_GROWTH=.1f;

    // ---- Fighter pool (unified Support). Engine-free; Rebels sets the two knobs once on load. ----
    /**
     * Nex's baseline garrison strength for a size-1 market at stability 5 with no defensive industries:
     * 0.875 x BASE_GARRISON_SIZE 25. Below size 5 the garrison is militia 1 x 2.5 x 0.4; from size 5 it is militia
     * 0.75 x 2.5 x 0.4 plus marines 0.25 x 1; both come to 0.875 per troop. Doubling per size step matches Nex's
     * getTroopCountForMarketSize. Ground Defenses and bases are left out on purpose: a fortified world is harder.
     */
    static final float GARRISON_BASE=21.875f;
    /** Default willing crowd scale: at 50% Support a fully prepared underground matches an ordinary garrison. */
    static final float FAIR_FIGHT=2f;
    /**
     * Headcount per garrison strength point at parity, scaled by Support/50. One rebel fighter is worth about 0.50
     * garrison strength (0.3 strength / sqrt(0.6 damage taken) x 1.3 at full Training), so 2.0 is a fair fight at
     * 50% Support. Read from upa.json "fairFight"; 1.0 halves every pool.
     */
    static float fairFight=FAIR_FIGHT;
    /** NexConfig.groundBattleGarrisonSizeMult, read once on load, so the pool follows the player's Nex setting. */
    static float nexMult=1f;

    /**
     * Sets both knobs. A non-finite or non-positive value would zero or poison every pool, so it is refused: the
     * knob keeps its default and the call returns false for the caller to log.
     */
    static boolean configure(float fair,float mult){
        boolean ok=true;
        if(Float.isFinite(fair)&&fair>0)fairFight=fair;else{fairFight=FAIR_FIGHT;ok=false;}
        if(Float.isFinite(mult)&&mult>0)nexMult=mult;else{nexMult=1f;ok=false;}
        return ok;
    }

    /** Nex's baseline garrison strength at this size: GARRISON_BASE x 2^(size-1) x mult. 0 for unusable input. */
    static float garrison(int size,float mult){
        if(size<1||!Float.isFinite(mult)||mult<=0)return 0;
        // Starsector sizes stop at 10; the clamp only keeps a corrupt size from overflowing the shift.
        return GARRISON_BASE*(1<<Math.min(size-1,30))*mult;
    }
    static float garrison(int size){return garrison(size,nexMult);}

    /**
     * The willing crowd: how many of this world's people would take up arms, S/50 x fairFight x garrison. Shared by
     * every council on the world. Float on purpose: the pool doubles exactly per size step (willing(S,s+1) ==
     * 2 x willing(S,s)), which rounding would break; callers floor it where they need a headcount.
     * 0 for Support at or below 0 or NaN; Support above 100 counts as 100.
     */
    static float willing(float support,int size,float fair,float mult){
        if(!Float.isFinite(support)||support<=0||!Float.isFinite(fair)||fair<=0)return 0;
        return Math.min(100,support)/50f*fair*garrison(size,mult);
    }
    static float willing(float support,int size){return willing(support,size,fairFight,nexMult);}

    /** The part of a garrison that fights whatever its world thinks: officers, off-world regulars. */
    static final float LOYAL_CORE=1/3f;
    /**
     * Share of the garrison that will fight its own people: the world's Loyalty, never under LOYAL_CORE. Applies to
     * risings, raids by either side and the assault underground, never to an invasion from outside. Real garrisons,
     * with their batteries, bases and stability, stand at two to twelve times the bare formula the pool is sized on
     * (35 worlds measured in game), so without this a rising met about five times its strength and
     * no network ever dared a raid. Unknown Support counts as a fully loyal garrison.
     */
    static float loyal(float support){
        if(!Float.isFinite(support))return 1;
        return Math.max(LOYAL_CORE,1-Politics.cap(support)/100);
    }
    static float loyal(Politics v){return v==null?1:loyal(v.support);}

    /** Political momentum applied to the opening muster: 0.8 at control 0 to 1 at control 50, less for devastation. */
    static float morale(float control,float damage){
        float m=.8f+Politics.cap(Politics.fin(control))*.004f-Politics.cap(Politics.fin(damage))*.002f;
        return Math.max(.5f,Math.min(1,m));
    }
    /**
     * Opening muster, "bring what you have": the whole armed reserve, thinned only by political morale. The fighters
     * morale leaves at home stay in the reserve and feed the monthly reinforcement waves. Never above available,
     * never below SMALLEST, 0 when fewer than SMALLEST are available. The waiting rule (hopeless/building) and the
     * routed-column recovery are separate and unchanged.
     */
    static int showdown(int available,float control,float damage){
        if(available<SMALLEST)return 0;
        return Math.min(available,Math.max(SMALLEST,Math.round(available*morale(control,damage))));
    }

    /**
     * Battle damage per Training level, applied to the rising's side at launch as "upa_training". Training is
     * quality, not a ceiling: the willing crowd and the Depot set how many fight, Training how well. Two levels give
     * x1.30, which is the 1.3 in the fairFight derivation above.
     */
    static final float TRAINING_STEP=.15f;
    /** Damage-dealt multiplier for a rising raised by a council with this Training level; never below 1. */
    static float training(int level){
        return 1+TRAINING_STEP*Math.max(0,level);
    }

    /**
     * Share of the estimated garrison strength the government adds as guards per point of control below 50. Before
     * unified Support the guards were (50-control) x 0.02 x the opening benchmark, and that benchmark was 0.15 x
     * garrison / 0.3 per fighter = half the garrison whenever the garrison term bound it; 0.02 x 0.5 = 0.01, so the
     * government's reinforcement is unchanged wherever it used to scale with the garrison.
     */
    static final float GUARD_SHARE=.01f;
    /** Guards the government adds at launch from the political front alone (aid comes on top). 0 for bad input. */
    static int guards(float control,float garrison){
        if(!Float.isFinite(control)||!Float.isFinite(garrison)||garrison<=0)return 0;
        return Math.max(0,Math.round((50-Politics.cap(control))*GUARD_SHARE*garrison));
    }

    // Nex applies the formation damage multiplier twice per day, once on either side of movement.
    // Local fighting uses at most battalion-scale attrition on both sides (cover): this lengthens battles without
    // favouring either side, because it scales both sides' losses alike.
    static final float LOCAL_ATTRITION=.25f;
    /**
     * Morale damage the rising takes from casualties: fighters on their home streets, among their own people, break
     * less easily than the numbers suggest. Attacker only. The symmetric shock of 62240a9 (x0.0625 effective on both
     * sides) removed the rising's only path to victory against brittle militia, and the flat contested-site and
     * hazard drains fall on the rising alone, so a symmetric value is not neutral. 0.75 was chosen from the
     * simulated matrix (0.7 overshoots the R=1.25 target band, 0.8 sits at its floor).
     */
    static final float HOME_GROUND=.75f;
    static float attrition(float formationDamage){
        if(!Float.isFinite(formationDamage)||formationDamage<=0)return 1;
        return Math.min(1,LOCAL_ATTRITION/formationDamage);
    }
    /** Per level, and the morale damage of a network defending itself, set by live battles with and without them. Not final: Check25 changes them. */
    static float WALLS=.05f, ROOMS=.05f, CORNERED=.9f;
    /** Damage the garrison takes behind its own walls: none, Ground Defenses, Heavy Batteries. */
    static float fortified(int level){return 1-WALLS*Math.max(0,level);}
    /** Damage the network takes in its own rooms: none, Safe Houses, Stronghold. */
    static float cover(int level){return 1-ROOMS*Math.max(0,level);}
    /** Morale damage multiplier for one side: the rising gets HOME_GROUND, the garrison Nex's native value. */
    static float shock(boolean rising){
        return rising?HOME_GROUND:1;
    }

    /** R as defined at HOPELESS_R for n rising personnel; NaN when any input is unusable. */
    static float ratio(int n,float perAttack,float perHealth,float defenderAttack,float defenderHealth){
        if(!usable(perAttack,perHealth,defenderAttack,defenderHealth)||n<0)return Float.NaN;
        return (float)((double)n*n*perAttack*perHealth/((double)defenderAttack*defenderHealth));
    }

    private static boolean usable(float... v){
        for(float x:v)if(!Float.isFinite(x)||x<=0)return false;
        return true;
    }

    /**
     * Pre-launch estimate of R for n fighters from the garrison estimate alone, before any battle exists. It treats
     * the garrison's estimated strength as both its attack and its health. It leaves out the morale and experience
     * attack bonuses the rebels share with the garrison and the held-site defence, which roughly offset; on the
     * simulated fixtures it reads 0.81-0.84 of the exact launch R, so HOPELESS_R=0.25 means an exact R near 0.3.
     */
    static float estimate(int n,float garrison,float perFighter,float damageTakenMult){
        return estimate(n,garrison,perFighter,damageTakenMult,1);
    }
    /**
     * As above, with the rising's damage-dealt multiplier (training()): the waiting rule must see the same Training
     * bonus the battle will apply, or a well-trained movement would wait on a reserve that can already win.
     */
    static float estimate(int n,float garrison,float perFighter,float damageTakenMult,float attackMult){
        if(n<=0)return 0;
        if(!usable(garrison,perFighter,damageTakenMult,attackMult))return Float.NaN;
        return ratio(n,perFighter*attackMult,perFighter/damageTakenMult,garrison,garrison);
    }

    /**
     * True when an NPC rising should keep building instead of launching: its whole reserve is far below parity and
     * politics does not force a decision. Forced: the war is ruinous (damage 100), the government has crushed the
     * opposition politically (control 0), or the war has lasted PATIENCE months. An unknown estimate never blocks.
     */
    static boolean hopeless(float estimate,float control,float damage,int age){
        if(!Float.isFinite(estimate))return false;
        boolean forced=damage>=Bars.RUIN||control<=0||age>=PATIENCE;
        return !forced&&estimate<HOPELESS_R;
    }

    /** True when a reserve last seen at lastSeen (null: never waited) is still building toward a real rising. */
    static boolean building(int available,Integer lastSeen){
        if(lastSeen==null||lastSeen<=0)return true;
        return available>=lastSeen*(1+BUILD_GROWTH);
    }

    /**
     * The personnel books a battle draws on. Underground implements the contract; LocalBattle adapts it and the
     * trials adapt Personnel or Underground directly, so the same enlist/close code runs in both places.
     */
    interface Books {
        int available();
        /** All or nothing. */
        boolean commit(int n);
        /** Closes n committed personnel with the given survivors; returns those who came home. */
        int release(int n,int survivors);
    }

    /** Never more than the administration can actually hand over. */
    static int request(int requested,int available){
        return Math.max(0,Math.min(requested,available));
    }

    /** A muster stands only if Nex created at least the smallest unit and no more than was requested. */
    static boolean viable(int total,int requested){
        return total>=SMALLEST&&total<=requested;
    }

    /**
     * Books one muster. added maps every unit id Nex actually created to its personnel count, so integer division
     * inside Nex can never let a fighter be raised twice or go missing. Returns the personnel deployed and adds the
     * ids to locals, or returns 0 and changes nothing, in which case the caller must remove every added unit.
     */
    static int enlist(Books books,Set<String> locals,Map<String,Integer> added,int requested){
        if(books==null||locals==null||added==null||added.isEmpty())return 0;
        int total=0;
        for(Map.Entry<String,Integer> e:added.entrySet()){
            Integer n=e.getValue();
            // A null id or a negative count means the snapshot is not trustworthy; refuse the whole muster.
            if(e.getKey()==null||n==null||n<0||locals.contains(e.getKey()))return 0;
            total+=n;
        }
        if(!viable(total,requested)||total>books.available()||!books.commit(total))return 0;
        locals.addAll(added.keySet());
        return total;
    }

    /**
     * The single release at the end of a battle. Survivors are clamped to what was committed, so a bad count can
     * never return more fighters than went out. Returns the personnel who came home.
     */
    static int close(Books books,int committed,int survivors){
        if(books==null||committed<=0)return 0;
        return books.release(committed,Math.max(0,Math.min(committed,survivors)));
    }

    /** Monthly reinforcement: refill the field to its opening strength from whatever the reserve can spare. */
    static int reinforce(int available,int present,int strength){
        int gap=Math.max(0,strength-Math.max(0,present));
        int wave=Math.min(Math.max(0,available),gap);
        return wave>=SMALLEST?wave:0;
    }

    /**
     * Personnel an administration still has in the field across its live battles. Used on load: anything committed
     * beyond this belongs to a battle that no longer exists and returns home once, as survivors.
     */
    static int orphaned(int committed,int inBattles){
        return Math.max(0,committed-Math.max(0,inBattles));
    }

    static boolean ready(float control,int age){
        return age>=MIN_AGE&&(control>=CONTROL_TO_RISE||age>=MATURE_AGE);
    }

    /** True when no launch was recorded or the cooldown has run out. */
    static boolean cooled(Integer last,int turn){
        return last==null||turn-last>=COOLDOWN||turn<last;
    }

    /** Moves political control toward the share of objectives the rising holds, strictly inside 0-100. */
    static float control(float current,int held,int sites){
        float now=Float.isFinite(current)?current:50;
        float next=now;
        if(sites>0){
            float share=100f*Math.max(0,Math.min(held,sites))/sites;
            next=now+(share-now)*CONTROL_STEP;
        }
        return Math.max(CONTROL_MIN,Math.min(CONTROL_MAX,next));
    }

    /** Devastation added by one daily turn in which fallen personnel died out of engaged personnel. */
    static float damage(int fallen,int engaged){
        float blood=BLOOD*Math.max(0,fallen)/Math.max(ENGAGED_FLOOR,engaged);
        return WEAR+Math.min(TURN_DAMAGE_CAP,blood);
    }

    /**
     * Nex orders a withdrawal at the start of the turn once the quiet counter reaches its limit, and that
     * withdrawal can never execute for local units. Ending one turn earlier keeps the ceasefire ours.
     */
    static boolean stalemate(int quiet,int limit){
        return quiet>=Math.max(1,limit-1);
    }

    /**
     * Daily turns with no objective changing hands and nobody falling before the field counts as a standoff.
     * Nex's own quiet counter resets whenever any unit merely moves, so a standoff where both AIs write off each
     * other's objectives would never reach it; this count is kept by Rebels from what it observes itself.
     */
    static final int QUIET_DAYS=14;
    /**
     * Hard limit on one rising, in daily turns. While a battle runs the political war does not step, so without a
     * limit a contested but bloodless field could suspend the conflict indefinitely. About three months.
     */
    static final int MAX_DAYS=90;

    /** Next value of the standoff counter: reset by any change on the ground, otherwise one more quiet day. */
    static int quiet(int days,boolean changed){
        return changed?0:Math.max(0,days)+1;
    }

    /** True when the rising must end in an armed ceasefire: a long standoff or the hard limit on its length. */
    static boolean exhausted(int turn,int quietDays){
        return turn>=MAX_DAYS||quietDays>=QUIET_DAYS;
    }

    /**
     * Devastation to remove after Nex charged unrest points of its own for this battle, so the settlement does not
     * charge the same fighting twice. Never more than the battle itself added.
     */
    static float offset(float wrought,int unrest){
        return Math.min(Math.max(0,wrought),DAMAGE_PER_UNREST*(float)Math.max(0,unrest));
    }

    /**
     * Outcome to settlement: TRUE for an opposition victory, FALSE for a government victory, null for every other
     * ending (cancelled, ceasefire, peace, destroyed), which leaves the political war to continue.
     * Takes the Nex BattleOutcome name so this class stays engine-free.
     */
    static Boolean settlement(String outcome){
        if("ATTACKER_VICTORY".equals(outcome))return Boolean.TRUE;
        if("DEFENDER_VICTORY".equals(outcome))return Boolean.FALSE;
        return null;
    }

    /** Control after a month in which the fighters in the field went unpaid; still strictly inside 0-100. */
    static float arrears(float control){
        float now=Float.isFinite(control)?control:50;
        return Math.max(CONTROL_MIN,Math.min(CONTROL_MAX,now-ARREARS));
    }

    /** Derived, not accumulated: bombardment between turns also kills locals. */
    static int casualties(int committed,int present){
        return casualties(committed,present,0);
    }
    /**
     * Conservation identity of a battle: committed == present + casualties + dispersed. Dispersed fighters belong to
     * columns Nex destroyed in a rout with nowhere to fall back; they are not dead and return at the single release.
     */
    static int casualties(int committed,int present,int dispersed){
        return Math.max(0,committed-Math.max(0,present)-Math.max(0,dispersed));
    }

    /** Share of a routed column that slips away, mirroring Nex's own destroyUnit(0.5) recovery for player units. */
    static final float RECOVERY=.5f;
    /**
     * Fighters who come home from a column that vanished while still holding personnel. A column destroyed by combat
     * reaches zero first and returns nobody. Never more than the column held.
     */
    static int recovered(int personnelAtLoss){
        if(personnelAtLoss<=0)return 0;
        return Math.min(personnelAtLoss,(int)(personnelAtLoss*RECOVERY));
    }

    /** Field name of the n-th formation a rising puts into the streets: 1st Column, 2nd Column, ... */
    static String designation(int n){
        int k=Math.max(1,n);
        String suffix=(k%100>=11&&k%100<=13)?"th":switch(k%10){case 1->"st";case 2->"nd";case 3->"rd";default->"th";};
        return k+suffix+" Column";
    }
}
