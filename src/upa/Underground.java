package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import java.util.*;
import static upa.Rebels.*;

/**
 * One clandestine administration for one movement at one market: a parallel set of books attached to an existing
 * market. Never a MarketAPI, never on the public industry list or construction queue, never official population.
 * Persisted in Rebels.State.cells under key(market id, movement id), so it survives Federation.transfer.
 *
 * Layout: static hooks read the engine once and hand plain numbers to advance(), the pure monthly step, so the
 * whole administration can be simulated without Global (tests/UndergroundTrial). Money and supplies move only
 * through Ledger, headcount only through Personnel. Saves load new fields as zero or null because XStream skips
 * field initializers; every such field is read defensively.
 */
public final class Underground {
    /** Movement id of the player's organization. NPC movements use their enduring Politics.cell id. */
    static final String PLAYER="player";

    // ---- Policy constants. Every income below is bounded; nothing else creates money. ----
    /**
     * Base ceiling of the monthly local subscription, the only source that is not debited elsewhere. The ceiling a
     * world actually gets is subscriptionCap(size): this plus SUBSCRIPTION_CAP_STEP per 2^(size-1), so it grows with
     * the willing crowd instead of holding big worlds at about a thousand fighters whatever their Support.
     */
    static final int SUBSCRIPTION_CAP=2400, SUBSCRIPTION_CAP_STEP=120;
    /**
     * Credits per (Support share x stability point) collected by the subscription: SUBSCRIPTION_RATE per market size
     * plus SUBSCRIPTION_STEP per 2^(size-1). The second term follows the willing crowd, which doubles per size step.
     */
    static final float SUBSCRIPTION_RATE=155, SUBSCRIPTION_STEP=30;
    /** From this stability up households give openly; below it fear thins the collection. */
    static final int SUBSCRIPTION_STABILITY=4;
    /**
     * At or below this stability nobody dares to give. Between here and SUBSCRIPTION_STABILITY the collection tapers
     * linearly instead of stopping at a wall: unrest is exactly where an opposition finds quiet backers, and a hard
     * floor left every unaided stability-3 movement with no income and no fighters at all (FirstFront: 0 of 252).
     * At 2 a stability-3 world gives half the full rate, under two fifths of what a stability-4 world raises, and
     * a world at 2 or below still gives nothing, so unrest buys a thin trickle and never a strong movement.
     * The taper now matters only in peace: at war the collection reads WAR_STABILITY instead. FirstFront measures it:
     * before the facilities were merged roughly 30% of unaided stability-3 showdowns could field a column; with the war-time collection
     * and the carry() gate 226 of 230 do, median 208 equipped, 3 collapses.
     */
    static final float SUBSCRIPTION_FEAR=2;
    /** Most of a patron's fund an NPC administration takes in one month. */
    static final int SPONSOR_SHARE=750;
    /** Most one administration sends a sister chapter in one month. */
    static final int TRANSFER_CAP=1000;
    /** Months of running costs an administration tries to hold before it claims no more grants or dues. */
    static final int RESERVE_MONTHS=5;
    /** Organized-movement threshold: one constant, owned by Politics, so the council opens where Rebels organizes. */
    static final float ORGANIZED=Politics.ORGANIZED;

    /**
     * The one monthly bill: credits per enlisted fighter, reserve and field alike, a month. It replaces the
     * old reserve stipend, field pay, rations, the recruit fee and recruit kit. 1, not 2: at 2 the SupportBand ratio
     * median fell to 0.613 and delegated player development slowed to 29 months, past the 24-month pin.
     */
    static final int PER_FIGHTER=1;
    /**
     * In open war the opposition collects in the districts it holds, so the stability fear no longer applies: the
     * subscription is collected as if stability were this. With the real war-lowered stability the SupportBand ratio
     * median was 0.294; at this value it is about 0.8.
     */
    static final int WAR_STABILITY=4;
    /**
     * Share of the households' steady monthly giving a council commits to fighter pay when deciding how many it can
     * carry (carry()); the rest of the bill must come out of a fifth (1/RESERVE_MONTHS) of its fund.
     */
    static final float CARRY=.75f;
    /**
     * Recruitment is speed: the share of the gap between keep() and everyone enlisted that takes the oath each month,
     * base and per Recruitment Office level (10%, 20%, 30%). The ceiling itself is Support (Muster.willing) and the
     * Depot (keep), never the Recruitment Office.
     */
    static final float INTAKE_RATE=.10f, INTAKE_RATE_PER_LEVEL=.10f;
    /**
     * Share of the excess that goes home each month when Support falls below what the world already has enlisted.
     * Committed fighters are never touched: a column in the streets does not dissolve because a poll moved.
     */
    static final float DISHEARTENED=.1f;
    /** Local black-market price of one supply unit in peace and at war. */
    static final int SUPPLY_PRICE=80, WAR_PRICE=120;
    /** Supply units the network can buy quietly per month: base, and per port level; times scale(size). */
    static final int PROCURE_BASE=10, PROCURE_PER_LEVEL=8;
    /** Extra recruits at port level 0, 1, 2: vanilla's own Spaceport and Megaport accessibility bonuses. */
    static final float[] PORT_INTAKE={0,.5f,.8f};
    /** Exposure a month from port traffic at level 0, 1, 2. A full network then needs the Stronghold to stay hidden. */
    static final int[] PORT_HEAT={0,2,3};
    /**
     * Storage: base, and per Underground Depot level; times scale(size). A full store arms every fighter the same Depot
     * could keep on a world with no Loyalty left, and a project's worth over: at 90 with 8 to 24 armed per supply, stores held ten
     * times what anyone could use and supplies never mattered.
     */
    static final int STORAGE_BASE=25, STORAGE_PER_LEVEL=25;
    /** Fighters one supply unit arms, whatever the Depot. */
    static final int ARMED_PER_SUPPLY=6;
    /** Share of battle casualties recovered per Training level (it absorbed the Medical Centre). */
    static final float MEDICAL_SHARE=.2f;
    /** Share of the reserve that drifts away in a month the bills go unpaid. */
    static final float DESERTION=.1f;
    /** Share of the reserve stood down after a reform settlement. */
    static final float DEMOBILIZE=.5f;
    /**
     * Chance in percent that a government crackdown read from Politics finds this network at all, before exposure
     * adds half a point per point. A crackdown targets the opposition at large; an operative's tip-off (raid(),
     * other movements only) always lands.
     */
    static final int CRACKDOWN_FIND=25;
    /** Exposure added when the world changes hands and the new regime audits it. */
    static final int TRANSFER_EXPOSURE=15;

    /**
     * Default build order of autonomous councils. Each occurrence raises the target level by one, and a new facility
     * is passed over while there is no site for it (next()). So a small world ends with the first three kinds, a middle
     * one with four and a big one with all five. The Depot first (keep and arms, and the members that open sites), then
     * Recruitment; putting Recruitment first, or both Depot levels first, measured worse. With sites, Training third held
     * independence where Safe Houses third lost about a tenth of it (SupportBand).
     */
    static final Facility[] PLAN={
        Facility.DEPOT,Facility.RECRUITMENT,Facility.TRAINING,Facility.DEPOT,Facility.SAFE_HOUSES,
        Facility.PORT,Facility.RECRUITMENT,Facility.TRAINING,Facility.SAFE_HOUSES,Facility.PORT};

    static final String FROZEN="The world has just changed hands and the network is in hiding. It can't take orders until the end of the month.";
    static final String FOREIGN="This network doesn't take orders from you.";

