package upa;

import java.util.ArrayList;

/**
 * Leading a nation, without the engine: one saved office for each nation the player helped to freedom, its treasury,
 * and the one decision a month its council brings.
 */
final class LeadRules {
    private LeadRules(){}

    /** Saved inside button choices only while a screen is up; names are still kept stable. */
    enum Decision {
        DEFENCES(60000,false,"Strengthen the defences"), ECONOMY(60000,false,"Invest in the economy"),
        RELIEF(30000,false,"Fund public relief"), ENVOY(20000,true,"Send an envoy"),
        PEACE(50000,true,"Make peace"), WAR(0,true,"Declare war"),
        RAID(60000,true,"Order a raid"), INVASION(150000,true,"Order an invasion");
        final int cost;
        /** It is aimed at another faction. */
        final boolean aimed;
        final String label;
        Decision(int cost,boolean aimed,String label){this.cost=cost;this.aimed=aimed;this.label=label;}
    }

    static final int INCOME_PER_SIZE=5000, FIRST_MONTHS=2, TREASURY_LIMIT=600000, RELIEF_MONTHS=6, RELIEF=2, HISTORY=8;
    /** Relations an envoy adds, and where peace and war leave two governments. */
    static final float ENVOY=.15f, PEACE_AT=-.25f, WAR_AT=-.6f, HOSTILE=-.5f;

    static final class Office {
        String slot, home;
        boolean leading, declined;
        int treasury;
        /** Months (Rebels' month counter) of the last decision, plus one; 0 = never. */
        int decided;
        /** The last month the relief money lasts; 0 = none. */
        int reliefUntil;
        ArrayList<String> history=new ArrayList<>();
        Office(String slot,String home){this.slot=slot;this.home=home;}
        void note(String s){
            if(history==null)history=new ArrayList<>();
            history.add(0,s);
            while(history.size()>HISTORY)history.remove(history.size()-1);
        }
    }

    static int income(int totalSize){return INCOME_PER_SIZE*Math.max(0,totalSize);}
    static void collect(Office o,int totalSize){o.treasury=Math.min(TREASURY_LIMIT,o.treasury+income(totalSize));}
    static void accept(Office o,int totalSize){
        o.leading=true;o.declined=false;
        o.treasury=Math.min(TREASURY_LIMIT,income(totalSize)*FIRST_MONTHS);
    }
    static boolean relieved(Office o,int turn){return o.leading&&o.reliefUntil>0&&turn<=o.reliefUntil;}

    /** Why the council cannot take this decision now, or null. */
    static String blocked(Office o,Decision d,int turn){
        if(!o.leading)return "You don't lead this nation.";
        if(o.decided==turn+1)return "The council has had your decision for this month.";
        if(o.treasury<d.cost)return "The treasury can't pay for this yet.";
        if(d==Decision.RELIEF&&relieved(o,turn))return "Relief is already being paid.";
        return null;
    }
    static void spend(Office o,Decision d,int turn,String record){
        o.treasury-=d.cost;o.decided=turn+1;
        if(d==Decision.RELIEF)o.reliefUntil=turn+RELIEF_MONTHS;
        o.note(record);
    }

    /** A nation's fleets and declarations leave its allies and the player's employer alone. An envoy may go to either. */
    static boolean spares(Decision d,boolean allied,boolean employer){
        return d==Decision.ENVOY||!allied&&(d==Decision.PEACE||!employer);
    }

    /** Whether a decision can be aimed at a government, given how the nation stands with it. */
    static boolean aims(Decision d,float relationship){
        return switch(d){
            case ENVOY -> relationship>HOSTILE&&relationship<1;
            case PEACE,RAID,INVASION -> relationship<=HOSTILE;
            case WAR -> relationship>HOSTILE;
            default -> false;
        };
    }
}
