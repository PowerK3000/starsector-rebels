package upa;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * What kind of state a freed world becomes, set by how it won its freedom. Engine-free: NationProfile
 * hands these values to Nexerelin and the base game. Saves hold the constant's name, so none is renamed or removed.
 */
enum NationCharacter {
    /** Born in ruin: strikes back at the power that did it. */
    AVENGER(List.of("irredentist","stalwart"),
        Map.of("MILITARIST",1f,"DIPLOMATIC",-.5f),
        Map.of("rebels_formerRulers",1.5f,"revanchism",1.5f,"retaliation",1.5f,"invasion",1.5f,"raid",1.5f,"declareWar",1.5f,"diplomacyPositive",.75f),
        .25f,new Fleet(4,2,1,2,2,3,3,4),
        "a military government","Emergency powers granted to its officers have yet to be rescinded, on the reasoning that the war cannot be considered over while those responsible for it remain at large. Reconstruction is described as the first priority and is funded from whatever the fleet does not require. The Sector at large considers it a danger to its neighbors, though opinions differ on which neighbors.",
        "a government of serving officers","A commission of inquiry into the conduct of the war has been sitting since independence and has not yet reached the question of when it ended. In the meantime most civilian posts are filled from the officer lists. The government maintains that its warships are for defense, and interprets the term broadly enough to cover any operation against the world's former rulers."),
    /** Born of raids and theft: exports the revolution. */
    LIBERATOR(List.of("devious","helps_allies","anarchist"),
        Map.of("MILITARIST",.5f,"HIERARCHICAL",-1f),
        Map.of("agentInstigateRebellion",3f,"agentSabotageIndustry",1.5f,"agentDestroyCommodityStocks",1.5f,"raid",1.25f,"buildEcon",.75f),
        .25f,new Fleet(3,1,3,2,1,4,2,3),
        "a revolutionary government","Many of those now in office spent the rising on raids against the authorities, and the habits of that work have proved difficult to put down. Posts are filled by election, often at short notice, and visitors can find it hard to establish who is in charge. The state denies supplying insurgents on other worlds, and has been known to do so before the insurgency began.",
        "a government of former insurgents","The networks that carried out raids during the rising were never formally disbanded, and the ministry created to oversee them has asked several times for a list of their members. The state holds that no world is free while its neighbors are governed without their consent. The larger powers class it as a sponsor of sedition, and it has not troubled to dispute this."),
    /** Born of broad support: looks for company. */
    FEDERALIST(List.of("helps_allies"),
        Map.of("DIPLOMATIC",.5f,"HIERARCHICAL",-.5f),
        Map.of("enterAlliance",2f,"coalition",1.5f,"diplomacyPositive",1.5f,"developRelations",1.5f,"agentRaiseRelations",1.5f,"declareWar",.6f),
        .75f,new Fleet(3,3,1,3,2,2,3,2),
        "a civilian government","The government claims the support of a large majority, and even its opponents dispute only the size of it. Its delegations are sent abroad in numbers that larger states find excessive, and will sign most treaties they are offered without much apparent thought to honoring all of them at once. Its neighbors find it tiresome and would prefer to have it on their side.",
        "a representative government","Authority rests with a body of delegates who are expected to agree before anything is done, and sessions are accordingly long. Abroad, the state argues that the smaller polities of the Sector could resist the larger ones by acting together, an idea that has been put forward many times since the Collapse and usually abandoned over the question of who would command."),
    /** Born rich: trades and settles. */
    MERCHANT(List.of("monopolist","neutralist"),
        Map.of("CORPORATE",1f,"TECHNOCRATIC",.5f),
        Map.of("buildEcon",2f,"buildForAccessibility",2f,"commodityCompetition",1.5f,"importDependency",1.5f,"invasion",.5f,"declareWar",.6f),
        1.25f,new Fleet(4,2,1,2,4,1,3,2),
        "a government of merchants","Voting rights are tied to commercial standing, and residents have largely stopped distinguishing between a public office and a seat on a board. The state keeps out of foreign wars, citing principle, and sells to whichever of the parties can pay. Rival traders accuse it of running a monopoly, to which the government replies that it welcomes competition and can recommend a licensing office.",
        "a commercial polity","Its tariff schedule, adapted from a Domain-era original, was published some weeks before its constitution and is the longer of the two documents. Surplus revenue is set aside for new settlements, advertised as an opportunity for the landless and planned from the docks inward. It has declared itself neutral in nearly every recent dispute, which belligerents resent and, since they buy from it, seldom mention."),
    /** Born small or battered: wants to be left alone. */
    RECLUSE(List.of("pacifist","neutralist","lowprofile"),
        Map.of("MILITARIST",-1f,"DIPLOMATIC",-.5f),
        Map.of("buildDefense",2f,"inadequateDefense",1.5f,"rebels_formerRulers",.5f,"invasion",.4f,"raid",.4f,"declareWar",.3f,"enterAlliance",.6f),
        0,new Fleet(2,4,1,3,2,2,3,1),
        "a small civilian state","The world has a small population and, as its government tells visitors early and often, nothing that anyone else could want. Much of the budget goes to defenses and to stores against a siege that nobody has announced. The state takes no side in the disputes of larger powers. Traders are welcome for as long as it takes to unload.",
        "a small, self-contained state","It professes no ambitions beyond its own orbit, which the larger powers find plausible and their intelligence services do not. Foreign ships are met a long way out and asked, politely, how long they intend to stay. The government is small enough that most officials hold several posts, and correspondence addressed to the foreign ministry is answered, when it is answered, by the harbormaster.");