    /**
     * One market's monthly subscriber budget, shared by every council there. Councils run in registry order and the
     * player's council is usually opened first, so a plain first-come pool let the player's larger appetite starve
     * the local party. Each council can instead be given a share in proportion to its support; a share is held back
     * from everyone else until its owner has drawn, and whatever an owner leaves unused flows to later councils.
     */
    static final class Donors {
        int remaining;
        /** Shares still held back for councils that have not drawn this month, by Underground.key(). */
        private final Map<String,Integer> held=new HashMap<>();
        /** A world of unknown size: the base ceiling. */
        Donors(float gross){this(gross,0);}
        /** Twelve percent of the market's gross, never above the subscription ceiling for its size. */
        Donors(float gross,int size){
            float g=Float.isFinite(gross)?gross:0;
            remaining=Math.max(0,Math.min(subscriptionCap(size),(int)Math.min(Integer.MAX_VALUE,g*.12f)));
        }
        /** Splits the pool by weight. Non-positive or non-finite weights get no share but may still use leftovers. */
        void share(Map<String,Float> weights){
            held.clear();
            if(weights==null||weights.isEmpty())return;
            double total=0;
            for(Float w:weights.values())if(w!=null&&Float.isFinite(w)&&w>0)total+=w;
            if(total<=0)return;
            for(Map.Entry<String,Float> e:weights.entrySet()){
                Float w=e.getValue();
                if(e.getKey()==null||w==null||!Float.isFinite(w)||w<=0)continue;
                // Floor so the shares never sum past the pool.
                int part=(int)Math.floor(remaining*(w/total));
                if(part>0)held.put(e.getKey(),part);
            }
        }
        private int heldForOthers(String who){
            int n=0;
            for(Map.Entry<String,Integer> e:held.entrySet())if(!e.getKey().equals(who))n+=e.getValue();
            return n;
        }
        /** What the named council could draw right now: the pool less the shares held for everyone else. Reads only. */
        int open(String who){return Math.max(0,remaining-heldForOthers(who));}
        /** Draw by an anonymous caller: never touches a share held for a named council. */
        int draw(int request){return draw(null,request);}
        /** Draws up to request for the named council, releasing its own held share first. */
        int draw(String who,int request){
            if(who!=null)held.remove(who);
            int open=Math.max(0,remaining-heldForOthers(who));
            int n=Math.max(0,Math.min(open,request));
            remaining-=n;
            return n;
        }
    }
    transient Donors donors;
    final String market, movement;
    // Balances. Written only by Ledger.
    int credits, supplies, kits;
    /** Crates of small arms waiting for recruits. Zero in older saves. */
    int rifles;
    /** Kits with the crews in the field; the weapons that survive come back to kits. */
    int fieldKits;
    final Personnel personnel=new Personnel();
    // Facility levels by Facility.name(); a map so appending constants never breaks a save.
    final Map<String,Integer> levels=new LinkedHashMap<>();
    Facility work;
    /** Most facility sites this network has ever had open. Zero in older saves, which keep a site for all they built. */
    int sites;
    /**
     * Members (reserve and field) it takes to hold one, two... five sites, the way a colony's industry limit grows with
     * its population. Upgrades need no site. An array so that the balance trial can try other numbers.
     */
    static final int[] SITE_MEMBERS={0,40,100,400,1000};
    int remaining, exposure, last=-1, net;
    boolean automatic=true;
    /** The player has been told that taking control means an agent to hand it back. Not saved. */
    transient boolean warned;
    String report="";

    // ---- Administration-lane state. All tolerate zero or null after load. ----
    /** Ledger running totals and posting counts (Ledger owns the keys). */
    Map<String,Long> books;
    /** Recent ledger postings, newest first (Ledger owns it). */
    List<String> journal;
    /** Month of the last government response against this administration; one per month. */
    int raidTurn=-1;
    /** What the current project cost and how long it was scheduled for, for an honest refund. */
    int paidCredits, paidSupplies, total;
    /** Politics.month of the last government response read, so a stale response never strikes twice. */
    int seen;
    /** Politics.epoch+1 of the last settlement whose aftermath was applied. */
    int reformed;
    /** Balance at the close of the previous month, for the month-on-month change shown as net. */
    int closing;
    /** Recruits sworn in during the last month, and market size at the last month end. */
    int intake, size;
    /** Set on a change of ownership; blocks player funding and orders until the next month end reconciles it. */
    boolean frozen;
    /**
     * Retired with the Communications Centre: sister chapters now share automatically. Kept so saves that
     * carry it still load; nothing reads or writes it.
     */
    boolean linked;
    /** A settlement note carried into the next month report, which would otherwise replace it. */
    String notice;
    /**
     * Turn of the last month whose bill went unpaid. Uprising.month reads it (after this council's month has run)
     * to apply arrears to the battlefield. Old saves load 0, which no live turn equals.
     */
    int unpaidTurn=-1;
    /**
     * This month's steady household giving, the subscription limited by what the shared pool leaves this council;
     * set at the top of the collection step and read by carry(). Transient: recomputed every month, never saved.
     */
    transient int steady;

    // ---- Raids. Written only while the "raids" switch is on. ----
    /** Month of the government raid before raidTurn, plus one; 0 = none, which old saves load. */
    int raidBefore;
    /** Month of this network's last own raid, plus one; 0 = none, which old saves load. One raid a month each. */
    int struck;
    /** Days each raided facility stays shut, by Facility.name(). Null until the first raid, and in old saves. */
    Map<String,Integer> shut;
    /** Days of the current month each facility is shut for (RaidBooks.age). */
    transient Map<String,Integer> stopped;
    /**
     * How the government raids this network; set by Raids.arm while the switch is on. Null is the switch being off, and
     * then every rule below is the older one. It may yield null: no raid can be made now.
     */
    transient java.util.function.Supplier<RaidBooks.Site> government;
    /** Monthly cover and quiet purchases pirate activity adds, and exposure the world's military bases add. */
    transient int sheltered, smuggled, hunted;
    /** News of a raid this month, until Raids.report posts it. */
    transient RaidBooks.News dispatch;

    Underground(String market,String movement){
        if(market==null||movement==null)throw new IllegalArgumentException("Underground needs a market and a movement id");
        this.market=market;this.movement=movement;
    }

    // ---- Registry (CONTRACT) ----
    static String key(String market,String movement){return market+"|"+movement;}
    String key(){return key(market,movement);}
    static Underground byKey(String key){return key==null?null:cells().get(key);}
    static Underground get(String market,String movement){return market==null||movement==null?null:byKey(key(market,movement));}
    /** Existing administration or a new empty one. Only the administration lane decides when to open one. */
    static Underground open(MarketAPI m,String movement){
        if(m==null||movement==null)throw new IllegalArgumentException("Cannot open an administration without a market and movement");
        String k=key(m.getId(),movement);
        Underground u=cells().get(k);
        if(u==null){u=new Underground(m.getId(),movement);cells().put(k,u);}
        return u;
    }
    static List<Underground> at(MarketAPI m){
        List<Underground> out=new ArrayList<>();
        if(m==null)return out;
        for(Underground u:cells().values())if(u.market.equals(m.getId()))out.add(u);
        return out;
    }
    static Underground player(MarketAPI m){return m==null?null:get(m.getId(),PLAYER);}
    // Read-only views for the port dialog, which lives outside this package.
    public static Underground playerAt(MarketAPI m){return player(m);}
    public int fundCredits(){return credits;}
    public int fundSupplies(){return supplies;}
    public int freeStorage(){return Ledger.room(this);}
    public boolean isAutomatic(){return automatic;}
    /** The enduring movement id for an NPC party at a market, or null before it is organized. */
    static String movementOf(Politics v){return v==null?null:v.cell;}
    /** True for the player's own organization: only then may the player issue orders or allocate funds. */
    boolean command(){return PLAYER.equals(movement);}
    /** NPC councils always run themselves; the player's follows its delegation flag. */
    boolean autonomous(){return !command()||automatic;}
    /**
     * The administration that leads this world's uprising and receives patron aid: the player's when the war was
     * declared in the organization's name, otherwise the local party's. Null before either exists.
     */
    static Underground leading(MarketAPI m,Politics v){
        if(m==null||v==null)return null;
        State s=data();
        if(s!=null&&founded()&&s.name.equals(v.cause))return player(m);
        return get(m.getId(),movementOf(v));
    }

