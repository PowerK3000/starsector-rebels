package upa;

/**
 * What the player reads when a job ends through nobody's fault. The base game calls every such ending "Failed", which
 * reads as the player's own doing, so both kinds of job use these words instead.
 */
final class CalledOff {
    private CalledOff(){}
    static final String TITLE=" - Called Off";
    /** For a job saved after it had already ended, before the reason was kept. */
    static final String UNKNOWN="The job can't be done anymore, and nobody blames you.";

    private static String sentence(String why){return why+", so the job is off and nobody blames you.";}

    static String cell(CellJob.Kind kind,String planet,boolean homeGone,boolean relayGone,boolean contactLost){
        if(homeGone)return sentence("The port that asked for this is gone");
        if(relayGone)return sentence("The comm relay has been destroyed");
        if(contactLost)return sentence("The cell on "+planet+" can't be reached anymore");
        return sentence(switch(kind){
            case TRANSPORT -> "The prison transport slipped out of reach";
            case PAYROLL -> "The pay convoy never made the run";
            case FREIGHTER -> "The supply freighter never made the run";
            case HUNTER -> "The hired hunter has left on their own";
            default -> "Things changed on "+planet;});
    }

    /** The other world a job depended on. gone: collapsed or vanished; otherwise it has new rulers. */
    static String target(String planet,boolean gone){
        return sentence(gone?planet+" has collapsed":planet+" has changed hands");
    }

    static String government(GovJob.Kind kind,String planet,boolean homeGone,boolean newRulers){
        if(homeGone)return sentence("The office that hired you is gone");
        if(newRulers)return sentence(planet+" has changed hands");
        return sentence(switch(kind){
            case ESCORT -> "The prison transport never finished its run";
            case SUPPLIER -> "The smugglers' ship disappeared on its own";
            default -> "Things changed on "+planet;});
    }
}
