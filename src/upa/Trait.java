package upa;

/**
 * World traits and their monthly effects. Engine-free, so the long trials use exactly these rules.
 * The constant names are saved in market memory: never rename or remove one.
 */
enum Trait {
    NONE(0,0,0,0,null,null),
    OCCUPIED(.2f,0,0,0,"upa_trait_occupied","Loyalty falls a little faster here in peacetime."),
    DEVOUT(-.15f,0,0,1,"upa_trait_devout","Loyalty falls more slowly here. War damage recedes a little faster during recovery."),
    CROWDED(.1f,0,.3f,0,"upa_trait_crowded","Loyalty falls a little faster here. War damage builds up faster."),
    FACTORY(.15f,.25f,0,0,"upa_trait_factory","Loyalty falls a little faster here. In a civil war the rebels slowly gain Control."),
    GARRISON(-.1f,-.5f,0,0,"upa_trait_garrison","Loyalty falls more slowly here. In a civil war the government slowly gains Control."),
    HARSH(0,0,.4f,-1,"upa_trait_harsh","War damage builds up faster here and recedes more slowly during recovery."),
    FARMING(-.1f,0,0,2,"upa_trait_farming","Loyalty falls more slowly here. War damage recedes faster during recovery."),
    MINING(0,.25f,-.4f,0,"upa_trait_mining","In a civil war the rebels slowly gain Control. War damage builds up more slowly.");

    /** Monthly Support in peace, Control and Damage in war, extra Damage healed in recovery. */
    final float support,control,damage,heal;
    /** Market condition that shows this trait, and the line its tooltip adds. Null for NONE. */
    final String condition,effect;
    Trait(float support,float control,float damage,float heal,String condition,String effect){
        this.support=support;this.control=control;this.damage=damage;this.heal=heal;
        this.condition=condition;this.effect=effect;
    }

    /** Hazard rating from which a world counts as harsh. */
    static final float HARSH_HAZARD=1.75f;

    /** The first that fits wins, so a world has one trait and the same facts always give the same one. */
    static Trait derive(boolean occupied,boolean devout,int size,boolean factory,boolean garrison,float hazard,boolean farming,boolean mining){
        if(occupied)return OCCUPIED;
        if(devout)return DEVOUT;
        if(size>=6)return CROWDED;
        if(factory)return FACTORY;
        if(garrison)return GARRISON;
        if(hazard>=HARSH_HAZARD)return HARSH;
        if(farming)return FARMING;
        if(mining)return MINING;
        return NONE;
    }

    /**
     * The trait kept in a market's memory, or null when it has to be derived again. Occupation comes and goes, so it
     * is never kept; a save that stored it gets the underlying trait worked out.
     */
    static Trait stored(String saved){
        if(saved==null)return null;
        Trait trait=valueOf(saved);
        return trait==OCCUPIED?null:trait;
    }
    /** What the world shows today: occupation covers the underlying trait and lifts when the world is freed. */
    static Trait current(Trait underlying,boolean occupied){return occupied?OCCUPIED:underlying;}

    /**
     * Applied after Politics.step. A trait never ends a war on its own: Control and Damage stop one point short of the
     * marks that settle it, and the next step decides.
     * @param wasWar whether the war was already running before this month's step
     */
    void month(Politics v,boolean wasWar){
        if(this==NONE||v==null)return;
        if(v.war){
            if(!wasWar)return;
            if(v.control>0&&v.control<100)v.control=Math.max(1,Math.min(99,v.control+control));
            if(v.damage<Bars.RUIN)v.damage=Math.max(0,Math.min(Bars.RUIN-1,v.damage+damage));
        }else if(v.truce>0){
            if(v.damage>0)v.damage=Politics.cap(v.damage-heal);
        }else if(!wasWar){
            v.support=Politics.cap(Politics.fin(v.support)+support);
        }
    }
}