    // ---- Hooks called from Rebels.java (CONTRACT) ----
    /**
     * Month end, once per eligible market, after Politics.step and sync (or in the engaged-battle path).
     * Opens administrations that have become eligible and runs each one once for this turn.
     */
    static void month(MarketAPI m,Politics v,int turn){
        if(m==null||v==null||data()==null)return;
        try{
            standDown(m,v);
            String cell=movementOf(v);
            float world=Politics.cap(Politics.fin(v.support));
            int size=m.getSize();
            if(founded()&&v.network&&get(m.getId(),PLAYER)==null)prepare(open(m,PLAYER),v);
            if(v.party!=null&&cell!=null&&(world>=ORGANIZED||v.war)&&get(m.getId(),cell)==null)prepare(open(m,cell),v);
            Random rng=data().rng;
            List<Underground> here=at(m);
            for(Underground u:here)Raids.arm(u);
            Donors households=new Donors(m.getGrossIncome(),size);
            // Split the households before anyone collects, so registry order cannot starve a council; it only decides
            // who may use a share another left unused. Every council of this world's opposition draws on the same
            // Support, so the shares come out equal.
            Map<String,Float> backing=new HashMap<>();
            List<Underground> recruiting=new ArrayList<>();
            for(Underground u:here){
                if(u.last>=turn)continue;
                float s=support(u,v,cell);
                backing.put(u.key(),s);
                // A suspended player chapter keeps its books but swears in nobody until it is paid up again.
                if(s>0&&(!u.command()||v.network))recruiting.add(u);
            }
            households.share(backing);
            // One crowd per world: Support sets how many would fight, and every council's enlisted come out of it.
            float willing=Muster.willing(world,size);
            int enlisted=enlisted(here);
            int excess=excess(willing,enlisted);
            Map<String,Integer> rooms=rooms(here,recruiting,willing);
            for(Underground u:here){
                if(u.last>=turn)continue;
                boolean own=u.command()||u.movement.equals(cell);
                float support=support(u,v,cell);
                int repression=0;
                // Politics.step does not run while a battle is engaged, so the same response may still be on the
                // record next month. Reading it once per political month keeps one discovery to one response.
                if(u.seen!=v.month){u.seen=v.month;repression=v.repression();}
                if(own)settlement(u,v,turn,rng);
                if(paused(u,v))continue;
                // After aftermath, which replaces the carried notice, so both notes reach the month report.
                u.disheartened(excess,enlisted);
                u.donors=households;
                try{u.advance(turn,support,size,m.getStabilityValue(),v.war,repression,rng,rooms.getOrDefault(u.key(),0));}
                finally{u.donors=null;}
                Raids.report(m,v,u);
            }
            for(Underground u:here)if(!paused(u,v))u.share();
        }catch(RuntimeException ex){
            // Logged loudly and contained: one bad administration must not abort the whole month-end loop.
            Global.getLogger(Underground.class).error("Rebels: underground month failed at "+m.getId()+" turn "+turn,ex);
        }
    }
    /**
     * A movement that has won goes home, so it cannot rise against the government it put in power. Its council closes
     * and any later unrest has to find new people. The player's own network keeps its fund, stores and facilities.
     * Waits while anyone is still in the field.
     */
    static void standDown(MarketAPI m,Politics v){
        if(!v.prevailed||v.war)return;
        List<Underground> leaving=new ArrayList<>();
        for(Underground u:at(m))if(u.command()?led(v):u.movement.equals(v.cell))leaving.add(u);
        for(Underground u:leaving)if(u.personnel.committed>0)return;
        int home=0;
        for(Underground u:leaving){
            u.reformed=v.epoch+1;
            home+=u.goHome();
            if(u.command())continue;
            Ledger.releaseOnCollapse(u,null);
            cells().remove(u.key());
        }
        String name=led(v)?data().name:v.party;
        // The winners are still remembered: they can fall out later (Split).
        v.champion=v.leader;
        v.prevailed=false;v.party=v.cell=v.leader=v.portrait=v.platform=v.previous=null;
        if(name!=null)data().note(m.getName()+" - "+name+" has stood down."+(home>0?" "+Words.count(home,"fighter has","fighters have")+" gone home.":""));
    }
    /** Everyone in the reserve leaves with nothing owed. Returns how many. */
    int goHome(){
        if(work!=null)abandon();
        int home=personnel.demobilize(personnel.reserve);
        exposure=Math.max(0,exposure)/2;
        notice="The war is won and the fighters have gone home.";
        return home;
    }
    static final String PAUSED="This is a sleeper cell. It takes no orders until you wake it, in the bar or with an agent's Establish Local Presence.";
    /** The player's network without a cell waits: no income, pay, building, recruits, raids or searches until a new one opens. */
    static boolean paused(Underground u,Politics v){return u!=null&&u.command()&&v!=null&&!v.network;}
    static boolean paused(Underground u){return u!=null&&paused(u,data().worlds.get(u.market));}
    /** Settle existing chapters even when the political month is held by the new-game grace period. */
    static void settlement(List<Underground> here,Politics v,int turn,Random rng){
        if(v==null||v.war||v.truce<=0||v.result==null||v.result.isEmpty())return;
        String cell=movementOf(v);
        for(Underground u:here)if(u.last<turn&&(u.command()||u.movement.equals(cell))){
            Raids.arm(u);
            settlement(u,v,turn,rng);
        }
    }
    private static void settlement(Underground u,Politics v,int turn,Random rng){
        if(!v.war&&v.truce>0&&v.result!=null&&!v.result.isEmpty()&&u.reformed!=v.epoch+1){
            u.reformed=v.epoch+1;
            boolean settled=v.undergroundDefeat&&u.key().equals(v.defeatedNetwork)&&v.result.startsWith("Government");
            if(!settled)u.aftermath(turn,v.result,rng);
        }
    }
    /**
     * Support a council draws on: the world's one number for the player's chapter and for the local party alike, and
     * none for a council of some other movement (one left behind by a change of owner), which recruits nobody here.
     */
    private static float support(Underground u,Politics v,String cell){
        if(u.command()||u.movement.equals(cell))return Politics.cap(Politics.fin(v.support));
        return 0;
    }

    // ---- Shared crowd (engine-free, so tests drive the same split the month hook uses) ----
    /** Everyone enlisted by every council on one world. Long arithmetic, clamped, so no sum can wrap. */
    static int enlisted(Collection<Underground> world){
        long n=0;
        if(world!=null)for(Underground u:world)if(u!=null)n+=u.enlisted();
        return (int)Math.min(Integer.MAX_VALUE,n);
    }
    /** Fighters enlisted beyond the willing crowd, after a Support drop or fleet deliveries. */
    static int excess(float willing,int enlisted){
        return Math.max(0,enlisted-crowd(willing));
    }
    /** The willing crowd as a headcount: floored, never negative, 0 for NaN. */
    static int crowd(float willing){
        return Float.isFinite(willing)&&willing>0?(int)Math.min(Integer.MAX_VALUE,Math.floor(willing)):0;
    }
    /**
     * This month's room per recruiting council: the free crowd (willing minus everyone enlisted on the world, foreign
     * councils included) split equally. The remainder of the division goes one fighter each to the first councils, so
     * the shares add up to the free crowd exactly and no recruiting council can take another's share. Councils not in
     * recruiting get no entry, which advance() reads as no room.
     */
    static Map<String,Integer> rooms(Collection<Underground> world,Collection<Underground> recruiting,float willing){
        Map<String,Integer> out=new LinkedHashMap<>();
        if(recruiting==null||recruiting.isEmpty())return out;
        int free=Math.max(0,crowd(willing)-enlisted(world));
        int n=recruiting.size(), share=free/n, extra=free%n;
        for(Underground u:recruiting){
            if(u==null)continue;
            out.put(u.key(),share+(extra>0?1:0));
            if(extra>0)extra--;
        }
        return out;
    }
    /**
     * Support fell below what the world has enlisted: this council's part of the excess, in proportion to its reserve,
     * goes home (demobilized, not lost). DISHEARTENED of it a month, at least one fighter while any excess remains so
     * a small excess still drains instead of sticking at a rounding zero; never more than the excess. Committed
     * fighters are never touched. Returns those who left.
     */
    int disheartened(int excess,int worldEnlisted){
        int reserve=Math.max(0,personnel.reserve);
        if(excess<=0||worldEnlisted<=0||reserve<=0)return 0;
        long part=ceilShare((double)reserve*Math.min(excess,worldEnlisted)/worldEnlisted,DISHEARTENED);
        int gone=personnel.demobilize((int)Math.min(Math.min(excess,reserve),Math.max(1,part)));
        if(gone>0){
            String line=(gone==1?"One supporter":String.format("%,d supporters",gone))+" gave up and went home.";
            notice=notice==null||notice.isEmpty()?line:notice+" "+line;
        }
        return gone;
    }
    /** A newly opened administration starts after any settlement already on the record, not inside it. */
    private static void prepare(Underground u,Politics v){
        if(u.last<0&&u.reformed==0)u.reformed=v.war?0:v.epoch+1;
    }
    /** Ownership changed and Federation.transfer replaced the record. Called once per transfer. */
    static void transferred(MarketAPI m,Politics old,Politics fresh){
        if(m==null||data()==null)return;
        for(Underground u:at(m)){
            u.frozen=true;
            u.exposure=Math.min(100,Math.max(0,u.exposure)+TRANSFER_EXPOSURE);
            // The new record inherits the old result; that settlement was already handled or never ours.
            if(fresh!=null){u.reformed=fresh.epoch+1;u.seen=fresh.month;}
            u.report="The world has changed hands, and the network is in hiding until it knows more about the new government.";
        }
    }
    /**
     * The player's own counter-insurgency operation on this world, handed to the security services. In Nex only
     * player agents run CounterInsurgency, so this is never a government response: it reaches every other
     * movement's administration here and never the player's own, whose government raids come from Politics
     * responses and audits in month(). One response per administration per month. Returns the networks hit.
     */
    static int raid(MarketAPI m,String cause){
        if(m==null||data()==null)return 0;
        // The operation lands during the current month; it is that month's response, closed at the next month end.
        int period=data().turn+1, hit=0;
        for(Underground u:at(m)){
            if(u.command())continue;
            Raids.arm(u);
            if(u.sweep(period,cause==null?"informant":cause,1f,data().rng))hit++;
            if(u.dispatch!=null)Raids.report(m,record(m),u);
        }
        return hit;
    }

