package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.*;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.CampaignObjective;
import com.fs.starfarer.api.impl.campaign.fleets.*;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.impl.campaign.population.CoreImmigrationPluginImpl;
import com.fs.starfarer.api.util.Misc;
import java.util.*;
import static upa.Rebels.*;

/**
 * What a war story does to the planet and its system for one month. Everything here uses the game's own stats and
 * switches, never the war's: Control, the garrison and the ground battle are left alone.
 *
 * Two kinds of duration. Objects, commodities and searches carry their own expiry in days. Market stats have none, so
 * the worlds touched are remembered in the save and wiped at the next month end, before new stories are told.
 */
final class WarEffects {
    static final String MOD="upa_war_story";
    static final float DAYS=30;
    /** Light years within which a world hears about a massacre next door. */
    static final float NEARBY=10;
    private WarEffects(){}

    /** Takes last month's effects off every world that had one. */
    static void expire(){
        State s=data();
        if(s.touched==null)return;
        for(String id:s.touched){MarketAPI m=sector().getEconomy().getMarket(id);if(m!=null)wipe(m);}
        s.touched.clear();
    }
    private static void wipe(MarketAPI m){
        m.getStability().unmodifyFlat(MOD);
        m.getAccessibilityMod().unmodifyFlat(MOD);
        var dyn=m.getStats().getDynamic();
        for(String stat:new String[]{Stats.PATROL_NUM_LIGHT_MOD,Stats.PATROL_NUM_MEDIUM_MOD,Stats.PATROL_NUM_HEAVY_MOD,Stats.OFFICER_PROB_MOD,Stats.FLEET_QUALITY_MOD})
            dyn.getMod(stat).unmodifyFlat(MOD);
        dyn.getMod(Stats.COMBAT_FLEET_SIZE_MULT).unmodifyMult(MOD);
        if(m.getIndustries()!=null)for(Industry i:m.getIndustries())if(i!=null)i.getSupplyBonusFromOther().unmodifyFlat(MOD);
        for(CommodityOnMarketAPI c:m.getAllCommodities()){c.getPlayerSupplyPriceMod().unmodifyMult(MOD);c.getPlayerDemandPriceMod().unmodifyMult(MOD);}
    }

    /** Whether every part of a story's effect can happen here, so no story promises what the system cannot show. */
    static boolean possible(MarketAPI m,Politics v,String effect){
        if(effect.isEmpty())return true;
        if(m.getStarSystem()==null)return false;
        for(String token:effect.split("\\s+")){
            String[] a=token.split(":");
            boolean ok=switch(a[0]){
                case "sensor" -> objective(m,Tags.SENSOR_ARRAY)!=null;
                case "relay" -> objective(m,Tags.COMM_RELAY)!=null;
                case "patrols" -> (Misc.isMilitary(m)||m.hasFunctionalIndustry(Industries.PATROLHQ))&&patrols(m,a);
                case "relations" -> "sponsor".equals(a[1])?v.sponsor!=null:!witnesses(m,v).isEmpty();
                case "convoy" -> refuge(m)!=null;
                case "stock" -> m.getCommodityData(a[1])!=null&&(Integer.parseInt(a[2])>0||m.getCommodityData(a[1]).getAvailable()>0);
                case "fleet" -> !"ally".equals(a[1])||v.ally!=null;
                default -> true;
            };
            if(!ok)return false;
        }
        return true;
    }

