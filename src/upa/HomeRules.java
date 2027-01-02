package upa;

/**
 * Rebellion on one of the player's own colonies, seen from the government's side. No engine references: what the
 * colony is like comes in as numbers, what happened goes out as an Event. One Colony is saved per colony.
 *
 * The promise to the player: a colony is never lost without long and visible warning. From the first notice to the
 * loss there are at least {@link #WAR_WAIT} months of unrest and {@link #LOSS_WAIT} months of war, and the last
 * {@link #LOSS_NOTICE} of those follow a final warning.
 */
final class HomeRules {
    private HomeRules(){}

    /** Saved by name: never rename or remove one. */
    enum Stage { CALM, WARNED, UNDERGROUND, WAR }
    enum Event { NONE, WARNED, UNDERGROUND, ON_THE_BRINK, WAR, FINAL_WARNING, SETTLED, GOVERNMENT_WON, CEASEFIRE, LOST }

    static final float NOTICE=25, CELLS=50, BOILING=75, CALMED=15;
    static final int WAR_WAIT=6, HOT_MONTHS=3, LOSS_WAIT=12, LOSS_NOTICE=3, LONGEST_WAR=36, EXHAUSTED=24, TRUCE=12;
    static final float WAR_OPENS=30, LAST_WARNING=75, WARNING_LAPSES=60, TALKS_LIMIT=60;
    /** A bought peace leaves as little anger as a victory, or ending a war early could bring the next one on sooner. */
    static final float SETTLEMENT_SUPPORT=20;
    static final int CONCEDE_WAIT=3, TALK_WAIT=6, CRACK_WAIT=4, ASSAULT_WAIT=1;
    /** A crackdown takes CRACKDOWN points; the anger after it gives back at most RESENTMENT times ANGER of them. */
    static final int RESENTMENT=4, ANGER=2, CRACKDOWN=20;
    /** Stability at which a colony with no shortages is well run: it never rebels, and a war there only fades. */
    static final float WELL_RUN=7, STABLE=5;
    /** Months of autonomy after which the matter is forgotten; revoked sooner, it takes up where it stopped. */
    static final int AUTONOMY_MEMORY=12;
    static final int MARINES_PER_SIZE=100, MARINE_STEP=100, MARINE_PAY=10, CONCEDE_PER_SIZE=10000, TREATY_PER_SIZE=20000;

    /** What a colony is like this month. */
    static final class Causes {
        final float stability; final int shortages, size; final boolean conquered;
        /** Stability without the penalty this system applies itself, so unrest never feeds on its own effect. */
        Causes(float stability,int shortages,boolean conquered,int size){
            this.stability=Politics.fin(stability);this.shortages=Math.max(0,shortages);this.conquered=conquered;this.size=Math.max(1,size);
        }
    }

    static final class Colony {
        String market;
        Stage stage=Stage.CALM;
        float support, control, damage;
        int hot, age, warAge, garrison, concessions, resentment, truce, calmMonths;
        /** Month of the war in which the final warning was given, plus one; 0 = none standing. */
        int lossWarned;
        /** Months (Rebels' month counter) of the last answers, plus one; 0 = never. A hearing and a treaty wait apart. */
        int conceded, talked, treated, cracked, assaulted;
        /** Months the colony has governed itself. */
        int away;
        /** Set when the pay ran out: unpaid marines keep nobody in order. */
        boolean unpaid;
        Colony(String market){this.market=market;}
    }

    static int marinesNeeded(int size){return MARINES_PER_SIZE*Math.max(1,size);}
    static int marinesLimit(int size){return 3*marinesNeeded(size);}
    static int concessionCost(int size){return CONCEDE_PER_SIZE*Math.max(1,size);}
    static int treatyCost(int size){return TREATY_PER_SIZE*Math.max(1,size);}
    /** Each grant buys less than the one before. */
    static float concessionWorth(int granted){return Math.max(6,18-4*Math.max(0,granted));}
    static int penalty(Stage stage){return stage==Stage.WAR?3:stage==Stage.UNDERGROUND?1:0;}

    static float held(Colony r,Causes c){return r.unpaid?0:Math.min(2,r.garrison/(float)marinesNeeded(c.size));}

    static boolean wellRun(Causes c){return c.stability>=WELL_RUN&&c.shortages==0;}

