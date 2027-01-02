package upa;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import java.util.Map;
import static upa.Rebels.*;

/**
 * What the underground screen says about things the books already know: how long the fund lasts, where Exposure is
 * going, the training limits, and the one thing the Cell Leader would bring up. Reads only; it changes nothing.
 */
final class CellVoice {
    private CellVoice(){}

    enum Need{SLEEPER,QUIET,HIDING,BROKE,FOUND,PROJECT,FULL,UNARMED,WELL}
    static final Map<Need,String[]> LINES=Map.of(
        Need.SLEEPER,new String[]{"We're asleep. Nothing comes in and nothing goes out.","Everybody's gone home. Wake us when you want us."},
        Need.QUIET,new String[]{"Nobody's moving yet. We lie low for %s more.","It's too early to do anything. Give it %s."},
        Need.HIDING,new String[]{"There's new people in charge. We're keeping our heads down this month.","The government's changed. Nobody meets until it settles."},
        Need.BROKE,new String[]{"We can't make next month's bill. People are going to leave.","There isn't enough for next month. We need money."},
        Need.FOUND,new String[]{"They're getting close to us. I don't like it.","Somebody's been asking about us. We could be raided."},
        Need.PROJECT,new String[]{"We can afford work on the %s. Say the word.","There's money for the %s, if you want it."},
        Need.FULL,new String[]{"More want to join than we have room for.","I'm turning people away. We need somewhere to put them."},
        Need.UNARMED,new String[]{"Some of ours have nothing to carry. We need supplies.","We can't arm everybody. Send supplies when you can."},
        Need.WELL,new String[]{"All quiet. Nothing you need to do.","We're all right for now."});

    /** No room, and nowhere to build a Depot: a bigger one is not there to be asked for. */
    static final String[] NO_SITE={"More want to join than we have room for.","No room, and no free site for a Depot. Something would have to go."};

    // ---- Money ----
    /** Whole months the fund can still pay the bill in full; -1 when what comes in covers it. */
    static int runway(int credits,int bill,int income){
        return bill<=Math.max(0,income)?-1:Math.max(0,credits)/(bill-Math.max(0,income));
    }
    private static final String[] MONTHS={"less than a month","one month","two months","three months","four months","five months",
        "six months","seven months","eight months","nine months","ten months","eleven months","twelve months"};
    static String lasts(int months){return months<0?"pays its way":months<MONTHS.length?MONTHS[months]:"over a year";}
    /** What households are expected to give: the usual figure, or this council's share of it where others collect too. */
    static int income(Underground u,Politics v,MarketAPI m){
        if(u==null||v==null||m==null)return 0;
        int give=Underground.subscription(Politics.fin(v.support),m.getSize(),m.getStabilityValue(),v.war,false);
        return u.steady>0?Math.min(give,u.steady):give;
    }
    static boolean asleep(Underground u){return Underground.paused(u);}
    /** How long the fund lasts, in words; null for a sleeper cell, which pays nothing. */
    static String runwayWords(Underground u,MarketAPI m){
        return u==null||m==null||asleep(u)?null:lasts(runway(u.credits,u.upkeep(),income(u,data().worlds.get(u.market),m)));
    }
    static boolean shortNow(Underground u,MarketAPI m){
        return u!=null&&m!=null&&!asleep(u)&&runway(u.credits,u.upkeep(),income(u,data().worlds.get(u.market),m))==0;
    }
    static final String UNPAID="If the bill can't be paid, a tenth of the reserve leaves and building stops.";
    static String moneyHelp(Underground u,MarketAPI m){
        if(asleep(u))return "A sleeper cell pays no bill.";
        int months=runway(u.credits,u.upkeep(),income(u,data().worlds.get(u.market),m));
        return (months<0?"Households give enough to cover the bill. ":months==0?"The fund and what households give won't cover next month's bill. "
            :"At what households give now, the fund covers the bill for "+lasts(months)+". ")+UNPAID;
    }

