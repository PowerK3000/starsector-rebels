package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import exerelin.campaign.intel.groundbattle.GBUtils;
import exerelin.campaign.intel.groundbattle.GroundUnitDef;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import static upa.Rebels.*;

/**
 * Wartime sabotage. Nexerelin's own rebellions struck an industry every 30-42 days; Rebels replaced those rebellions,
 * so this keeps their rhythm, random spread and 30-120 day shutdowns, but the two strengths are ours: the network's
 * armed reserve with its Training against the garrison a rising would face. A month in open battle has no strike,
 * because the battle already disrupts the sites it is fought over. The shutdown itself feeds the war through the
 * existing rules (Federation.assess), so nothing is added to Control or Loyalty here.
 */
final class Sabotage {
    private Sabotage(){}
    /** Fewest armed fighters a network needs before it risks a team. */
    static final int CREW=20;
    /**
     * Share of the garrison a strike meets: it guards the whole world, and a team picks one site. Set from 14 live
     * strikes (measured in game over a year) where the full garrison let only one work; see SabotageTrial.
     */
    static final float SITE_GUARD=.4f;
    static final int MIN_DAYS=30, MAX_DAYS=120;
    /** Share of the armed reserve sent, and the share of that team lost when it works and when it fails. */
    static final float TEAM=.05f, LOST_WON=.2f, LOST_FAILED=.6f;

    /** days is 0 for a failed strike. */
    record Strike(int team,int lost,int days){}

    /**
     * One strike. strength is the network's fighting value over the garrison's: 1 is parity. Null when the network is
     * too small or the inputs are unusable, in which case nothing may change.
     */
    static Strike plan(int armed,float strength,Random r){
        if(armed<CREW||!Float.isFinite(strength)||strength<=0||r==null)return null;
        float attack=strength/SITE_GUARD*(.75f+1.25f*r.nextFloat()), defence=.5f+1.25f*r.nextFloat();
        float days=Math.min(MAX_DAYS,MIN_DAYS*attack/defence);
        boolean won=days>=MIN_DAYS;
        int team=Math.max(1,Math.round(armed*TEAM));
        return new Strike(team,Math.max(1,Math.round(team*(won?LOST_WON:LOST_FAILED))),won?Math.round(days):0);
    }
    /** Head-to-head fighting value from Muster's square-law estimate; NaN stays NaN and plan() refuses it. */
    static float strength(int worth,float garrison,float perFighter,float damageTaken,int training){
        return (float)Math.sqrt(Muster.estimate(worth,garrison,perFighter,damageTaken,Muster.training(training)));
    }
    /**
     * Nexerelin's target rule: no spaceport, nothing raid-proof (which also covers our hidden facilities). Unlike
     * Nexerelin, an industry must have recovered first, so shutdowns never stack past MAX_DAYS.
     */
    static List<Industry> targets(MarketAPI m){
        List<Industry> all=new ArrayList<>();
        for(Industry i:m.getIndustries())if(i!=null&&i.canBeDisrupted()&&!i.isDisrupted()
            &&!i.getSpec().hasTag(Industries.TAG_UNRAIDABLE)&&!i.getSpec().hasTag(Industries.TAG_SPACEPORT))all.add(i);
        return all;
    }
    /** Month end of a war that is not in open battle. */
    static void month(MarketAPI m,Politics v){
        if(p==null||!p.on("sabotage")||v==null||!v.war||v.age<1||!WarEconomy.active(m,v)||Uprising.engaged(m))return;
        Underground u=Underground.leading(m,v);
        if(u==null||u.frozen)return;
        FactionAPI side=Uprising.attacker(m,v);
        List<Industry> targets=targets(m);
        if(side==null||targets.isEmpty())return;
        GroundUnitDef rebel=GroundUnitDef.getUnitDef(GroundUnitDef.REBEL);
        if(rebel==null)return;
        float garrison;
        try{
            garrison=GBUtils.estimateTotalDefenderStrength(m,side,true)*Muster.loyal(v);
        }catch(RuntimeException ex){
            Global.getLogger(Sabotage.class).error("Rebels: could not estimate the garrison at "+m.getId()+"; no sabotage this month",ex);
            return;
        }
        float perFighter=rebel.strength/Math.max(1,rebel.personnel==null?1:rebel.personnel.mult);
        int armed=u.available();
        Random r=data().rng;
        Strike s=plan(armed,strength(u.armed().worth(Raids.units(m)),garrison,perFighter,rebel.damageTakenMult,u.level(Facility.TRAINING)),r);
        if(s==null)return;
        Industry hit=targets.get(r.nextInt(targets.size()));
        int lost=u.personnel.lose(s.lost());
        String cost=lost==1?" One fighter was lost.":" "+lost+" fighters were lost.";
        String text;
        if(s.days()>0){
            hit.setDisrupted(s.days());
            WarEconomy.refresh(m,v);
            text="Saboteurs shut down the "+hit.getCurrentName()+" for "+s.days()+" days."+cost;
        }else text="An attempt to sabotage the "+hit.getCurrentName()+" failed."+cost;
        Dispatch.event(v,s.days()>0?"Industry sabotaged":"Sabotage failed",m.getName()+" - "+text);
        Global.getLogger(Sabotage.class).info("Rebels sabotage "+m.getId()+" "+hit.getId()+" days "+s.days()+" armed "+armed+" garrison "+Math.round(garrison)+" lost "+lost);
    }
}
