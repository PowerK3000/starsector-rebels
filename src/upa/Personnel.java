package upa;

/**
 * Headcount books of one underground administration. No engine references, so tests can drive it directly.
 * Invariant after every call: raised == reserve + committed + losses + demobilized, every term non-negative, and
 * 0 <= marines <= reserve.
 * Recruits never come from fleet cargo or official population, and nothing here ever reaches fleet cargo.
 * Owner: administration lane. Method semantics are frozen by INTEGRATION.md; warfare relies on them.
 *
 * Marines. Fleet marines handed to the underground (Ledger.volunteers) are sworn into the reserve like any recruit,
 * and are also counted in marines, the marine-origin part of the reserve; the rest of the reserve is the locally
 * raised militia (militia()). The hidden stores show the two apart. The rule that keeps marines consistent:
 * - Marines are a subset of the reserve, never of the field force or the dead. The conservation identity above is
 *   unchanged; marines is a label on part of the reserve term, not a fifth bucket.
 * - Every reserve outflow (commit, demobilize, lose) takes marines in proportion to their share of the reserve at that
 *   moment, rounded half up (marineShare). Proportional because every outflow draws from one mixed body of
 *   fighters; no outflow singles marines out, and rounding half up never takes more marines than exist nor more
 *   militia than exist (see marineShare).
 * - Marines in the field are counted in fieldMarines, a subset of committed in the same way, because marines fight in
 *   units of their own. Survivors come home as what they were. Saves from before that field load 0:
 *   whoever was in the field then comes home as militia, which is what those books promised.
 * Insurgents. Recruits trained and armed on the world, and Gunmen who joined, are the insurgent part of marines: every
 * rule for trained fighters covers both, and insurgents says how many of them were never real marines. They share one
 * experience, drill (0 to 1), read as the base game's ranks. Saves from before load 0: whoever was trained stays a marine.
 * Old saves load marines as 0 (XStream leaves an absent int at 0): every reserve fighter reads as militia, which is
 * exactly what those books recorded.
 */
final class Personnel {
    int raised, reserve, committed, losses, demobilized;
    /** Marine-origin part of the reserve: fleet marines handed over and not yet committed, lost or stood down. */
    int marines;
    /** Marine part of the field force: marines sent into a battle that has not ended. */
    int fieldMarines;
    /** Insurgents among marines, and among fieldMarines. */
    int insurgents, fieldInsurgents;
    /** Average experience of the insurgents, 0 to 1. */
    float drill;
    /** Gunmen still in training, counted among the insurgents until they finish. Null in older saves. */
    java.util.List<Recruits> training;
    static final class Recruits{
        int months,count;
        Recruits(int count){this.count=count;}
    }
    /** What an Insurgent is worth in a fight against a marine's 1: new, and with every rank earned. A recruit is about .4. */
    static final float GREEN=.6f, PROVEN=.95f;
    static float worth(float drill){return GREEN+(PROVEN-GREEN)*Math.max(0,Math.min(1,drill));}

