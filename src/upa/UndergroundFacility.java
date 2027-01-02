package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.econ.impl.BaseIndustry;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import java.awt.Color;

/**
 * One underground facility shown as a real structure on the ghost colony (ShadowColony), so the vanilla colony screen
 * draws it with its own art, name and construction bar. It has no economic effect: the underground's books
 * (Underground, Ledger) stay the only source of truth, and the ghost colony exists only while the screen is open.
 * The local fund pays for projects, so vanilla wallet costs read zero. An upgrade books at once. A new facility waits
 * in vanilla's construction queue, which ShadowColony reads when the screen closes.
 *
 * Retired facilities (Facility.retired) keep their industries.csv rows only so a stale ghost left by a crash can still
 * deserialize before ShadowColony.sweepAll removes it: they are never offered, never shown and never stocked.
 *
 * One extra row, upa_u_payroll, is not a facility: it is the fighters' pay. The ghost carries it, hidden, while the
 * council has anyone enlisted, so the colony screen's Upkeep/month box (MarketAPI.getIndustryUpkeep, which sums every
 * industry, hidden ones included) shows the whole monthly bill: fighters' pay plus facility upkeep. It is hidden from
 * the structure grid (IndustryListPanel drops isHidden() industries, 0.98.5a bytecode) and never offered for building.
 */
public class UndergroundFacility extends BaseIndustry {
    static final String PREFIX="upa_u_";

    static final String UP="_up";
    /** The fighters' pay line of the monthly bill; see the class comment. Never a Facility constant. */
    static final String PAYROLL=PREFIX+"payroll";
    boolean payroll(){return PAYROLL.equals(getId());}
    /** A retired facility's row: kept for old ghosts only, never offered or shown. */
    boolean retired(){Facility f=facility();return f!=null&&f.retired;}
    /** An upgrade target ("<facility>_up"): the next level, offered only through vanilla's Upgrade option. */
    boolean nextLevel(){return getId().endsWith(UP);}
    Facility facility(){
        String id=getId().substring(PREFIX.length());
        if(id.endsWith(UP))id=id.substring(0,id.length()-UP.length());
        return WardView.facility(id.toUpperCase(java.util.Locale.ROOT));
    }
    Underground books(){
        // Never offer another market a facility merely because the underground is open on a different tab.
        return market==null&&nextLevel()?ShadowColony.open:ShadowColony.books(market);
    }

    /**
     * Upkeep/month on the colony screen is the sum of every industry's upkeep, so each facility posts its own built
     * levels and the payroll row posts the fighters' pay: together, exactly Underground.upkeep(). The hidden stores
     * are written by ShadowColony.dress and restock, not here.
     */
    @Override public void apply(){
        super.apply(false);
        Underground u=books();
        if(u==null)return;
        if(payroll()){getUpkeep().modifyFlat("upa_payroll",u.fighterPay(),"Fighters' pay");return;}
        Facility f=facility();
        if(f!=null&&!nextLevel())getUpkeep().modifyFlat("upa_council",f.upkeep*u.level(f),"Facility upkeep");
    }
    @Override public void unapply(){super.unapply();}

    @Override public String getCurrentName(){
        Facility f=facility();
        Underground u=books();
        int level=(u==null||f==null?0:u.level(f))+(nextLevel()?1:0);
        if(f==null)return super.getCurrentName();
        // An upgrade is its own thing (Spaceport -> Megaport), never "II"; levels past the named ones keep a numeral.
        String named=Art.name(f,level);
        return level>2?named+" "+roman(level-1):named;
    }

    /** The built facility shows its level's picture; the upgrade preview row shows the upgrade's. */
    @Override public String getCurrentImage(){
        Facility f=facility();
        if(f==null||payroll())return super.getCurrentImage();
        Underground u=books();
        int level=Math.max(1,(u==null?0:u.level(f))+(nextLevel()?1:0));
        // The world itself decides ground or space, not the ghost this structure stands on.
        MarketAPI world=u==null?null:Global.getSector().getEconomy().getMarket(u.market);
        String image=Art.image(f,level,Art.orbital(world));
        return image==null?super.getCurrentImage():image;
    }
    private static String roman(int n){return n==2?"II":n==3?"III":String.valueOf(n);}

    @Override protected void addPostDescriptionSection(TooltipMakerAPI tooltip,IndustryTooltipMode mode){
        Underground u=books();
        if(u!=null&&facility()==Facility.TRAINING&&!nextLevel()&&u.level(Facility.TRAINING)>0)tooltip.addPara(CellVoice.centerLine(u),10f);
    }

