package upa;

import com.fs.starfarer.api.impl.campaign.ids.Factions;
import static upa.Rebels.*;

/**
 * A government beaten by a rising is worn out: for a while it declares no war on the new nation and sends nothing
 * against it. Its own switch, apart from Beneath Notice, which holds the war and the fleets back for both.
 * The player's own government is never held to it.
 */
final class OldRulerTruce {
    static final int MONTH_DAYS=30;

    static boolean on(){return Nations.on()&&p.on("oldRulerTruce");}
    static float days(){return p.n("oldRulerTruceMonths")*MONTH_DAYS;}
    static float left(long from){return days()-sector().getClock().getElapsedDaysSince(from);}

    /** Called once, when a nation is born, after its old ruler is on record. */
    static void begin(Nations.Identity n,Politics won){
        n.truceFrom=null;
        String ruler=Nations.ruler(n.slot);
        if(!on()||won==null||!"Opposition".equals(won.victor)||ruler==null||Factions.PLAYER.equals(ruler))return;
        n.truceFrom=sector().getClock().getTimestamp();
        // The war that freed it was fought on its own world. The two governments start the truce at peace.
        var nation=sector().getFaction(n.slot);
        if(nation!=null&&nation.isHostileTo(ruler))nation.setRelationship(ruler,Nations.BITTER);
        report.accept(n,ruler);
    }
    /** Replaced by trials, which have no intel screen to fill. */
    static java.util.function.BiConsumer<Nations.Identity,String> report=OldRulerTruceIntel::post;

    /** Is this power the old ruler of this nation, with the truce still running? */
    static boolean holds(String nation,String power){
        if(nation==null||power==null||!on()||!Nations.isSlot(nation))return false;
        Nations.Identity n=Nations.holder(nation);
        return n!=null&&n.truceFrom!=null&&!Factions.PLAYER.equals(power)&&power.equals(Nations.ruler(nation))&&left(n.truceFrom)>0;
    }
    /** The nation attacked its old ruler. */
    static void broken(String nation){
        Nations.Identity n=Nations.holder(nation);
        if(n!=null&&n.truceFrom!=null){n.broke=n.truceFrom;n.truceFrom=null;}
    }
}
