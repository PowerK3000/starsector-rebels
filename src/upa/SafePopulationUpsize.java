package upa;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import exerelin.world.ExerelinProcGen.ProcGenEntity;
import exerelin.world.industry.bonus.PopulationUpsize;

/** Nex 0.12.3d queues candidates by industry, then applies bonuses without rechecking. */
public final class SafePopulationUpsize extends PopulationUpsize {
    @Override public boolean canApply(Industry ind, ProcGenEntity ent) {
        return Industries.POPULATION.equals(ind.getId()) && super.canApply(ind,ent)
            && Global.getSettings().getMarketConditionSpec("population_"+(ent.market.getSize()+1))!=null;
    }
    @Override public void apply(Industry ind, ProcGenEntity ent) {
        if(canApply(ind,ent)) super.apply(ind,ent);
    }
}

