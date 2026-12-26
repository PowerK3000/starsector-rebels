package upa;
import com.fs.starfarer.api.impl.campaign.econ.impl.BaseIndustry;
public class Drive extends BaseIndustry {
    public void apply(){super.apply(true);}
    public boolean isAvailableToBuild(){return false;}
    public boolean showWhenUnavailable(){return false;}
    public boolean canShutDown(){return false;}
}