    /** Applies one story. An effect that fails is logged with its story and never stops the month. */
    static void apply(MarketAPI m,Politics v,WarStory story){
        if(story.effect().isEmpty())return;
        State s=data();
        if(s.touched==null)s.touched=new ArrayList<>();
        if(!s.touched.contains(m.getId()))s.touched.add(m.getId());
        for(String token:story.effect().split("\\s+"))try{one(m,v,token.split(":"),story.title());}
        catch(RuntimeException ex){Global.getLogger(WarEffects.class).error("Rebels: war event "+story.id()+" failed at "+m.getId()+" on "+token,ex);}
    }
    private static void one(MarketAPI m,Politics v,String[] a,String why){
        var dyn=m.getStats().getDynamic();
        switch(a[0]){
            case "sensor" -> ((CampaignObjective)objective(m,Tags.SENSOR_ARRAY).getCustomPlugin()).setReset(true,DAYS);
            case "relay" -> objective(m,Tags.COMM_RELAY).getMemoryWithoutUpdate().set(MemFlags.OBJECTIVE_NON_FUNCTIONAL,true,DAYS);
            case "fleets" -> dyn.getMod(Stats.COMBAT_FLEET_SIZE_MULT).modifyMult(MOD,1+num(a[1]),why);
            case "quality" -> dyn.getMod(Stats.FLEET_QUALITY_MOD).modifyFlat(MOD,num(a[1]),why);
            case "officers" -> dyn.getMod(Stats.OFFICER_PROB_MOD).modifyFlat(MOD,num(a[1]),why);
            case "patrols" -> {
                // Never below none: a world can only lose patrols it has.
                for(int i=0;i<PATROLS.length;i++)dyn.getMod(PATROLS[i]).modifyFlat(MOD,Math.max(num(a[i+1]),-Math.max(0,dyn.getMod(PATROLS[i]).computeEffective(0))),why);
            }
            case "stock" -> {
                CommodityOnMarketAPI c=m.getCommodityData(a[1]);
                // Never below nothing: the stat goes negative happily and would outlast its own cause in the tooltip.
                float n=Math.max(num(a[2]),-c.getAvailable());
                c.getAvailableStat().addTemporaryModFlat(DAYS,MOD,why,n);
                // Stock alone doesn't move what a visitor pays, so the price is set the way the base game's food shortage does.
                float price=price(num(a[2]));
                c.getPlayerSupplyPriceMod().modifyMult(MOD,price,why);
                c.getPlayerDemandPriceMod().modifyMult(MOD,price,why);
            }
            case "output" -> {for(Industry i:m.getIndustries())if(i!=null&&i.isIndustry())i.getSupplyBonusFromOther().modifyFlat(MOD,num(a[1]),why);}
            case "access" -> m.getAccessibilityMod().modifyFlat(MOD,num(a[1]),why);
            case "stability" -> m.getStability().modifyFlat(MOD,num(a[1]),why);
            // Added to whatever the player's own smuggling has earned, and expiring the way that does.
            case "search" -> {
                MemoryAPI mem=m.getMemoryWithoutUpdate();
                mem.set(MemFlags.MARKET_EXTRA_SUSPICION,mem.getFloat(MemFlags.MARKET_EXTRA_SUSPICION)+num(a[1]),DAYS);
            }
            case "relations" -> {
                if("sponsor".equals(a[1]))cool(v.owner,v.sponsor,-.05f);
                else for(String f:witnesses(m,v))cool(v.owner,f,-.03f);
            }
            case "exodus" -> exodus(m);
            case "convoy" -> convoy(m);
            case "fleet" -> visit(m,switch(a[1]){case "ally" -> v.ally;case "pirates" -> Factions.PIRATES;default -> a[1];});
            default -> throw new IllegalArgumentException("unknown effect "+a[0]);
        }
    }
    /** Fifteen percent dearer for each unit missing, a tenth cheaper for each one too many. */
    static float price(float units){return units<0?1-.15f*units:Math.max(.5f,1-.1f*units);}
    private static final String[] PATROLS={Stats.PATROL_NUM_LIGHT_MOD,Stats.PATROL_NUM_MEDIUM_MOD,Stats.PATROL_NUM_HEAVY_MOD};
    /** More patrols can always come. Fewer needs a world that has some of the kind the story takes away. */
    private static boolean patrols(MarketAPI m,String[] a){
        boolean fewer=false;
        for(int i=0;i<PATROLS.length;i++)if(num(a[i+1])<0){
            fewer=true;
            if(m.getStats().getDynamic().getMod(PATROLS[i]).computeEffective(0)>=1)return true;
        }
        return !fewer;
    }
    private static float num(String s){return Float.parseFloat(s);}

    /** A working objective of the government's in this system. */
    private static SectorEntityToken objective(MarketAPI m,String tag){
        if(m.getStarSystem()==null)return null;
        for(SectorEntityToken e:m.getStarSystem().getEntitiesWithTag(tag))
            if(e.getFaction()==m.getFaction()&&e.getCustomPlugin() instanceof CampaignObjective o&&!o.isReset()
                &&!e.getMemoryWithoutUpdate().getBoolean(MemFlags.OBJECTIVE_NON_FUNCTIONAL))return e;
        return null;
    }
    /** Other powers with a world close by, on terms good enough that a cooling can't be what starts a war. */
    private static Set<String> witnesses(MarketAPI m,Politics v){
        Set<String> out=new TreeSet<>();
        for(MarketAPI o:sector().getEconomy().getMarketsCopy()){
            String f=o.getFactionId();
            if(o.isHidden()||f.equals(v.owner)||Factions.PLAYER.equals(f)||Factions.PIRATES.equals(f)||Factions.LUDDIC_PATH.equals(f))continue;
            if(m.getFaction().getRelationship(f)>-.4f&&Misc.getDistanceLY(m.getPrimaryEntity(),o.getPrimaryEntity())<=NEARBY)out.add(f);
        }
        return out;
    }
    private static void cool(String a,String b,float by){
        FactionAPI f=sector().getFaction(a);
        if(f!=null&&b!=null&&f.getRelationship(b)>-.4f)f.adjustRelationship(b,by);
    }
    /** A tenth of the way to the next size leaves; the two nearest worlds take them in. No world changes size over it. */
    private static void exodus(MarketAPI m){
        float gone=span(m)*.1f, low=floor(m);
        float now=m.getPopulation().getWeightValue();
        gone=Math.max(0,Math.min(gone,now-low));
        m.getPopulation().setWeight(now-gone);
        List<MarketAPI> near=new ArrayList<>();
        for(MarketAPI o:sector().getEconomy().getMarketsCopy())
            if(o!=m&&!o.isHidden()&&!o.getFaction().isHostileTo(m.getFaction())&&Misc.getDistanceLY(m.getPrimaryEntity(),o.getPrimaryEntity())<=NEARBY)near.add(o);
        near.sort(Comparator.comparingDouble((MarketAPI o)->Misc.getDistanceLY(m.getPrimaryEntity(),o.getPrimaryEntity())).thenComparing(MarketAPI::getId));
        for(MarketAPI o:near.subList(0,Math.min(2,near.size())))
            o.getPopulation().setWeight(Math.max(o.getPopulation().getWeightValue(),
                Math.min(floor(o)+span(o)*.95f,o.getPopulation().getWeightValue()+Math.min(span(o)*.05f,span(m)*.05f))));
    }
    private static float floor(MarketAPI m){return CoreImmigrationPluginImpl.getWeightForMarketSizeStatic(m.getSize());}
    private static float span(MarketAPI m){return CoreImmigrationPluginImpl.getWeightForMarketSizeStatic(m.getSize()+1)-floor(m);}

