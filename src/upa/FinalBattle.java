package upa;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import exerelin.campaign.intel.groundbattle.GroundBattleIntel;
import static upa.Rebels.*;

/** Warning and dispatch for the final stage of an armed war. */
final class FinalBattle {
    private FinalBattle(){}

    static boolean consider(MarketAPI m,Politics v){
        if(m==null||v==null||!v.war||data()==null||!target(m)||GroundBattleIntel.getOngoing(m)!=null)return false;
        int turn=data().turn;
        int last=launched().getOrDefault(m.getId(),0);
        if(v.finalWarningTurn==0){
            if(!FinalBattleRules.due(v.age,v.control,v.damage,turn,last))return false;
            v.finalWarningTurn=turn;
            Dispatch.event(v,"Final battle ahead",m.getName()+" - A decisive ground battle is expected next month.");
            return false;
        }
        if(!FinalBattleRules.launch(v.finalWarningTurn,turn))return false;
        // A raid this month can empty the stores minutes before the battle. One month's grace, once, to rearm the living.
        Underground u=Underground.leading(m,v);
        if(u!=null&&FinalBattleRules.rearm(u.raidTurn==turn,u.personnel.reserve,u.available(),v.finalWarningTurn,turn)){
            Dispatch.event(v,"Final battle delayed",m.getName()+" - The raid cost the network its ammunition. The battle is put off for a month.");
            return false;
        }
        boolean rising=FinalBattleRules.rising(v.control);
        boolean started=rising?Uprising.launch(m,v):UndergroundAssault.start(m,v);
        if(started)v.finalWarningTurn=0;
        return started;
    }
}
