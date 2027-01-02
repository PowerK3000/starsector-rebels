package upa;

import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.events.OfficerManagerEvent;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.impl.campaign.intel.bar.PortsideBarEvent;
import com.fs.starfarer.api.impl.campaign.intel.bar.events.*;
import com.fs.starfarer.api.util.Misc;
import java.util.*;
import static upa.Rebels.*;

/** Somebody in a bar near a war who has something to sell or something to ask. Saved by the game while it is on offer. */
public class Rumor extends BaseBarEventWithPerson {
    enum Kind{DESERTER,CLERK,RECRUITER,OFFICER,ENGINEER}
    private enum Choice{YES,REPORT,LEAVE}
    Kind kind;
    private String world, hull;
    /** The defector, who is the person at the table. */
    private PersonAPI officer;

    public static class Creator extends BaseBarEventCreator {
        @Override public PortsideBarEvent createBarEvent(){return p!=null&&p.on("rumors")?new Rumor():null;}
        @Override public String getBarEventId(){return "upa_rumor";}
        @Override public float getBarEventFrequencyWeight(){return 20;}
    }
    static void install(){
        BarEventManager bars=BarEventManager.getInstance();
        if(bars!=null&&!bars.hasEventCreator(Creator.class))bars.addEventCreator(new Creator());
        Contact.install();
    }

    @Override public boolean shouldShowAtMarket(MarketAPI m){
        if(!super.shouldShowAtMarket(m)||p==null||!p.on("rumors")||data()==null)return false;
        regen(m);
        return world!=null&&Packs.war(world)!=null;
    }
    @Override protected void regen(MarketAPI m){
        if(market==m)return;
        super.regen(m);
        world=null;
        MarketAPI best=null;float near=SpaceRules.RUMOR_RANGE;
        for(MarketAPI o:markets()){
            if(Packs.war(o.getId())==null||o.getStarSystem()==null)continue;
            float d=Misc.getDistanceLY(o.getLocationInHyperspace(),m.getLocationInHyperspace());
            if(d<near){near=d;best=o;}
        }
        if(best==null)return;
        List<Kind> kinds=new ArrayList<>(List.of(Kind.values()));Collections.shuffle(kinds,random);
        for(Kind k:kinds)if(possible(k,best)&&prepare(k,best)){kind=k;world=best.getId();return;}
    }
    /** An officer of the ruler's own navy, or a design its yards build and the player doesn't have. */
    private boolean prepare(Kind k,MarketAPI at){
        if(k==Kind.OFFICER){
            officer=OfficerManagerEvent.createOfficer(at.getFaction(),3+random.nextInt(3),OfficerManagerEvent.SkillPickPreference.ANY,random);
            person=officer;
        }else if(k==Kind.ENGINEER){
            List<String> plans=new ArrayList<>();
            for(String id:new TreeSet<>(at.getFaction().getKnownShips())){
                var spec=com.fs.starfarer.api.Global.getSettings().getHullSpec(id);
                if(!sector().getPlayerFaction().knowsShip(id)&&!spec.hasTag(Tags.NO_BP_DROP)&&!spec.hasTag(Tags.NO_DROP)&&spec.getHullSize()!=com.fs.starfarer.api.combat.ShipAPI.HullSize.CAPITAL_SHIP&&spec.getBaseValue()>0)plans.add(id);
            }
            if(plans.isEmpty())return false;
            hull=plans.get(random.nextInt(plans.size()));
        }
        return true;
    }
    private static boolean possible(Kind k,MarketAPI at){
        Politics v=Packs.war(at.getId());
        Underground u=Underground.leading(at,v);
        return switch(k){case DESERTER -> true;case CLERK -> p.on("convoys")&&!Convoy.out(at,true);case RECRUITER -> u!=null&&!u.frozen;
            case OFFICER -> true;case ENGINEER -> at.getSize()>=4;};
    }
    private int marines(){return 10*sector().getEconomy().getMarket(world).getSize();}
    private int price(){return switch(kind){case DESERTER -> 12000;case CLERK -> 6000;case RECRUITER -> marines()*500;
        case OFFICER -> 4000*officer.getStats().getLevel();
        case ENGINEER -> (int)(5000*Math.max(4,Math.round(com.fs.starfarer.api.Global.getSettings().getHullSpec(hull).getBaseValue()*.6f/5000)));};}