    // ---- Personnel for warfare (CONTRACT) ----
    /** Who can be armed and sent into battle right now: weapon crews, then the marines and militia supplies can arm. */
    RaidRules.Force armed(){return RaidBooks.force(this);}
    /** The headcount of armed(). */
    int available(){return armed().people();}
    /** All or nothing. Sends exactly n of the armed into battle, each kind in proportion. */
    boolean commit(int n){
        if(n<=0||n>available())return false;
        RaidRules.Force f=armed().trim(n);
        return f.people()==n&&deploy(f);
    }
    /** All or nothing. Moves this force into battle and books the supplies and weapons that go with it. */
    boolean deploy(RaidRules.Force f){
        RaidRules.Force ready=armed();
        int foot=f.marines()-RaidRules.CREW_PER_WEAPON*f.weapons();
        if(f.people()<=0||f.militia()<0||f.weapons()<0||foot<0||f.militia()>personnel.militia()||f.marines()>personnel.marines
            ||f.weapons()>ready.weapons()||f.supplies(armedPerSupply())>supplies)return false;
        if(!personnel.deploy(f.people(),f.marines()))return false;
        if(!Ledger.spendSupplies(this,Ledger.Use.MOBILIZATION,f.supplies(armedPerSupply()),f.people()+" fighters armed"))
            throw new IllegalStateException("Ledger refused checked mobilization supplies for "+key());
        int out=f.weapons()*RaidRules.KITS_PER_WEAPON;
        Ledger.issue(this,out);
        fieldKits+=out;
        return true;
    }
    /** Closes n committed personnel with the given survivors, marines and weapons in proportion. Returns those returned. */
    int release(int n,int survivors){
        int field=personnel.committed, closed=Math.max(0,Math.min(n,field));
        if(closed==0)return 0;
        int alive=Math.max(0,Math.min(closed,survivors));
        int sent=(int)((2L*personnel.fieldMarines*closed+field)/(2L*field));
        int out=closed==field?fieldKits:(int)((long)fieldKits*closed/field);
        return release(closed,alive,sent,(int)((2L*sent*alive+closed)/(2L*closed)),out,(int)((long)out*alive/closed)/RaidRules.KITS_PER_WEAPON);
    }
    /**
     * As above, for a battle that knows who came home: sent of the n were marines, of whom marinesHome survived, and
     * weaponsHome of the weapons that went out as the kits in out. Applies medical recovery to both kinds alike.
     */
    int release(int n,int survivors,int sent,int marinesHome,int out,int weaponsHome){
        int closed=Math.max(0,Math.min(n,personnel.committed));
        int alive=Math.max(0,Math.min(closed,survivors));
        int recovered=(int)((closed-alive)*medicalShare());
        int marinesDown=Math.max(0,sent-marinesHome);
        int back=personnel.release(closed,alive,recovered,sent,marinesHome+(int)(marinesDown*medicalShare()));
        out=personnel.committed==0?fieldKits:Math.max(0,Math.min(out,fieldKits));
        fieldKits-=out;
        int home=Math.max(0,Math.min(weaponsHome,out/RaidRules.KITS_PER_WEAPON));
        if(home>0)Ledger.equip(this,Ledger.Source.FIELD,home,"Brought home");
        return back;
    }
    int armedPerSupply(){return ARMED_PER_SUPPLY;}
    int mobilization(int n){int per=armedPerSupply();return n<=0?0:(n+per-1)/per;}
    float medicalShare(){return Math.max(0,Math.min(1,MEDICAL_SHARE*level(Facility.TRAINING)));}

