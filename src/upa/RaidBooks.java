package upa;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Random;
import java.util.function.DoubleConsumer;
import upa.RaidRules.Danger;
import upa.RaidRules.Force;

/**
 * What a raid does to a network's books, for both directions, and what its facilities produce. Engine-free: the world
 * outside arrives as a Site and garrison damage leaves through it, so tests drive the same code the game does.
 */
final class RaidBooks {
    private RaidBooks(){}

    /** Months are 30 days here, as in every other day-to-month conversion the underground makes. */
    static final int MONTH=30;
    /** Militia trained into Insurgents each month per Training level, and weapons per month as a share of the garrison. */
    static final float RETRAIN=.08f, ARSENAL=.01f;
    /**
     * Where home production stops: trained fighters as a share of the reserve per Training level, and fighters in reserve per
     * weapon the Arsenal keeps. Without a ceiling a network left alone for two years outguns any garrison. Marines and
     * weapons from the fleet, black-market aid or a theft may go past both.
     */
    static final float MARINES=.08f;
    static final int FIGHTERS_PER_WEAPON=100;
    /** Experience a month of training gives per level, and where it stops: beyond that only fighting teaches. */
    static final float DRILL=.03f, DRILL_CEILING=.25f;
    /**
     * Small arms. A crate arms six recruits, who train with what they were given even without a Training Center. Both
     * the monthly share and the ceiling grow with the center, and stop well short of everyone.
     */
    static final int ARMED_PER_CRATE=6;
    static final float RIFLES=.05f, RIFLED=.25f;
    /** Recruits that crates turn into Insurgents this month. */
    static int rifled(int militia,int trained,int reserve,int crates,int training){
        int room=Math.max(0,(int)(reserve*RIFLED*(1+training))-trained);
        long most=Math.min((long)Math.max(0,crates)*ARMED_PER_CRATE,Underground.ceilShare(militia,RIFLES*(1+training)));
        return (int)Math.max(0,Math.min(Math.min(most,room),militia));
    }
    /** Share of stored supplies and weapons each government team carries off. */
    static final float SEIZE=.05f;
    /** What a warning from the Safe Houses leaves of the raid: half the teams, half the fighters caught. */
    static final float WARNED=.5f;
    /** Facilities whose monthly output a raid can stop. Safe Houses produce nothing, so there is nothing to shut. */
    static final List<Facility> PRODUCERS=List.of(Facility.RECRUITMENT,Facility.TRAINING,Facility.DEPOT,Facility.PORT);

    /** The world as a raid sees it. wear takes the share of the whole garrison lost. */
    record Site(float garrison,float hazard,RaidRules.Units units,DoubleConsumer wear){}

    /** One line of world news, kept on the network until the game side posts it. */
    record News(String head,String line){}

    static Force force(Underground u){
        return RaidRules.muster(u.personnel.militia(),u.personnel.marines,u.kits,u.supplies,u.armedPerSupply(),u.personnel.skill());
    }

    /**
     * Sends a force out and books its losses: supplies arm it, then the dead and the weapons lost with them leave.
     * Returns the fighters lost, or -1 when the stores no longer cover the force, in which case nothing has changed.
     */
    static int sortie(Underground u,Force f,float rate){
        if(!Ledger.spendSupplies(u,Ledger.Use.MOBILIZATION,f.supplies(u.armedPerSupply()),"Raid equipment"))return -1;
        int marines=Math.round(f.marines()*rate), militia=Math.round(f.militia()*rate);
        Ledger.loseKits(u,Ledger.Use.MOBILIZATION,Math.round(f.weapons()*rate)*RaidRules.KITS_PER_WEAPON,"Lost on a raid");
        int lost=u.personnel.fall(militia,marines);
        // Those who went and came back are the ones who learned something.
        u.personnel.learn((int)((f.marines()-marines)*(long)u.personnel.insurgents/Math.max(1,u.personnel.marines)),Personnel.RAID,1);
        return lost;
    }