    boolean balanced(){
        return raised>=0&&reserve>=0&&committed>=0&&losses>=0&&demobilized>=0
            &&raised==reserve+committed+losses+demobilized
            &&marines>=0&&marines<=reserve&&fieldMarines>=0&&fieldMarines<=committed
            &&insurgents>=0&&insurgents<=marines&&fieldInsurgents>=0&&fieldInsurgents<=fieldMarines&&drill>=0&&drill<=1;
    }
    /** The locally raised part of the reserve: everyone in it who did not arrive as a fleet marine. */
    int militia(){return Math.max(0,reserve-Math.max(0,marines));}
    /** New trained personnel enter the reserve. Returns the number accepted. */
    int recruit(int n){
        if(n<=0)return 0;
        raised+=n;reserve+=n;return n;
    }
    /** Fleet marines enter the reserve as recruits and are counted as marines. Returns the number accepted. */
    int enlistMarines(int n){
        int got=recruit(n);
        marines+=got;
        return got;
    }
    /** Fighters who arrive trained but are no marines, with the experience they bring. Returns the number accepted. */
    int enlistInsurgents(int n,float experience){
        int got=recruit(n);
        season(got,experience);
        marines+=got;insurgents+=got;
        return got;
    }
    /** Real marines in the reserve. */
    int regulars(){return Math.max(0,marines-insurgents);}
    /** What the average trained fighter in the reserve is worth, a marine being 1. */
    float skill(){return marines<=0||insurgents<=0?1:1-insurgents/(float)marines*(1-insurgentWorth());}
    /** The average over trained insurgents and Gunmen still in training. */
    float insurgentWorth(){
        int all=insurgents+fieldInsurgents, green=green();
        return all<=0||green<=0?worth(drill):((all-green)*worth(drill)+green*Gunmen.WORTH)/all;
    }
    /** Gunmen still in training, in reserve and in the field together. */
    int green(){
        long n=0;
        if(training!=null)for(Recruits r:training)n+=Math.max(0,r.count);
        return (int)Math.min(n,insurgents+fieldInsurgents);
    }
    /** Those of them in the reserve. */
    int greenReserve(){return part(green(),insurgents+fieldInsurgents,insurgents);}
    int enlistGunmen(int n,float experience){
        int got=enlistInsurgents(n,experience);
        if(got>0){
            if(training==null)training=new java.util.ArrayList<>();
            training.add(new Recruits(got));
        }
        return got;
    }
    /** A month passes. Those who have had enough of them are Insurgents. Returns how many finished. */
    int train(int enough){
        if(training==null)return 0;
        int done=0;
        for(var it=training.iterator();it.hasNext();){
            Recruits r=it.next();
            // The first month end only closes the month they arrived in, so the wait is never short of full months.
            if(++r.months>enough){done+=r.count;it.remove();}
            else if(r.count<=0)it.remove();
        }
        return Math.min(done,insurgents+fieldInsurgents);
    }
    /** Gunmen in training die and go home in the same share as the other insurgents. */
    private void thin(int gone,int before){
        if(training==null||gone<=0||before<=0)return;
        long green=0;
        for(Recruits r:training)green+=Math.max(0,r.count);
        // Rounded down over all of them together: a casualty never takes more Gunmen out of training than people who fell.
        int fallen=(int)(green*Math.min(gone,before)/before);
        for(int i=training.size()-1;i>=0&&fallen>0;i--){
            Recruits r=training.get(i);
            int n=Math.min(fallen,Math.max(0,r.count));
            r.count-=n;fallen-=n;
        }
    }
    /** n newcomers with this experience join the insurgents: the average moves toward theirs. */
    private void season(int n,float experience){
        int all=insurgents+fieldInsurgents;
        if(n>0)drill=Math.max(0,Math.min(1,(drill*all+Math.max(0,Math.min(1,experience))*n)/(all+n)));
    }
    /** Experience gained by some of the insurgents, spread over all of them. ceiling stops training short of what only fighting teaches. */
    void learn(int who,float gain,float ceiling){
        int all=insurgents+fieldInsurgents;
        if(all<=0||who<=0||!(gain>0)||drill>=ceiling)return;
        drill=Math.min(Math.min(1,ceiling),drill+gain*Math.min(who,all)/all);
    }
    /** Trained fighters leave the reserve, insurgents in proportion. Returns how many of them were insurgents. */
    private int dismiss(int n){
        int i=part(insurgents,marines,n);
        marines-=n;insurgents-=i;return i;
    }
    /** Round half up of some x n / all: a part's share when n of all leave together. Never more than some, nor leaves more than fit. */
    static int part(int some,int all,int n){
        return n<=0||all<=0||some<=0?0:(int)((2L*some*n+all)/(2L*all));
    }
    /** All or nothing: moves exactly n from the reserve into a battle, marines in proportion. */
    boolean commit(int n){
        if(n<=0||n>reserve)return false;
        return deploy(n,marineShare(n));
    }
    /** All or nothing: moves exactly n into a battle, marinesSent of them marines. */
    boolean deploy(int n,int marinesSent){
        if(n<=0||n>reserve||marinesSent<0||marinesSent>Math.min(n,marines)||n-marinesSent>militia())return false;
        fieldInsurgents+=dismiss(marinesSent);fieldMarines+=marinesSent;
        reserve-=n;committed+=n;return true;
    }
    /**
     * Exactly reverses a commit(n) made when the reserve held marinesBefore marines, for a caller whose own step after
     * the commit failed. Everyone returns to the reserve with their marine count, nobody is lost.
     */
    void undoCommit(int n,int marinesBefore){
        if(n<=0||n>committed||marinesBefore<0||marinesBefore<marines||marinesBefore>reserve+n)
            throw new IllegalStateException("undoCommit("+n+","+marinesBefore+") does not match the books: reserve "+reserve
                +", committed "+committed+", marines "+marines);
        int back=marinesBefore-marines, ours=part(fieldInsurgents,fieldMarines,back);
        fieldMarines-=back;fieldInsurgents-=ours;insurgents+=ours;
        committed-=n;reserve+=n;marines=marinesBefore;
    }
    /**
     * Closes n committed personnel. Survivors and recovered wounded return to the reserve; the rest are losses.
     * Returns the number returned. Inputs are clamped so the invariant holds even for bad callers. Without a count of
     * its own, the marine part of those who left and of those who returned is taken in proportion.
     */
    int release(int n,int survivors,int recovered){
        n=Math.max(0,Math.min(n,committed));
        int sent=committed<=0?0:(int)((2L*fieldMarines*n+committed)/(2L*committed));
        int back=Math.min(n,Math.max(0,survivors)+Math.max(0,Math.min(n,recovered)));
        return release(n,survivors,recovered,sent,n<=0?0:(int)((2L*sent*back+n)/(2L*n)));
    }
    /** As above, for a battle that knows how many of its people were marines and how many marines came home. */
    int release(int n,int survivors,int recovered,int sent,int marinesBack){
        n=Math.max(0,Math.min(n,committed));
        int back=Math.max(0,Math.min(n,survivors));
        back+=Math.max(0,Math.min(n-back,recovered));
        committed-=n;reserve+=back;losses+=n-back;
        // Whoever stays in the field keeps fieldMarines within committed even if the caller's split is wrong.
        sent=Math.max(fieldMarines-committed,Math.max(0,Math.min(sent,Math.min(n,fieldMarines))));
        int ours=part(fieldInsurgents,fieldMarines,sent);
        fieldMarines-=sent;fieldInsurgents-=ours;
        int trained=Math.max(0,Math.min(marinesBack,Math.min(sent,back))), alive=part(ours,sent,trained);
        thin(ours-alive,insurgents+fieldInsurgents+ours);
        marines+=trained;insurgents+=alive;
        learn(alive,BATTLE,1);
        return back;
    }
    /** Reserve personnel leave service without loss, for example after a reform settlement. Marines in proportion. */
    int demobilize(int n){
        n=Math.max(0,Math.min(n,reserve));
        int before=insurgents+fieldInsurgents;
        thin(dismiss(marineShare(n)),before);
        reserve-=n;demobilized+=n;return n;
    }
    /** Reserve personnel lost outside battle: arrests in a raid, desertion when unpaid. Marines in proportion. */
    int lose(int n){
        n=Math.max(0,Math.min(n,reserve));
        int before=insurgents+fieldInsurgents;
        thin(dismiss(marineShare(n)),before);
        reserve-=n;losses+=n;return n;
    }
    /** Experience a battle, and a raid, give those who come home. */
    static final float BATTLE=.2f, RAID=.05f;
    /** Militia in the reserve finish training and become Insurgents; the headcount does not change. Returns how many. */
    int promote(int n){
        n=Math.max(0,Math.min(n,militia()));
        season(n,0);
        marines+=n;insurgents+=n;return n;
    }
    /**
     * Losses of a raid, where the force that went is known man for man. The one outflow that is not proportional:
     * militia who stayed home for want of arms must not die in place of the marines who went.
     */
    int fall(int militiaLost,int marinesLost){
        int a=Math.max(0,Math.min(militiaLost,militia())), b=Math.max(0,Math.min(marinesLost,Math.min(marines,reserve)));
        int before=insurgents+fieldInsurgents;
        thin(dismiss(b),before);reserve-=a+b;losses+=a+b;return a+b;
    }
    /**
     * Marines among n leaving the reserve (0 <= n <= reserve): round half up of marines x n / reserve, in long
     * arithmetic. With x = marines x n / reserve: x <= marines, so the result never exceeds marines; and the militia
     * taken, n - round(x) = ceil(n x militia / reserve - 1/2), never exceeds the militia. So both parts stay
     * non-negative, and n == reserve takes every marine.
     */
    private int marineShare(int n){
        int m=Math.max(0,Math.min(marines,reserve));
        if(n<=0||m==0||reserve<=0)return 0;
        return (int)((2L*m*n+reserve)/(2L*reserve));
    }
}
