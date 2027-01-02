package upa;

import java.util.*;

/**
 * The single ledger. Underground balances are earmarked sub-accounts of the organization's books, not a second
 * treasury: every credit or supply entering one names the account it left (Source), and every outflow names its
 * use. Only this class writes Underground.credits and Underground.supplies.
 *
 * Every posting also lands in per-Source and per-Use running totals on the administration, so that
 * total in - total out == balance can be audited at any time (reconciled()), and in a short journal of recent
 * entries that the field reports can quote. The balance methods are the frozen contract; Sanctuary and Rebels are
 * touched only by allocate(), so tests can drive everything else without the engine.
 */
final class Ledger {
    enum Source {
        TREASURY,       // player's organization funds (fleet credits), posted to State.allocated
        CHAPTER_GRANT,  // foreign patron grant from Council.month, diverted before it reaches the treasury
        SPONSOR_FUND,   // Politics.fund of an NPC movement's patron, debited when moved
        CONTRIBUTION,   // compact dues or stock (Politics.stock) at the same market, debited when moved
        AID_DELIVERY,   // supplies unloaded by a Routes aid convoy, credited instead of Politics.depot, never both
        FLEET_CARGO,    // supplies handed over by the player's fleet, removed from cargo first
        SUBSCRIPTION,   // bounded local collection, capped by Underground policy and the shared Donors pool; zero in a raided month, at war collected as if stability were Underground.WAR_STABILITY
        TRANSFER,       // another administration of the same movement, debited first
        REFUND,         // cancelled construction, returning what this administration itself paid
        PROCUREMENT     // supplies bought locally with this administration's own credits, spent first as Use.PROCUREMENT
        ,LOOT           // supplies and weapons a raid took from an industry
        ,PRODUCTION     // weapons a Hidden Arsenal made
        ,FIELD          // weapons brought home from a battle
        ,STORY          // won, bought or given in one of the war's monthly events
    }
    /**
     * Never remove or rename a constant: reconciled() sums over values(), so old books posted under a constant must
     * keep counting. RECRUITMENT (the old recruit fee and kit) and the s-UPKEEP supply key (rations) are no longer
     * posted after the facilities were merged and stay for that reason.
     */
    enum Use { UPKEEP, CONSTRUCTION, RECRUITMENT, MOBILIZATION, PROCUREMENT, SEIZURE, TRANSFER }

    /** Recent postings kept per administration; enough for a month's report without growing the save. */
    static final int JOURNAL=12;

    private Ledger(){}

    // ---- Balance contract ----