    /** Fleet doctrine on the game's own scale of 0 to 7; officers, quality and numbers always add up to seven. */
    record Fleet(int warships,int carriers,int phase,int officers,int quality,int numbers,int size,int aggression){}

    /** Nexerelin diplomacy traits. */
    final List<String> traits;
    /** Added to the 0.5 Diplomatic in the nation's faction config; names from Nexerelin's Alliance.Alignment. */
    final Map<String,Float> alignments;
    /** Multipliers on the strategic AI's concerns and actions, by id. */
    final Map<String,Float> priorities;
    /** Weight when Nexerelin picks who sends the next colony expedition. The Hegemony's is .75, the League's 1.25. */
    final float colonies;
    final Fleet fleet;
    private final String kind,manner,secondKind,secondManner;

    NationCharacter(List<String> traits,Map<String,Float> alignments,Map<String,Float> priorities,float colonies,Fleet fleet,
            String kind,String manner,String secondKind,String secondManner){
        this.traits=traits;this.alignments=alignments;this.priorities=priorities;this.colonies=colonies;this.fleet=fleet;
        this.kind=kind;this.manner=manner;this.secondKind=secondKind;this.secondManner=secondManner;
    }
    /** What its page calls it, and how it governs. Each kind has two of both, so that two of a kind do not read alike. */
    String kind(boolean second){return second?secondKind:kind;}
    String manner(boolean second){return second?secondManner:manner;}

    /**
     * The war a nation came out of. Raids are months since the network's last two, support its share of the people when
     * the war was settled, hub a megaport, a commerce district or a free port.
     */
    record Birth(float damage,int months,float support,int lastRaid,int raidBefore,int size,boolean hub){}

    /** How strongly this war argues for this character, 0 to about 1. */
    float claim(Birth b){
        return switch(this){
            case AVENGER -> clamp((b.damage()-55)/35);
            case LIBERATOR -> (b.lastRaid()<=4?.5f:0)+(b.raidBefore()<=7?.4f:0);
            case FEDERALIST -> (b.months()<=9?.55f:0)+clamp((b.support()-75)/20)*.45f;
            case MERCHANT -> (b.size()>=6?.8f:b.size()==5?.55f:0)+(b.hub()?.4f:0);
            case RECLUSE -> (b.size()<=3?.8f:b.size()==4?.45f:0)+(b.size()<=5&&b.damage()>=75?.2f:0);
        };
    }
    /** What one living nation of a kind takes off the next one's claim, so a sector of free worlds is not all alike. */
    static final float CROWDING=.25f;
    /** The strongest claim, out of those the war supports at all: its page must not tell of raids or ruins that never were. Near ties fall by the world's id, so a reload never changes the answer. */
    static NationCharacter of(Birth b,String world,Collection<NationCharacter> living){
        // Size alone always supports one of them, so this is only the answer to a record that makes no sense.
        NationCharacter best=FEDERALIST;float most=Float.NEGATIVE_INFINITY;
        for(NationCharacter c:values()){
            if(c.claim(b)<=0)continue;
            float claim=c.claim(b)+.2f*NationRules.spread(world+c.name(),100)/100f;
            for(NationCharacter other:living)if(other==c)claim-=CROWDING;
            if(claim>most){most=claim;best=c;}
        }
        return best;
    }
    /** From a save, where a name this version does not know, or none, is null. */
    static NationCharacter named(String name){
        for(NationCharacter c:values())if(c.name().equals(name))return c;
        return null;
    }
    private static float clamp(float x){return Math.max(0,Math.min(1,Politics.fin(x)));}
    static String capital(String text){return text.isEmpty()?text:Character.toUpperCase(text.charAt(0))+text.substring(1);}
}
