package upa;
import java.util.Random;

/** No engine references. One record per local constituency, including postwar settlement. */
public final class Politics {
    String nativeSide,grievance,origin,cell;
    float pressure;
    int hardship, guardAid;
    String party,platform,previous,recognized,order,destination;
    int term,loyalty,rapport,aidTurn=-1,fund,depot,epoch,nextTrip;
    boolean expedition,reinforced,intel,coalition;
    String owner, sponsor, response="Monitoring", result="", pact="", cargo="credits";
    int month, age, hot, truce, strain, losses, government, intervention, vote, lastPaid=-1;
    /** Movement month (State.turn) + 1 when the player last stood this cell down; 0 = never. Old saves load 0. */
    int stoodDown;
    /** The movement that led the last war here got what it fought for, and stands down at the next month end. */
    boolean prevailed;
    int income, stock, backing, tradeMonth=-1, deliveries;
    boolean showdown, fought;
    // Zero in older saves: no warning has been sent for the next decisive battle.
    int finalWarningTurn;
    /** Months of the last battle for orbit here and of the last one the rebels won, plus one; 0 = never, which old saves load. */
    int orbitTurn, orbitWon;
    // A government win in the tunnels applies its site losses at battle end, not the ordinary purge.
    boolean undergroundDefeat;
    /** Key of the network that lost those sites. Another network on the same world still faces the ordinary purge. */
    String defeatedNetwork;
    boolean war, free, reform, joined, network;
    /** This war has had its deterioration report (upa.RuinWarning). */
    boolean ruinWarned;
    /**
     * Retired by unified Support (schema 2). Kept only so XStream can still read saves written before it; migrate()
     * folds them into support and zeroes them. Never rename or remove: the field names are the save format.
     */
    float civic, separatist, player;
    float control, damage, last;
    /**
     * Support: the share of this world's people, 0-100, who back the opposition. One number per world, shared by
     * every council recruiting here; the NPC movement's Reform/Independence choice lives in platform, not here.
     */
    float support;
    /**
     * Record layout version. XStream skips constructors and initializers, so every record saved before unified
     * Support loads with 0 and is brought forward once by migrate().
     */
    int schema;
    /** Current record layout: 2 = unified Support. */
    static final int SCHEMA=2;
    /**
     * Black-market trade aid waiting to become one opposition shipment, in Shipments value units (Nex's per-unit
     * trade rates). A new primitive, so saves written before it load 0 and need no migration. Every point is backed
     * by goods Fronts already moved out of the black market into a council's books; it never mints anything itself.
     */
    float tradeAid;
    /**
     * Consecutive war months with Control under Bars.SLUMP, counted by confidenceDue(). A new primitive, so every
     * saved record (in-flight wars included) loads 0 and simply starts counting; no migration is needed.
     */
    int slump;
    /**
     * Trade aid that buys one opposition intervention: 3 is the smallest port delivery (30 supplies x 0.1), so a
     * month's worth of black-market sales can never move politics more cheaply than handing the goods over directly.
     */
    static final float TRADE_AID=3;
    /**
     * Months of the last two rebel raids here, plus one; 0 = never, which old saves load. The garrison remembers them
     * (RaidRules.prepared). On the world's record, not the network's, because a new owner brings a new garrison.
     */
    int raided, raidedBefore;
    /**
     * Points of the world's recent unrest that rebel raids put there, 0 to 3; old saves load 0. Kept because the game
     * holds one total for every cause: with this, raids can be capped without touching what anything else added.
     */
    int raidUnrest;
    /** Fighters Nexerelin has just counted into the garrison after a won battle; read once, by the same settlement. */
    transient int veterans;
    /** Support as the war was settled, before the settlement spent it; read once, by the same settlement. */
    transient float backed;
    /**
     * Garrison damage from raids as it stood in month wornTurn (stored plus one; 0 = never, which old saves load).
     * RaidRules.unhealed reads it down from there. Kept here because Nexerelin's own record heals within a month.
     */
    float raidWear;
    int wornTurn;
    /** New owner, new garrison: nothing the raids did to the old one carries over. */
    void freshGarrison(){raided=raidedBefore=0;raidWear=0;wornTurn=0;}
    /**
     * Units of one commodity a single black-market transaction hands to the council: the net sold (sold minus bought
     * back in the same visit, as Nex counts it), never more than actually sits in the market's cargo, never more than
     * the council can take. Anything not credited stays on the market. 0 for any non-finite or non-positive input.
     */
    static int tradeCredit(float sold,float bought,float onMarket,int bound){
        float net=fin(sold)-fin(bought);
        if(!(net>0)||bound<=0||!(fin(onMarket)>0))return 0;
        // Floor: Starsector quantities are whole units, and rounding up could credit a fraction nobody sold.
        return (int)Math.max(0,Math.min(Math.min(Math.floor(net),Math.floor(onMarket)),bound));
    }
    /**
     * Adds trade-aid points and, once they reach a counting load for this size of world and this month's intervention slot is free, spends them on
     * one opposition shipment. Returns the value applied, or 0 when the points are only banked. The bank survives a
     * used slot or a truce and waits for the next sale, so goods already handed over are never written off.
     * When the shipment cannot apply, the bank keeps every point; a corrupt (non-finite or negative) bank restarts
     * from 0.
     */
    float addTradeAid(float points,int size){
        if(!Float.isFinite(points)||points<=0)return 0;
        tradeAid=Math.max(0,fin(tradeAid))+points;
        if(tradeAid<tradeFloor(size)||intervention==month+1||truce>0)return 0;
        float value=tradeAid, part=Math.min(1,value/(FULL_VALUE*SpaceRules.loadScale(size)));
        if(!shipment(1,value,SpaceRules.delivery(size)*part,part))return 0;
        tradeAid=0;
        return value;
    }
    /** What a full load of marines is worth on a size 3 world, in the same value units. */
    static final float FULL_VALUE=10;
    static float tradeFloor(int size){return TRADE_AID*SpaceRules.loadScale(size);}
    /**
     * Support thresholds. The numbers are the old total() bands, so sector-level pacing keeps its calibration. The
     * Support 40% coalition band is retired: the common front is now a story event on the Control bar (Bars.COALITION).
     */
    static final float ORGANIZED=32, VISIBLE=35, UNREST=55, BOILING=64;
    /**
     * An organizing campaign: how a quiet world becomes a contested one. CAMPAIGN is its length in months (the
     * serialized field is still called strain), DRIVE its monthly push, CALM what each point of stability above 6
     * takes off, CONCEDE the monthly chance a stable government buys it off. Calibrated on stability measured in a
     * real sector, where most worlds sit at 8-10: the older 0.6 slope and 8-month campaign made war impossible there.
     */
    static final int CAMPAIGN=24;
    static final float DRIVE=6, CALM=.25f, CONCEDE=.10f;
    Politics(String owner){this.owner=owner;schema=SCHEMA;}
    static float cap(float x){return Math.max(0,Math.min(100,x));}
    /** NaN and infinities from a damaged save count as nothing rather than poisoning every later sum. */
    static float fin(float x){return Float.isFinite(x)?x:0;}
    /**
     * Load migration to unified Support. Idempotent: a schema-2 record is only repaired if its support is not a
     * finite 0-100 value. Before schema 2 the three wings together were the opposition's share (total()), so their
     * sum is exactly the new support; the wings and the retired Compact flag are then zeroed so no later code can
     * read a stale split. Returns true when the record changed, so the caller can log once per save.
     */
    boolean migrate(){
        if(schema>=SCHEMA){
            float repaired=cap(fin(support));
            if(repaired==support)return false;
            support=repaired;
            return true;
        }
        support=cap(fin(civic)+fin(separatist)+fin(player));
        civic=separatist=player=0;
        joined=false;
        schema=SCHEMA;
        return true;
    }
    /** Damage a full relief delivery takes off. */
    static final float RELIEF=4.5f;
    /**
     * One delivery. value: what the goods are worth; push: the Control they move in a war; part: how much of a full load
     * for this world they are, which scales everything else a delivery does.
     */
    boolean shipment(int side,float value,float push,float part){
        if(value<=0||!Float.isFinite(value)||side < -1||side>1||!(push>=0)||!(part>0))return false;
        float old=control,ruin=damage;
        part=Math.min(1,part);
        if(!intervene(side,part))return false;
        if(war){
            control=cap(old+side*push);
            damage=side==0?cap(ruin-RELIEF*part):ruin;
        }
        if(side<0)guardAid=Math.min(500,guardAid+Math.round(4*value));
        return true;
    }
    boolean intervene(int side){return intervene(side,1);}
    boolean intervene(int side,float part){
        if(intervention==month+1||truce>0)return false;
        intervention=month+1;vote=side;
        rapport=Math.max(-50,Math.min(50,rapport+(side==0?3:side*8)));
        loyalty=Math.max(0,Math.min(100,loyalty+side*4));
        if(war){control=cap(control+side*13);damage=cap(damage+(side==0?-15:3));}
        // Outside a war aid moves the one shared crowd, never a wing: relief calms it, garrison aid suppresses it,
        // opposition aid recruits into it. Every council on the world draws on the same number.
        else if(side==0){strain=Math.max(0,strain-Math.round(3*part));support=cap(support*(1-.1f*part));}
        else if(side<0)support=cap(support*(1-.2f*part));
        else support=cap(support+8*part);
        return true;
    }
    String ally,leader,portrait,cause,reserve,victor;
    /** Who led the winners of the last war. Kept when the movement stands down and leader is cleared. */
    String champion;
    float security;
    boolean defected;
    int part(int i){
        return switch(i){
            case 0 -> Math.round((Math.min(support,85)-70)/4);
            case 1 -> Math.round(-1.5f*(security-4)-2.4f);
            case 2 -> (sponsor==null?0:4)-(ally==null?0:4);
            default -> backing*2+(defected?3:0)+(network?1:0);
        };
    }
    int drift(){return part(0)+part(1)+part(2)+part(3);}
    int wear(){return 10+(sponsor!=null?5:0)+(ally!=null?5:0);}
    /**
     * Month end while a ground battle decides the war. The battle owns control and the outcome, so nothing else of
     * step runs, but the war's clock keeps moving: patron cadences keyed to age stay every third month, the
     * intervention window stays monthly and the age limit is in force again once the battle ends.
     */
    void hold(){
        month++;
        if(war)age++;
    }
    /** A new war on this record. Every start goes through here: a new epoch is what lets its settlement have an aftermath. */
    void open(float balance){
        war=true;fought=false;champion=null;finalWarningTurn=0;undergroundDefeat=false;defeatedNetwork=null;epoch++;fund=0;expedition=reinforced=false;recognized=null;age=0;losses=0;slump=0;
        coalition=false;control=cap(balance);damage=0;truce=0;
        result="";response="Civil war";hot=0;
    }
    void step(Random r,float stability,float nearby,float networkFlow,boolean slot,float rate,int cooldown){
        // XStream records reach here only through Rebels, which migrates on load and in record(); this guard keeps
        // a record that slipped past both from stepping a stale zero while its wings still hold the real value.
        if(schema<SCHEMA)migrate();
        month++;float prior=support;last=0;
        if(truce>0){truce--;damage=cap(damage-4);response="Reconstruction";return;}
        if(war){
            age++;
            security=stability;
            int push=momentum();
            if(control>0&&control<100)control=cap(control+drift()/2f+r.nextInt(29)-14+push);
            damage=cap(damage+wear()/5f+r.nextInt(7)+Math.abs(push)/2);
            // Talks open at half the Damage bar, so the label sits on a mark the player can see.
            response=control<Bars.SLUMP?"Mass arrests":damage>=Bars.TALKS?"Ceasefire talks":"Security mobilization";
            victor=control>=100?"Opposition":control<=0?"Government":"Ceasefire";
            if(showdown){
                victor=null;
                if(age>=Bars.TIME_LIMIT){
                    victor="Ceasefire";
                    finish(terms(),cooldown);
                }
                return;
            }
            if(damage>=Bars.RUIN)finish("Fragmentation",cooldown);
            else if(control<=0)finish("Government victory",cooldown);
            else if(control>=100)finish(oppositionSettlement(),cooldown);
            else if(age>=Bars.TIME_LIMIT)finish(terms(),cooldown);
            return;
        }
        if(strain>0)strain--;
        if(r.nextFloat()<rate*(stability<6?1.6f:1)){
            strain=CAMPAIGN;
            support+=9;
        }
        float push=pressure+(strain>0?DRIVE:0)+Math.max(0,6-stability)*.31f+nearby-1.05f-Math.max(0,stability-6)*CALM;
        if(reform)push-=.8f;
        // The whole push lands on the one number. The player's chapter adds contact from sister chapters; the old
        // -0.3 decay on the player's share is gone because the 750-credit monthly chapter fee already prices it.
        float contact=network?Math.max(0,fin(networkFlow)):0;
        support=cap(support+fin(push)+contact);
        response="Monitoring";
        if(support>=ORGANIZED){
            // Each multiplier is the mean of the two retired per-wing factors, so the response bites the total about
            // as hard as it did on a typical wing split and the sector's war rate keeps its calibration.
            if(stability>=6&&r.nextFloat()<CONCEDE){
                response="Concessions";support*=.82f;strain=0;
            }else if(r.nextFloat()<.24f){
                response="Counterinsurgency";government++;
                if(r.nextFloat()<.35f){strain=Math.max(strain,5);support+=7;response="Crackdown backfired";}
                else support*=.85f;
            }else response="Public protests";
        }
        support=cap(support);last=support-prior;
        hot=support>=BOILING?hot+1:0;
        if(slot&&hot>=3){
            open(45+(support-BOILING)*.4f);
        }
    }
    /**
     * The monthly Momentum push: the side holding most of the world presses Bars.MOMENTUM toward its end. One source
     * for both step() and the Civil War entry's Momentum row, so the row can never disagree with the rule.
     */
    int momentum(){return control>=Bars.MOMENTUM_HIGH?Bars.MOMENTUM:control<=Bars.MOMENTUM_LOW?-Bars.MOMENTUM:0;}
    /** The terms a war reaching the time limit settles on, read straight off the Control bar. */
    String terms(){
        if(control<Bars.GOVERNMENT_TERMS)return "Government victory";
        // A government that cannot win back a world it has all but lost lets it go, if that is what the movement wants.
        return control>=Bars.OPPOSITION_TERMS&&"Independence".equals(aim==null?platform:aim)?"Independence":"Reform";
    }
    /** What the player fights for here when the player leads this war, set before each month; null for anyone else. */
    transient String aim;
    /** Names retained in old saves are displayed and handled as the single Reform settlement. */
    static String ending(String result){
        return "Negotiated reform".equals(result)||"Constitutional reform".equals(result)||"Autonomy".equals(result)?"Reform":result;
    }
    /**
     * Story event: rival opposition groups unite once Control first reaches Bars.COALITION this war. It holds until
     * the leader falls or the war ends (both clear coalition), then can form again.
     */
    boolean coalitionDue(){return war&&!coalition&&control>=Bars.COALITION;}
    /** Story event: the patron recognizes the opposition when Control reaches Bars.RECOGNITION. */
    boolean recognitionDue(){return war&&sponsor!=null&&recognized==null&&control>=Bars.RECOGNITION;}
    /**
     * Story event: a vote of no confidence after Bars.SLUMP_MONTHS war months running with Control under Bars.SLUMP.
     * Not a pure query: it advances the month count, so the council calls it exactly once per war month. Any month at
     * or above the line, or outside a war, restarts the count; the succession it triggers restarts it too.
     */
    boolean confidenceDue(){
        slump=war&&control<Bars.SLUMP?Math.max(0,slump)+1:0;
        return slump>=Bars.SLUMP_MONTHS;
    }
    /** The government response read by the underground: 0 none, 1 counterinsurgency, 2 a crackdown that backfired. */
    int repression(){
        if("Crackdown backfired".equals(response))return 2;
        return "Counterinsurgency".equals(response)?1:0;
    }
    boolean earnsRecognition(){
        return free && "Independence".equals(result) && recognized!=null && network && rapport>0;
    }
    /**
     * The settlement an opposition victory imposes, from the movement's platform tag. If the player's organization
     * led the rising, Rebels.settle overrides this with the player's objective, because only it knows the org.
     * A war without an organized movement (no platform) settles as Independence, as the empty wings did before.
     */
    String oppositionSettlement(){
        if(damage>=Bars.RUIN)return "Fragmentation";
        if(damage>=Bars.FRACTURE)return "Independence";
        return "Reform".equals(platform)?"Reform":"Independence";
    }
    /**
     * Whether a settlement gives the movement what it fought for: a world of its own, a government brought down in
     * battle, or the charter a Reform movement asked for. A charter handed to separatists as a compromise does not.
     */
    static boolean prevailed(String result,String victor,String platform){
        result=ending(result);
        if("Independence".equals(result)||"Fragmentation".equals(result)||"Reunification".equals(result))return true;
        return "Reform".equals(result)&&("Opposition".equals(victor)||"Reform".equals(platform));
    }
    void finish(String outcome,int cooldown){
        outcome=ending(outcome);
        finalWarningTurn=0;
        guardAid=0;result=outcome;truce=cooldown;war=false;hot=0;strain=0;
        reform="Reform".equals(outcome);
        free="Independence".equals(outcome)||"Fragmentation".equals(outcome);
        // A settlement spends the crowd whatever the outcome: one factor for every result keeps the ledger single.
        backed=support;
        support=cap(support*.18f);
        response="Settlement";slump=0;coalition=false;intel=false;backing=0;sponsor=null;ally=null;defected=false;
    }
    /**
     * Load migration for the retired compact and standing-order features. Both lost every player control when the
     * Board world page was retired, yet their monthly hooks kept running on old saves: standing orders charged fees
     * the player could not cancel and trade runs minted food and credits; compacts minted dues and stock. Clearing
     * them here leaves those hooks inert until a redesigned, ledger-backed compact exists. Idempotent; returns true
     * only when something was actually cleared, so the caller logs once per save.
     */
    boolean retireLegacyCompact(){
        boolean changed=order!=null||destination!=null||joined||stock!=0;
        order=null;destination=null;joined=false;stock=0;
        return changed;
    }
}