    // ---- Read model for presentation (CONTRACT) ----
    int level(Facility f){Integer n=f==null?null:levels.get(f.name());return n==null?0:n;}
    /** Facility levels built, over the live facilities (0..10). */
    int built(){int n=0;for(Facility f:Facility.BUILT)n+=level(f);return n;}
    /**
     * How many of the live facilities stand at level 1 or more: the "Facilities: built / 5" counter on the underground
     * screen. Distinct facilities, not levels (built() counts levels), since there are no slots and one of each.
     */
    /** Sites open now. A site once opened stays open, so losses in battle never close a building. */
    int sites(){
        int open=0;
        for(int need:SITE_MEMBERS)if(enlisted()>=need)open++;
        return sites=Math.max(Math.max(sites,open),Math.min(Facility.BUILT.length,sitesUsed()));
    }
    /** Sites taken: every facility built, and a new one under construction. */
    int sitesUsed(){int n=0;for(Facility f:Facility.BUILT)if(level(f)>0||work==f)n++;return n;}
    /** An upgrade stands where the facility already is; a new facility needs a free site. */
    boolean hasSite(Facility f){return level(f)>0||work==f||sitesUsed()<sites();}
    /** Members at which the next site opens, or 0 when all of them are open. */
    int nextSiteAt(){int n=sites();return n<SITE_MEMBERS.length?SITE_MEMBERS[n]:0;}
    String noSite(){
        int at=nextSiteAt();
        return "The network has no free site. "+(at>0?"It opens another at "+String.format("%,d",at)+" members, or a facility can be shut down to free one.":"Shut a facility down to free one.");
    }
    /**
     * Takes a facility down, freeing its site, and returns that share of what its levels cost to the fund and the depot.
     * Null when done, otherwise the refusal.
     */
    String demolish(Facility f,float share){
        if(!command())return FOREIGN;
        if(frozen)return FROZEN;
        if(f==null||level(f)<=0)return "Nothing of that kind is built.";
        if(work==f)return "Cancel the work on the "+f.title+" first.";
        sites();
        int lv=level(f), steps=lv*(lv+1)/2;
        share=Float.isFinite(share)?Math.max(0,Math.min(1,share)):0;
        levels.remove(f.name());
        if(shut!=null)shut.remove(f.name());
        Ledger.depositCredits(this,Ledger.Source.REFUND,(int)(f.credits*steps*share),"Shut down: "+f.title);
        // As with an abandoned site, what the depot can't hide is lost.
        Ledger.depositSupplies(this,Ledger.Source.REFUND,(int)(f.supplies*steps*share),"Shut down: "+f.title);
        return null;
    }
    int facilitiesBuilt(){int n=0;for(Facility f:Facility.BUILT)if(level(f)>0)n++;return n;}
    /**
     * The one scale rule for people and their gear: 2^max(0, size-3), from the last month end's market size (0 before
     * the first month counts as small). Everything that counts fighters or what they eat and carry scales with it,
     * because the willing crowd doubles per size step; facility prices and upkeep stay fixed.
     */
    static int scale(int size){return 1<<Math.max(0,Math.min(size-3,20));}
    int storage(){return storage(level(Facility.DEPOT));}
    private int storage(int depot){
        long n=(long)(STORAGE_BASE+STORAGE_PER_LEVEL*depot)*scale(size);
        return (int)Math.min(Integer.MAX_VALUE,n);
    }
    /** How many returned supplies the stores can take once that facility is gone. Null when none is being shut. */
    int fits(int units,Facility gone){
        int room=storage(gone==Facility.DEPOT?0:level(Facility.DEPOT))-supplies;
        return Math.max(0,Math.min(units,room));
    }
    /**
     * The one monthly bill, in credits only: fighter pay plus facility upkeep. It replaces reserve pay, field pay,
     * rations, the recruit fee and recruit kit, which were separate items once.
     */
    int upkeep(){return (int)Math.min(Integer.MAX_VALUE,(long)fighterPay()+facilityUpkeep());}
    /** PER_FIGHTER credits for every enlisted fighter, in the reserve or in the field. */
    int fighterPay(){return (int)Math.min(Integer.MAX_VALUE,(long)PER_FIGHTER*enlisted());}
    /** Upkeep of the built facilities: each facility's upkeep times its level. Retired facilities cost nothing. */
    int facilityUpkeep(){
        long n=0;for(Facility f:Facility.BUILT)n+=(long)f.upkeep*Math.max(0,level(f));
        return (int)Math.min(Integer.MAX_VALUE,n);
    }
    /**
     * How many fighters this council can carry on its bill: floor((CARRY x steady + credits / RESERVE_MONTHS -
     * facility upkeep) / PER_FIGHTER), never negative. In plain words, it recruits while its bill stays within three
     * quarters of what households give plus a fifth of its fund. Credits from patrons, trade or hand-overs count
     * through the fund term. Replaces the old credits >= budget() and shrinking-fund gates.
     */
    int carry(){
        double c=(CARRY*Math.max(0,steady)+Math.max(0,credits)/(double)RESERVE_MONTHS-facilityUpkeep())/PER_FIGHTER;
        return (int)Math.max(0,Math.min(Integer.MAX_VALUE,Math.floor(c)));
    }
    int cost(Facility f){return f.credits*(1+level(f));}
    int goods(Facility f){return f.supplies*(1+level(f));}
    int months(Facility f){return f.months+level(f);}
    /** What cancelling the current project would return: the unbuilt share of what was paid, never more. */
    int refund(){
        if(work==null||total<=0||paidCredits<=0)return 0;
        return (int)((long)paidCredits*Math.max(0,Math.min(total,remaining))/total);
    }
    int refundSupplies(){
        if(work==null||total<=0||paidSupplies<=0)return 0;
        return (int)((long)paidSupplies*Math.max(0,Math.min(total,remaining))/total);
    }
    String report(){return report==null?"":report;}
    int procurement(){
        long n=(long)(PROCURE_BASE+(int)(PROCURE_PER_LEVEL*level(Facility.PORT)*open(Facility.PORT)))*scale(size);
        return (int)Math.min(Integer.MAX_VALUE,n);
    }
    /** What can be bought this month: the network's own channels plus what pirates bring in. */
    private int quota(){return (int)Math.min(Integer.MAX_VALUE,(long)procurement()+smuggled);}
    /** The part of this month a facility is working: 1 unless a raid shut it. */
    float open(Facility f){
        Integer days=stopped==null?null:stopped.get(f.name());
        return days==null?1:1-days/(float)RaidBooks.MONTH;
    }
    /**
     * The same as the player should read it today. The books only count whole months, at month end; the calendar
     * keeps moving in between.
     */
    int shutLeft(Facility f){
        int days=shutDays(f);
        return days<=0?0:Math.max(1,days-Math.min(RaidBooks.MONTH,Global.getSector().getClock().getDay()-1));
    }
    /** Days a raided facility still has to stay shut; 0 when it is working. */
    int shutDays(Facility f){Integer n=shut==null?null:shut.get(f.name());return n==null?0:Math.max(0,n);}
    private int port(){return Math.max(0,Math.min(Facility.PORT.max,level(Facility.PORT)));}
    /** Share of the gap that takes the oath each month: the Rallying Point's rate, raised by what a port brings in. */
    float intakeRate(){
        return (INTAKE_RATE+INTAKE_RATE_PER_LEVEL*Math.max(0,level(Facility.RECRUITMENT))*open(Facility.RECRUITMENT))
            *(1+PORT_INTAKE[port()]*open(Facility.PORT));
    }
    /**
     * Recruits this council would swear in this month before money and kit: ceil(gap x intakeRate()), where the gap
     * is keep() minus everyone it has enlisted, limited by its room in the shared crowd.
     */
    int pace(int size,float support,int room){
        long gap=Math.min(Math.max(0,room),Math.max(0L,(long)keep(size,support)-enlisted()));
        return gap<=0?0:(int)Math.min(gap,ceilShare(gap,intakeRate()));
    }
    /**
     * ceil(n x share) for a share written as a float constant. 0.1f is 0.1000000015 in binary, so a plain ceil turns
     * exactly 10% of 10 into 2; the share is read to four decimals first, which every policy rate here is.
     */
    static long ceilShare(double n,float share){
        if(!(n>0)||!Float.isFinite(share)||share<=0)return 0;
        return (long)Math.ceil(n*(Math.round(share*1e4)/1e4)-1e-9);
    }
    /** Everyone this council has sworn in and not lost: the reserve plus fighters committed to a battle. */
    int enlisted(){return Math.max(0,personnel.reserve)+Math.max(0,personnel.committed);}
    /**
     * How many of the willing crowd this council can feed and arm: a third per Depot step (none, 1, 2 levels give
     * 1/3, 2/3, all). Recruitment stops here; a reserve above it after a Support drop or a fleet delivery is kept.
     */
    int keep(int size,float support){
        // Clamped to three thirds so a corrupt Depot level can never keep more than the whole crowd.
        float k=Muster.willing(support,size)*Math.min(3,1+Math.max(0,level(Facility.DEPOT)))/3f;
        return (int)Math.min(Integer.MAX_VALUE,Math.floor(k));
    }

    // ---- Actions for presentation (CONTRACT). Null means accepted; otherwise an in-universe refusal. ----
    String start(Facility f){
        if(!command())return FOREIGN;
        if(frozen)return FROZEN;
        return begin(f);
    }
    String cancel(){
        if(!command())return FOREIGN;
        if(frozen)return FROZEN;
        return abandon();
    }
    void delegate(boolean auto){
        // Only the player's council takes this order; NPC councils always run themselves.
        if(command())automatic=auto;
    }
    String allocate(int amount){return Ledger.allocate(this,amount);}
    /** Hands supplies from the player's fleet to this administration when in range. Cargo is debited first. */
    String deliver(int units){
        if(!command())return FOREIGN;
        if(frozen)return FROZEN;
        if(units<=0)return "Nothing to send.";
        MarketAPI m=sector().getEconomy().getMarket(market);
        if(m==null||m.getPrimaryEntity()==null)return "The world cannot be reached.";
        if(!Recovery.near(m.getPrimaryEntity()))return "Our couriers need the fleet close to "+m.getName()+".";
        int room=Ledger.room(this);
        if(room<=0)return "The depot is full.";
        CargoAPI cargo=Sanctuary.cargo();
        int held=(int)Math.floor(cargo.getSupplies());
        int n=Math.min(units,Math.min(room,held));
        if(n<=0)return "The fleet carries no supplies to hand over.";
        cargo.removeSupplies(n);
        int got=Ledger.depositSupplies(this,Ledger.Source.FLEET_CARGO,n,"Handed over by your fleet");
        // Storage was checked above, so this only returns units if something changed in between.
        if(got<n)cargo.addSupplies(n-got);
        return null;
    }

