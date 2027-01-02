package upa;

import java.util.Random;

/** Engine-free numbers for bombing and strafing runs, ground fire and dogfights. Everything tunable about them is here. */
final class AirRules {
    /** Runs a Stronghold can send in one battle, days between two of them, and aircraft of each kind it starts with. */
    static final int SORTIES=3, REST=2, FLIGHT=3;
    /**
     * Strafing runs a government's fighters fly in one battle, and the first day of one. A rising without a Stronghold
     * has nothing to answer them with: three runs from the first day took its chance of winning an even battle from
     * about 50% to 15%, this takes it to 36%. Meeting enemy runs is neither counted nor delayed.
     */
    static int GUARD_SORTIES=1, GUARD_READY=3;
    /** Morale a full run takes, and the part of each unit it kills. Not final, so the live balance check can vary them. */
    static float STRAFE_MORALE=.20f, BOMB_MORALE=.05f, STRAFE_KILLS=.08f, BOMB_KILLS=.25f;
    /** Chance for each aircraft to be shot down: for every full heavy unit on the target, for the defenses' guns over their own site, and the most. */
    static final float PER_HEAVY=.10f, DEFENSES=.25f, BATTERIES=.40f, MOST=.60f;
    /**
     * The defenses reach the whole map. Heavy Batteries are as dangerous over any site as over their own: a full flight
     * loses at least one aircraft to them about four times in five. This is the part of the lighter Ground Defenses'
     * fire that covers other sites, and what is left of either while troops fight around the guns.
     */
    static float REACH=.6f, BUSY=.5f;
    /** Chance in a dogfight, one against one: a fighter hits a fighter, a fighter hits a bomber, a bomber hits back. */
    static float FIGHTER_HIT=.30f, BOMBER_HIT=.35f, BOMBER_GUNS=.10f;
    /** What a government that expects bombers wants from a strafing run before it sends the fighters that could meet them. */
    static final float HOLD=5.6f;
    /** Section leaders will not fly into worse odds than this. */
    static final float DARE=.45f;
    private AirRules(){}

    /** What working defenses add to the odds over a target: their own site or another, fought over or not. */
    static float cover(boolean batteries,boolean here,boolean busy){return (batteries?BATTERIES:DEFENSES)*(here||batteries?1:REACH)*(busy?BUSY:1);}
    /** {@code heavies} counts heavy units by what is left of them: a half-strength unit is .5. */
    static float risk(float heavies,float guns){
        float weapons=Float.isFinite(heavies)?Math.max(0,heavies):0;
        return Math.min(MOST,guns+PER_HEAVY*weapons);
    }
    /** Chance for each of {@code flown} aircraft to be shot down by {@code against} others that hit this often one against one. */
    static float duel(int flown,int against,float hit){return flown<=0||against<=0?0:Math.min(MOST,hit*against/flown);}
    /** Which of the aircraft flown are shot down, as bits: bit 0 is the leader. */
    static int down(int flown,float risk,Random r){
        int mask=0;
        for(int i=0;i<Math.min(FLIGHT,flown);i++)if(r.nextFloat()<risk)mask|=1<<i;
        return mask;
    }
    /** The part of a full run that gets through. An aircraft shot down before it reaches the site delivers nothing. */
    // ---- From the player's own carriers ----
    /** Lowest readiness a carrier launches at, what a run costs it, and what each flight shot down costs it on top. */
    static final float CARRIER_READY=.2f, CARRIER_COST=.05f, CARRIER_LOSS=.03f;
    /** Aircraft that came all the way down from orbit carry less than those flown from under the city. */
    static final float CARRIER_PART=.75f;
    static int wings(int size){return Math.max(3,size);}
    static float carried(int wings,int size){return CARRIER_PART*Math.min(1,Math.max(0,wings)/(float)wings(size));}
    static float share(int flown,int lost){return Math.max(0,Math.min(FLIGHT,flown)-Math.max(0,lost))/(float)FLIGHT;}
    /** Losses of one unit under a run that kills this part of it. The fraction is rolled, so small units are neither safe nor doomed. */
    static int kills(int size,float part,float share,float roll){
        if(size<=0||!(part>0)||!(share>0))return 0;
        float expected=size*part*Math.min(1,share);
        int whole=(int)expected;
        return Math.min(size,whole+(roll<expected-whole?1:0));
    }
    static int wait(int day,int ready){return Math.max(0,ready-day);}
    /**
     * How much section leaders want a run on one site, on Nexerelin's scale where 5 is the least it acts on; 0 means no.
     * Strafing is for troops about to lose their nerve, or to silence heavy weapons before the bombers come.
     */
    static float appeal(boolean bombs,float risk,float shaky,float heavies,float craft,int foes){
        if(risk>DARE||craft<=0)return 0;
        float want=bombs?5.6f:5+1.5f*Math.max(Math.min(1,shaky),Math.min(1,heavies/3));
        // Bombers do badly against fighters. Broadswords go first and clear the way.
        if(bombs)want-=.7f*foes/FLIGHT;
        return want-.5f*(1-craft/FLIGHT);
    }
}
