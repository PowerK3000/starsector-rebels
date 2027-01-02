package upa;

/**
 * Clandestine facilities of an underground administration. They never appear on the public industry list or
 * construction queue. The art id names a vanilla industry whose spec image is borrowed for presentation only.
 * Saves store these by constant name: never rename or remove a constant, only append or retire.
 * Owner: administration lane. Presentation reads title, art and use; prices are read through Underground.
 *
 * Prices are the first level; Underground scales credits and supplies by (1 + current level) and build time by
 * one month per level. Stable worlds can sustain a mature network from subscriptions. War, raids and
 * weak support still make that network dependent on external aid.
 *
 * One job each, two levels each. The port is the fifth. Safe Houses keep the network hidden,
 * Recruitment sets how fast the willing take the oath, Training how well they fight and how many wounded return, the
 * Depot how many a council can keep fed and what it can store, the port what reaches the network from outside. The five other constants are retired, not removed:
 * saves, ledger keys and stale ghost industries still name them. A retired constant has max 0 and upkeep 0, can never
 * be built, and Underground.migrate() folds its levels into the facility that absorbed it (into()) on load. Titles and
 * prices of retired constants stay so old messages and refunds still read correctly.
 */
enum Facility {
    COUNCIL("Network Headquarters","population","Retired: the network no longer needs a building of its own.",800,3,2,0,0,true),
    SAFE_HOUSES("Safe Houses","commerce","Adds Cover, which makes the network harder to find. Raids do less damage, and each level improves the chance of a warning before one. The Stronghold also launches Broadswords and Warthogs in ground battles.",1000,4,2,40,2,false),
    RECRUITMENT("Rallying Point","militarybase","Recruits join faster. Each level fills another tenth of the Depot's open places every month.",800,2,1,30,2,false),
    TRAINING("Training Center","grounddefenses","Turns militia into Insurgents each month. Fighters deal 15% more damage per level, and a fifth of battle casualties per level return to service.",1200,6,2,50,2,false),
    DEPOT("Underground Depot","waystation","With each level the network can keep another third of the people willing to fight, and store more supplies. The Hidden Arsenal also makes heavy weapons, which need two marines each.",1000,8,2,40,2,false),
    INTELLIGENCE("Intelligence Cell","patrolhq","Retired: folded into Safe Houses.",1000,2,1,0,0,true),
    MEDICAL("Medical Center","cryorevival","Retired: folded into Training.",900,4,1,0,0,true),
    COMMUNICATIONS("Communications Center","highcommand","Retired: sister cells now share funds automatically.",1200,2,1,0,0,true),
    WORKSHOP("Underground Workshop","lightindustry","Retired: folded into the Depot.",1200,8,1,0,0,true),
    PORT("Smugglers' Dock","spaceport","Half again as many recruits join each month, or 80% more at the second level. Smugglers bring in more supplies, and sister networks with a port share theirs. The traffic raises exposure.",1000,6,2,40,2,false);

    /** The facilities a council can build, in display order. Every economy loop iterates this, never values(). */
    static final Facility[] BUILT={SAFE_HOUSES,RECRUITMENT,TRAINING,DEPOT,PORT};

    final String title, art, use;
    final int credits, supplies, months, upkeep, max;
    /** True for a constant kept only for save compatibility: never built, never charged, folded on load. */
    final boolean retired;
    Facility(String title,String art,String use,int credits,int supplies,int months,int upkeep,int max,boolean retired){
        this.title=title;this.art=art;this.use=use;
        this.credits=credits;this.supplies=supplies;this.months=months;this.upkeep=upkeep;this.max=max;this.retired=retired;
    }
    /**
     * The live facility whose level a retired one's level folds into, or null when its levels are simply dropped
     * (the Council's slots and Communications' transfers no longer need a building). A live facility returns itself.
     */
    Facility into(){
        switch(this){
            case INTELLIGENCE: return SAFE_HOUSES;
            case MEDICAL: return TRAINING;
            case WORKSHOP: return DEPOT;
            case COUNCIL: case COMMUNICATIONS: return null;
            default: return this;
        }
    }
}