    /** Support gained (or lost, negative) this month from the colony's own condition. */
    static float drift(Colony r,Causes c){
        // Anger counts only in peace: in war it would outweigh the ground an assault wins.
        boolean angry=r.resentment>0&&r.stage!=Stage.WAR;
        float push=Math.max(0,STABLE-c.stability)*3+Math.min(3,c.shortages)+(c.conquered?2:0)+(angry?ANGER:0);
        if(push<=0)return -5;
        // A full garrison is worth more in a stable colony, enough to stop any unrest there from growing.
        float relief=(c.stability>=WELL_RUN?4:c.stability>=STABLE?2:0)+Math.min(1,held(r,c))*(c.stability>=STABLE?4:2);
        float net=push-relief;
        if(wellRun(c))return Math.min(-2,net);
        if(c.stability<STABLE)return net;
        // A stable colony only creeps, and only while something is short.
        return Math.min(c.shortages==0&&!angry?-1:1,net);
    }

    /** Control gained by the rebels this month of war. */
    static float push(Colony r,Causes c){
        float rising=Math.max(0,r.support-40)/5;
        float order=Math.max(-3,Math.min(3,5-c.stability));
        float push=rising+order-held(r,c)*5;
        return wellRun(c)?Math.min(-3,push):push;
    }

    /** One month. The answers the player gave since the last one are already in the record. */
    static Event step(Colony r,Causes c){
        float drift=drift(r,c);
        // Nothing grows during a truce.
        if(r.truce>0){r.truce--;drift=Math.min(0,drift);}
        if(r.resentment>0)r.resentment--;
        r.support=Politics.cap(Politics.fin(r.support)+drift);
        if(++r.calmMonths>=12){r.calmMonths=0;if(r.concessions>0)r.concessions--;}
        if(r.stage==Stage.WAR)return war(r,c);
        if(r.stage!=Stage.CALM)r.age++;
        if(r.support>=BOILING&&r.truce==0)r.hot++;else r.hot=0;
        switch(r.stage){
            case CALM -> {
                if(r.support>=NOTICE){r.stage=Stage.WARNED;r.age=0;return Event.WARNED;}
            }
            case WARNED -> {
                if(r.support<CALMED){r.stage=Stage.CALM;r.age=0;r.hot=0;return Event.SETTLED;}
                if(r.support>=CELLS){r.stage=Stage.UNDERGROUND;return Event.UNDERGROUND;}
            }
            default -> {
                if(r.hot>=HOT_MONTHS&&r.age>=WAR_WAIT&&!wellRun(c)){
                    r.stage=Stage.WAR;r.control=WAR_OPENS;r.damage=0;r.warAge=0;r.lossWarned=0;
                    return Event.WAR;
                }
                if(r.support<CELLS-10){r.stage=Stage.WARNED;return Event.NONE;}
                if(r.hot==1&&!wellRun(c))return Event.ON_THE_BRINK;
            }
        }
        return Event.NONE;
    }

    private static Event war(Colony r,Causes c){
        r.warAge++;r.age++;
        r.damage=Politics.cap(r.damage+4);
        boolean warned=r.lossWarned>0;
        boolean due=warned&&r.warAge>=LOSS_WAIT&&r.warAge-(r.lossWarned-1)>=LOSS_NOTICE;
        r.control=Politics.cap(r.control+push(r,c));
        if(r.control>=100&&due)return Event.LOST;
        r.control=Math.min(99,r.control);
        if(r.control<=0)return end(r,Event.GOVERNMENT_WON,20);
        if(r.warAge>=EXHAUSTED&&r.control<50)return end(r,Event.GOVERNMENT_WON,25);
        if(r.warAge>=LONGEST_WAR&&r.control<LAST_WARNING)return end(r,Event.CEASEFIRE,35);
        if(r.control<WARNING_LAPSES)r.lossWarned=0;
        else if(r.control>=LAST_WARNING&&!warned){r.lossWarned=r.warAge+1;return Event.FINAL_WARNING;}
        return Event.NONE;
    }

    /**
     * Peace lasts to the same month however soon the war ended, a year past the longest a war can run. So ending one
     * early never brings the next one, or the loss, any closer.
     */
    static int truceAfter(Colony r){return TRUCE+Math.max(0,LONGEST_WAR-r.warAge);}

    private static Event end(Colony r,Event how,float support){
        r.stage=support>=NOTICE?Stage.WARNED:Stage.CALM;
        r.truce=truceAfter(r);r.support=support;r.control=r.damage=0;r.hot=r.warAge=r.age=r.lossWarned=0;r.resentment=0;
        return how;
    }

    private static boolean waited(int stamp,int turn,int months){return stamp<=0||turn+1-stamp>=months;}