    @Override public void addPromptAndOption(InteractionDialogAPI d,Map<String,MemoryAPI> memory){
        super.addPromptAndOption(d,memory);
        regen(d.getInteractionTarget().getMarket());
        d.getTextPanel().addPara(switch(kind){
            case DESERTER -> "A "+getManOrWoman()+" in a civilian jacket and military boots is sitting alone, watching both doors.";
            case CLERK -> "A "+getManOrWoman()+" with a shipping company's badge turned face down keeps looking over at you.";
            case RECRUITER -> "A "+getManOrWoman()+" is buying drinks for the marines at the next table and asking them what they get paid.";
            case OFFICER -> "A naval officer with no rank tabs is drinking alone, with "+getHisOrHer()+" cap on the seat beside "+getHimOrHer()+".";
            case ENGINEER -> "A "+getManOrWoman()+" in shipyard overalls is sketching part of a hull on the table in spilled beer.";});
        d.getOptionPanel().addOption(switch(kind){
            case DESERTER -> "Sit down across from the "+getManOrWoman()+" in military boots";
            case CLERK -> "Ask the shipping clerk what "+getHeOrShe()+" wants";
            case RECRUITER -> "Ask the "+getManOrWoman()+" who the drinks are for";
            case OFFICER -> "Ask the officer whether that seat is taken";
            case ENGINEER -> "Look at what the "+getManOrWoman()+" in overalls is drawing";},this);
    }
    @Override public void init(InteractionDialogAPI d,Map<String,MemoryAPI> memory){
        super.init(d,memory);
        done=false;
        d.getVisualPanel().showPersonInfo(person,true);
        MarketAPI at=sector().getEconomy().getMarket(world);
        String place=at.getName(),cost=Misc.getDGSCredits(price());
        text.addPara(switch(kind){
            case DESERTER -> "\"I was garrison on "+place+". They told us to fire on a crowd, so I left.\" "+Misc.ucFirst(getHeOrShe())+" puts a data chip on the table and keeps a finger on it. \"Guard rosters and patrol times. Somebody there would know what to do with it. I want "+cost+" for it, and you never met me.\"";
            case CLERK -> "\"I book cargo for the army. There's a convoy loading for "+place+", troops mostly. I could tell you when it leaves.\" "+Misc.ucFirst(getHeOrShe())+" looks at the door. \"My brother lives there. It'll still cost you "+cost+".\"";
            case RECRUITER -> "\"The drinks are for anybody who wants a real fight. People on "+place+" are up against their own army with hunting rifles. I need "+marines()+" trained marines. I'll pay you "+cost+" for losing them.\"";
            case OFFICER -> "\"I had a patrol ship at "+place+". The order was to fire on a liner with families on it, and I reported a fault in the guns. They'll have read the report by now.\" "+Misc.ucFirst(getHeOrShe())+" moves the cap. \"I need "+cost+" for the people who got me out, and a berth. I'm a good officer.\"";
            case ENGINEER -> "\"I worked at the yards on "+place+" for nine years. Then they opened fire on the people waiting outside the gate.\" "+Misc.ucFirst(getHeOrShe())+" taps "+getHisOrHer()+" breast pocket. \"The full plans for the "+name()+", all of them. I want "+cost+". I need to get a long way from here.\"";});
        if(kind==Kind.OFFICER){
            text.addSkillPanel(officer,false);
            String manner=Misc.lcFirst(officer.getPersonalityAPI().getDisplayName()),level=""+officer.getStats().getLevel();
            text.addPara("Personality: "+manner+", level: "+level,Misc.getHighlightColor(),manner,level);
        }
        options.clearOptions();
        options.addOption(switch(kind){
            case DESERTER -> "Pay, and see that it reaches the rebels on "+place;
            case CLERK -> "Pay for the convoy's schedule";
            case RECRUITER -> "Let "+marines()+" marines volunteer";
            case OFFICER -> "Pay, and give "+getHimOrHer()+" a command";
            case ENGINEER -> "Buy the plans for the "+name();},Choice.YES);
        var cargo=Sanctuary.cargo();
        boolean able=kind==Kind.RECRUITER?cargo.getMarines()>=marines():cargo.getCredits().get()>=price();
        if(kind==Kind.OFFICER&&able){
            int most=com.fs.starfarer.api.util.Misc.getMaxOfficers(sector().getPlayerFleet());
            if(com.fs.starfarer.api.util.Misc.getNumNonMercOfficers(sector().getPlayerFleet())>=most){options.setEnabled(Choice.YES,false);options.setTooltip(Choice.YES,"You already have as many officers as you can lead.");}
        }
        if(!able){options.setEnabled(Choice.YES,false);options.setTooltip(Choice.YES,kind==Kind.RECRUITER?"You don't have enough marines.":"You don't have enough credits.");}
        options.addOption("Report "+getHimOrHer()+" to the government",Choice.REPORT);
        options.addOption("Leave",Choice.LEAVE);
        options.setShortcut(Choice.LEAVE,org.lwjgl.input.Keyboard.KEY_ESCAPE,false,false,false,true);
    }
    @Override public void optionSelected(String line,Object id){
        if(!(id instanceof Choice c))return;
        options.clearOptions();
        done=true;
        if(c==Choice.LEAVE){noContinue=true;return;}
        BarEventManager.getInstance().notifyWasInteractedWith(this);
        MarketAPI at=sector().getEconomy().getMarket(world);
        Politics v=Packs.war(world);
        if(at==null||v==null){text.addPara("The war on that world is over. "+Misc.ucFirst(getHeOrShe())+" finishes the drink and leaves.");return;}
        if(c==Choice.YES)accept(at,v);else report(at,v);
    }
    private void accept(MarketAPI at,Politics v){
        var cargo=Sanctuary.cargo();
        switch(kind){
            case DESERTER -> {
                pay(price());
                v.control=Politics.cap(v.control+SpaceRules.RUMOR_SWING);
                Dispatch.event(v,"Patrol times leaked",at.getName()+" - The rebels have the garrison's guard rosters.");
                text.addPara(Misc.ucFirst(getHeOrShe())+" takes the credits. A courier has the chip on its way to "+at.getName()+" within the hour.");
                Wrath.add(v.owner,SpaceRules.WRATH_MARKET);
            }
            case CLERK -> {
                boolean sent=Convoy.send(at,v,true,new Random(seed));
                if(sent)pay(price());
                text.addPara(sent?"\"It's loading now. A few days and it's gone.\" "+Misc.ucFirst(getHeOrShe())+" writes down a berth number."
                    :Misc.ucFirst(getHeOrShe())+" checks a handheld and swears. \"Cancelled. Keep your money.\"");
            }
            case RECRUITER -> {
                Underground u=Underground.leading(at,v);
                int n=marines();
                if(u==null){text.addPara("\"I've just heard. There's nobody left there to join.\"");return;}
                cargo.removeMarines(n);cargo.getCredits().add(price());
                Ledger.join(u,n,true,"Volunteers from offworld");
                AddRemove.credits(text,price());
                Dispatch.event(v,"Marines volunteer",at.getName()+" - "+n+" marines from offworld have joined the rebels.");
                text.addPara("They leave in twos and threes over the evening. Your sergeant hands you the list of names.");
                Wrath.add(v.owner,SpaceRules.WRATH_SHIPMENT);
            }
            case OFFICER -> {
                pay(price());
                officer.setFaction(Factions.PLAYER);
                officer.setPostId(Ranks.POST_OFFICER);
                sector().getPlayerFleet().getFleetData().addOfficer(officer);
                AddRemove.officer(text,officer);
                text.addPara("\"Thank you, captain.\" "+Misc.ucFirst(getHeOrShe())+" leaves the cap on the table and goes.");
                Wrath.add(v.owner,SpaceRules.WRATH_MARKET);
            }
            case ENGINEER -> {
                pay(price());
                cargo.addSpecial(new SpecialItemData(Items.SHIP_BP,hull),1);
                AddRemove.plans(text,name());
                text.addPara(Misc.ucFirst(getHeOrShe())+" wipes the drawing off the table and gets up.");
            }
        }
    }
    private String name(){return com.fs.starfarer.api.Global.getSettings().getHullSpec(hull).getHullNameWithDashClass();}
    private void report(MarketAPI at,Politics v){
        int reward=5000;
        Sanctuary.cargo().getCredits().add(reward);
        AddRemove.credits(text,reward);
        var ruler=sector().getFaction(v.owner);
        ruler.adjustRelationship(Factions.PLAYER,.02f);
        if(kind==Kind.DESERTER){
            v.control=Politics.cap(v.control-1);
            Dispatch.event(v,"Deserter handed over",at.getName()+" - The garrison has a deserter back and has changed its patrol times.");
        }
        text.addPara("Two people in plain clothes come in a quarter of an hour later. "+Misc.ucFirst(getHeOrShe())+" sees them first, then looks at you. "
            +Misc.ucFirst(ruler.getDisplayNameWithArticle())+" thanks you for your help.");
    }
    private void pay(int credits){Sanctuary.cargo().getCredits().subtract(credits);AddRemove.credits(text,-credits);}
    /** The base game's own line for money changing hands. */
    private static final class AddRemove {
        static void credits(TextPanelAPI text,int n){
            if(n>0)com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity.addCreditsGainText(n,text);
            else com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity.addCreditsLossText(-n,text);
        }
        static void officer(TextPanelAPI text,PersonAPI o){com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity.addOfficerGainText(o,text);}
        static void plans(TextPanelAPI text,String ship){
            text.setFontSmallInsignia();text.addPara("Gained the "+ship+" blueprint",Misc.getPositiveHighlightColor(),Misc.getHighlightColor(),ship);text.setFontInsignia();
        }
    }
}
