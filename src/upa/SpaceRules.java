package upa;

/** Engine-free numbers of the war in space: convoys, pirates and the battle for orbit. */
final class SpaceRules {
    private SpaceRules(){}

    /**
     * Dice of their own for one world, month and question, so the campaign's shared generator rolls the same wars with
     * and without the fleets. Mixed first: java.util.Random started from neighbouring seeds gives neighbouring rolls.
     */
    static java.util.Random dice(String world,int turn,int question){
        long z=world.hashCode()*0x9E3779B97F4A7C15L+turn*0xC2B2AE3D27D4EB4FL+question*0x165667B19E3779F9L;
        z=(z^z>>>30)*0xBF58476D1CE4E5B9L;z=(z^z>>>27)*0x94D049BB133111EBL;
        return new java.util.Random(z^z>>>31);
    }

    // ---- Smugglers and suppression fleets, after Nexerelin's own rebellions ----
    /** Chance a month of each kind setting out, one of a kind at a time. Nexerelin sends them every four to five months. */
    static final float CONVOY_CHANCE=.22f;
    /** Control either side gains when its fleet gets through, and loses when it doesn't. */
    static final float CONVOY_SWING=4;
    /** A convoy that has lost more than this share of its ships turns back. */
    static final float TURN_BACK=.5f;
    static int smuggledArms(int size){return 3*Math.max(1,size-2);}
    static int smuggledSupplies(int size){return 6*Math.max(1,size-2);}
    /** Hired fighters on a smuggler run: a handful beside what a captain can buy and bring in one visit. */
    static int smuggledGunmen(int size){return 2*Math.max(1,size-2);}
    /** How many of them a cell can hide: every fighter on a world comes out of the same willing crowd. */
    static int hidden(int brought,float willing,int enlisted){
        return Math.max(0,Math.min(brought,Underground.crowd(willing)-Math.max(0,enlisted)));
    }
    /** Fleet points, as Nexerelin sizes them; smugglers fly at half. */
    static float convoy(int size,boolean government){return 24f*Math.max(1,size)*(government?1:.5f);}

    // ---- Prisoners, families and refugees ----
    /** Chance a month of each kind setting out, one of a kind at a time. */
    static final float PASSAGE_CHANCE=.14f;
    /**
     * Control for the side that got its way. Escorts slip past an ambush and every patrol on the route is after the
     * families, so the rebels win about one in four (measured in the running game: 23 of 94). Theirs counts three times.
     */
    static final float PASSAGE_ODDS=.25f, PASSAGE_WON=6, PASSAGE_LOST=2;
    static float passage(boolean rebels){return rebels?PASSAGE_WON:-PASSAGE_LOST;}
    /** The pursuers' strength against the transport's. Which ambush it is comes by chance, so no two are alike. */
    static final float AMBUSH=1, HEAVY_AMBUSH=2.2f, PURSUIT=.75f;
    /** Days before the patrol goes after the families, who need two or three to get away themselves. */
    static final int PURSUIT_READY=4, PURSUIT_LATE=14;
    static float passage(int size,boolean prison){return (prison?9f:8f)*Math.max(3,size);}
    static int prisoners(int size){return 12*(1<<Math.max(0,Math.min(size-3,5)));}
    static final float FLIGHT_DAMAGE=25, FLIGHT_CHANCE=.2f, FLIGHT_RANGE=10;
    static final int FLIGHT_MONTHS=8;
    /** Chance that some stay for good when a world's refugees would have gone home. */
    static final float SETTLE_CHANCE=.1f;

    // ---- An invasion by somebody else ----
    /** People who come out to help an invader against a government they hate, against the militia that defends it. */
    static int joiners(float support,int militia){return support<Politics.ORGANIZED?0:Math.round(militia*(support-12)/150);}
    /** Turns a battle runs before the people of a held world have had enough, and again as long after. Most invasions are decided within seven. */
    static boolean riseDue(int turn,int size,int waves){return waves<3&&turn>=size+waves*size;}
    /** Loyal people fight an occupier. Those who hated the last government wait to see what the new one is like. */
    static int partisans(float support,int militia){return support>=65?0:Math.round(militia*.35f*(1-support/100));}

    // ---- A government looking for the captain who arms its rebels ----
    static final float WRATH=60, WRATH_FADE=4;
    static final float WRATH_SHIPMENT=12, WRATH_MARKET=6, WRATH_RAID=10, WRATH_JOB=20;

    // ---- Work for a cell leader ----
    static final float JOB_SUPPORT=4;