    // ---- Funding decisions used by Council, Logistics and Routes ----
    /**
     * Credits this administration aims to hold: running costs ahead plus the next project. An idle autonomous
     * council saves for its own next site; a direct council, or any council with work under way, saves for the
     * dearest legal order.
     */
    int budget(){
        long b=(long)RESERVE_MONTHS*upkeep();
        if(autonomous()&&work==null){
            Facility f=next();
            if(f!=null)b+=cost(f)+(long)RESERVE_MONTHS*f.upkeep;
        }else{
            // Two cases share this branch. A direct council must be able to save for any legal order, otherwise a
            // new chapter's collection limit never reaches the cheapest build. A council of either kind that is
            // building keeps saving through construction for the site's coming upkeep and the dearest next order.
            // That second case is load-bearing for delegated councils: restricting it to direct councils slowed
            // delegated development from a median of 23 to 38 months. It also means a building council keeps more
            // of the Compact dues and, for NPC parties, of the patron fund (still capped by SPONSOR_SHARE); see
            // UndergroundTrial.funding().
            if(work!=null)b+=(long)RESERVE_MONTHS*work.upkeep;
            long project=0;
            for(Facility f:Facility.BUILT){
                if(level(f)>=f.max||!hasSite(f))continue;
                project=Math.max(project,cost(f)+(long)RESERVE_MONTHS*f.upkeep);
            }
            b+=project;
        }
        return (int)Math.min(Integer.MAX_VALUE,b);
    }
    /** Credits short of budget. */
    int want(){return Math.max(0,budget()-credits);}
    /**
     * Credits the council can put to use this month: its budget and a month's quiet purchases. Recruits cost nothing
     * at the oath any more; what they cost is in the bill, which budget() already holds RESERVE_MONTHS of.
     */
    int appetite(boolean war){
        long n=(long)budget()+(long)quota()*(war?WAR_PRICE:SUPPLY_PRICE);
        return (int)Math.min(Integer.MAX_VALUE,n);
    }
    /** Supplies that arm everyone enlisted, and never less than a third of storage. */
    private int arms(){return Math.max(storage()/3,mobilization(enlisted()));}
    /** Supplies short of a working stock: the next project and arms for everyone enlisted. */
    int supplyWant(){
        int target=arms();
        if(autonomous()&&work==null){Facility f=next();if(f!=null)target+=goods(f);}
        return Math.max(0,Math.min(storage(),target)-supplies);
    }
    /**
     * How much of an offered grant or dues payment the council keeps. Zero while frozen, and zero for the player's
     * council when funding is not delegated: then every credit continues to the organization as before.
     */
    int claim(int offered){
        if(frozen||!autonomous()||offered<=0)return 0;
        return Math.min(offered,want());
    }
    /** As claim(), for supplies; never more than free storage. */
    int claimSupplies(int offered){
        if(frozen||!autonomous()||offered<=0)return 0;
        return Math.min(offered,Math.min(supplyWant(),Ledger.room(this)));
    }

    // ---- Pure monthly logic: no engine calls below this line ----

    /**
     * One month of this administration. Returns false, changing nothing, when the turn was already processed.
     * support is the world's Support 0-100, repression is Politics.repression() read for this month (0, 1 or 2).
     * With no room given the council recruits up to its keep(), as a lone council on its world would.
     */
    boolean advance(int turn,float support,int size,float stability,boolean war,int repression,Random r){
        return advance(turn,support,size,stability,war,repression,r,Integer.MAX_VALUE);
    }
    /**
     * As above, with room: this council's share of the world's free willing crowd this month (Underground.month
     * splits willing minus everyone enlisted among the councils recruiting). No month's intake exceeds it. Negative
     * room is treated as none.
     */
    boolean advance(int turn,float support,int size,float stability,boolean war,int repression,Random r,int room){
        if(r==null)throw new IllegalArgumentException("Underground.advance needs a random source");
        room=Math.max(0,room);
        if(turn<=last)return false;
        last=turn;
        // Guard for a council that reached its month without the onGameLoad pass (cheap and idempotent). Before the
        // notice is read, so a refund note from the fold reaches this month's report.
        migrate();
        support=Float.isFinite(support)?Math.max(0,Math.min(100,support)):0;
        stability=Float.isFinite(stability)?stability:0;
        this.size=Math.max(0,size);
        intake=0;
        RaidBooks.age(this);
        StringBuilder news=new StringBuilder();
        if(notice!=null&&!notice.isEmpty())news.append(notice).append(' ');
        notice=null;

        if(frozen){
            // Reconciliation with the new owner: the audit finds the network with a chance equal to its exposure.
            frozen=false;
            if(raidTurn!=turn&&r.nextInt(100)<exposure)sweep(turn,"audit",1.2f,r);
            else if(raidTurn!=turn)news.append("The network is back in contact under the new government. ");
        }
        exposure=Math.max(0,Math.min(100,exposure+heat(war,repression)+hunted-cover()-sheltered));
        if(raidTurn!=turn){
            int find=CRACKDOWN_FIND+exposure/2;
            if(repression==2&&r.nextInt(200)<find)sweep(turn,"backfired",.4f,r);
            else if(repression==1&&r.nextInt(100)<find)sweep(turn,"crackdown",.7f,r);
            else if(r.nextInt(200)<exposure-25)sweep(turn,"sweep",1f,r);
        }
        boolean raided=raidTurn==turn;
        if(raided)news.append(report()).append(' ');

        // What households would give this month, limited by what the shared pool leaves this council. Read before the
        // draw, which takes only what the council has a use for; carry() plans on the steady figure, not the draw.
        int offered=subscription(support,this.size,stability,war,raided);
        steady=donors==null?offered:Math.min(offered,donors.open(key()));
        // Organizers collect only what the council has a use for: hoarding cash raises suspicion and nothing else.
        int collected=Math.min(offered,Math.max(0,appetite(war)-credits));
        // Private dues draw once from this market's shared monthly subscriber budget.
        // Always called, even for zero, so a council that needs nothing releases its held share to the others.
        if(donors!=null)collected=donors.draw(key(),collected);
        if(collected>0)Ledger.depositCredits(this,Ledger.Source.SUBSCRIPTION,collected,"Local donations");
        if(!raided)procure(war);

        boolean paid=payBills(news);
        if(!paid)unpaidTurn=turn;

        if(work!=null){
            if(paid&&!raided){
                if(--remaining<=0)complete(news);
            }else if(!raided)news.append("Work on the ").append(work.title).append(" has stopped until the bills are paid. ");
        }
        if(autonomous()&&paid&&!raided){
            if(work==null){
                Facility f=next();
                if(f!=null&&affordable(f)&&begin(f)==null)
                    news.append("The network started work on ").append(level(f)>0?"an upgrade to the ":"a new ").append(f.title).append(". ");
            }
        }
        // Oaths only in a paid, unraided month, and only as many as the bill can carry (carry()); the same rule for NPC
        // and player councils. This replaced credits >= budget() and the shrinking-fund rule, which held war-time
        // councils at a twelfth of the willing crowd (SupportBand ratio median 0.081).
        if(paid&&!raided)recruit(support,this.size,room);
        // Noted every month, so the most members it ever had is kept even if nobody looks.
        sites();
        int trained=personnel.train(level(Facility.TRAINING)>0?1:2);
        if(trained>0)news.append(Words.count(trained,"Gunman","Gunmen")).append(trained==1?" is an Insurgent now. ":" are Insurgents now. ");
        if(paid&&!raided)RaidBooks.produce(this,turn,support,this.size,news);
        if(intake>0)news.append(intake==1?"One volunteer":String.format("%,d volunteers",intake)).append(" joined the network. ");

        net=credits-closing;
        closing=credits;
        String text=news.toString().trim();
        report=text.isEmpty()?"Nothing to report this month.":text;
        return true;
    }