    /** The nearest other world of the same government, in another system. */
    private static MarketAPI refuge(MarketAPI m){
        MarketAPI best=null;float at=Float.MAX_VALUE;
        for(MarketAPI o:sector().getEconomy().getMarketsCopy()){
            if(o==m||o.isHidden()||!o.getFactionId().equals(m.getFactionId())||o.getStarSystem()==null||o.getStarSystem()==m.getStarSystem())continue;
            float d=Misc.getDistanceLY(m.getPrimaryEntity(),o.getPrimaryEntity());
            if(d<at){at=d;best=o;}
        }
        return best;
    }
    private static void convoy(MarketAPI m){
        MarketAPI to=refuge(m);
        FleetParamsV3 q=new FleetParamsV3(m,m.getLocationInHyperspace(),m.getFactionId(),null,FleetTypes.TRADE,15+3*m.getSize(),20,5,20,20,5,0);
        CampaignFleetAPI f=FleetFactoryV3.createFleet(q);
        if(f==null||f.isEmpty())return;
        f.setName(m.getName()+" evacuation convoy");
        f.getMemoryWithoutUpdate().set(MemFlags.MEMORY_KEY_TRADE_FLEET,true);
        f.getCargo().addCommodity(Commodities.LUXURY_GOODS,40*m.getSize());
        f.getCargo().addCommodity(Commodities.CREW,10*m.getSize());
        m.getContainingLocation().addEntity(f);
        f.setLocation(m.getPrimaryEntity().getLocation().x,m.getPrimaryEntity().getLocation().y);
        f.addAssignment(FleetAssignment.ORBIT_PASSIVE,m.getPrimaryEntity(),2,"taking on passengers");
        f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN,to.getPrimaryEntity(),120,"evacuating to "+to.getName());
    }
    /** Fleets that come for the month and leave the way they came. They arrive at the jump point furthest from the player. */
    private static void visit(MarketAPI m,String faction){
        if(faction==null||sector().getFaction(faction)==null)return;
        SectorEntityToken gate=null;float far=-1;
        CampaignFleetAPI player=sector().getPlayerFleet();
        for(SectorEntityToken j:m.getStarSystem().getJumpPoints()){
            float d=player==null||player.getContainingLocation()!=m.getStarSystem()?1:Misc.getDistance(j,player);
            if(d>far){far=d;gate=j;}
        }
        if(gate==null)return;
        boolean pirates=Factions.PIRATES.equals(faction);
        for(int i=0;i<(pirates?2:1);i++){
            CampaignFleetAPI f=FleetFactoryV3.createFleet(new FleetParamsV3(null,m.getLocationInHyperspace(),faction,null,
                pirates?FleetTypes.PATROL_SMALL:FleetTypes.PATROL_MEDIUM,pirates?5*m.getSize():10*m.getSize(),pirates?10:0,5,0,0,0,0));
            if(f==null||f.isEmpty())continue;
            f.setName(pirates?"Blockade runners":"Observer detachment");
            if(pirates)f.getMemoryWithoutUpdate().set(MemFlags.MEMORY_KEY_PIRATE,true);
            m.getStarSystem().addEntity(f);
            f.setLocation(gate.getLocation().x+150*i,gate.getLocation().y);
            f.addAssignment(pirates?FleetAssignment.PATROL_SYSTEM:FleetAssignment.DEFEND_LOCATION,m.getPrimaryEntity(),DAYS,pirates?"running the blockade":"stationed at "+m.getName());
            f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN,gate,60);
        }
    }
}
