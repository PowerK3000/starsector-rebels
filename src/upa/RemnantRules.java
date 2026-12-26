package upa;

/** Engine-free decisions for a government's political remnant. */
final class RemnantRules {
    static final int FADE_MONTHS=120;
    static final int MONTHLY_GRANT=500;

    static boolean eligibleFaction(String id) {
        return id!=null&&!id.isEmpty()&&!id.startsWith("rebels_nation_")
            &&!"independent".equals(id)&&!"player".equals(id);
    }

    static boolean expired(int lastProgressMonth,int month) {
        return month-lastProgressMonth>=FADE_MONTHS;
    }

    static boolean shouldFall(boolean eligible,boolean ownsWorld,boolean nexAlive,boolean recorded) {
        return eligible&&!ownsWorld&&!nexAlive&&!recorded;
    }

    /** A world the fallen power held: founded by it, on our record as its own, or taken from it just now. */
    static boolean held(String id,String original,String recorded,String taken) {
        return id!=null&&(id.equals(original)||id.equals(recorded)||id.equals(taken));
    }

    static boolean shouldClose(boolean ownsWorld) { return ownsWorld; }

    /** A front that holds half its world keeps the old government's name alive. */
    static boolean progressed(float control) { return control>=Bars.RISE; }

    /** Share of the garrison a front ties down while Nexerelin's comeback fleet is on its way. */
    static float eases(float control) { return .25f*Math.max(0,Math.min(100,control))/100f; }

    static int monthlyGrant(boolean remnantSponsor) {
        return remnantSponsor?MONTHLY_GRANT:1500;
    }

    /** Never while a ground battle is running there: that battle already counts the front's fighters. */
    static boolean aidsResurgence(boolean remnant,boolean activeFront,boolean nexResurgence,
                                   boolean localBattle) {
        return remnant&&activeFront&&nexResurgence&&!localBattle;
    }
}