    /**
     * Fleet marines already removed from cargo join the reserve and are counted as marines (Personnel.marines), so
     * the hidden stores can show them apart from the locally raised militia.
     */
    static void volunteers(Underground u,int count){
        int n=u.personnel.enlistMarines(count);
        post(u,"p+"+Source.FLEET_CARGO,n,"+"+n+" marines",Source.FLEET_CARGO.name(),"Fleet detachment");
    }
    /** People a war event brought in, marines already trained. The caller keeps them within the willing crowd. */
    static int join(Underground u,int n,boolean marines,String memo){
        n=marines?u.personnel.enlistMarines(n):u.personnel.recruit(n);
        if(n>0)post(u,"p+"+Source.STORY,n,"+"+n+(marines?" marines":" fighters"),Source.STORY.name(),memo);
        return n;
    }
    /** People a war event cost: gone home of their own accord, or arrested and killed. */
    static int leave(Underground u,int n,boolean willingly,String memo){
        n=willingly?u.personnel.demobilize(n):u.personnel.lose(n);
        if(n>0)post(u,"p-"+Source.STORY,n,"-"+n+" fighters",Source.STORY.name(),memo);
        return n;
    }
    static void equip(Underground u,int crates){equip(u,Source.FLEET_CARGO,crates,"Heavy armaments");}
    static void equip(Underground u,Source from,int crates,String memo){
        if(crates<=0&&from!=Source.FLEET_CARGO)return;
        int n=2*crates;
        u.kits+=n;
        post(u,"k+"+from,n,"+"+weapons(n),from.name(),memo);
    }
    /** Crates of small arms, in a store of their own that is as large as the one for supplies. Returns the number taken. */
    static int arm(Underground u,int crates,boolean overflow,String memo){
        int n=Math.max(0,overflow?crates:Math.min(crates,rack(u)));
        u.rifles+=n;
        if(n>0)post(u,"r+",n,"+"+Words.count(n,"crate","crates")+" of small arms",Source.AID_DELIVERY.name(),memo);
        return n;
    }
    static int rack(Underground u){return u==null?0:Math.max(0,u.storage()-u.rifles);}
    static void hand(Underground u,int crates){
        int n=Math.max(0,Math.min(crates,u.rifles));
        u.rifles-=n;
        if(n>0)post(u,"r-",n,"-"+Words.count(n,"crate","crates")+" of small arms",Use.MOBILIZATION.name(),"Handed out to recruits");
    }
    /** Gunmen who joined the cell. They train for a month or two before they are Insurgents (Personnel.train). */
    static int hire(Underground u,int n,float experience,Source from,String memo){
        n=u.personnel.enlistGunmen(n,experience);
        if(n>0)post(u,"p+"+from,n,"+"+n+" Gunmen",from.name(),memo);
        return n;
    }
    /** Kits lost in a raid or seized by one. Never more than the store holds. */
    static void loseKits(Underground u,Use use,int n,String memo){
        n=Math.min(n,u.kits);
        if(n<=0)return;
        u.kits-=n;
        post(u,"k-"+use,n,"-"+weapons(n),use.name(),memo);
    }
    static void issue(Underground u,int n){
        if(n<=0)return;
        u.kits-=n;
        post(u,"k-"+Use.MOBILIZATION,n,"-"+weapons(n),Use.MOBILIZATION.name(),"Column equipment");
    }
    /** Adds credits that have already been removed from the named source. Returns the amount posted. */
    static int depositCredits(Underground u,Source from,int amount,String memo){
        if(u==null||from==null||amount<=0)return 0;
        if(u.credits>Integer.MAX_VALUE-amount)amount=Integer.MAX_VALUE-u.credits;
        if(amount<=0)return 0;
        u.credits+=amount;
        post(u,"c+"+from.name(),amount,"+"+amount+" credits",from.name(),memo);
        return amount;
    }
    /** All or nothing. Never lets a balance go negative. */
    static boolean spendCredits(Underground u,Use use,int amount,String memo){
        if(u==null||use==null||amount<0||amount>u.credits)return false;
        if(amount==0)return true;
        u.credits-=amount;
        post(u,"c-"+use.name(),amount,"-"+amount+" credits",use.name(),memo);
        return true;
    }
    /** Adds supplies up to storage; returns the number accepted so callers can leave the rest at the source. */
    static int depositSupplies(Underground u,Source from,int units,String memo){
        if(u==null||from==null||units<=0)return 0;
        int accepted=Math.max(0,Math.min(units,room(u)));
        if(accepted==0)return 0;
        u.supplies+=accepted;
        post(u,"s+"+from.name(),accepted,"+"+accepted+" supplies",from.name(),memo);
        return accepted;
    }
    /** What a gun run brought in. It all stays, past the storage limit if it has to: the network asked for it. */
    static void stackSupplies(Underground u,int units,String memo){
        if(u==null||units<=0)return;
        u.supplies+=units;
        post(u,"s+"+Source.AID_DELIVERY.name(),units,"+"+units+" supplies",Source.AID_DELIVERY.name(),memo);
    }
    /** Mission goods already removed from cargo: store what fits and distribute the rest immediately. */
    static void deliverSupplies(Underground u,int units,String memo){
        if(u==null||units<=0)return;
        int stored=depositSupplies(u,Source.FLEET_CARGO,units,memo);
        int distributed=units-stored;
        if(distributed>0){
            post(u,"s+"+Source.FLEET_CARGO,distributed,"+"+distributed+" supplies",Source.FLEET_CARGO.name(),memo);
            post(u,"s-"+Use.MOBILIZATION,distributed,"-"+distributed+" supplies",Use.MOBILIZATION.name(),"Distributed to local supporters");
        }
    }
    static boolean spendSupplies(Underground u,Use use,int units,String memo){
        if(u==null||use==null||units<0||units>u.supplies)return false;
        if(units==0)return true;
        u.supplies-=units;
        post(u,"s-"+use.name(),units,"-"+units+" supplies",use.name(),memo);
        return true;
    }
    /** Free storage for supplies. Callers debit their source by at most this much before depositing. */
    static int room(Underground u){
        return u==null?0:Math.max(0,u.storage()-u.supplies);
    }

