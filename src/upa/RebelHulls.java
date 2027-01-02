package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.fleet.FleetMemberType;
import java.util.*;

/**
 * Turns some ships of a freshly made rebel fleet into the rebels' own versions of the same hull. The fleet is still
 * built from pirate and independent hulls, so the rebels mostly fly what those factions fly.
 */
final class RebelHulls {
    /** Base hull id to the variants of its rebel version. The hull is upa_ plus the key; saves hold these ids. */
    static final Map<String,String[]> VARIANTS=new LinkedHashMap<>();
    static{
        VARIANTS.put("hound",new String[]{"upa_hound_Standard"});
        VARIANTS.put("cerberus",new String[]{"upa_cerberus_Standard"});
        VARIANTS.put("lasher",new String[]{"upa_lasher_Standard","upa_lasher_Assault"});
        VARIANTS.put("buffalo",new String[]{"upa_buffalo_Standard"});
        VARIANTS.put("mule",new String[]{"upa_mule_Standard"});
        VARIANTS.put("enforcer",new String[]{"upa_enforcer_Standard","upa_enforcer_Assault"});
        VARIANTS.put("colossus",new String[]{"upa_colossus_Standard"});
        VARIANTS.put("venture",new String[]{"upa_venture_Standard"});
    }
    /** Chance for each ship that has a rebel version. */
    static final float SHARE=.35f;
    private RebelHulls(){}

    /** A ship that fails to swap keeps the hull it had, and the failure is logged. */
    static void refit(CampaignFleetAPI f,Random r){
        boolean changed=false;
        for(FleetMemberAPI old:f.getFleetData().getMembersListCopy()){
            if(old.isFighterWing()||old.isStation())continue;
            String[] ids=VARIANTS.get(old.getHullSpec().getBaseHullId());
            if(ids==null||r.nextFloat()>=SHARE)continue;
            String id=ids[r.nextInt(ids.length)];
            try{
                FleetMemberAPI ship=Global.getFactory().createFleetMember(FleetMemberType.SHIP,id);
                ship.setShipName(old.getShipName());
                var captain=old.getCaptain();
                boolean flag=old.isFlagship();
                f.getFleetData().addFleetMember(ship);
                f.getFleetData().removeFleetMember(old);
                if(captain!=null&&!captain.isDefault())ship.setCaptain(captain);
                if(flag){f.getFleetData().setFlagship(ship);}
                ship.getRepairTracker().setCR(ship.getRepairTracker().getMaxCR());
                changed=true;
            }catch(RuntimeException e){
                Global.getLogger(RebelHulls.class).error("Rebels: could not add rebel hull "+id,e);
            }
        }
        if(!changed)return;
        f.getFleetData().ensureHasFlagship();
        f.getFleetData().sort();
        f.forceSync();
    }
}