    /** Hidden from the structure grid; it still counts in the Upkeep/month box (see the class comment). */
    @Override public boolean isHidden(){return payroll()||super.isHidden();}
    /** Offered in the build menu only while the council takes direct orders and can pay from its own fund. */
    @Override public boolean isAvailableToBuild(){
        if(payroll()||retired())return false;
        return (nextLevel()?upgradeRefusal():refusal())==null;
    }
    /** Greyed-out entries show only for live facilities not yet built; never the payroll or a retired facility. */
    @Override public boolean showWhenUnavailable(){
        Facility f=facility();Underground u=books();
        return !payroll()&&!nextLevel()&&f!=null&&!f.retired&&u!=null&&u.level(f)==0;
    }
    @Override public String getUnavailableReason(){String r=nextLevel()?upgradeRefusal():refusal();return r==null?"":r;}
    /** The ghost market the upgrade target is previewed on may be unset; fall back to the council it upgrades. */
    private String upgradeRefusal(){
        Facility f=facility();Underground u=books();
        if(f==null||u==null)return "No contact with the network.";
        if(f.retired)return RETIRED;
        if(u.frozen)return "This world has just changed hands and the network is still in hiding.";
        if(Underground.paused(u))return Underground.PAUSED;
        if(u.automatic)return WardView.DELEGATED;
        if(u.work!=null)return "The network is already building "+u.work.title+".";
        if(u.level(f)>=f.max)return "Fully developed.";
        if(u.credits<u.cost(f))return String.format("The network fund needs %,d credits.",u.cost(f));
        if(u.supplies<u.goods(f))return "The network's stores need "+u.goods(f)+" supplies.";
        return null;
    }
    private String refusal(){
        Facility f=facility();Underground u=books();
        if(f==null||u==null)return "No contact with the network.";
        if(f.retired)return RETIRED;
        if(!u.command())return "This network doesn't take orders from you.";
        if(u.frozen)return "This world has just changed hands and the network is still in hiding.";
        if(Underground.paused(u))return Underground.PAUSED;
        if(u.automatic)return WardView.DELEGATED;
        if(u.work!=null)return "The network is already building "+u.work.title+".";
        if(u.level(f)>=f.max)return "Fully developed.";
        if(!u.hasSite(f))return u.noSite();
        if(u.credits<u.cost(f))return String.format("The network fund needs %,d credits.",u.cost(f));
        if(u.supplies<u.goods(f))return "The network's stores need "+u.goods(f)+" supplies.";
        return null;
    }
    static final String RETIRED="The network no longer builds this; its work is part of another facility now.";
    /** Paid from the local fund, so vanilla must never charge the player's wallet. */
    @Override public float getBuildCost(){return 0;}
    @Override public float getBuildTime(){Facility f=facility();Underground u=books();return f==null||u==null?30:ShadowColony.buildDays(f,u);}