    // ---- Exposure ----
    /** Exposure after the next month end: the month's own sum, with the government's present response. */
    static int next(int exposure,int heat,int hunted,int cover,int sheltered){
        return Math.max(0,Math.min(100,exposure+heat+hunted-cover-sheltered));
    }
    static int next(Underground u,MarketAPI m){
        Politics v=data().worlds.get(u.market);
        if(v==null||m==null||asleep(u))return u.exposure;
        int[] around=Raids.around(m);
        return next(u.exposure,u.heat(v.war,v.repression()),around[1],u.cover(),around[0]);
    }
    static String trend(int from,int to){
        return to>from?"rising "+(to-from)+" a month":to<from?"falling "+(from-to)+" a month":"holding";
    }
    /** Percent chance that next month brings a crackdown or a sweep, by the month end's own rolls. */
    static int chance(int exposure,int repression){
        double crack=repression==0?0:Math.min(1,(Underground.CRACKDOWN_FIND+exposure/2)/(repression==2?200.0:100.0));
        double sweep=Math.max(0,Math.min(1,(exposure-25)/200.0));
        return (int)Math.round(100*(crack+(1-crack)*sweep));
    }
    static String chanceHelp(Underground u,MarketAPI m){
        if(asleep(u))return "Nobody is looking for a sleeper cell.";
        Politics v=data().worlds.get(u.market);
        int then=next(u,m);
        return "Chance of a raid next month: about "+chance(then,v==null?0:v.repression())+"%.";
    }

    // ---- Training limits, counting marines as the rules do ----
    static int centerLimit(Underground u){return (int)(u.personnel.reserve*RaidBooks.MARINES*u.level(Facility.TRAINING));}
    static int armsLimit(Underground u){return (int)(u.personnel.reserve*RaidBooks.RIFLED*(1+u.level(Facility.TRAINING)));}
    static String trained(int now,int limit){
        return String.format("%,d of %,d trained.",now,limit)+(now>=limit&&now>0?" No more until the reserve grows.":"");
    }
    static String centerLine(Underground u){return "Training Center: "+trained(u.personnel.marines,centerLimit(u));}
    static String armsLine(Underground u){return "Small arms: "+trained(u.personnel.marines,armsLimit(u));}

    // ---- The Cell Leader ----
    static Need need(boolean asleep,boolean quiet,boolean hiding,boolean broke,boolean found,boolean project,boolean full,boolean unarmed){
        return asleep?Need.SLEEPER:quiet?Need.QUIET:hiding?Need.HIDING:broke?Need.BROKE:found?Need.FOUND:project?Need.PROJECT
            :full?Need.FULL:unarmed?Need.UNARMED:Need.WELL;
    }
    /** A project the player could order now; none while the network chooses its own or is already building. */
    static Facility project(Underground u){
        if(!u.command()||u.automatic||u.work!=null)return null;
        for(Facility f:Facility.BUILT)if(u.level(f)<f.max&&u.hasSite(f)&&u.credits>=u.cost(f)&&u.supplies>=u.goods(f))return f;
        return null;
    }
    /** The one most urgent thing, in the Cell Leader's words. The variant changes with the month, not with the frame. */
    static String line(Underground u,MarketAPI m){
        Politics v=data().worlds.get(u.market);
        int size=m==null?0:m.getSize();
        float support=v==null?0:Politics.fin(v.support);
        Facility project=project(u);
        int keep=u.keep(size,support);
        boolean full=keep>0&&u.enlisted()>=keep&&WardView.willing(v,size)>u.enlisted();
        Need need=need(asleep(u),WardView.hold()>0,u.frozen,shortNow(u,m),
            Math.max(u.exposure,next(u,m))>=WardView.VISIBLE_EXPOSURE,project!=null,full,u.armed().people()<u.personnel.reserve);
        int turn=data().turn+u.market.hashCode();
        String said=need==Need.FULL&&!u.hasSite(Facility.DEPOT)?pick(NO_SITE,turn):say(need,turn);
        return need==Need.QUIET?String.format(said,WardView.months(WardView.hold()))
            :need==Need.PROJECT?String.format(said,project.title):said;
    }
    static String say(Need need,int turn){return pick(LINES.get(need),turn);}
    private static String pick(String[] all,int turn){return all[Math.floorMod(turn,all.length)];}
}
