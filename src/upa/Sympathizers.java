package upa;
import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import static upa.Rebels.*;
public class Sympathizers extends BaseMarketConditionPlugin {
 /** Full quarters of the Damage bar (0-4), the step every damage penalty is counted in. */
 static int quarters(float damage){return (int)(Politics.cap(Politics.fin(damage))/Bars.DAMAGE_STEP);}
 static void clear(MarketAPI m){
    if(m==null)return;
    WarEconomy.clear(m);
    m.getStability().unmodifyFlat(COND);
    m.getAccessibilityMod().unmodifyFlat(COND);
    if(m.getIndustries()!=null)for(var industry:m.getIndustries())if(industry!=null)industry.getSupplyBonusFromOther().unmodifyFlat(COND);
 }
 static void refresh(MarketAPI m){
    if(m==null)return;
    clear(m);
    if(data()==null)return;
    Politics a=data().worlds.get(m.getId());
    if(a!=null&&a.owner!=null&&a.owner.equals(m.getFactionId())&&(!RESERVED.contains(m.getId())||!p.on("storyWorlds"))){
        WarEconomy.refresh(m,a);
        // Damage in quarters (two-bar model): every full 25% costs 5 accessibility; industry -1 at 50%, -2 at 100%.
        int level=quarters(a.damage);
        if(level>0){
            m.getAccessibilityMod().modifyFlat(COND,-.05f*level,"Civil war damage");
            if(level>=2&&m.getIndustries()!=null)for(var industry:m.getIndustries())if(industry!=null&&industry.isIndustry())
                industry.getSupplyBonusFromOther().modifyFlat(COND,-level/2,"Civil war damage");
        }
        m.getStability().modifyFlat(COND,a.war?-2:Politics.fin(a.support)>=Politics.UNREST?-1:0,"Political unrest");
    }
 }
 public void apply(String id){refresh(market);}
 public void unapply(String id){clear(market);}
 public void createTooltipAfterDescription(TooltipMakerAPI t,boolean expanded){
    if(data()==null||market==null)return;
    Politics v=data().worlds.get(market.getId());
    if(v!=null&&v.war)t.addPara("Civil war: Control %s / Damage %s",6,com.fs.starfarer.api.util.Misc.getHighlightColor(),
        Bars.pct(v.control)+"%",Bars.pct(v.damage)+"%");
    if(WarEconomy.active(market,v))t.addPara("War increases local demand for supplies, food, marines, heavy armaments and fuel. Shortages can raise purchase prices, including on the black market.",4);
    if(v!=null&&quarters(v.damage)>0){
        int level=quarters(v.damage);
        t.addPara("War damage reduces accessibility by "+(5*level)+" percentage points"+(level>=2?" and industrial output by "+(level/2):"")+
            ". Each full 25% of Damage costs 5 accessibility; industry loses 1 at 50% and 2 at 100%.",4);
    }
    if(v==null||v.owner==null||!v.owner.equals(market.getFactionId()))return;
    t.addPara(Bars.LOYALTY+" "+Bars.loyaltyPct(v)+"  /  "+v.response,6);
    t.addPara(Bars.LOYALTY_HELP,4);
    if(v.war)t.addPara("Civil war reduces stability by 2. "+v.cause+" is fighting the government.",4);
    else if(Politics.fin(v.support)>=Politics.UNREST)t.addPara(Bars.unrestWarning(),4);
    if(Contact.offered(market))t.addPara("To start a cell here, meet someone in the bar, or order an agent to Establish Local Presence.",4);
    if(v.truce>0)t.addPara("Recovery lasts another "+Words.count(v.truce,"month","months")+". New uprisings are suspended and damage recedes.",4);
    if(v.repression()>0)t.addPara("Security operations here make underground organizers easier to find.",4);
    if(v.grievance!=null)t.addPara(v.grievance,4);
 }
}