    /**
     * Player only: moves credits from the organization's funds into an administration. Returns null on success
     * or a refusal that reads as a field report.
     */
    static String allocate(Underground u,int amount){
        if(u==null||!u.command())return "No contact with this network.";
        if(u.frozen)return "The world has just changed hands and the network is in hiding. Any money we sent now would be seized.";
        if(amount<=0)return "Nothing to send.";
        var credits=Sanctuary.cargo().getCredits();
        if(credits.get()<amount)return "Our accounts cannot cover the transfer.";
        // The treasury is debited before the deposit, so a failure in between can lose money but never mint it.
        credits.subtract(amount);
        Rebels.data().allocated+=amount;
        int posted=depositCredits(u,Source.TREASURY,amount,"Handed over by you");
        if(posted!=amount){
            // Only reachable at the integer ceiling: return the unposted part rather than losing it.
            credits.add(amount-posted);
            Rebels.data().allocated-=amount-posted;
        }
        return null;
    }

    /** The name players know a world by; its id only when the world is gone or no campaign is loaded. */
    private static String world(String id){
        var sector=com.fs.starfarer.api.Global.getSector();
        var market=sector==null||sector.getEconomy()==null?null:sector.getEconomy().getMarket(id);
        return market==null?id:market.getName();
    }
    /**
     * Moves credits and supplies between two administrations of one movement on different worlds. No facility is
     * needed since the Communications Centre was retired: sister chapters share automatically.
     * Supplies are limited to the receiver's free storage; the sender is debited first.
     * Returns null when sent, otherwise a refusal.
     */
    static String transfer(Underground from,Underground to,int credits,int supplies){
        if(from==null||to==null||from==to)return "No sister cell answers.";
        if(!from.movement.equals(to.movement))return "That network answers to another movement.";
        if(from.market.equals(to.market))return "Both networks share one world. Nothing needs to move.";
        if(from.frozen||to.frozen)return "One of the networks has gone to ground. The courier was turned back.";
        credits=Math.max(0,credits);
        supplies=Math.max(0,Math.min(supplies,room(to)));
        if(credits==0&&supplies==0)return "Nothing to send.";
        if(credits>from.credits||supplies>from.supplies)return "The sending network cannot cover the transfer.";
        String memo="Transfer to "+world(to.market);
        if(!spendCredits(from,Use.TRANSFER,credits,memo)||!spendSupplies(from,Use.TRANSFER,supplies,memo))
            throw new IllegalStateException("Ledger transfer debit failed after its own checks for "+from.key());
        depositCredits(to,Source.TRANSFER,credits,"Transfer from "+world(from.market));
        int got=depositSupplies(to,Source.TRANSFER,supplies,"Transfer from "+world(from.market));
        if(got!=supplies)throw new IllegalStateException("Ledger transfer storage changed mid-posting for "+to.key());
        return null;
    }

    /** What left a cell before its world was decivilized. The caller removes the emptied record. */
    static final class CollapseRelease {
        int creditsMoved, suppliesMoved, creditsLost, suppliesLost, kitsLost, fightersLost;
    }

