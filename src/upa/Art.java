package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.loading.IndustrySpecAPI;
import org.apache.log4j.Logger;

/**
 * Names and illustrations of the underground facilities and their upgrades.
 *
 * An upgrade is a different thing, not "Level II" (vanilla's Spaceport becomes a Megaport), so each level has its own
 * name and picture. Every picture is one of Rebels' own painted cards (graphics/upa/facilities), shipped
 * with the mod, so no other mod's art is needed and nothing can show a missing texture.
 */
final class Art{
    private Art(){}
    private static final Logger LOG=Global.getLogger(Art.class);
    /** Rebels' own facility cards (painted for the mod), 190x95 like vanilla industry cards. */
    static final String CARD_RALLYING_POINT="graphics/upa/facilities/rallying_point.png";
    static final String CARD_SAFE_HOUSES="graphics/upa/facilities/safe_houses.png";
    static final String CARD_STRONGHOLD="graphics/upa/facilities/stronghold.png";
    static final String CARD_MOBILISATION_BUREAU="graphics/upa/facilities/mobilisation_bureau.png";
    static final String CARD_TRAINING_CENTRE="graphics/upa/facilities/training_centre.png";
    static final String CARD_COMBAT_SIMULATOR="graphics/upa/facilities/combat_simulator.png";
    static final String CARD_UNDERGROUND_DEPOT="graphics/upa/facilities/underground_depot.png";
    static final String CARD_HIDDEN_ARSENAL="graphics/upa/facilities/hidden_arsenal.png";
    static final String CARD_SMUGGLERS_DOCK="graphics/upa/facilities/smugglers_dock.png";
    static final String CARD_GHOST_PORT="graphics/upa/facilities/ghost_port.png";
    /** The port in space, for stations and gas giants; named the way vanilla names its "_orbital" industry pictures. */
    static final String CARD_SMUGGLERS_DOCK_ORBITAL="graphics/upa/facilities/smugglers_dock_orbital.png";
    static final String CARD_GHOST_PORT_ORBITAL="graphics/upa/facilities/ghost_port_orbital.png";
    static final String[] OWN={CARD_SMUGGLERS_DOCK,CARD_GHOST_PORT,CARD_SMUGGLERS_DOCK_ORBITAL,CARD_GHOST_PORT_ORBITAL,CARD_RALLYING_POINT,CARD_SAFE_HOUSES,CARD_STRONGHOLD,CARD_MOBILISATION_BUREAU,CARD_TRAINING_CENTRE,CARD_COMBAT_SIMULATOR,CARD_UNDERGROUND_DEPOT,CARD_HIDDEN_ARSENAL};

    /** Nation flags whose logo and crest both loaded. They are the base game's; a nation whose flag is missing flies the Independents'. */
    private static final boolean[] NATIONS=new boolean[NationRules.FLAGS+1];
    static boolean nation(int flag){return flag>0&&flag<NATIONS.length&&NATIONS[flag];}
    static void loadNations(){
        int found=0;
        for(int n=1;n<NATIONS.length;n++){
            try{
                Global.getSettings().loadTexture(NationRules.art(n,false));
                Global.getSettings().loadTexture(NationRules.art(n,true));
                NATIONS[n]=true;found++;
            }catch(Exception ex){NATIONS[n]=false;}
        }
        LOG.info("Rebels: "+found+" of "+NationRules.FLAGS+" nation flags found");
    }

    /** Display name of a facility at a level: level 1 is the base, level 2 and above the upgrade. */
    static String name(Facility f,int level){
        if(f==null)return "";
        if(level<2)return f.title;
        switch(f){
            case SAFE_HOUSES: return "Stronghold";
            case RECRUITMENT: return "Clandestine HQ";
            case TRAINING: return "Combat Simulator";
            case DEPOT: return "Hidden Arsenal";
            case PORT: return "Ghost Port";
            default: return f.title;
        }
    }

    /** Vanilla's own test for its "_orbital" pictures (LightIndustry, MilitaryBase): a station or a gas giant. */
    static boolean orbital(MarketAPI world){
        if(world==null)return false;
        PlanetAPI planet=world.getPlanetEntity();
        return planet==null||planet.isGasGiant();
    }

    /** Illustration for a facility at a level, on the ground or in space. Only the port looks different in space. */
    static String image(Facility f,int level,boolean orbital){
        if(f==Facility.PORT&&orbital)return level>=2?CARD_GHOST_PORT_ORBITAL:CARD_SMUGGLERS_DOCK_ORBITAL;
        return image(f,level);
    }

    /** Illustration for a facility at a level on a planet's surface; also the picture its spec carries. */
    static String image(Facility f,int level){
        if(f==null)return null;
        boolean up=level>=2;
        switch(f){
            case SAFE_HOUSES: return up?CARD_STRONGHOLD:CARD_SAFE_HOUSES;
            case RECRUITMENT: return up?CARD_MOBILISATION_BUREAU:CARD_RALLYING_POINT;
            case TRAINING: return up?CARD_COMBAT_SIMULATOR:CARD_TRAINING_CENTRE;
            case DEPOT: return up?CARD_HIDDEN_ARSENAL:CARD_UNDERGROUND_DEPOT;
            case PORT: return up?CARD_GHOST_PORT:CARD_SMUGGLERS_DOCK;
            default: return null;
        }
    }

    /**
     * Writes names and pictures into the industry specs, so the build list and upgrade preview match what the built
     * facility shows. Runs once on application load; a missing spec is logged and skipped.
     */
    static void applySpecs(){
        // Our own cards are referenced from code as well as the CSV, so load them explicitly: a texture the engine
        // never loaded would draw blank. A failure is logged and the game keeps running.
        for(String path:OWN){
            try{Global.getSettings().loadTexture(path);}
            catch(Exception ex){LOG.warn("Rebels: could not load facility card "+path,ex);}
        }
        for(Facility f:Facility.values()){
            if(f.retired)continue;
            String id="upa_u_"+f.name().toLowerCase(java.util.Locale.ROOT);
            spec(id,name(f,1),image(f,1));
            spec(id+"_up",name(f,2),image(f,2));
        }
    }

    private static void spec(String id,String name,String image){
        try{
            IndustrySpecAPI s=Global.getSettings().getIndustrySpec(id);
            if(s==null){LOG.warn("Rebels: no industry spec "+id+" for facility art");return;}
            s.setName(name);
            if(image!=null)s.setImageName(image);
        }catch(RuntimeException ex){LOG.warn("Rebels: could not set facility art for "+id,ex);}
    }
}
