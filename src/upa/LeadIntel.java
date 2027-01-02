package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.IntelUIAPI;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import java.awt.Color;
import java.util.Set;
import upa.LeadRules.Decision;
import static upa.Rebels.*;

/** The government of a nation the player leads: the offer, the treasury and this month's decision. */
public class LeadIntel extends BaseIntelPlugin {
    enum Answer { ACCEPT, DECLINE, BACK }
    /** A button's meaning. Never saved: the intel screen holds it only while it is shown. */
    static final class Choice {
        final Decision decision; final String target;
        Choice(Decision decision,String target){this.decision=decision;this.target=target;}
    }

    private final String slot;
    private String latest, ending;
    /** The aimed decision whose governments are listed, by name; null shows the council's list. */
    private String picking;

    private LeadIntel(String slot){this.slot=slot;}

    static LeadIntel find(String slot){
        for(var i:sector().getIntelManager().getIntel(LeadIntel.class)){
            LeadIntel l=(LeadIntel)i;
            if(slot.equals(l.slot)&&l.ending==null&&!l.isEnding()&&!l.isEnded())return l;
        }
        return null;
    }
    static void open(String slot){
        if(find(slot)!=null)return;
        LeadIntel l=new LeadIntel(slot);
        l.latest="You are offered the leadership of the new nation.";
        l.setImportant(true);
        sector().getIntelManager().addIntel(l);
    }
    static void tell(String slot,String news){
        LeadIntel l=find(slot);
        if(l==null)return;
        l.latest=news;
        // The monthly reminder stops when the player unmarks the report as important.
        l.sendUpdateIfPlayerHasIntel(news,true);
    }
    static void close(String slot,String why){
        LeadIntel l=find(slot);
        if(l==null)return;
        l.ending=why;
        l.setImportant(false);
        l.sendUpdateIfPlayerHasIntel(why,false);
        l.endAfterDelay(30);
        // The delay only counts down while something advances the report.
        sector().addScript(l);
    }

    private FactionAPI nation(){return Global.getSector().getFaction(slot);}
    private LeadRules.Office office(){return Leadership.offices().get(slot);}
    private String name(){FactionAPI f=nation();return f==null?"the nation":f.getDisplayName();}

    @Override protected String getName(){
        LeadRules.Office o=office();
        if(ending!=null||o==null)return name()+" - Out of office";
        return o.leading?"Government of "+name():"An offer from "+name();
    }
    @Override public FactionAPI getFactionForUIColors(){FactionAPI f=nation();return f==null?super.getFactionForUIColors():f;}
    @Override protected void addBulletPoints(TooltipMakerAPI info,ListInfoMode mode,boolean isUpdate,Color tc,float initPad){
        bullet(info);
        String text=ending!=null?ending:latest;
        if(isUpdate&&getListInfoParam() instanceof String s)text=s;
        if(text!=null)info.addPara(text,tc,initPad);
        unindent(info);
    }

    @Override public void createSmallDescription(TooltipMakerAPI info,float width,float height){
        float pad=10;
        Color hl=Misc.getHighlightColor();
        FactionAPI nation=nation();
        LeadRules.Office o=office();
        if(nation!=null)info.addImage(nation.getLogo(),width,128,pad);
        if(ending!=null||o==null){
            info.addPara(ending==null?"This is over.":ending,pad);
            return;
        }
        if(!o.leading){
            info.addPara("The council of %s asks you to lead the government of the nation you helped to free.",pad,hl,name());
            info.addPara("You would take one decision a month, paid from the nation's treasury. Your own faction and colonies are not part of it.",pad);
            addGenericButton(info,width,"Accept the leadership",Answer.ACCEPT);
            addGenericButton(info,width,"Decline",Answer.DECLINE);
            return;
        }
        var worlds=Leadership.worlds(slot);
        int total=0;for(MarketAPI m:worlds)total+=m.getSize();
        info.addPara("Treasury: %s. It collects %s each month.",pad,hl,Misc.getDGSCredits(o.treasury),Misc.getDGSCredits(LeadRules.income(total)));
        for(MarketAPI m:worlds)info.addPara("%s, size %s, stability %s",3,hl,m.getName(),""+m.getSize(),""+Math.round(m.getStabilityValue()));
        if(latest!=null)info.addPara(latest,pad);
        Decision aimed=decision(picking);
        if(aimed!=null){
            info.addPara(aimed.label+": choose a government.",pad);
            for(FactionAPI f:Leadership.targets(o,aimed)){
                ButtonAPI b=addGenericButton(info,width,f.getDisplayName()+"  ("+nation.getRelationshipLevel(f.getId()).getDisplayName()+")",new Choice(aimed,f.getId()));
                b.setEnabled(Leadership.blocked(o,aimed)==null);
            }
            addGenericButton(info,width,"Back to the council",Answer.BACK);
        }else{
            for(Decision d:Decision.values()){
                String why=Leadership.blocked(o,d);
                ButtonAPI b=addGenericButton(info,width,d.cost==0?d.label:d.label+"  ("+Misc.getDGSCredits(d.cost)+")",new Choice(d,null));
                b.setEnabled(why==null);
                if(why!=null)info.addPara(why,Misc.getGrayColor(),3);
            }
            addGenericButton(info,width,"Step down",Answer.DECLINE);
        }
        if(o.history!=null&&!o.history.isEmpty()){
            info.addPara("Recent decisions",Misc.getGrayColor(),pad);
            for(String line:o.history)info.addPara(line,3);
        }
    }