    // ---- How far one player moves a war ----
    /** Control moved by a job and by a full delivery of fighters or arms, for worlds of size 3-4, 5, 6, 7, and 8 or more. */
    private static final float[][] WAR_PUSH={{6,5},{5,4},{4,3},{3,2.5f},{2,1.5f}};
    /** Control moved by 30 supplies or food on the smallest worlds. Bigger worlds take the same share off it as off a delivery. */
    private static final float SUPPLY_PUSH=3;
    private static float[] push(int size){return WAR_PUSH[Math.max(0,Math.min(WAR_PUSH.length-1,size-4))];}
    static float job(int size){return push(size)[0];}
    static float delivery(int size){return push(size)[1];}
    static float supplies(int size){return SUPPLY_PUSH*delivery(size)/WAR_PUSH[0][1];}
    /** The transport's own arrival has already moved Control; this is what makes a job on it come to one job's worth. */
    static float transportMore(int size,boolean rebels){return job(size)-(rebels?PASSAGE_WON:PASSAGE_LOST);}

    // ---- Deliveries ----
    /** The share of a full load of fighters or arms that counts at all. */
    static final float LOAD_LEAST=.3f;
    /** A full load of fighters for worlds of size 3 to 8, over the 40 of a size 3 world. */
    private static final float[] LOADS={1,1.5f,2.25f,3.375f,5,7.5f};
    static float loadScale(int size){return LOADS[Math.max(0,Math.min(LOADS.length-1,size-3))];}

    // ---- Mercenaries, and the ruler who wants its world back ----
    static final float HIRE_CHANCE=.08f, HIRE_SWING=3, HIRE_GOVERNMENT=40, HIRE_REBELS=25;
    static final int HIRE_COST=30_000, HIRE_DAYS=75;
    /** One real fleet, stronger than any pack of raiders. */
    static float company(int size){return 30+10*Math.max(3,size);}
    static final int SIEGE_DAYS=240;
    static final float SIEGE_CHANCE=.3f;
    /** A losing government pays other people to shoot at its pirates. */
    static final float BOUNTY_CHANCE=.15f;

    // ---- Talk in bars near a war ----
    static final float RUMOR_RANGE=15, RUMOR_SWING=2;

    // ---- Rebel raiders and the parties hunting them, only ever around the player ----
    static int raiders(float control){return control>=70?4:control>=50?3:control>=30?2:control>=15?1:0;}
    static int hunters(float control){return control>=50?2:control>=15?1:0;}
    static final float HUNTER_EDGE=1.3f;
    /** Combat points of one pack: a few shuttles at first, a proper squadron when the rebels are winning. */
    static float pack(int size,float control,float roll){return (8+3*Math.max(3,size))*(.6f+control/150f)*(.7f+.6f*Math.max(0,Math.min(1,roll)));}
    /** Chance a month that a patrol goes over to the rebels, and what it is worth. */
    static float defection(float control){return control<45?0:.05f+(control-45)*.002f;}
    static final float DEFECTION=2;

    // ---- Pirates ----
    /** How bold pirates are around a world at war, 0 to 3: they move in as the government loses its grip. */
    static int lawless(float control){return control>=70?3:control>=50?2:control>=30?1:0;}
    static final float LAWLESS_ACCESS=.05f;
    /** Chance a month that an existing pirate base sends a raid. */
    static float raidChance(int lawless){return lawless>=3?.2f:lawless==2?.1f:0;}
    static final int RAID_REST_DAYS=150;

    // ---- The battle for orbit ----
    static final int ORBIT_AGE=4, ORBIT_REST=6;
    static final float ORBIT_CONTROL=45;
    /** Damage the rising deals with its own ships overhead. */
    static final float ORBIT_EDGE=1.25f;
    static final float ORBIT_WON=8, ORBIT_LOST=6;
    /** Share of the network's reserve that goes down with the ships. */
    static final float ORBIT_CREW=.08f;
    static float orbitChance(float control){return control<ORBIT_CONTROL?0:.12f+(Math.min(100,control)-ORBIT_CONTROL)*.004f;}
    static boolean orbitDue(int age,float control,int turn,int last){return age>=ORBIT_AGE&&control>=ORBIT_CONTROL&&(last==0||turn-(last-1)>=ORBIT_REST);}
    /** Many small ships rather than one big fleet: 3 at the least, 10 at full Control. */
    static int flotillas(float control){return Math.max(3,Math.min(10,3+(int)((control-ORBIT_CONTROL)/7)));}
    /** Combat points of one of them. {@code roll} 0 to 1 decides whether it is a few shuttles or a proper squadron. */
    static float flotilla(int size,float roll){return (10+4*Math.max(3,size))*(.6f+.9f*Math.max(0,Math.min(1,roll)));}
}