    /**
     * Orders from "Add industry or structure" do not come here: vanilla only queues them, and ShadowColony.book reads
     * the queue when the screen closes. This is for whatever starts the structure directly, such as another mod's
     * screen. The council's books then take the order at once, paid from the local fund. The structure has already been
     * added by then, so a refused order takes it back off the ghost: otherwise it would show as built.
     */
    @Override public void startBuilding(){
        // Filling the ghost on open never orders anything.
        if(ShadowColony.stocking)return;
        Facility f=facility();Underground u=ShadowColony.active(market);
        if(f==null||u==null||u.automatic){
            Global.getLogger(UndergroundFacility.class).warn("Rebels: underground order "+getId()+" not taken"
                +(f==null?": unknown facility":u==null?": no contact with the council":": the council chooses its own projects"));
            ShadowColony.discard(market,getId());
            return;
        }
        String refusal=u.start(f);
        if(refusal==null){
            super.startBuilding();
            showProgress(u.total,u.remaining);
        }
        String msg=refusal==null?f.title+" started. "+WardView.eta(u.months(f)):refusal;
        Global.getSector().getCampaignUI().addMessage(msg,refusal==null?Misc.getPositiveHighlightColor():Misc.getNegativeHighlightColor());
        Global.getLogger(UndergroundFacility.class).info("Rebels: underground order "+f+" at "+u.key()+": "+msg);
        if(refusal==null)ShadowColony.restock(market,u);
        else ShadowColony.discard(market,getId());
    }
    /** Cancelling construction on the colony screen abandons the project on the books, refunded as the council refunds it. */
    @Override public void notifyBeingRemoved(MarketAPI.MarketInteractionMode mode,boolean forUpgrade){
        super.notifyBeingRemoved(mode,forUpgrade);
        if(forUpgrade)return;
        Underground u=ShadowColony.active(market);
        if(u!=null&&u.work==facility())abandonProject();
        // Only the player's own "Shut down" says how it was ordered; the mod's own removals pass no mode.
        else if(mode!=null&&!ShadowColony.stocking)shutDown();
    }
    private void shutDown(){
        Facility f=facility();Underground u=ShadowColony.active(market);
        if(f==null||u==null||u.automatic||u.level(f)<=0)return;
        int cash=u.credits,stores=u.supplies;
        String refusal=u.demolish(f,refundShare());
        String msg=refusal==null?f.title+" shut down. Recovered "+WardView.credits(u.credits-cash)+" and "+(u.supplies-stores)+" supplies.":refusal;
        Global.getSector().getCampaignUI().addMessage(msg);
        Global.getLogger(UndergroundFacility.class).info("Rebels: underground shut down "+f+" at "+u.key()+": "+msg);
        if(refusal==null)ShadowColony.restock(market,u);
    }
    /** The base game's own share for a shut industry. */
    private static float refundShare(){return Global.getSettings().getFloat("industryRefundFraction");}
    /** Null when this facility can be shut down now. */
    private String shutRefusal(){
        Facility f=facility();Underground u=books();
        if(f==null||u==null||payroll()||u.level(f)<=0)return "Nothing to shut down.";
        if(!u.command())return "This network doesn't take orders from you.";
        if(u.frozen)return "This world has just changed hands and the network is still in hiding.";
        if(Underground.paused(u))return Underground.PAUSED;
        if(u.automatic)return WardView.DELEGATED;
        if(u.work==f)return "Cancel the work under way first.";
        return null;
    }
    /** Vanilla cancelUpgrade only resets this industry's progress flags. Reconcile the ledger once as well. */
    @Override public void cancelUpgrade(){
        if(isUpgrading())abandonProject();
        super.cancelUpgrade();
    }
    private void abandonProject(){
        Facility f=facility();Underground u=ShadowColony.active(market);
        if(f==null||u==null||u.work!=f)return;
        int cash=u.credits,stores=u.supplies;
        String refusal=u.cancel();
        String msg=refusal==null?f.title+" abandoned. Recovered "+WardView.credits(u.credits-cash)+" and "+(u.supplies-stores)+" supplies.":refusal;
        Global.getSector().getCampaignUI().addMessage(msg);
        Global.getLogger(UndergroundFacility.class).info("Rebels: underground cancel "+f+" at "+u.key()+": "+msg);
        if(refusal==null)ShadowColony.restock(market,u);
    }
    /**
     * What the order costs the council, shown on hover. Vanilla's confirmation is hardcoded and reads the wallet cost,
     * which is 0 on purpose (getBuildCost): the council's fund is the one ledger that pays, so the tooltip says so
     * plainly, and for a project under way it previews what cancelling returns to the fund.
     */
    @Override protected void addRightAfterDescriptionSection(TooltipMakerAPI tooltip,IndustryTooltipMode mode){
        Facility f=facility();Underground u=books();
        if(f==null||u==null||f.retired)return;
        int level=u.level(f);
        Color h=Misc.getHighlightColor();
        // The card keeps the base spec, so once upgraded the upgrade's own flavour follows the base description,
        // the way a Megaport reads as more than a Spaceport.
        if(!nextLevel()&&level>=2){
            try{
                var up=com.fs.starfarer.api.Global.getSettings().getIndustrySpec(getId()+UP);
                if(up!=null&&up.getDesc()!=null&&!up.getDesc().isEmpty())
                    tooltip.addPara(Art.name(f,level)+". "+up.getDesc(),10);
            }catch(RuntimeException ex){
                com.fs.starfarer.api.Global.getLogger(UndergroundFacility.class).warn("Rebels: no upgrade description for "+getId(),ex);
            }
        }
        if(u.work==f){
            tooltip.addPara("Under construction, already paid from the network's fund. %s remaining."+WardView.holdNote(),10,h,WardView.wait(u.remaining));
            tooltip.addPara("Cancelling returns %s credits and %s supplies to the network's fund. The 0 the confirmation shows is your wallet, which is neither charged nor refunded.",
                6,h,String.format("%,d",u.refund()),String.valueOf(u.fits(u.refundSupplies(),null)));
        }else if(level<f.max){
            boolean ordering=mode==IndustryTooltipMode.ADD_INDUSTRY||mode==IndustryTooltipMode.UPGRADE;
            if(ordering)tooltip.addPara("Your wallet pays nothing (the confirmation shows 0). The network's fund pays %s credits and %s supplies. %s to build."+WardView.holdNote(),
                10,h,String.format("%,d",u.cost(f)),String.valueOf(u.goods(f)),WardView.wait(u.months(f)));
            else tooltip.addPara("The next level costs the network's fund %s credits and %s supplies. %s to build."+WardView.holdNote(),10,h,
                String.format("%,d",u.cost(f)),String.valueOf(u.goods(f)),WardView.wait(u.months(f)));
        }
        if(u.command()){
            tooltip.addPara(WardView.sitesLine(u),6);
            if(level>0&&u.work!=f&&mode!=IndustryTooltipMode.ADD_INDUSTRY){
                int steps=level*(level+1)/2;
                tooltip.addPara("Shutting it down frees its site and returns %s credits and %s supplies to the network's fund. The 0 the confirmation shows is your wallet.",6,h,
                    String.format("%,d",(int)(f.credits*steps*refundShare())),String.valueOf(u.fits((int)(f.supplies*steps*refundShare()),f)));
            }
        }
        tooltip.addPara("Level %s of %s. Upkeep %s credits a month per level.",6,h,
            String.valueOf(level),String.valueOf(f.max),String.valueOf(f.upkeep));
        // Flavour lives in the description above; this is the one plain line saying what the facility does.
        tooltip.addPara("Effect: %s",6,Misc.getPositiveHighlightColor(),f.use);
    }