    /**
     * One government response in a given month. Seizes supplies and credits, arrests reserve personnel, delays
     * work and may wreck a facility level; Safe Houses soften it (x(1 - 0.2 per level)) and may give warning (25% per
     * level): a warned raid is halved and wrecks nothing. Returns false when this administration already answered for
     * that month. With raids on, troops against troops decide it instead (RaidBooks.government).
     */
    boolean sweep(int period,String cause,float force,Random r){
        if(government!=null)return RaidBooks.government(this,period,opening(cause),force,r);
        if(raidTurn==period||r==null)return false;
        raidTurn=period;
        boolean warned=r.nextFloat()<.25f*level(Facility.SAFE_HOUSES);
        float severity=(.15f+Math.max(0,Math.min(100,exposure))/300f)*Math.max(0,1-.2f*level(Facility.SAFE_HOUSES))
            *Math.max(0,force)*(warned?.5f:1);
        severity=Math.max(0,Math.min(.9f,severity));
        int goods=(int)(supplies*severity), cash=(int)(credits*severity*.4f), arrests=(int)(personnel.reserve*severity*.25f);
        if(goods>0&&!Ledger.spendSupplies(this,Ledger.Use.SEIZURE,goods,"Seized: "+cause))goods=0;
        if(cash>0&&!Ledger.spendCredits(this,Ledger.Use.SEIZURE,cash,"Seized: "+cause))cash=0;
        arrests=personnel.lose(arrests);
        StringBuilder s=new StringBuilder(opening(cause));
        if(warned)s.append(" Our lookouts saw them coming, and most of the organizers got out in time.");
        List<String> lost=new ArrayList<>();
        if(goods>0)lost.add(goods+" supplies");
        if(cash>0)lost.add(String.format("%,d credits",cash));
        if(!lost.isEmpty())s.append(" They seized ").append(String.join(" and ",lost)).append('.');
        if(arrests>0)s.append(arrests==1?" One fighter was arrested.":" "+arrests+" fighters were arrested.");
        if(work!=null&&!warned){
            remaining=Math.min(Math.max(1,total),remaining+1);
            s.append(" Work on the ").append(work.title).append(" was set back.");
        }
        Facility hit=null;
        if(!warned&&r.nextFloat()<severity*.4f){
            hit=damage(r);
            if(hit!=null)s.append(" The ").append(hit.title).append(" was found and wrecked.");
        }
        if(lost.isEmpty()&&arrests==0&&hit==null)s.append(" They found little of value.");
        exposure=Math.max(0,exposure)/2;
        report=s.toString();
        return true;
    }
    private static String opening(String cause){
        switch(cause==null?"":cause){
            case "counterinsurgency": return "The security services raided the network.";
            case "informer": return "One of the Gunmen we hired was reporting to the police.";
            case "informant": return "An outside agent told the security services where our cells were.";
            case "search": return "Somebody gave the police the right address, and helped them look.";
            case "crackdown": return "Some of our cells were caught in the government crackdown.";
            case "backfired": return "The government cracked down on the district, but people were angry enough to hide most of ours.";
            case "audit": return "The new government's security audit turned up part of the network.";
            case "purge": return "After the defeat, security forces went after anyone they suspected of helping us.";
            case "sweep": return "A routine security sweep happened to find some of our cells.";
            default: return "Security forces raided the network.";
        }
    }
    /** Exposure this month from activity, war and repression. */
    int heat(boolean war,int repression){
        int n=1+built()/2+(work!=null?1:0)+(personnel.reserve>0?1:0)+Math.round(PORT_HEAT[port()]*open(Facility.PORT));
        if(war)n+=6;
        if(repression>0)n+=10;
        return n;
    }
    /** Exposure shed each month by tradecraft: 2, 6, 10 at Safe Houses 0, 1, 2 (the 0-10 box). */
    int cover(){return 2+4*level(Facility.SAFE_HOUSES);}

    /**
     * The capped local collection. Zero in a month with a raid and at or below SUBSCRIPTION_FEAR; tapered between
     * SUBSCRIPTION_FEAR and SUBSCRIPTION_STABILITY. At war it continues as if stability were WAR_STABILITY: the
     * opposition collects in the districts it holds, where the regime's fear no longer reaches. Still the one
     * non-debited source, still capped by subscriptionCap(size) and still drawn through the shared Donors pool.
     */
    static int subscription(float support,int size,float stability,boolean war,boolean raided){
        if(war)stability=WAR_STABILITY;
        if(raided||!Float.isFinite(stability)||stability<=SUBSCRIPTION_FEAR||!Float.isFinite(support))return 0;
        float s=Math.max(0,Math.min(100,support))/100f;
        float fear=Math.min(1,(stability-SUBSCRIPTION_FEAR)/(SUBSCRIPTION_STABILITY-SUBSCRIPTION_FEAR));
        double base=SUBSCRIPTION_RATE*Math.max(0,size)+SUBSCRIPTION_STEP*doubling(size);
        double raw=s*Math.min(10,stability)*base*fear;
        return (int)Math.max(0,Math.min(subscriptionCap(size),Math.round(raw)));
    }
    /** Monthly subscription ceiling for a world of this size; the base ceiling when the size is unknown (below 1). */
    static int subscriptionCap(int size){
        return (int)Math.min(Integer.MAX_VALUE,SUBSCRIPTION_CAP+(long)SUBSCRIPTION_CAP_STEP*doubling(size));
    }
    /** 2^(size-1), the garrison's and the willing crowd's growth per size step; 0 below size 1. */
    private static long doubling(int size){return size<1?0:1L<<Math.min(size-1,30);}
    /**
     * Pays the one monthly bill, in credits only (fighters in the reserve and in the field, plus facilities). Unpaid
     * months cost deserters from the reserve. Returns true when fully paid.
     */
    private boolean payBills(StringBuilder news){
        int bill=upkeep();
        if(bill<=credits){
            if(!Ledger.spendCredits(this,Ledger.Use.UPKEEP,bill,"Monthly bill"))
                throw new IllegalStateException("Ledger refused a checked bill payment for "+key());
            return true;
        }
        // Pay what can be paid; the shortfall shows up as people leaving, not as debt.
        if(!Ledger.spendCredits(this,Ledger.Use.UPKEEP,Math.max(0,Math.min(bill,credits)),"Partial bill"))
            throw new IllegalStateException("Ledger refused a checked partial bill payment for "+key());
        int gone=personnel.lose((int)Math.ceil(personnel.reserve*DESERTION));
        news.append("The fund could not meet the month's bills");
        news.append(gone>0?". "+(gone==1?"One fighter":gone+" fighters")+" left. ":". ");
        return false;
    }
    private void complete(StringBuilder news){
        Facility f=work;
        levels.put(f.name(),Math.min(f.max,level(f)+1));
        work=null;remaining=0;total=0;paidCredits=0;paidSupplies=0;
        news.append("Work crews finished the ").append(f.title).append(". ");
    }
    /** Next project of the default build order not yet at its target level. */
    Facility next(){
        int[] target=new int[Facility.values().length];
        for(Facility f:PLAN){
            int want=++target[f.ordinal()];
            int lv=level(f);
            if(f.retired||lv>=want||lv>=f.max||!hasSite(f))continue;
            return f;
        }
        return null;
    }
    /** Starts f only when the running-cost reserve, including the new upkeep, remains afterwards. */
    private boolean affordable(Facility f){
        long after=(long)credits-cost(f);
        return after>=(long)RESERVE_MONTHS*((long)upkeep()+f.upkeep)&&supplies>=goods(f);
    }
    /** Credits that discretionary spending must leave untouched, so a month without income still pays the bills. */
    int floor(){return (int)Math.min(Integer.MAX_VALUE,(long)RESERVE_MONTHS*upkeep());}
    /** Starts a project, charging its full price once. Null when accepted, otherwise the refusal. */
    String begin(Facility f){
        if(f==null)return "The network can't build that.";
        // Before every other check, so a stale order for a retired facility is refused the same way whatever the state.
        if(f.retired)return "The network no longer builds a "+f.title+". "+(f.into()==null?"Its work needs no site of its own.":"That job now belongs to the "+f.into().title+".");
        if(work!=null)return "The network is already building the "+work.title+".";
        if(level(f)>=f.max)return "The "+f.title+" is fully developed.";
        if(!hasSite(f))return noSite();
        int price=cost(f), kit=goods(f);
        if(credits<price)return String.format("The fund cannot cover the %,d credits this needs.",price);
        if(supplies<kit)return "The network doesn't have enough supplies. It needs "+kit+".";
        if(!Ledger.spendCredits(this,Ledger.Use.CONSTRUCTION,price,f.title))
            throw new IllegalStateException("Ledger refused a checked construction payment for "+key());
        if(!Ledger.spendSupplies(this,Ledger.Use.CONSTRUCTION,kit,f.title)){
            Ledger.depositCredits(this,Ledger.Source.REFUND,price,"Reversed: "+f.title);
            throw new IllegalStateException("Ledger refused checked construction supplies for "+key());
        }
        work=f;total=Math.max(1,months(f));remaining=total;paidCredits=price;paidSupplies=kit;
        return null;
    }
    /** Cancels the current project and returns the unbuilt share of what it cost. Null when done. */
    String abandon(){
        if(work==null)return "Nothing is under construction.";
        int cash=refund(), kit=refundSupplies();
        Facility f=work;
        work=null;remaining=0;total=0;paidCredits=0;paidSupplies=0;
        Ledger.depositCredits(this,Ledger.Source.REFUND,cash,"Abandoned: "+f.title);
        // Materials beyond free storage cannot be hidden and are lost with the site.
        Ledger.depositSupplies(this,Ledger.Source.REFUND,kit,"Abandoned: "+f.title);
        return null;
    }
    /**
     * Quiet purchases toward a working stock, first for the next project, then a buffer if money allows. Supplies now
     * have two jobs only, construction materials and arms at mobilization, so a council under direct control buys
     * nothing: the player chooses its deliveries. (It used to buy the reserve's rations here.)
     */
    private void procure(boolean war){
        if(!autonomous())return;
        int price=war?WAR_PRICE:SUPPLY_PRICE;
        int quota=Math.min(quota(),Ledger.room(this));
        Facility next=next();
        int project=work==null&&next!=null?goods(next):0;
        // Supplies the next site still lacks: bought first, ahead of the buffer.
        int urgent=project-supplies;
        // Credits buffer purchases leave alone for the next site. While building, next() usually still names the site
        // under way (its level rises only on completion), so the price just paid for it is the estimate of
        // the following order of that line. Holding it back keeps buffer stock from eating the savings that
        // budget() is rebuilding. Holding back budget()-floor() instead, the dearest order, was measured and
        // rejected: fewer councils were ready at the showdown (FirstFront, marines aid at stability 5: 98
        // equipped against 105), and delegated player pacing slipped from a median of 23 to 24 months.
        int planned=work!=null?paidCredits:next==null?0:cost(next)+RESERVE_MONTHS*next.upkeep;
        int need=Math.min(quota,supplyWant());
        // Save toward the next site before filling the depot. Keep one purchase cycle in hand,
        // then build the larger stockpile in wartime or when there are no more sites to develop.
        if(!war&&next!=null)need=Math.min(need,quota()+project-supplies);
        if(need<=0)return;
        // Discretionary spending leaves RESERVE_MONTHS of the bill untouched.
        int spare=credits-floor();
        int n=Math.min(Math.min(need,Math.max(0,urgent)),Math.max(0,spare)/price);
        int buffer=Math.max(0,spare-planned-upkeep()-n*price)/price;
        n=Math.min(need,n+buffer);
        if(n<=0)return;
        if(!Ledger.spendCredits(this,Ledger.Use.PROCUREMENT,n*price,"Bought "+n+" supplies"))return;
        int got=Ledger.depositSupplies(this,Ledger.Source.PROCUREMENT,n,"Local purchase");
        if(got!=n)throw new IllegalStateException("Procured supplies exceeded storage at "+key());
    }
    /**
     * Swears in part of the gap between keep() and everyone enlisted, within this council's room in the shared crowd
     * and within what its bill can carry (carry()). The oath is free; each recruit costs PER_FIGHTER a month in the
     * bill from then on. Ledger.Use.RECRUITMENT is no longer posted but stays: old books carry it.
     */
    private void recruit(float support,int size,int room){
        int n=pace(size,support,room);
        n=Math.min(n,Math.max(0,carry()-enlisted()));
        if(n<=0)return;
        intake=personnel.recruit(n);
    }
    /** Wrecks one level of a built facility. */
    private Facility damage(Random r){
        List<Facility> built=new ArrayList<>();
        for(Facility f:Facility.BUILT)if(level(f)>0)built.add(f);
        if(built.isEmpty())return null;
        Facility f=built.get(r.nextInt(built.size()));
        int lv=level(f)-1;
        if(lv<=0)levels.remove(f.name());else levels.put(f.name(),lv);
        return f;
    }
    /** A lost final defence strips one level from every built site, including Safe Houses and the port. */
    void damageAllFacilities(){
        for(Facility f:Facility.BUILT){
            int next=level(f)-1;
            if(next<=0)levels.remove(f.name());else levels.put(f.name(),next);
        }
    }
    /** Applies the end of a conflict once: reform stands fighters down, defeat brings a purge, victory eases cover. */
    void aftermath(int turn,String result,Random r){
        if(result==null)return;
        result=Politics.ending(result);
        if(result.startsWith("Government")){
            sweep(turn,"purge",1.5f,r);
        }else if(result.equals("Reform")){
            int stood=personnel.demobilize((int)(personnel.reserve*DEMOBILIZE));
            exposure=Math.max(0,exposure)/2;
            notice=stood>0?"Under the settlement the network stood down "+Words.count(stood,"fighter","fighters")+". The rest are staying hidden.":
                "There's a settlement in place, and the network is keeping quiet.";
        }else if(result.equals("Independence")||result.equals("Fragmentation")||result.equals("Reunification")){
            exposure=Math.max(0,exposure)/2;
            notice="With the old government gone, the organizers don't have to hide as much.";
        }
    }
    /**
     * Sends surplus credits to the neediest sister chapter of the same movement: automatic for every autonomous
     * council since the Communications Centre was retired. A player council under direct control keeps its money.
     */
    private void share(){
        if(frozen||!autonomous())return;
        ship();
        long surplus=(long)credits-2L*budget();
        if(surplus<=0)return;
        Underground best=null;int need=0;
        for(Underground o:cells().values()){
            if(o==this||o.frozen||!o.movement.equals(movement)||o.market.equals(market))continue;
            int w=o.want();
            if(w>need){need=w;best=o;}
        }
        if(best==null)return;
        int amount=(int)Math.min(TRANSFER_CAP,Math.min(surplus,need));
        String refusal=Ledger.transfer(this,best,amount,0);
        if(refusal!=null)Global.getLogger(Underground.class).warn("Rebels: chapter transfer "+key()+" -> "+best.key()+" refused: "+refusal);
    }