    // Each answer has a "why not" (null when it may be given) so the screen and the rule can never disagree.

    static String concedeBlocked(Colony r,int turn,float credits,int size){
        if(r.stage==Stage.CALM)return "Nobody is asking for anything.";
        if(!waited(r.conceded,turn,CONCEDE_WAIT))return "The last concessions are still being carried out.";
        if(credits<concessionCost(size))return "You don't have the credits.";
        return null;
    }
    /** The caller has taken {@link #concessionCost} from the player. */
    static void concede(Colony r,int turn){
        r.support=Politics.cap(r.support-concessionWorth(r.concessions));
        r.concessions++;r.conceded=turn+1;r.resentment=0;r.calmMonths=0;
        if(r.stage==Stage.WAR)r.control=Politics.cap(r.control-8);
        else if(r.support<BOILING)r.hot=0;
    }

    static String talkBlocked(Colony r,int turn,float credits,int size){
        if(r.stage==Stage.CALM)return "There is nobody to talk to.";
        boolean war=r.stage==Stage.WAR;
        if(!waited(war?r.treated:r.talked,turn,TALK_WAIT))return "Both sides need time before they will sit down again.";
        if(!war)return null;
        if(r.warAge<2)return "They won't talk while the war is this new.";
        if(r.control>TALKS_LIMIT)return "They think they are winning and refuse to talk.";
        if(credits<treatyCost(size))return "You don't have the credits for a settlement.";
        return null;
    }
    /** In a war this is a treaty, and the caller has taken {@link #treatyCost}; before one it is a hearing and free. */
    static Event talk(Colony r,int turn){
        if(r.stage==Stage.WAR){r.treated=turn+1;return end(r,Event.CEASEFIRE,SETTLEMENT_SUPPORT);}
        r.talked=turn+1;
        r.support=Politics.cap(r.support-8);r.resentment=0;
        if(r.support<BOILING)r.hot=0;
        return Event.NONE;
    }

    /** Marines a crackdown or an assault would cost. Replacements go in at once, so the garrison keeps its strength. */
    static int casualties(Colony r){return (int)Math.ceil(r.garrison*(r.stage==Stage.WAR?.15:.05)-1e-6);}

    /** spare: marines in storage here or aboard a fleet in the system, who can replace the fallen. */
    static String forceBlocked(Colony r,int turn,int size,int spare){
        if(r.stage==Stage.CALM||r.stage==Stage.WARNED&&r.support<NOTICE)return "There is nothing to use force against.";
        boolean war=r.stage==Stage.WAR;
        if(!waited(war?r.assaulted:r.cracked,turn,war?ASSAULT_WAIT:CRACK_WAIT))return war?"The troops are still regrouping.":"The security services are still sorting through the last arrests.";
        int need=war?marinesNeeded(size)/2:marinesNeeded(size);
        if(r.garrison<need)return "Station at least "+need+" marines here first.";
        if(r.unpaid)return "The garrison has not been paid and will not move.";
        if(spare<casualties(r))return "You need "+casualties(r)+" spare marines in storage here or aboard your fleet to replace the fallen.";
        return null;
    }
    /** A crackdown in peace, an assault in war. Returns the casualties, which the caller takes from the spare marines. */
    static int force(Colony r,int turn,int size){
        int lost=casualties(r);
        if(r.stage==Stage.WAR){
            float weight=Math.min(2,r.garrison/(float)marinesNeeded(size));
            r.control=Politics.cap(r.control-15*weight);
            r.damage=Politics.cap(r.damage+8);
            r.assaulted=turn+1;
        }else{
            r.support=Politics.cap(r.support-CRACKDOWN);
            r.cracked=turn+1;
            r.resentment=RESENTMENT;
            if(r.support<BOILING)r.hot=0;
        }
        return lost;
    }
    /** An assault can finish a war between month ends. */
    static Event afterAssault(Colony r){
        return r.stage==Stage.WAR&&r.control<=0?end(r,Event.GOVERNMENT_WON,20):Event.NONE;
    }

    /** Why a record must be dropped, or null while the colony is still the player's to defend. */
    static String gone(boolean exists,boolean playerFaction,boolean decivilized){
        if(!exists)return "The colony no longer exists.";
        if(decivilized)return "The colony has collapsed. There is nothing left to fight over.";
        // Autonomy keeps the faction, so it is not a loss: the matter waits (AUTONOMY_MEMORY).
        if(!playerFaction)return "The colony is no longer yours.";
        return null;
    }
}
