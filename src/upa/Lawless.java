package upa;

import com.fs.starfarer.api.*;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.fleets.DisposablePirateFleetManager;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.impl.campaign.intel.bases.PirateBaseIntel;
import com.fs.starfarer.api.impl.campaign.intel.bases.PirateBaseIntel.PirateBaseTier;
import com.fs.starfarer.api.util.Misc;
import java.util.*;
import static upa.Rebels.*;

/**
 * Pirates move in where a government is losing its war. The base game's own pirate fleets, spawned the way it spawns
 * them for a pirate base near by, with the boldness read from Control. Saved by the game as one of its scripts.
 */
public class Lawless extends DisposablePirateFleetManager {
    static final String MOD="upa_lawless", REST="$rebelsPirateRaid";

    static void install(){
        for(EveryFrameScript s:sector().getScripts())if(s instanceof Lawless)return;
        sector().addScript(new Lawless());
    }
    /** The worst war in the system decides. Nothing where pirates rule or are welcome. */
    static int level(StarSystemAPI system){
        if(system==null||p==null||!p.on("pirates")||data()==null)return 0;
        // Berths rented at one of the player's outposts draw a few of them on their own.
        int worst=Outposts.pirates(system)?1:0;
        for(MarketAPI m:sector().getEconomy().getMarkets(system))worst=Math.max(worst,level(m));
        return worst;
    }
    static int level(MarketAPI m){
        Politics v=data().worlds.get(m.getId());
        if(!p.on("pirates")||m.isPlayerOwned()||!m.getFaction().isHostileTo(Factions.PIRATES))return 0;
        int war=v!=null&&v.war&&v.owner.equals(m.getFactionId())?SpaceRules.lawless(v.control):0;
        return Math.max(war,Outposts.pirates(m.getStarSystem())?1:0);
    }
    /** Trade suffers as they gather. Daily, so the figure follows Control and goes when the war does. */
    static void trade(MarketAPI m){
        int n=level(m);
        if(n>0)m.getAccessibilityMod().modifyFlat(MOD,-SpaceRules.LAWLESS_ACCESS*n,Outposts.pirates(m.getStarSystem())?"Pirates in the system":"Pirates drawn by the war");
        else m.getAccessibilityMod().unmodifyFlat(MOD);
    }
    /** Now and then a pirate base sends a real raid. The base game runs it from there. */
    static void month(MarketAPI m,Politics v){
        int n=level(m);
        if(n==0||m.getStarSystem()==null)return;
        var bounties=com.fs.starfarer.api.impl.campaign.intel.SystemBountyManager.getInstance();
        if(p.on("bounties")&&n>=2&&bounties!=null&&!bounties.isActive(m)&&SpaceRules.dice(m.getId(),data().turn,10).nextFloat()<SpaceRules.BOUNTY_CHANCE){
            bounties.addOrResetBounty(m);
            Dispatch.event(v,"Bounty on pirates",m.getName()+" - The government can't police its own system any more and is paying others to do it.");
        }
        var rest=sector().getMemoryWithoutUpdate();
        String key=REST+"_"+m.getStarSystem().getId();
        if(SpaceRules.dice(m.getId(),data().turn,2).nextFloat()>=SpaceRules.raidChance(n)||rest.getBoolean(key))return;
        PirateBaseIntel base=null;float near=Float.MAX_VALUE;
        for(var i:sector().getIntelManager().getIntel(PirateBaseIntel.class)){
            PirateBaseIntel b=(PirateBaseIntel)i;
            if(b.isEnding()||b.isEnded()||b.getMarket()==null||b.getSystem()==null||b.getSystem()==m.getStarSystem())continue;
            float d=Misc.getDistanceLY(b.getSystem().getLocation(),m.getLocationInHyperspace());
            if(d<near){near=d;base=b;}
        }
        if(base==null)return;
        base.startRaid(m.getStarSystem(),base.getRaidFP());
        rest.set(key,true,SpaceRules.RAID_REST_DAYS);
        Dispatch.event(v,"Pirate raid coming",m.getName()+" - Pirates have seen the chaos and are gathering for a raid.");
    }

    @Override protected String getSpawnId(){return "upa_lawless";}
    @Override protected int getDesiredNumFleetsForSpawnLocation(){return 2*level(currSpawnLoc);}
    /** Sizes the fleets. */
    @Override protected PirateBaseTier getPirateActivityTier(){
        int n=level(currSpawnLoc);
        return n==0?null:PirateBaseTier.values()[Math.min(n-1,PirateBaseTier.values().length-1)];
    }
    @Override protected MarketAPI getLargestMarketIfSystemHasBounty(){return null;}
}
