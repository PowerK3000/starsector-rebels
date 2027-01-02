package upa;

import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import exerelin.campaign.intel.groundbattle.*;
import java.util.Set;

/**
 * Places worth taking in a rising. Whoever holds more of a kind than the other side gets its edge, read again every
 * day, so an attack on a port or a factory means something beyond the ground it stands on. Holds nothing itself.
 */
enum KeySites {
    PORTS("Control of the Ports","spaceport.png","The side that can bring people in by shuttle moves them faster."),
    ARMS("Factories and Mines","autofactory.png","The side with the workshops keeps its weapons firing."),
    FOOD("Food and Goods","farmland_rich.png","The side with the food holds out longer.");

    static final String MOD="upa_keysite_";
    static final float MOVE=1.25f, ATTACK=1.08f, NERVE=.9f;
    private static final Set<String> MAKES=Set.of("mining","refining","heavyindustry","orbitalworks","fuelprod"),
        FEEDS=Set.of("farming","aquaculture","lightindustry","commerce");
    final String title, icon, text;
    KeySites(String title,String icon,String text){this.title=title;this.icon=icon;this.text=text;}

    static KeySites of(Industry i){
        String id=i.getId();
        if(i.getSpec().hasTag(Industries.TAG_SPACEPORT)||Industries.WAYSTATION.equals(id))return PORTS;
        if(MAKES.contains(id)||i.getSpec().hasTag(Industries.TAG_HEAVYINDUSTRY))return ARMS;
        return FEEDS.contains(id)?FOOD:null;
    }
    /** Who has the edge: true for the attacker, null when it is even. A site still being fought over counts for nobody. */
    static Boolean edge(int attackers,int defenders){return attackers==defenders?null:attackers>defenders;}
    Boolean holder(GroundBattleIntel b){
        int attackers=0,defenders=0;
        for(IndustryForBattle site:b.getIndustries())
            if(of(site.getIndustry())==this&&!site.isContested()&&!(b instanceof LocalBattle local&&NeutralGround.open(local,site))&&LocalBattle.working(site.getIndustry())){if(site.heldByAttacker)attackers++;else defenders++;}
        return edge(attackers,defenders);
    }
    static void apply(LocalBattle b){
        for(KeySites k:values()){
            Boolean holder=b.localAttacker()&&Rebels.p!=null&&Rebels.p.on("keySites")?k.holder(b):null;
            for(boolean attacker:new boolean[]{true,false}){
                GroundBattleSide side=b.getSide(attacker);
                boolean has=holder!=null&&holder==attacker;
                String id=MOD+k.name();
                switch(k){
                    case PORTS -> {if(has)side.getMovementPointsPerTurn().modifyMult(id,MOVE,k.title);else side.getMovementPointsPerTurn().unmodify(id);}
                    case ARMS -> {if(has)side.getDamageDealtMod().modifyMult(id,ATTACK,k.title);else side.getDamageDealtMod().unmodify(id);}
                    case FOOD -> {if(has)side.getMoraleDamTakenMod().modifyMult(id,NERVE,k.title);else side.getMoraleDamTakenMod().unmodify(id);}
                }
            }
        }
    }
    String effect(){return switch(this){case PORTS -> "25%";case ARMS -> "8%";case FOOD -> "10%";};}
    String line(){
        return text+" "+switch(this){
            case PORTS -> "It holds more of the ports and moves 25% more troops a day.";
            case ARMS -> "It holds more of the mines and factories and deals 8% more damage.";
            case FOOD -> "It holds more of the farms, shops and warehouses and loses 10% less morale.";};
    }
}
