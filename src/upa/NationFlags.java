package upa;

import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.FactionSpecAPI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import static upa.Rebels.*;

/**
 * Hands the base game's own player flags to freed nations, one holder each. A nation never takes a flag another nation
 * or the player's faction flies, and while a nation flies one the game's flag picker does not offer it to the player.
 */
final class NationFlags {
    private NationFlags(){}
    /** The picker's full list as the game loaded it, other mods' flags included. The spec outlives a campaign. */
    private static List<String> logos,crests;

    /** Random, but fixed for a world in a campaign, so reloading a save cannot reroll it. */
    static int pick(String world,Nations.Identity self){
        Set<Integer> living=living(self),used=new HashSet<>(living);
        for(Nations.Identity other:Nations.identities().values())if(other!=null&&other!=self&&other.flag>0)used.add(other.flag);
        long seed=31L*sector().getSeedString().hashCode()+world.hashCode();
        return NationRules.flag(new Random(seed*0x9E3779B97F4A7C15L),used,living);
    }
    /** A nation back from conquest keeps its flag unless somebody took it up in the meantime. */
    static boolean taken(Nations.Identity self){return living(self).contains(self.flag);}
    /** Flags in use now: by every living nation but this one, and by the player's faction. */
    private static Set<Integer> living(Nations.Identity self){
        Set<Integer> out=new HashSet<>();
        Set<String> active=Nations.occupied(null);
        for(Nations.Identity other:Nations.identities().values())
            if(other!=null&&other!=self&&!other.led&&other.flag>0&&active.contains(other.slot))out.add(other.flag);
        FactionAPI player=sector().getPlayerFaction();
        int own=player==null?0:NationRules.flagOf(player.getLogo());
        if(own>0)out.add(own);
        return out;
    }
    /** Offers the player every flag no living nation flies. With no nations, the game's list is back as it was. */
    static void offer(){
        FactionAPI player=sector().getPlayerFaction();
        FactionSpecAPI spec=player==null?null:player.getFactionSpec();
        if(spec==null||spec.getFlags()==null||spec.getCrests()==null||spec.getFlags().size()!=spec.getCrests().size())return;
        if(logos==null){logos=new ArrayList<>(spec.getFlags());crests=new ArrayList<>(spec.getCrests());}
        Set<Integer> flown=Nations.on()?living(null):Set.of();
        int own=NationRules.flagOf(player.getLogo());
        spec.getFlags().clear();spec.getCrests().clear();
        for(int i=0;i<logos.size();i++){
            int flag=NationRules.flagOf(logos.get(i));
            // The player's own flag stays listed: the picker marks the current choice.
            if(flag>0&&flag!=own&&flown.contains(flag))continue;
            spec.getFlags().add(logos.get(i));spec.getCrests().add(crests.get(i));
        }
    }
}