    /** Record destroyed equipment under the existing kit outflow account with an accurate loss memo. */
    private static void loseKitsOnCollapse(Underground u,int n){
        if(n<=0)return;
        u.kits-=n;
        post(u,"k-"+Use.MOBILIZATION,n,"-"+weapons(n)+" lost",Use.MOBILIZATION.name(),"Lost with "+u.market);
    }

    /**
     * Empty a doomed cell through the same books used for ordinary transfers. Sister cells take what they can;
     * the player's remaining cash and supplies return to the fleet treasury. An NPC patron fund can hold credits,
     * but has no supply account. Unreceivable assets are posted as losses, never left in an orphaned cell.
     */
    static CollapseRelease releaseOnCollapse(Underground from,Politics movement){
        return releaseOnCollapse(from,movement,Rebels.cells().values());
    }
    /** Explicit recipients let the same release be checked without a running sector. */
    static CollapseRelease releaseOnCollapse(Underground from,Politics movement,Iterable<Underground> sisters){
        if(from==null)throw new IllegalArgumentException("No cell to release");
        CollapseRelease result=new CollapseRelease();
        String memo="Lost with "+world(from.market);
        for(Underground to:sisters){
            if(to==null||to==from||!from.movement.equals(to.movement)||from.market.equals(to.market)||to.frozen)continue;
            int cash=(int)Math.min((long)from.credits,Math.max(0L,(long)Integer.MAX_VALUE-to.credits));
            int stock=Math.min(from.supplies,room(to));
            if(cash==0&&stock==0)continue;
            // Collapse is a forced closure, including a frozen sender. Debit before either destination posts.
            if(!spendCredits(from,Use.TRANSFER,cash,"Collapse transfer to "+world(to.market))
                ||!spendSupplies(from,Use.TRANSFER,stock,"Collapse transfer to "+world(to.market)))
                throw new IllegalStateException("Collapse transfer debit failed for "+from.key());
            if(depositCredits(to,Source.TRANSFER,cash,"Collapse transfer from "+world(from.market))!=cash
                ||depositSupplies(to,Source.TRANSFER,stock,"Collapse transfer from "+world(from.market))!=stock)
                throw new IllegalStateException("Collapse transfer deposit changed for "+to.key());
            result.creditsMoved+=cash;
            result.suppliesMoved+=stock;
        }
        if(from.command()){
            int cash=from.credits;
            if(cash>0){
                if(!spendCredits(from,Use.TRANSFER,cash,"Returned to movement treasury"))throw new IllegalStateException("Collapse cash debit failed");
                Sanctuary.cargo().getCredits().add(cash);
                Rebels.data().allocated=Math.max(0,Rebels.data().allocated-cash);
                result.creditsMoved+=cash;
            }
            int stock=from.supplies;
            if(stock>0){
                if(!spendSupplies(from,Use.TRANSFER,stock,"Returned to movement stores"))throw new IllegalStateException("Collapse supply debit failed");
                Sanctuary.cargo().addSupplies(stock);
                result.suppliesMoved+=stock;
            }
        }else if(movement!=null&&from.movement.equals(movement.cell)){
            int cash=(int)Math.min((long)from.credits,Math.max(0L,(long)Integer.MAX_VALUE-movement.fund));
            if(cash>0){
                if(!spendCredits(from,Use.TRANSFER,cash,"Returned to the backer"))throw new IllegalStateException("Collapse patron debit failed");
                movement.fund+=cash;
                result.creditsMoved+=cash;
            }
        }
        result.creditsLost=from.credits;
        result.suppliesLost=from.supplies;
        if(!spendCredits(from,Use.SEIZURE,result.creditsLost,memo)
            ||!spendSupplies(from,Use.SEIZURE,result.suppliesLost,memo))
            throw new IllegalStateException("Collapse loss debit failed");
        result.kitsLost=Math.max(0,from.kits);
        loseKitsOnCollapse(from,result.kitsLost);
        result.fightersLost=from.personnel.reserve+from.personnel.committed;
        from.personnel.lose(from.personnel.reserve);
        from.personnel.release(from.personnel.committed,0,0);
        from.fieldKits=0;
        hand(from,from.rifles);
        if(!reconciled(from)||!from.personnel.balanced())throw new IllegalStateException("Collapse release unbalanced for "+from.key());
        return result;
    }