    /**
     * Vanilla keys disruption by class name, one industry per class. Every facility here shares this class, so one
     * raided facility would show all of them as shut.
     */
    @Override public String getDisruptedKey(){return "$core_disrupted_"+getId();}

    /** Mirrors construction in progress on the council's books. */
    void showProgress(int months,int remaining){
        building=true;
        upgradeId=books()!=null&&books().level(facility())>0?getSpec().getUpgrade():null;
        // The held months lengthen the bar, so vanilla's "days left" is the real wait and not a promise nobody keeps.
        buildTime=(Math.max(1,months)+WardView.hold())*30f;
        buildProgress=Math.max(0,months-remaining)*30f;
    }

    // RC10's industry popup checks showShutDown before adding the refund item and its W shortcut.
    @Override public boolean showShutDown(){
        Underground u=ShadowColony.books(market);
        return u==null?super.showShutDown():u.command()&&!payroll()&&facility()!=null&&u.level(facility())>0;
    }
    @Override public boolean canShutDown(){return ShadowColony.books(market)!=null&&shutRefusal()==null;}
    @Override public String getCanNotShutDownReason(){String r=shutRefusal();return r==null?"":r;}
    /** The next level is offered through vanilla's Upgrade option, on the same terms as a new facility. */
    @Override public boolean canUpgrade(){
        Facility f=facility();Underground u=books();
        return !nextLevel()&&f!=null&&u!=null&&u.level(f)>0&&u.level(f)<f.max;
    }
    @Override public void startUpgrading(){
        Facility f=facility();Underground u=ShadowColony.active(market);
        if(f==null||u==null||!canUpgrade())return;
        String refusal=upgradeRefusal();
        if(refusal==null)refusal=u.start(f);
        if(refusal==null){
            super.startUpgrading();
            showProgress(u.total,u.remaining);
        }
        // A refused upgrade adds nothing to the ghost (the built facility is the one asked to upgrade), so there is
        // no phantom to withdraw; the facility simply stays at its level.
        String msg=refusal==null?f.title+" upgrade started. "+WardView.eta(u.months(f)):refusal;
        Global.getSector().getCampaignUI().addMessage(msg,refusal==null?Misc.getPositiveHighlightColor():Misc.getNegativeHighlightColor());
        Global.getLogger(UndergroundFacility.class).info("Rebels: underground upgrade "+f+" at "+u.key()+": "+msg);
        if(refusal==null)ShadowColony.restock(market,u);
    }
    @Override public boolean canDowngrade(){return false;}
    @Override public boolean canImprove(){return false;}
    @Override public boolean canInstallAICores(){return false;}
    @Override public boolean isIndustry(){return false;}
}
