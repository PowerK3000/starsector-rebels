package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.IntelUIAPI;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import java.awt.Color;
import java.util.Set;
import static upa.Rebels.*;

/** One colony's report: how bad it is, why, and the answers a government has. Saved, so it holds only ids and text. */
public class HomeIntel extends BaseIntelPlugin {
    enum Answer { CONCEDE, TALK, STATION, RECALL, FORCE }

    private final String market;
    private String latest, ending;

    private HomeIntel(String market){this.market=market;}

    static HomeIntel find(String market){
        for(var i:sector().getIntelManager().getIntel(HomeIntel.class)){
            HomeIntel h=(HomeIntel)i;
            if(market.equals(h.market)&&h.ending==null&&!h.isEnding()&&!h.isEnded())return h;
        }
        return null;
    }
    static void open(String market){
        if(find(market)!=null)return;
        HomeIntel h=new HomeIntel(market);
        h.setImportant(true);
        // Quiet: tell() sends the one message that says what happened.
        sector().getIntelManager().addIntel(h,true);
    }
    static void tell(String market,String news){
        HomeIntel h=find(market);
        if(h==null)return;
        h.latest=news;
        h.sendUpdateIfPlayerHasIntel(news,false);
    }
    static void close(String market,String why){
        HomeIntel h=find(market);
        if(h==null)return;
        h.ending=why;
        h.setImportant(false);
        h.sendUpdateIfPlayerHasIntel(why,false);
        h.endAfterDelay(30);
        // The delay only counts down while something advances the report.
        sector().addScript(h);
    }

    static String news(HomeRules.Event event,String place){
        return switch(event){
            case WARNED -> "People on "+place+" are organizing against your government.";
            case UNDERGROUND -> "An underground has formed on "+place+".";
            case ON_THE_BRINK -> place+" is close to open war.";
            case WAR -> "Civil war has broken out on "+place+".";
            case FINAL_WARNING -> "The rebels are close to taking "+place+". You will lose the colony if nothing changes.";
            case SETTLED -> "The unrest on "+place+" has died down.";
            case GOVERNMENT_WON -> "Your government has ended the rebellion on "+place+".";
            case CEASEFIRE -> "The fighting on "+place+" has ended in an agreement.";
            default -> null;
        };
    }
    static String headline(HomeRules.Colony r,String place){
        return switch(r.stage){
            case WAR -> r.lossWarned>0?"You are about to lose "+place:"Civil war on "+place;
            case UNDERGROUND -> "Underground on "+place;
            default -> "Unrest on "+place;
        };
    }

    /** The last news, or null once it no longer describes the colony: things can cool down without an event of their own. */
    private String current(HomeRules.Colony r){
        if(latest==null||r==null)return latest;
        String place=place();
        if(latest.equals(news(HomeRules.Event.UNDERGROUND,place))&&r.stage!=HomeRules.Stage.UNDERGROUND)return null;
        if(latest.equals(news(HomeRules.Event.ON_THE_BRINK,place))&&(r.stage!=HomeRules.Stage.UNDERGROUND||r.hot==0))return null;
        return latest.startsWith(news(HomeRules.Event.FINAL_WARNING,place))&&r.lossWarned==0?null:latest;
    }

    private MarketAPI world(){return Global.getSector().getEconomy().getMarket(market);}
    private String place(){MarketAPI m=world();return m==null?"a lost colony":m.getName();}

