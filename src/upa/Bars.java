package upa;
/**
 * Engine-free contract for the two war bars. Control (0 government, 100 opposition) and Damage are stored 0-100 in
 * Politics and shown 1:1 as a percentage; every war rule reads its threshold from here so the bars and the rules
 * cannot drift apart. The values are the internal-unit thresholds the rules already used, so no balance changes.
 */
final class Bars {
    private Bars(){}
    static final float GOVERNMENT_TERMS=40, RISE=50, OPPOSITION_TERMS=60;
    static final float COALITION=60, RECOGNITION=70, DEFECTION=70, SLUMP=30;
    static final int SLUMP_MONTHS=6, TIME_LIMIT=18;
    static final float MOMENTUM_LOW=20, MOMENTUM_HIGH=80; static final int MOMENTUM=6;
    static final float SUCCESSION_LOSS=2, DEFECTION_CHANCE=.4f;
    static final float DAMAGE_STEP=25, FRACTURE=75, RUIN=100, TALKS=50;
    /** A bar value as the whole percentage the player reads; non-finite counts as 0, out-of-range clamps. */
    static int pct(float x){return Math.round(Politics.cap(Politics.fin(x)));}
    /** Points saved on an old 0-oldMax display scale, brought onto the 0-100 bar. 100 (or a bad max) is a no-op. */
    static int rescale(int points,int oldMax){return oldMax<=0||oldMax==100?points:Math.round(points*100f/oldMax);}
    static final String LOYALTY="Loyalty";
    /** Government Loyalty (0-100) shown to the player: the exact 100 - Support complement, clamped and NaN-safe. */
    static int loyalty(float support){return 100-pct(support);}
    static int loyalty(Politics v){return loyalty(v==null?0f:v.support);}
    static String loyaltyPct(float support){return loyalty(support)+"%";}
    static String loyaltyPct(Politics v){return loyalty(v)+"%";}
    static final String LOYALTY_HELP="The share of this world's people loyal to the government. The lower it is, the more people are willing to join the movement. "
        +loyalty(Politics.ORGANIZED)+"% or below: a movement organizes. "
        +loyalty(Politics.UNREST)+"% or below: unrest costs 1 stability. "
        +loyalty(Politics.BOILING)+"% or below for three months: civil war. "
        +"Loyalty is also the share of the garrison that will fight its own people, never less than a third.";
    static final String LOYALTY_ROLE="Loyalty decides how many people are willing to fight. The Depot sets how many the network can keep, the Rallying Point how quickly they join, and the Training Centre how well they fight.";
    static String unrestWarning(){return "Loyalty is "+loyalty(Politics.UNREST)+"% or below. Unrest reduces stability by 1.";}
    static String lowerSeed(int points){return "Open a cell and lower Loyalty by "+points+". Maintenance is 750 credits a month.";}
    static String lowerRange(int min,int max){return "Lower Loyalty by "+min+" to "+max+".";}
}
