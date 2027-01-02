package com.fs.starfarer.api.impl.campaign.rulecmd;

import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemKeys;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.Misc.Token;
import java.util.*;

/**
 * The war division's conversations: peace talks, the hidden anchorage and the victors' quarrel, raised with a cell
 * leader (cell) or a world's administrator (office). The rows are at the end of rules.csv.
 *   UPAWar offered cell|office   condition: there is something to say about this world.
 *   UPAWar menu cell|office      says what is going on and lists the choices.
 *   UPAWar picked                condition: the selected option is one of those. act: does it.
 *   UPAWar anchorage             the hidden anchorage's own screen. anchorPicked, anchorAct: a hand-over there.
 */
public class UPAWar extends BaseCommandPlugin {
    static final String PICK="upaWar:", BACK="upaShipBack", DOCK="upaAnchor:";

    @Override
    public boolean execute(String ruleId,InteractionDialogAPI dialog,List<Token> params,Map<String,MemoryAPI> memoryMap){
        if(dialog==null||params==null||params.isEmpty())return false;
        SectorEntityToken entity=dialog.getInteractionTarget();
        MarketAPI market=entity==null?null:entity.getMarket();
        String op=params.get(0).getString(memoryMap);
        boolean cell=params.size()>1&&"cell".equals(params.get(1).getString(memoryMap));
        MemoryAPI local=memoryMap==null?null:memoryMap.get(MemKeys.LOCAL);
        String option=local==null?null:local.getString("$option");
        switch(op){
            case "offered": return upa.WarTalk.offered(market,cell);
            case "menu": return menu(dialog,market,cell);
            case "picked": return option!=null&&option.startsWith(PICK);
            case "act": {
                if(option==null||!option.startsWith(PICK))return false;
                String[] part=option.substring(PICK.length()).split(":",2);
                if(part.length<2)return false;
                dialog.getTextPanel().addPara(upa.WarTalk.act(market,"cell".equals(part[0]),part[1]),Misc.getHighlightColor());
                FireAll.fire(null,dialog,memoryMap,"PopulateOptions");
                return true;
            }
            case "anchorage": return anchorage(dialog,entity,null);
            case "anchorPicked": return option!=null&&option.startsWith(DOCK);
            case "anchorAct":
                if(option==null||!option.startsWith(DOCK))return false;
                return anchorage(dialog,entity,upa.WarTalk.deal(entity,option.substring(DOCK.length())));
            default:
                com.fs.starfarer.api.Global.getLogger(UPAWar.class).warn("Rebels: unknown UPAWar operation "+op+" in rule "+ruleId);
                return false;
        }
    }
    /** The dock's own screen, shown again after each hand-over with what came of it. */
    private boolean anchorage(InteractionDialogAPI dialog,SectorEntityToken dock,String result){
        if(result!=null)dialog.getTextPanel().addPara(result,Misc.getHighlightColor());
        String words=upa.WarTalk.arrive(dock);
        var options=dialog.getOptionPanel();
        options.clearOptions();
        dialog.getTextPanel().addPara(words!=null?words:"There is nothing here any more.");
        for(String[] c:upa.WarTalk.visit(dock)){
            String id=DOCK+c[0];
            options.addOption(c[1],id);
            if(c[3]!=null){options.setEnabled(id,false);options.setTooltip(id,c[3]);}
            else options.setTooltip(id,c[2]);
        }
        options.addOption("Leave","defaultLeave");
        options.setShortcut("defaultLeave",org.lwjgl.input.Keyboard.KEY_ESCAPE,false,false,false,true);
        return true;
    }
    private boolean menu(InteractionDialogAPI dialog,MarketAPI market,boolean cell){
        for(String line:upa.WarTalk.brief(market))dialog.getTextPanel().addPara(line);
        var options=dialog.getOptionPanel();
        options.clearOptions();
        for(String[] c:upa.WarTalk.choices(market,cell)){
            String id=PICK+(cell?"cell:":"office:")+c[0];
            options.addOption(c[1],id);
            if(c[3]!=null){options.setEnabled(id,false);options.setTooltip(id,c[3]);}
            else options.setTooltip(id,c[2]);
        }
        options.addOption("Back",BACK);
        options.setShortcut(BACK,org.lwjgl.input.Keyboard.KEY_ESCAPE,false,false,false,true);
        return true;
    }
}
