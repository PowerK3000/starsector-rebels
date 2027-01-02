package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.StatBonus;
import com.fs.starfarer.api.ui.*;
import com.fs.starfarer.api.util.Misc;
import exerelin.campaign.intel.groundbattle.*;
import exerelin.campaign.intel.groundbattle.plugins.*;
import exerelin.utilities.NexUtilsGUI;
import java.awt.Color;
import java.io.IOException;
import java.util.*;

/**
 * What helps or hurts each side of a local battle, on the Info tab next to Nexerelin's own entries. It only shows:
 * every number is read from the side stats or the rule that sets it, so the page can't promise what the battle
 * doesn't do. Saved with the battle, and holds nothing itself.
 */
public class BattleModifiers extends BaseGroundBattlePlugin {
    private static final String ICONS="graphics/icons/markets/";
    private static final Set<String> loaded=new HashSet<>();

    /** One entry. {@code good} is null when it helps nobody in particular. The highlights are parts of the text. */
    record Row(String icon,String title,Boolean good,String text,String... highlights){}

    @Override public void addModifierEntry(TooltipMakerAPI info,CustomPanelAPI outer,float width,float pad,Boolean attacker){
        if(!(intel instanceof LocalBattle battle))return;
        float h=GroundBattlePlugin.MODIFIER_ENTRY_HEIGHT;
        for(Row row:rows(battle,attacker)){
            Color color=row.good()==null?Misc.getTextColor():row.good()?Misc.getPositiveHighlightColor():Misc.getNegativeHighlightColor();
            info.addCustom(NexUtilsGUI.addPanelWithFixedWidthImage(outer,null,width,h,row.title(),width-h-8,8,icon(row.icon()),h,3,color,true,
                tip(row)).panel,pad);
        }
    }
    /** The entries of one column: attacker, defender, or null for what both share. */
    static List<Row> rows(LocalBattle b,Boolean attacker){
        List<Row> out=new ArrayList<>();
        if(attacker==null){
            if(b.getSide(true).getDamageTakenMod().getMultBonus("upa_local_cover")!=null)
                out.add(new Row("urbanized_polity.png","Street Fighting",null,"Both sides are fighting from cover, so losses come slowly."));
            float worst=Math.min(mult(b.getSide(true).getDamageDealtMod(),"upa_tunnels"),mult(b.getSide(false).getDamageDealtMod(),"upa_tunnels"));
            if(!b.localAttacker())out.add(new Row("underground_arcology.png","Tight Passages",null,
                "Heavy weapons are hard to use in the tunnels and deal "+less(FinalBattleRules.tunnelWeapons())+" less damage."
                +(worst<1?" The side that brought more of them is worse off.":""),less(FinalBattleRules.tunnelWeapons())));
            String open=NeutralGround.names(b);
            if(open!=null)out.add(new Row("population05.png","Open Ground",null,
                "Nobody holds "+open+". The first side with troops there alone takes it. Fighting there adds to Damage.",open));
            return out;
        }
        GroundBattleSide side=b.getSide(attacker);
        int won=NeutralGround.held(b,attacker);
        if(won>0)out.add(new Row("trade_center.png","Won Over the Neighborhoods",true,
            "This side got to open ground first and still holds it. It loses "+less(NeutralGround.nerve(won))+" less morale.",less(NeutralGround.nerve(won))));
        for(KeySites k:KeySites.values())if(held(side,k))out.add(new Row(k.icon,k.title,true,k.line(),k.effect()));
        if(attacker==b.localAttacker()){
            float nerve=mult(side.getMoraleDamTakenMod(),"upa_local_morale");
            if(nerve<1)out.add(new Row("population05.png","Home Ground",true,"The rebels are defending their own streets and homes. They lose "+less(nerve)+" less morale.",less(nerve)));
            float cover=mult(side.getDamageTakenMod(),"upa_cover");
            if(cover<1){
                String place=b.books()!=null&&b.books().level(Facility.SAFE_HOUSES)>1?"Stronghold":"Safe Houses";
                out.add(new Row("sleeper_cells.png",place,true,"Hidden exits and guarded doors. The rebels take "+less(cover)+" less damage until the government takes the "+place+".",less(cover)));
            }
            float above=mult(side.getDamageDealtMod(),"upa_orbit");
            if(above>1)out.add(new Row("orbital_station.png","Holding the Orbit",true,"The rebels took the station first. With their ships overhead they deal "+Math.round((above-1)*100)+"% more damage.",Math.round((above-1)*100)+"%"));
            float drill=mult(side.getDamageDealtMod(),"upa_training");
            if(drill>1)out.add(new Row("mercenaries.png","Trained Fighters",true,"The rebels have been trained to fight as units. They deal "+Math.round((drill-1)*100)+"% more damage.",Math.round((drill-1)*100)+"%"));
        }else{
            // Nexerelin shows the station itself when its owner defends.
            if(b.stationAttacks())out.add(new Row("orbital_station.png",GroundBattleIntel.getString("modifierStation"),true,
                GroundBattleIntel.getString("modifierStationDesc"),GroundBattleIntel.getString("modifierStationDescHighlight")));
            float walls=mult(side.getDamageTakenMod(),"upa_fortified");
            var fort=b.fort();
            if(walls<1&&fort!=null)out.add(new Row("military_base.png","Fortified Positions",true,
                "The garrison is dug in. It takes "+less(walls)+" less damage until the rebels take the "+fort.getName()+".",less(walls)));
            float loyal=Muster.loyal(b.front());
            if(loyal<1)out.add(new Row("dissidents.png","Divided Garrison",false,"Only "+Math.round(loyal*100)+"% of the garrison is willing to fight its own people.",Math.round(loyal*100)+"%"));
        }
        return out;
    }
    private static boolean held(GroundBattleSide side,KeySites k){
        String id=KeySites.MOD+k.name();
        return switch(k){case PORTS -> side.getMovementPointsPerTurn().getMultMods().containsKey(id);
            case ARMS -> side.getDamageDealtMod().getMultBonus(id)!=null;case FOOD -> side.getMoraleDamTakenMod().getMultBonus(id)!=null;};
    }
    private static float mult(StatBonus stat,String id){var m=stat.getMultBonus(id);return m==null?1:m.value;}
    private static String less(float mult){return Math.round((1-mult)*100)+"%";}
    /** The base game loads these only where a world shows them, so each is asked for once. */
    private static String icon(String name){
        String path=ICONS+name;
        if(loaded.add(path))try{Global.getSettings().loadTexture(path);}
        catch(IOException|RuntimeException ex){Global.getLogger(BattleModifiers.class).error("Rebels: no picture "+path,ex);}
        return path;
    }
    private static TooltipMakerAPI.TooltipCreator tip(Row row){
        return new TooltipMakerAPI.TooltipCreator(){
            public boolean isTooltipExpandable(Object p){return false;}
            public float getTooltipWidth(Object p){return 360;}
            public void createTooltip(TooltipMakerAPI t,boolean expanded,Object p){
                t.addPara(Words.literal(row.text()),0,Misc.getHighlightColor(),row.highlights());
            }
        };
    }
}
