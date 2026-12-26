package upa;

import com.fs.starfarer.api.impl.campaign.econ.impl.BaseIndustry;

/** One inert site on an off-economy underground battlefield. */
public final class BattleHideout extends BaseIndustry {
    @Override public void apply(){super.apply(false);}
    @Override public void unapply(){super.unapply();}
    @Override public boolean isAvailableToBuild(){return false;}
    /** It shares its pictures with Safe Houses and the Stronghold, and shows whichever of them is not on the map beside it. */
    @Override public String getCurrentImage(){
        Underground u=market==null?null:Underground.byKey(market.getMemoryWithoutUpdate().getString(ShadowColony.KEY));
        return Art.image(Facility.SAFE_HOUSES,u!=null&&u.level(Facility.SAFE_HOUSES)==1?2:1);
    }
}
