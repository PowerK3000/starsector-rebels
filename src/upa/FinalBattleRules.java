package upa;

/** Engine-free clock and outcome rules for the decisive battle. */
final class FinalBattleRules {
    static final int FIRST_MONTH=6, REPEAT_MONTHS=6, WARNING_MONTHS=1, LAST_MONTH=18;
    private FinalBattleRules(){}

    static boolean due(int age,float control,float damage,int turn,int lastLaunch){
        if(age>=LAST_MONTH)return false;
        if(lastLaunch>0)return turn-lastLaunch>=REPEAT_MONTHS-WARNING_MONTHS;
        return age>=FIRST_MONTH-WARNING_MONTHS||control>=80||control<=20||damage>=100;
    }
    static boolean launch(int warningTurn,int turn){return warningTurn>0&&turn-warningTurn>=WARNING_MONTHS;}
    /** Raided this month with fighters left but nothing to arm them with. Only in the first month the battle is due, so it can't be put off twice. */
    static boolean rearm(boolean raided,int fighters,int armed,int warningTurn,int turn){
        return raided&&fighters>=Muster.SMALLEST&&armed<Muster.SMALLEST&&turn-warningTurn==WARNING_MONTHS;
    }
    static boolean rising(float control){return control>=50;}
    /** Does this result close the war? {@code attacker} is Muster.settlement: null means nobody won. With the switch off, any decision does. */
    static boolean ends(Boolean attacker,boolean finalBattle){return attacker!=null&&(attacker||!finalBattle);}
    /**
     * An attack that fails does not end the war: Control moves this far toward the side that held, from
     * where it stood when the battle opened, and the struggle goes on. Enough that a network which holds from 30% can
     * rise next time, and a rising thrown back from 65% is hunted underground instead.
     */
    static final float HOLD=20;
    static float repelled(float opened,boolean opposition){return repelled(opened,opposition,HOLD);}
    static float repelled(float opened,boolean opposition,float shift){
        float from=Float.isFinite(opened)?opened:50;
        return Math.max(Muster.CONTROL_MIN,Math.min(Muster.CONTROL_MAX,from+(opposition?shift:-shift)));
    }
    static float tunnelWeapons(){return .75f;}
    static float tunnelDamage(float heavy,float total){
        if(!(total>0)||!Float.isFinite(total))return 1;
        return 1-(1-tunnelWeapons())*Math.max(0,Math.min(1,heavy/total));
    }
    static float garrisonShare(){return .4f;}
}