    /** With a port at both ends, supplies nobody here needs go to the sister network shortest of them. */
    private void ship(){
        int spare=Math.min(supplies-arms()-(next()==null?0:goods(next())),quota());
        if(spare<=0||port()==0||open(Facility.PORT)<1)return;
        Underground best=null;int need=0;
        for(Underground o:cells().values()){
            if(o==this||o.frozen||!o.movement.equals(movement)||o.market.equals(market)||o.port()==0)continue;
            int w=Math.min(o.supplyWant(),Ledger.room(o));
            if(w>need){need=w;best=o;}
        }
        if(best==null)return;
        String refusal=Ledger.transfer(this,best,0,Math.min(spare,need));
        if(refusal!=null)Global.getLogger(Underground.class).warn("Rebels: supply run "+key()+" -> "+best.key()+" refused: "+refusal);
    }

    // ---- Save migration (nine facilities to four) ----
    /**
     * Folds a save written with nine facilities into the four facilities. Idempotent without a schema field, because every
     * retired key it reads is removed: a second pass finds nothing to fold and returns false. Called over cells() by
     * Rebels.onGameLoad and as a guard at the top of advance().
     *
     * Levels: each live facility takes the higher of its own level and that of the facility it absorbed (Safe Houses
     * and Intelligence, Training and Medical, Depot and Workshop), clamped to 0..max, so level L of the merged facility
     * reproduces level L of both parents. Council and Communications levels are dropped: their jobs no longer need a
     * building. Completed retired levels are not refunded.
     *
     * Work in progress: a retired project, or a live one already at its merged maximum, can never complete, so it is
     * refunded in full through REFUND (credits whole; supplies up to free storage, the excess lost as in abandon()).
     * In full rather than the unbuilt share, because the player did not choose to cancel. A live project below its
     * maximum keeps its stored total and remaining.
     */
    boolean migrate(){
        if(levels==null)return false;
        boolean changed=false;
        // Before anything can wreck a building from an older save, give it a site for each one.
        sites();
        for(Facility f:Facility.BUILT){
            Integer raw=levels.get(f.name());
            int merged=raw==null?0:raw;
            for(Facility old:Facility.values())if(old.retired&&old.into()==f){
                Integer parent=levels.get(old.name());
                if(parent!=null)merged=Math.max(merged,parent);
            }
            merged=Math.max(0,Math.min(f.max,merged));
            if(merged==0){
                if(levels.remove(f.name())!=null)changed=true;
            }else if(raw==null||raw!=merged){
                levels.put(f.name(),merged);changed=true;
            }
        }
        for(Facility f:Facility.values())if(f.retired&&levels.containsKey(f.name())){levels.remove(f.name());changed=true;}
        // Any other unknown key (a hand-edited save) would only be ignored by level(); leave it rather than guess.
        if(work!=null&&(work.retired||level(work)>=work.max)){
            Facility f=work;
            int cash=Math.max(0,paidCredits), kit=Math.max(0,paidSupplies);
            work=null;remaining=0;total=0;paidCredits=0;paidSupplies=0;
            Ledger.depositCredits(this,Ledger.Source.REFUND,cash,"Refunded: "+f.title+" was folded into another facility");
            Ledger.depositSupplies(this,Ledger.Source.REFUND,kit,"Refunded: "+f.title+" was folded into another facility");
            String line="Work on the "+f.title+" was called off when the network reorganized its sites. What it cost was returned.";
            notice=notice==null||notice.isEmpty()?line:notice+" "+line;
            changed=true;
        }
        return changed;
    }
}