    /**
     * A government raid on the network, in place of Underground.sweep's percentage roll. force scales the part of the
     * garrison sent, so a clumsy crackdown stays weaker than a purge. Exposure decides which facility is found; with
     * none found the raid lands on a hideout and only the stores suffer. False, changing nothing, when this month
     * already had its raid or none can be made (no garrison estimate, or a ground battle under way).
     */
    static boolean government(Underground u,int period,String opening,float force,Random r){
        if(r==null||u.raidTurn==period)return false;
        Site s=u.government.get();
        if(s==null)return false;
        float sent=Math.min(1,RaidRules.SITE*Math.max(0,force));
        Force home=force(u);
        float e=RaidRules.effectiveness(s.garrison()*sent,home.strength(s.units(),false,u.level(Facility.TRAINING)));
        if(!Float.isFinite(e))return false;
        float prepared=RaidRules.prepared(period,u.raidTurn+1,u.raidBefore);
        u.raidBefore=u.raidTurn+1;
        u.raidTurn=period;
        int cover=u.level(Facility.SAFE_HOUSES);
        boolean warned=r.nextFloat()<.25f*cover;
        Facility hit=find(u,r);
        int teams=RaidRules.teams(e);
        if(warned)teams=(int)(teams*WARNED);
        // Safe Houses make the ground more dangerous for the raiders, never for the people they shelter.
        s.wear().accept(sent*RaidRules.losses(Danger.MEDIUM.raise(cover),s.hazard(),e,0,prepared));
        if(!Ledger.spendSupplies(u,Ledger.Use.MOBILIZATION,home.supplies(u.armedPerSupply()),"Defended the network"))
            throw new IllegalStateException("Ledger refused checked raid supplies for "+u.key());
        float rate=RaidRules.losses(Danger.MEDIUM,s.hazard(),1-e,0,0)*(warned?WARNED:1);
        int lost=u.personnel.lose(Math.round(u.personnel.reserve*rate));
        int goods=(int)(u.supplies*SEIZE*teams), weapons=(int)(u.kits/RaidRules.KITS_PER_WEAPON*SEIZE*teams);
        if(!Ledger.spendSupplies(u,Ledger.Use.SEIZURE,goods,"Seized in a raid"))
            throw new IllegalStateException("Ledger refused a checked seizure for "+u.key());
        Ledger.loseKits(u,Ledger.Use.SEIZURE,weapons*RaidRules.KITS_PER_WEAPON,"Seized in a raid");
        int days=0;
        if(hit!=null&&teams>0){
            days=RaidRules.days(Danger.MEDIUM.raise(cover),teams,u.shutDays(hit));
            if(u.shut==null)u.shut=new LinkedHashMap<>();
            u.shut.merge(hit.name(),days,Integer::sum);
        }
        u.exposure=Math.max(0,u.exposure)/2;

        StringBuilder text=new StringBuilder(opening);
        if(warned)text.append(" Our lookouts saw them coming, and most of the organizers got out in time.");
        if(teams==0)text.append(" Our fighters threw them back.");
        List<String> taken=new ArrayList<>();
        if(goods>0)taken.add(goods+" supplies");
        if(weapons>0)taken.add(weapons==1?"one heavy weapon":weapons+" heavy weapons");
        if(!taken.isEmpty())text.append(" They seized ").append(String.join(" and ",taken)).append('.');
        if(days>0)text.append(" The ").append(hit.title).append(" is shut for ").append(days).append(" days.");
        if(lost>0)text.append(fallen(lost));
        if(taken.isEmpty()&&days==0&&lost==0&&teams>0)text.append(" They found little of value.");
        u.report=text.toString();
        u.dispatch=new News(days>0?"Facility raided":teams>0?"Network raided":"Raid repelled",u.report);
        return true;
    }
    static String fallen(int lost){return lost==1?" One fighter was lost.":" "+String.format("%,d",lost)+" fighters were lost.";}
    /** Each producing facility is found with a chance equal to exposure; one of those found is raided. */
    private static Facility find(Underground u,Random r){
        List<Facility> found=new ArrayList<>();
        for(Facility f:PRODUCERS)if(u.level(f)>0&&r.nextInt(100)<u.exposure)found.add(f);
        return found.isEmpty()?null:found.get(r.nextInt(found.size()));
    }

    /**
     * Month end output of the facilities. People come first, then Insurgents, then weapons, because each
     * needs the one before. The Rallying Point's recruits and the port's supplies are the existing recruit and
     * procure steps; this adds the Insurgents and the weapons. Runs whether or not raids are on.
     */
    static void produce(Underground u,int turn,float support,int size,StringBuilder news){
        int training=u.level(Facility.TRAINING);
        if(training>0){
            int room=Math.max(0,(int)(u.personnel.reserve*MARINES*training)-u.personnel.marines);
            int n=u.personnel.promote(Math.min(room,(int)Underground.ceilShare(u.personnel.militia(),RETRAIN*training*u.open(Facility.TRAINING))));
            if(n>0)news.append(n==1?"One fighter":String.format("%,d fighters",n)).append(" finished training. ");
            u.personnel.learn(Integer.MAX_VALUE,DRILL*training*u.open(Facility.TRAINING),DRILL_CEILING*training);
        }
        int armed=rifled(u.personnel.militia(),u.personnel.marines,u.personnel.reserve,u.rifles,training);
        if(armed>0){
            Ledger.hand(u,(armed+ARMED_PER_CRATE-1)/ARMED_PER_CRATE);
            u.personnel.promote(armed);
            news.append("Small arms went to ").append(Words.count(armed,"recruit","recruits")).append(armed==1?", who is an Insurgent now. ":", who are Insurgents now. ");
        }
        if(u.level(Facility.DEPOT)>=2){
            int room=Math.max(0,u.personnel.reserve/FIGHTERS_PER_WEAPON-Math.max(0,u.kits)/RaidRules.KITS_PER_WEAPON);
            int n=Math.min(room,RaidRules.due(turn,ARSENAL*Muster.garrison(size)*u.open(Facility.DEPOT)));
            if(n>0){
                Ledger.equip(u,Ledger.Source.PRODUCTION,n,"Hidden Arsenal");
                news.append("The Hidden Arsenal finished ").append(n==1?"one heavy weapon":n+" heavy weapons").append(". ");
            }
        }
    }
    /** Starts a month: works out how much of it each facility is shut for, and runs the clocks down. */
    static void age(Underground u){
        u.stopped=null;
        if(u.shut==null||u.shut.isEmpty())return;
        u.stopped=new HashMap<>();
        for(String name:new ArrayList<>(u.shut.keySet())){
            int left=u.shut.get(name);
            u.stopped.put(name,Math.max(0,Math.min(MONTH,left)));
            if(left<=MONTH)u.shut.remove(name);else u.shut.put(name,left-MONTH);
        }
    }
}
