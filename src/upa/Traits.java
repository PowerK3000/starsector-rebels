package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.Conditions;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import exerelin.utilities.NexUtilsMarket;

/**
 * Gives each world its underlying trait once and keeps it in the market's memory, so conquest and later building never
 * change it. Occupation is read live on top of it. The market condition only displays the result.
 */
final class Traits {
    static final String MEMORY="$upaTrait";

    /** The world's trait today. The underlying one is derived and stored the first time it is asked for. */
    static Trait of(MarketAPI m){
        String saved=Rebels.mem(m).getString(MEMORY);
        Trait underlying;
        try{underlying=Trait.stored(saved);}
        catch(IllegalArgumentException ex){
            // Written by a newer build. Leave the value alone so that build can still read it.
            Global.getLogger(Traits.class).warn("Rebels: unknown world trait "+saved+" at "+m.getId());
            return Trait.current(Trait.NONE,occupied(m));
        }
        if(underlying==null){
            underlying=derive(m);
            Rebels.mem(m).set(MEMORY,underlying.name());
        }
        return Trait.current(underlying,occupied(m));
    }

    /** Held by someone other than its first ruler. A nation or a free world that left that ruler is not occupied. */
    private static boolean occupied(MarketAPI m){
        String origin=NexUtilsMarket.getOriginalOwner(m),owner=m.getFactionId();
        return origin!=null&&!origin.equals(owner)&&!Factions.INDEPENDENT.equals(owner)&&!Nations.isSlot(owner);
    }

    private static Trait derive(MarketAPI m){
        return Trait.derive(false,m.hasCondition(Conditions.LUDDIC_MAJORITY),m.getSize(),
            m.hasIndustry(Industries.HEAVYINDUSTRY)||m.hasIndustry(Industries.ORBITALWORKS),
            m.hasIndustry(Industries.MILITARYBASE)||m.hasIndustry(Industries.HIGHCOMMAND),
            m.getHazardValue(),
            m.hasIndustry(Industries.FARMING)||m.hasIndustry(Industries.AQUACULTURE),
            m.hasIndustry(Industries.MINING));
    }

    /** Shows the trait on worlds that can rebel and takes it off all others. Cheap when nothing has changed. */
    static void sync(MarketAPI m){
        try{
            Trait trait=Rebels.eligible(m)?of(m):Trait.NONE;
            for(Trait other:Trait.values())
                if(other!=trait&&other.condition!=null&&m.hasCondition(other.condition))m.removeCondition(other.condition);
            if(trait.condition==null||m.hasCondition(trait.condition))return;
            m.addCondition(trait.condition);
            if(m.getCondition(trait.condition)!=null)m.getCondition(trait.condition).setSurveyed(true);
        }catch(RuntimeException ex){
            Global.getLogger(Traits.class).error("Rebels: could not show the world trait at "+m.getId(),ex);
        }
    }

    /** The month's trait effect on this world's record, after Politics.step. */
    static void month(MarketAPI m,Politics v,boolean wasWar){of(m).month(v,wasWar);}
}
