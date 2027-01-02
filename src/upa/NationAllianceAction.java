package upa;

import exerelin.campaign.AllianceManager;
import exerelin.campaign.PlayerFactionStore;
import exerelin.campaign.ai.action.EnterAllianceAction;
import exerelin.campaign.ai.concern.StrategicConcern;
import java.util.Collection;
import java.util.List;

/**
 * Nexerelin's alliance action with the other side asked first: a freed nation is never put into an alliance, and
 * nobody is put into one with it, unless both sides are inclined (Alliance). Also answers for the player's own
 * alliance talks. Public with a public constructor because Nexerelin creates it by name. Saved with the AI.
 */
public class NationAllianceAction extends EnterAllianceAction {
    @Override public boolean canUse(StrategicConcern concern){
        if(!super.canUse(concern))return false;
        if(faction==null&&(alliance==null||alliance2==null))return true;
        List<Collection<String>> sides=AllianceRules.sides(ai.getFactionId(),faction==null?null:faction.getId(),
            alliance==null?null:alliance.getMembersCopy(),alliance2==null?null:alliance2.getMembersCopy());
        return Alliance.consents(sides.get(0),sides.get(1),false);
    }

    /** Whether the other side turns the player down. road: form, invite, join or merge; with: who the player talks to. */
    public static boolean refusesPlayer(String road,String with){
        String player=PlayerFactionStore.getPlayerFactionId();
        var ours=AllianceManager.getFactionAlliance(player);
        var theirs=AllianceManager.getFactionAlliance(with);
        Collection<String> askers=ours==null||road.equals("join")?List.of(player):ours.getMembersCopy();
        Collection<String> asked=theirs!=null&&(road.equals("join")||road.equals("merge"))?theirs.getMembersCopy():List.of(with);
        return !Alliance.consents(askers,asked,true);
    }
}
