package upa;

import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.RepLevel;
import com.fs.starfarer.api.ui.*;
import com.fs.starfarer.api.util.WeightedRandomPicker;
import exerelin.campaign.AllianceManager;
import exerelin.campaign.SectorManager;
import exerelin.campaign.ai.StrategicAI;
import exerelin.campaign.ai.action.*;
import exerelin.campaign.ai.concern.DiplomacyConcern;
import exerelin.campaign.alliances.Alliance;
import exerelin.utilities.NexUtilsFaction;
import exerelin.utilities.StringHelper;
import java.util.*;
import static upa.Rebels.*;

/**
 * "Our former rulers want us back": a freed nation's own concern in Nexerelin's strategic AI, listed in
 * data/config/exerelin/strategicAIConfig.json. Each names one power that fears the same ruler (the concern's faction),
 * and Nexerelin's own actions do the rest: better relations first, an alliance once both sides are willing.
 *
 * Nexerelin offers every concern to every faction, so this one refuses all but living nations with a living former
 * ruler. Public with a public constructor because Nexerelin creates it by name. Saved with the AI.
 */
public class FormerRulersConcern extends DiplomacyConcern {
    /** Faction id of the ruler feared when this was raised. A nation freed from someone else since drops the concern. */
    String ruler;

    /** The living former ruler of the nation this AI runs, or null, which also means the feature is off. */
    private String feared(){
        if(!Nations.on())return null;
        String id=Nations.ruler(ai.getFactionId());
        return id!=null&&SectorManager.isFactionAlive(id)?id:null;
    }

    @Override public boolean generate(){
        ruler=feared();
        if(ruler==null)return false;
        Set<?> known=getExistingConcernItems();
        if(known.size()>=NationRules.PARTNERS)return false;
        WeightedRandomPicker<FactionAPI> picker=new WeightedRandomPicker<>();
        for(String id:getRelevantLiveFactionIds()){
            FactionAPI other=sector().getFaction(id);
            if(other!=null&&!known.contains(other)&&wanted(other))
                picker.add(other,NationRules.weight(kin(id),getFactionStrength(other)));
        }
        faction=picker.pick();
        if(faction==null)return false;
        weigh();
        return true;
    }

    @Override public void update(){
        String now=feared();
        if(now==null||!now.equals(ruler)||faction==null||isFactionCommissionedPlayer(faction)
            ||!SectorManager.isFactionAlive(faction.getId())||!wanted(faction)){
            end();
            return;
        }
        weigh();
        super.update();
    }

    @Override public boolean isValid(){return super.isValid()&&ruler!=null&&ruler.equals(feared());}

    private void weigh(){
        priority.modifyFlat("base",NationRules.priority(getFactionStrength(ai.getFaction()),getFactionStrength(sector().getFaction(ruler))),
            StrategicAI.getString("statBase",true));
    }
    /** Another freed nation that broke from the same ruler. */
    private boolean kin(String id){return ruler.equals(Nations.ruler(id));}
    private boolean fears(String id){
        FactionAPI other=sector().getFaction(id),old=sector().getFaction(ruler);
        return other!=null&&!id.equals(ruler)&&NationRules.fears(kin(id),AllianceManager.areFactionsAllied(id,ruler),other.isHostileTo(ruler),
            other.getRelationship(ruler),getFactionStrength(other),getFactionStrength(old));
    }
    /** Worth courting: fears our ruler, can be talked to, is not at war with us and is not our ally already. */
    private boolean wanted(FactionAPI other){
        String us=ai.getFactionId(),id=other.getId();
        return !id.equals(us)&&!NexUtilsFaction.isPirateFaction(id)&&NexUtilsFaction.isDiplomacyEnabled(id)
            &&!other.isAtBest(us,RepLevel.HOSTILE)&&!AllianceManager.areFactionsAllied(us,id)&&fears(id);
    }

    /**
     * Nexerelin's coalition action looks at every faction in the sector. It may join us only with a power that shares
     * the fear, and never with the ruler or an ally of the ruler.
     */
    @Override public boolean canTakeAction(StrategicAction action){
        if(!(action instanceof EnterAllianceAction))return super.canTakeAction(action);
        if(ruler==null)return false;
        EnterAllianceAction pact=(EnterAllianceAction)action;
        Set<String> members=new LinkedHashSet<>();
        for(Alliance side:new Alliance[]{pact.getAlliance(),pact.getAlliance2()})if(side!=null)members.addAll(side.getMembersCopy());
        if(pact.getFaction()!=null)members.add(pact.getFaction().getId());
        members.remove(ai.getFactionId());
        if(members.contains(ruler))return false;
        // Free nations may make a pact among themselves, but only when they are inclined to each other (Alliance).
        if(p.on("alliance")&&members.stream().allMatch(Nations::isSlot)
            &&!members.stream().allMatch(id->upa.Alliance.inclined(ai.getFactionId(),id)))return false;
        return members.stream().anyMatch(this::fears);
    }
    /** When no pact is possible the coalition action falls back on courting anyone at all; hold it to the same powers. */
    @Override public StrategicAction initAction(StrategicAction action){
        if(action instanceof ShimAction){
            action=((ShimAction)action).pickShimmedAction();
            if(action==null)return null;
            if(!(action instanceof EnterAllianceAction)&&(action.getFaction()==null||!fears(action.getFaction().getId())))return null;
        }
        return super.initAction(action);
    }

    @Override public List<FactionAPI> getFactions(){
        List<FactionAPI> all=new ArrayList<>();
        if(faction!=null)all.add(faction);
        if(ruler!=null)all.add(sector().getFaction(ruler));
        return all;
    }
    @Override public LabelAPI createTooltipDesc(TooltipMakerAPI tooltip,CustomPanelAPI holder,float pad){
        LabelAPI label=super.createTooltipDesc(tooltip,holder,pad);
        FactionAPI old=ruler==null?null:sector().getFaction(ruler);
        if(old==null||faction==null)return label;
        label.setText(StringHelper.substituteFactionTokens(label.getText(),"other",old));
        label.setHighlight(old.getDisplayNameWithArticleWithoutArticle(),faction.getDisplayNameWithArticleWithoutArticle());
        label.setHighlightColors(old.getBaseUIColor(),faction.getBaseUIColor());
        return label;
    }
}