    static Decision decision(String name){
        if(name!=null)for(Decision d:Decision.values())if(d.name().equals(name))return d;
        return null;
    }
    private static boolean opensList(Object id){return id instanceof Choice c&&c.decision.aimed&&c.target==null;}

    @Override public boolean doesButtonHaveConfirmDialog(Object id){
        return id==Answer.ACCEPT||id==Answer.DECLINE||id instanceof Choice&&!opensList(id);
    }
    @Override public void createConfirmationPrompt(Object id,TooltipMakerAPI prompt){
        Color hl=Misc.getHighlightColor();
        LeadRules.Office o=office();
        if(id==Answer.ACCEPT){prompt.addPara("Lead the government of %s?",0,hl,name());return;}
        if(id==Answer.DECLINE){
            prompt.addPara(o!=null&&o.leading?"Step down as leader of %s? They will not ask again.":"Turn down %s? They will not ask again.",0,hl,name());
            return;
        }
        if(!(id instanceof Choice c)||o==null){super.createConfirmationPrompt(id,prompt);return;}
        MarketAPI home=Leadership.capital(o);
        FactionAPI other=c.target==null?null:Global.getSector().getFaction(c.target);
        String them=other==null?"":other.getDisplayNameWithArticle();
        switch(c.decision){
            case DEFENCES,ECONOMY -> {
                String built=home==null?null:Leadership.build(home,c.decision);
                prompt.addPara("Build %s on %s.",0,hl,built==null?"nothing":Global.getSettings().getIndustrySpec(built).getName(),home==null?"":home.getName());
            }
            case RELIEF -> prompt.addPara("Pay relief on every world of the nation. Stability rises by %s for %s months.",0,hl,""+LeadRules.RELIEF,""+LeadRules.RELIEF_MONTHS);
            case ENVOY -> prompt.addPara("Send an envoy to %s to improve relations.",0,hl,them);
            case PEACE -> prompt.addPara("Offer %s reparations and end the war.",0,hl,them);
            case WAR -> prompt.addPara("Declare war on %s. Its fleets will attack the nation.",0,hl,them);
            case RAID -> prompt.addPara("Send the nation's fleets to raid %s. Its commanders may blockade instead.",0,hl,them);
            case INVASION -> prompt.addPara("Send an invasion force to take a world from %s. Its commanders may bombard the world instead.",0,hl,them);
        }
        prompt.addPara("Cost to the treasury: %s",10,hl,Misc.getDGSCredits(c.decision.cost));
    }
    @Override public void buttonPressConfirmed(Object id,IntelUIAPI ui){
        LeadRules.Office o=office();
        if(!(id instanceof Answer)&&!(id instanceof Choice)){super.buttonPressConfirmed(id,ui);return;}
        if(o!=null)try{
            if(id==Answer.ACCEPT){Leadership.accept(o);latest="You lead the government.";}
            else if(id==Answer.DECLINE)Leadership.decline(o);
            else if(id==Answer.BACK)picking=null;
            else if(opensList(id))picking=((Choice)id).decision.name();
            else{
                Choice c=(Choice)id;
                latest=Leadership.decide(o,c.decision,c.target);
                picking=null;
            }
        }catch(RuntimeException ex){
            Global.getLogger(LeadIntel.class).error("Rebels: could not carry out a decision for "+slot,ex);
            latest="The council could not carry this out.";
        }
        ui.updateUIForItem(this);
    }

    @Override public String getIcon(){FactionAPI f=nation();return f==null?"graphics/icons/intel/fleet_log.png":f.getCrest();}
    @Override public SectorEntityToken getMapLocation(SectorMapAPI map){
        LeadRules.Office o=office();
        MarketAPI m=o==null?null:Leadership.capital(o);
        return m==null?null:m.getPrimaryEntity();
    }
    @Override public Set<String> getIntelTags(SectorMapAPI map){
        Set<String> tags=super.getIntelTags(map);
        tags.add("Rebels");tags.add(slot);
        return tags;
    }
}