    // ---- Audit ----

    static long credited(Underground u,Source s){return total(u,"c+"+s.name());}
    static long debited(Underground u,Use s){return total(u,"c-"+s.name());}
    static long stocked(Underground u,Source s){return total(u,"s+"+s.name());}
    static long drawn(Underground u,Use s){return total(u,"s-"+s.name());}
    /** Number of postings ever made under a key such as "c+SUBSCRIPTION"; proves each inflow posts once. */
    static long postings(Underground u,String key){return total(u,"#"+key);}

    static long kitsIn(Underground u){long n=0;for(Source s:Source.values())n+=total(u,"k+"+s.name());return n;}
    static long kitsOut(Underground u){long n=0;for(Use s:Use.values())n+=total(u,"k-"+s.name());return n;}
    static long creditsIn(Underground u){long n=0;for(Source s:Source.values())n+=credited(u,s);return n;}
    static long creditsOut(Underground u){long n=0;for(Use s:Use.values())n+=debited(u,s);return n;}
    static long suppliesIn(Underground u){long n=0;for(Source s:Source.values())n+=stocked(u,s);return n;}
    static long suppliesOut(Underground u){long n=0;for(Use s:Use.values())n+=drawn(u,s);return n;}

    /** True when both balances are non-negative and equal everything posted in minus everything posted out. */
    static boolean reconciled(Underground u){
        return u!=null&&u.kits>=0&&u.rifles>=0&&total(u,"r+")-total(u,"r-")==u.rifles&&kitsIn(u)-kitsOut(u)==u.kits&&u.credits>=0&&u.supplies>=0
            &&creditsIn(u)-creditsOut(u)==u.credits&&suppliesIn(u)-suppliesOut(u)==u.supplies;
    }
    /** Most recent postings first. Never null. */
    static List<String> journal(Underground u){
        if(u==null||u.journal==null)return Collections.emptyList();
        List<String> out=new ArrayList<>(u.journal.size());
        // Entries saved by earlier versions still count in kits.
        for(String entry:u.journal){
            var old=OLD_KITS.matcher(entry);
            out.add(old.find()?old.replaceFirst("  "+old.group(1)+weapons(Integer.parseInt(old.group(2)))):entry);
        }
        return Collections.unmodifiableList(out);
    }
    private static final java.util.regex.Pattern OLD_KITS=java.util.regex.Pattern.compile("  ([+-])(\\d+) kits");
    /** The books count kits, two to a heavy weapon. Rounded up so that an odd kit never reads as nothing. */
    private static String weapons(int kits){
        return Words.count((kits+RaidRules.KITS_PER_WEAPON-1)/RaidRules.KITS_PER_WEAPON,"heavy weapon","heavy weapons");
    }

    // ---- Internals ----

    static long total(Underground u,String key){
        if(u==null||u.books==null)return 0;
        Long n=u.books.get(key);
        return n==null?0:n;
    }
    private static void post(Underground u,String key,int amount,String what,String account,String memo){
        // Saves made before these fields existed load them as null: XStream does not run field initializers.
        if(u.books==null)u.books=new HashMap<>();
        if(u.journal==null)u.journal=new ArrayList<>();
        u.books.merge(key,(long)amount,Long::sum);
        u.books.merge("#"+key,1L,Long::sum);
        u.journal.add(0,"Month "+Math.max(0,u.last)+"  "+what+"  "+account.toLowerCase(Locale.ROOT).replace('_',' ')
            +(memo==null||memo.isEmpty()?"":"  "+memo));
        while(u.journal.size()>JOURNAL)u.journal.remove(u.journal.size()-1);
    }
}