    @Override protected String getName(){
        MarketAPI m=world();
        HomeRules.Colony r=HomeUnrest.record(m);
        if(ending!=null||r==null)return "Unrest on "+place()+" - Over";
        return headline(r,m.getName());
    }
    @Override public Color getTitleColor(ListInfoMode mode){
        HomeRules.Colony r=HomeUnrest.record(world());
        return r!=null&&r.stage.ordinal()>=HomeRules.Stage.UNDERGROUND.ordinal()?Misc.getNegativeHighlightColor():super.getTitleColor(mode);
    }
    @Override protected void addBulletPoints(TooltipMakerAPI info,ListInfoMode mode,boolean isUpdate,Color tc,float initPad){
        bullet(info);
        String text=ending!=null?ending:current(HomeUnrest.record(world()));
        if(isUpdate&&getListInfoParam() instanceof String s)text=s;
        if(text!=null)info.addPara(text,tc,initPad);
        unindent(info);
    }
    @Override public void createSmallDescription(TooltipMakerAPI info,float width,float height){
        float pad=10;
        Color hl=Misc.getHighlightColor();
        MarketAPI m=world();
        HomeRules.Colony r=HomeUnrest.record(m);
        if(ending!=null||r==null){
            info.addPara(ending==null?"This is over.":ending,pad);
            return;
        }
        HomeRules.Causes c=HomeUnrest.causes(m,r);
        String now=current(r);
        if(now!=null)info.addPara(now,pad);
        info.addPara("Loyalty to you is %s. A movement organizes at 50%% or below and war can start at 25%% or below.",pad,hl,Bars.loyaltyPct(r.support));
        if(r.stage==HomeRules.Stage.WAR){
            info.addPara("Rebel control is %s and war damage is %s. You lose the colony at 100%% control, after a final warning.",pad,hl,
                Bars.pct(r.control)+"%",Bars.pct(r.damage)+"%");
            if(r.lossWarned>0)info.addPara("Final warning. The rebels can take the colony within a few months.",Misc.getNegativeHighlightColor(),pad);
        }
        info.addPara("Causes",Misc.getGrayColor(),pad);
        boolean any=false;
        if(!m.isPlayerOwned())info.addPara("The colony governs itself. The unrest is paused and takes up again if you revoke its autonomy within a year.",3);
        if(HomeRules.wellRun(c))info.addPara("The colony is well run. It will not rise, and any fighting will die down.",3);
        if(c.stability<5){info.addPara("Low stability.",3);any=true;}
        if(c.shortages>0){info.addPara("Shortages of everyday goods.",3);any=true;}
        if(c.conquered){info.addPara("The people remember another government.",3);any=true;}
        if(r.resentment>0){info.addPara("Anger at the use of force.",3);any=true;}
        if(!any)info.addPara("Nothing is feeding the unrest now, so it is fading.",3);
        info.addPara("Stability of 7 or more with goods in supply makes a colony safe. A garrison helps as well.",pad);
        info.addPara("Marines stationed here: %s of the %s this colony needs. Each costs %s credits a month.",pad,hl,
            Misc.getWithDGS(r.garrison),Misc.getWithDGS(HomeRules.marinesNeeded(m.getSize())),""+HomeRules.MARINE_PAY);
        if(r.unpaid)info.addPara("The garrison was not paid last month and is keeping no order.",Misc.getNegativeHighlightColor(),3);
        for(Answer a:Answer.values()){
            String blocked=blocked(a,r,m);
            ButtonAPI button=addGenericButton(info,width,label(a,r,m),a);
            button.setEnabled(blocked==null);
            if(blocked!=null)info.addPara(blocked,Misc.getGrayColor(),3);
        }
    }

    private static float credits(){return sector().getPlayerFleet().getCargo().getCredits().get();}

    static String blocked(Answer a,HomeRules.Colony r,MarketAPI m){
        int turn=data().turn,size=m.getSize();
        if(a!=Answer.RECALL&&!HomeUnrest.watched(m))return m.isPlayerOwned()?"Nothing can be done here now.":"The colony governs itself.";
        return switch(a){
            case CONCEDE -> HomeRules.concedeBlocked(r,turn,credits(),size);
            case TALK -> HomeRules.talkBlocked(r,turn,credits(),size);
            case FORCE -> HomeRules.forceBlocked(r,turn,size,HomeUnrest.marinesAtHand(m));
            case STATION -> r.garrison>=HomeRules.marinesLimit(size)?"There is no room for more marines.":
                HomeUnrest.marinesAtHand(m)<=0?"Put marines in this colony's storage, or bring your fleet into the system with marines aboard.":null;
            case RECALL -> r.garrison<=0?"No marines are stationed here.":null;
        };
    }
    static String label(Answer a,HomeRules.Colony r,MarketAPI m){
        boolean war=r.stage==HomeRules.Stage.WAR;
        return switch(a){
            case CONCEDE -> "Grant concessions";
            case TALK -> war?"Offer a settlement":"Hear their demands";
            case STATION -> "Station marines";
            case RECALL -> "Recall the marines";
            case FORCE -> war?"Order an assault":"Order a crackdown";
        };
    }

    @Override public boolean doesButtonHaveConfirmDialog(Object id){return id instanceof Answer;}
    @Override public void createConfirmationPrompt(Object id,TooltipMakerAPI prompt){
        MarketAPI m=world();
        HomeRules.Colony r=HomeUnrest.record(m);
        if(r==null||!(id instanceof Answer a)){super.createConfirmationPrompt(id,prompt);return;}
        Color hl=Misc.getHighlightColor();
        boolean war=r.stage==HomeRules.Stage.WAR;
        switch(a){
            case CONCEDE -> prompt.addPara("Spend %s credits on reforms. Loyalty rises by %s and anger cools. Each grant is worth less than the last.",0,hl,
                Misc.getDGSCredits(HomeRules.concessionCost(m.getSize())),Math.round(HomeRules.concessionWorth(r.concessions))+" points");
            case TALK -> {
                if(war)prompt.addPara("Pay %s credits for a settlement. The war ends and no new one can start for %s months.",0,hl,
                    Misc.getDGSCredits(HomeRules.treatyCost(m.getSize())),""+HomeRules.truceAfter(r));
                else prompt.addPara("Meet the movement's leaders. Loyalty rises a little and their anger cools. It costs nothing, and you can't meet them again for %s months.",0,hl,
                    ""+HomeRules.TALK_WAIT);
            }
            case STATION -> prompt.addPara("Send up to %s marines ashore from storage here, then from your fleet. Each costs %s credits a month.",0,hl,
                ""+HomeRules.MARINE_STEP,""+HomeRules.MARINE_PAY);
            case RECALL -> prompt.addPara("All %s marines return to storage here. The colony loses their hold on it.",0,hl,Misc.getWithDGS(r.garrison));
            case FORCE -> {
                if(war)prompt.addPara("Attack the rebel districts. Rebel control falls. It costs %s spare marines, who replace the fallen.",0,hl,
                    Misc.getWithDGS(HomeRules.casualties(r)));
                else prompt.addPara("Arrest the organizers. Loyalty rises by %s points. It costs %s spare marines, who replace the fallen, and the anger afterward takes back up to %s of those points.",0,hl,
                    ""+HomeRules.CRACKDOWN,Misc.getWithDGS(HomeRules.casualties(r)),""+HomeRules.RESENTMENT*HomeRules.ANGER);
            }
        }
    }
    @Override public void buttonPressConfirmed(Object id,IntelUIAPI ui){
        if(!(id instanceof Answer a)){super.buttonPressConfirmed(id,ui);return;}
        try{
            answer(a);
        }catch(RuntimeException ex){
            Global.getLogger(HomeIntel.class).error("Rebels: could not carry out "+a+" at "+market,ex);
        }
        ui.updateUIForItem(this);
    }
    void answer(Answer a){
        MarketAPI m=world();
        HomeRules.Colony r=HomeUnrest.record(m);
        if(r==null||blocked(a,r,m)!=null)return;
        int turn=data().turn,size=m.getSize();
        HomeRules.Event event=HomeRules.Event.NONE;
        var credits=sector().getPlayerFleet().getCargo().getCredits();
        switch(a){
            case CONCEDE -> {credits.subtract(HomeRules.concessionCost(size));HomeRules.concede(r,turn);latest="You granted concessions.";}
            case TALK -> {
                boolean war=r.stage==HomeRules.Stage.WAR;
                if(war)credits.subtract(HomeRules.treatyCost(size));
                event=HomeRules.talk(r,turn);
                latest=war?"You signed a settlement.":"You heard their demands.";
            }
            case STATION -> latest=HomeUnrest.station(m,r,HomeRules.MARINE_STEP)+" marines went ashore.";
            case RECALL -> {HomeUnrest.returnMarines(r,m);latest="The marines were recalled.";}
            case FORCE -> {
                boolean war=r.stage==HomeRules.Stage.WAR;
                int lost=HomeRules.force(r,turn,size);
                HomeUnrest.spend(m,lost);
                event=HomeRules.afterAssault(r);
                latest=(war?"The assault is over. ":"The arrests are done. ")+lost+(lost==1?" marine was lost.":" marines were lost.");
            }
        }
        if(event!=HomeRules.Event.NONE)HomeUnrest.settle(m,r,event);
        else HomeUnrest.show(m,r);
    }

    @Override public String getIcon(){return "graphics/icons/markets/recent_unrest.png";}
    @Override public SectorEntityToken getMapLocation(SectorMapAPI map){MarketAPI m=world();return m==null?null:m.getPrimaryEntity();}
    @Override public Set<String> getIntelTags(SectorMapAPI map){
        Set<String> tags=super.getIntelTags(map);
        tags.add("Rebels");tags.add(Tags.INTEL_COLONIES);
        return tags;
    }
}
