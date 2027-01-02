package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.intel.events.BaseFactorTooltip;
import com.fs.starfarer.api.ui.*;
import com.fs.starfarer.api.util.Misc;
import java.awt.Color;
import java.util.*;
import static upa.Rebels.*;

/**
 * Underground administration view, shared by the underground chair's screens and remote Intel.
 * It reads only the Underground read model and calls only its action methods, so the administration lane keeps
 * sole ownership of balances, headcount and construction. Button ids start with "ward:".
 *
 * Owner: presentation lane.
 */
public final class WardView {
 private WardView(){}
 static final Color RED=new Color(104,27,36), LIGHT=new Color(255,193,178);
 static void heading(TooltipMakerAPI t,String title){t.addSectionHeading(title,LIGHT,RED,Alignment.MID,4);}
 static ButtonAPI action(TooltipMakerAPI t,String label,String id,float w){
    return t.addButton(label,id,LIGHT,RED,w,21,4);
 }
 /**
  * What one level of a buildable facility does, for cards and build buttons. Empty for a retired facility: it is
  * never offered, so it has no benefit to advertise (see buildable).
  */
 static String benefit(Facility f,int size){
    if(!buildable(f))return "";
    return switch(f){
        // One job each. Support sets the willing crowd, the Depot how many of them a council keeps and what it stores,
        // the port what comes in from outside, Recruitment how fast the gap closes, Training how well they fight, Safe Houses how hidden.
        case SAFE_HOUSES -> "+4 cover, +25 percentage points of raid warning chance; the second level launches Broadswords and Warthogs in ground battles";
        case RECRUITMENT -> "+10 percentage points of the Depot's open places filled each month";
        case TRAINING -> "8% of recruits become Insurgents each month, +15% damage in battle, 20% of casualties return to service";
        case DEPOT -> "room for another third of the people willing to fight, and more supplies; the second level makes heavy weapons";
        case PORT -> "+50% recruits (+80% at the second level), more supplies each month, supplies shared with sister ports, more exposure";
        default -> "";
    };
 }
 /**
  * True for a facility the council can still build. Retired constants stay parseable (facility()) so saved ids and
  * stale ghosts resolve, but they are refused for orders, benefits and cards.
  */
 static boolean buildable(Facility f){return f!=null&&!f.retired;}
 /** The most facility levels a council can hold: every buildable facility at its maximum. */
 static String sitesLine(Underground u){
    int at=u.nextSiteAt();
    return "Facility sites: "+u.sitesUsed()+" of "+u.sites()+" in use. "+(at>0?"The next opens at "+String.format("%,d",at)+" members ("+String.format("%,d",u.enlisted())+" now).":"All sites are open.");
 }
 static int maxBuilt(){int n=0;for(Facility f:Facility.BUILT)n+=Math.max(0,f.max);return n;}
 static void manage(CustomPanelAPI panel,float width,float height,MarketAPI m,Underground u,String notice){
    layout(panel,width,height,m,u,notice,false,true);
 }
 /** The colony-screen twin; see CouncilScreen. Kept here so callers in Board and CouncilDialog stay unchanged. */
 static void layout(CustomPanelAPI panel,float width,float height,MarketAPI m,Underground u,String notice,boolean docked,boolean plans){
    CouncilScreen.draw(panel,width,height,m,u,notice,docked,plans);
 }

 static final String PREFIX="ward:";
 /**
  * The same choice controls grants, procurement and construction on every council screen. Compact dues are not
  * mentioned: no fresh campaign can join a compact, so promising that income would be false.
  */
 public static String policy(boolean automatic){
    return automatic
        ?"The network picks its own projects and buys its own supplies. It keeps what it needs from your foreign backer's money and sends the extra to whichever of your networks needs it most."
        :"You pick the projects. Money from a foreign backer goes to you, and the network keeps its own fund. It needs supplies from you to build and to arm its fighters.";
 }
 /**
  * Why control cannot be handed back to the network, or null when it can. Every screen that offers it asks here: once
  * the player is in charge, only an agent holding {@link RunCell} can take over.
  */
 public static String handBackRefusal(Underground u){
    if(u==null||!u.command()||u.automatic||RunCell.holder(u.market)!=null)return null;
    return "Someone has to stay on "+worldName(u)+" to run the network. Order an agent there to "+RunCell.NAME+".";
 }
 /** Shown before a network nobody is minding comes under direct control; null when there is nothing to warn of. */
 static String recallWarning(Underground u){
    if(u==null||!u.command()||!u.automatic||RunCell.holder(u.market)!=null)return null;
    return "Once you take control, handing the network back takes an agent who stays on "+worldName(u)
        +". Choose Take direct control again to do it.";
 }
 private static String worldName(Underground u){
    var m=com.fs.starfarer.api.Global.getSector()==null?null:com.fs.starfarer.api.Global.getSector().getEconomy().getMarket(u.market);
    return m==null?"this world":m.getName();
 }
 /** Who runs this network now, naming the agent when one does. */
 public static String runBy(Underground u){
    String agent=RunCell.keeper(u.market);
    return agent!=null&&u.automatic?agent+" is running the network. "+policy(true):policy(u.automatic);
 }
 /** The cell leader's option for direct control and the aim, exactly as rules.csv words it, for texts that point there. */
 static final String ORDERS="\"Give the network its orders\"";
 /** Why a network that runs itself takes no building orders, and where to change that. */
 static final String DELEGATED="The network chooses its own projects. Contact the Cell Leader, choose "+ORDERS+" and take direct control first.";

 public static final String INDEPENDENCE="Independence", REFORM="Reform";
 /** What the movement fights for. One aim for every world where the player has a cell; nothing chosen reads as Independence. */
 public static String aim(){
    State s=p==null||sector()==null?null:data();
    return s!=null&&REFORM.equals(s.objective)?REFORM:INDEPENDENCE;
 }
 /** Changes the aim and returns the words to show. The settlement compares these exact strings, so nothing else may be stored. */
 public static String setAim(String aim){
    if(!INDEPENDENCE.equals(aim)&&!REFORM.equals(aim)){
        Global.getLogger(WardView.class).error("Rebels: unknown aim "+aim);
        return "The instruction did not reach the network.";
    }
    State s=sector()==null?null:data();
    if(s==null)return "There's no answer from the network.";
    s.objective=aim;
    return "The movement now fights for "+aim.toLowerCase(Locale.ROOT)+" on every world where you have a cell.";
 }
 /** What winning means under an aim, in one line. */
 public static String aimLine(String aim){
    return REFORM.equals(aim)
        ?"Reform: the planet stays with its owner, and the owner has to give in."
        :"Independence: the planet leaves its owner and becomes a new nation under your name and flag.";
 }

 /** Month ends still to pass before networks build at all: the new-game grace period holds their whole month. */
 static int hold(){
    if(p==null||sector()==null)return 0;
    State s=data();
    return s==null?0:Math.max(0,grace()-s.turn);
 }
 /** The real wait for this many months of work, e.g. "8 months" for 2 months ordered in the first month of a campaign. */
 static String wait(int months){return months(Math.max(0,months)+hold());}
 /** Explains a wait the grace period makes longer, with a leading space; empty once networks build. */
 static String holdNote(){return hold()>0?" "+early()+".":"";}
 private static String early(){return "Networks don't build in the first "+months(grace())+" of a campaign";}
 /** When an order placed now will be done, as a full sentence. */
 static String eta(int months){
    return hold()>0?early()+", so it should be done in "+wait(months)+".":"It should be done in "+wait(months)+".";
 }
 /** "1 credit" or "N credits": the per-fighter cost of the monthly bill. */
 static String perFighter(){return Underground.PER_FIGHTER==1?"1 credit":Underground.PER_FIGHTER+" credits";}
 /**
  * The one monthly bill in plain numbers, e.g. "Monthly bill 1,140 credits: 820 fighters at 1 credit each (in reserve
  * or in the field), facilities 320." Pure, so WardTrial pins the wording.
  */
 static String billLine(int bill,int fighters,int facilities){
    int n=Math.max(0,fighters);
    return String.format("Monthly bill %,d credits: %,d %s at %s each (in reserve or in the field), facilities %,d.",
        Math.max(0,bill),n,n==1?"fighter":"fighters",perFighter(),Math.max(0,facilities));
 }
 /** "The fund holds 5,600. Last month +210." */
 static String fundLine(int credits,int net){return String.format("The fund holds %,d. Last month %+,d.",credits,net);}
 /** What households give this month, and the war rule: "Households give up to 3,300 a month. In a war ..." */
 static String householdLine(int give){
    return String.format("Households give up to %,d a month. In a war they give as if stability were %d.",Math.max(0,give),Underground.WAR_STABILITY);
 }
 /** The Reserve tooltip's cost line. */
 static String fighterCostLine(){return "Each fighter costs "+perFighter()+" a month.";}
 /** Exposure (0-100) at which an NPC administration is known to the player without a chapter on the world. */
 static final int VISIBLE_EXPOSURE=50;
 /** Allocation sizes offered to the player. Fixed values keep the button set small and every id verifiable. */
 static final int[] GRANTS={5000,25000};
 /** Most supplies one courier run collects from the fleet. */
 static final int COURIER=30;
 private static final float ICON=24, CARD=46, ROW=22;

 // ---------------------------------------------------------------------------------------------------------
 // Pure helpers. No engine calls, so tests can drive them directly.
 // ---------------------------------------------------------------------------------------------------------

 /** A parsed "ward:" button id. */
 static final class Action {
    final String verb, arg;
    Action(String verb,String arg){this.verb=verb;this.arg=arg;}
 }

 /**
  * Parses a button id. Returns null for anything that is not one of our own well-formed ids, so a stale or
  * forged id never reaches an Underground action. Accepted forms: make:FACILITY, cancel, auto:on, auto:off,
  * allocate:AMOUNT (one of GRANTS), deliver:UNITS (1 to COURIER).
  */
 static Action parse(String id){
    if(id==null||!id.startsWith(PREFIX))return null;
    String op=id.substring(PREFIX.length());
    int colon=op.indexOf(':');
    String verb=colon<0?op:op.substring(0,colon), arg=colon<0?"":op.substring(colon+1);
    switch(verb){
        // A retired facility still parses as a constant (facility), but it can never be ordered.
        case "make": return buildable(facility(arg))?new Action(verb,arg):null;
        case "cancel": return arg.isEmpty()?new Action(verb,arg):null;
        case "auto": return arg.equals("on")||arg.equals("off")?new Action(verb,arg):null;
        case "allocate": {
            int n=number(arg);
            for(int g:GRANTS)if(g==n)return new Action(verb,arg);
            return null;
        }
        case "deliver": {
            int n=number(arg);
            return n>=1&&n<=COURIER?new Action(verb,arg):null;
        }
        default: return null;
    }
 }
 /** The facility named by a saved constant name, or null. */
 static Facility facility(String name){
    if(name==null||name.isEmpty())return null;
    try{return Facility.valueOf(name);}catch(IllegalArgumentException ex){return null;}
 }
 /** Non-negative decimal or -1. Ids are short and ours, so anything else is rejected rather than coerced. */
 static int number(String s){
    if(s==null||s.isEmpty()||s.length()>9)return -1;
    for(int i=0;i<s.length();i++)if(s.charAt(i)<'0'||s.charAt(i)>'9')return -1;
    return Integer.parseInt(s);
 }
 /** Intelligence on a foreign movement is an estimate, never the exact books. */
 static int estimate(int n){
    if(n<=0)return 0;
    int step=n<100?10:n<1000?50:n<10000?500:5000;
    return Math.max(step,Math.round(n/(float)step)*step);
 }
 static String exposure(int e){
    if(e<25)return "Security services show no interest.";
    if(e<50)return "People have started asking questions.";
    if(e<75)return "The security services know there's a network here.";
    return "A raid could come at any time.";
 }
 /** A count for a space made for two digits: 749, 3.5k, 12k. Rounded down, so it never promises more than there is. */
 static String compact(int n){
    if(n<1000)return Integer.toString(n);
    if(n<10000&&n%1000>=100)return n/1000+"."+n%1000/100+"k";
    return n<1000000?n/1000+"k":n/1000000+"m";
 }
 static String months(int n){return n==1?"1 month":Math.max(0,n)+" months";}

 /** The one Loyalty tooltip every screen shows; delegates to {@link Bars#LOYALTY_HELP} so every view shares one copy. */
 static final String LOYALTY_HELP=Bars.LOYALTY_HELP;

 /**
  * Loyalty on this world, 0 to 100 (100 - Support), for display. A missing record reads 100, and a non-finite or
  * out-of-range value (a corrupt or not yet migrated record) is clamped by {@link Bars#loyalty(Politics)}, so a draw
  * call never shows NaN or 140%.
  */
 static int loyalty(Politics v){return Bars.loyalty(v);}
 /** The whole willing crowd of this world, shared by every council on it, as a headcount (floored, never negative). */
 static int willing(Politics v,int size){
    if(v==null)return 0;
    float w=Muster.willing(Politics.fin(v.support),size);
    return (int)Math.max(0,Math.min(Integer.MAX_VALUE,Math.floor(w)));
 }
 /** How many of the willing this council can feed and arm (its Depot share); 0 without a record. */
 static int keep(Underground u,Politics v,int size){
    return u==null||v==null?0:Math.max(0,u.keep(size,Politics.fin(v.support)));
 }
 /**
  * The reserve line: "640 signed up of 1,620 willing. The depot can keep 1,080. 130 joined last month."
  * monthly is the council's last recorded intake: it is the only intake figure the books hold, so the line reports
  * what actually happened rather than a second copy of the recruitment formula that could disagree with it.
  */
 static String reserveLine(int trained,int willing,int keep,int monthly){
    // Said as what happened, never as a forecast: a new network's last month is 0 while hundreds of places stand open.
    return reserveLine(trained,willing,keep)+String.format(" %,d joined last month.",Math.max(0,monthly));
 }
 /** The same line without last month's intake, for a tooltip that has already given it. */
 static String reserveLine(int trained,int willing,int keep){
    return String.format("%,d signed up of %,d willing. The depot can keep %,d.",Math.max(0,trained),Math.max(0,willing),Math.max(0,keep));
 }
 static String credits(int n){return String.format("%,d credits",n);}

 // ---------------------------------------------------------------------------------------------------------
 // Read helpers that touch campaign state
 // ---------------------------------------------------------------------------------------------------------

 /**
  * Whether the player has any knowledge of this administration: always for the player's own, otherwise only
  * through a chapter on the same world or after the administration has drawn attention to itself.
  */
 static boolean visible(Underground u){
    if(u==null)return false;
    if(u.command())return true;
    State s=data();
    Politics v=s==null?null:s.worlds.get(u.market);
    return v!=null&&v.network||u.exposure>=VISIBLE_EXPOSURE;
 }
 /** Display name of the movement. Never hardcoded: the charter name or the party of a world on the same cell. */
 static String name(Underground u){
    State s=data();
    if(u!=null&&u.command())return s!=null&&s.name!=null&&!s.name.isEmpty()?s.name:"Your movement";
    if(u!=null&&s!=null){
        Politics v=s.worlds.get(u.market);
        if(v!=null&&u.movement.equals(v.cell)&&v.party!=null)return v.party;
        for(Politics o:s.worlds.values())if(o!=null&&u.movement.equals(o.cell)&&o.party!=null)return o.party;
    }
    return "Local resistance";
 }
 private static String place(Underground u){
    MarketAPI m=sector().getEconomy().getMarket(u.market);
    return m==null?"this world":m.getName();
 }
 static String icon(String commodity){
    try{
        var spec=Global.getSettings().getCommoditySpec(commodity);
        if(spec!=null)return spec.getIconName();
    }catch(RuntimeException ex){
        Global.getLogger(WardView.class).warn("Rebels: no commodity icon for "+commodity,ex);
    }
    return "graphics/icons/intel/analyze_entity.png";
 }
 /** Borrowed industry artwork. Another mod may replace or remove a vanilla spec, so fall back to an intel icon. */
 static String art(Facility f){
    try{
        var spec=Global.getSettings().getIndustrySpec(f.art);
        if(spec!=null&&spec.getImageName()!=null)return spec.getImageName();
    }catch(RuntimeException ex){
        Global.getLogger(WardView.class).warn("Rebels: no industry art for "+f.art,ex);
    }
    return "graphics/icons/intel/analyze_entity.png";
 }
 static int treasury(){
    var fleet=sector().getPlayerFleet();
    return fleet==null?0:(int)fleet.getCargo().getCredits().get();
 }
 static int fleetSupplies(){
    var fleet=sector().getPlayerFleet();
    return fleet==null?0:(int)fleet.getCargo().getSupplies();
 }

 // ---------------------------------------------------------------------------------------------------------
 // Drawing
 // ---------------------------------------------------------------------------------------------------------

 /** A hover note in the native factor-tooltip style. */
 static void note(TooltipMakerAPI t,String... lines){
    t.addTooltipToPrevious(new BaseFactorTooltip(){
        @Override public void createTooltip(TooltipMakerAPI tip,boolean expanded,Object extra){
            float pad=0;
            for(String line:lines){tip.addPara(line,pad);pad=6;}
        }
    },TooltipMakerAPI.TooltipLocation.BELOW);
 }
 /** One summary line with a commodity icon, highlighted values and a hover note. */
 static void row(TooltipMakerAPI t,String image,String format,Color hl,String[] values,String... notes){
    TooltipMakerAPI text=t.beginImageWithText(image,ICON);
    text.addPara(format,0,hl,values);
    t.addImageWithText(4);
    if(notes.length>0)note(t,notes);
 }

 /**
  * Draws one administration. Another movement's administration only ever gets an intelligence summary, and only
  * when the player has a source on it. The player's own books are always shown exactly; command is true while
  * couriers can reach the council, and only then are controls drawn.
  */
 static void draw(TooltipMakerAPI t,float w,Underground u,boolean command){
    if(t==null)return;
    if(u==null){t.addPara("There's no answer from the local network.",Misc.getGrayColor(),6);return;}
    if(!u.command()){summary(t,u);return;}
    Color hl=Misc.getHighlightColor(), bad=Misc.getNegativeHighlightColor(), gray=Misc.getGrayColor();
    String where=place(u);
    t.addSectionHeading(name(u)+" - underground network",Alignment.MID,8);
    String report=u.report();
    if(report!=null&&!report.isEmpty())t.addPara(report,6);

    int upkeep=u.upkeep();
    row(t,icon("credits"),"Fund %s.  Monthly bill %s.  Last month %s.",u.credits<upkeep?bad:hl,
        new String[]{credits(u.credits),credits(upkeep),String.format("%+,d",u.net)},
        billLine(upkeep,u.enlisted(),u.facilityUpkeep()),
        "Money held for the "+where+" network. It counts toward your movement's accounts.",
        "It comes from what you hand over, a share of any foreign backer's money and what local households give; "
            +"in a war they give as if stability were "+Underground.WAR_STABILITY+". The bill is paid first each month.");
    int storage=u.storage();
    row(t,icon("supplies"),"Stores %s of %s supplies.",hl,new String[]{String.format("%,d",u.supplies),String.format("%,d",storage)},
        "Building materials and arms hidden in safe houses. A Depot raises the limit.",
        "Stores arrive from your fleet and from a foreign backer's aid convoys. Raids seize part of them.");
    Personnel n=u.personnel;
    row(t,icon("crew"),"Reserve %s.  In the field %s.  Lost %s.",hl,
        new String[]{String.format("%,d",n.reserve),String.format("%,d",n.committed),String.format("%,d",n.losses)},
        "Volunteers recruited on "+where+". They belong to the network and can't join your fleet.",
        "Those in the field return to the reserve when the fighting ends. Training brings some of the wounded back.",
        fighterCostLine());
    MarketAPI world=sector().getEconomy().getMarket(u.market);
    State s=data();
    Politics v=s==null?null:s.worlds.get(u.market);
    if(world!=null&&v!=null){
        int size=world.getSize();
        t.addPara(Bars.LOYALTY+" %s.  "+reserveLine(u.enlisted(),willing(v,size),keep(u,v,size),u.intake),4,hl,Bars.loyaltyPct(v));
        note(t,LOYALTY_HELP,Bars.LOYALTY_ROLE);
    }
    int e=Math.max(0,Math.min(100,u.exposure));
    t.addPara("Exposure %s. "+exposure(e),6,e>=VISIBLE_EXPOSURE?bad:hl,e+"%");
    note(t,"How much the security services know. Activity, open war and government repression raise it.",
        "A raid seizes stores, kills fighters and can shut a facility. Safe Houses keep it down and may give warning.");
    t.addPara("Facilities %s of %s levels built.",4,hl,String.valueOf(u.built()),String.valueOf(maxBuilt()));

    if(u.work!=null){
        Facility f=u.work;
        TooltipMakerAPI text=t.beginImageWithText(art(f),CARD);
        text.addPara(f.title,hl,0);
        text.addPara("Under construction. %s remaining."+holdNote(),3,hl,wait(u.remaining));
        t.addImageWithText(10);
        note(t,f.use);
        if(command){
            int refund=u.refund();
            t.addPara("Recover "+credits(refund)+" and "+u.fits(u.refundSupplies(),null)+" supplies.",4);
            t.addButton("Abandon the project",
                PREFIX+"cancel",w,ROW,4);
        }
    }
    if(u.automatic){
        t.addPara(runBy(u),gray,8);
        if(command)t.addButton("Take direct control",PREFIX+"auto:off",w,ROW,4);
    }else{
        t.addPara(policy(false),gray,8);
        if(command){
            String refusal=handBackRefusal(u);
            t.addButton("Delegate to the network",PREFIX+"auto:on",w,ROW,4).setEnabled(refusal==null);
            if(refusal!=null)t.addPara(refusal,gray,4);
        }
    }

    t.addSectionHeading("Facilities",Alignment.MID,10);
    if(command)t.addPara(sitesLine(u),4);
    boolean any=false;
    for(Facility f:Facility.BUILT){
        int level=u.level(f);
        boolean proposing=command&&!u.automatic&&u.work==null&&level<f.max;
        if(level==0&&f!=u.work&&!proposing)continue;
        any=true;
        TooltipMakerAPI text=t.beginImageWithText(art(f),CARD);
        text.addPara(f.title,hl,0);
        String state=f==u.work?"Under construction":level==0?"Not established":level>=f.max?"Level "+level+", fully developed":"Level "+level+" of "+f.max;
        if(level>0&&u.shutDays(f)>0)state+=". Shut for "+u.shutLeft(f)+(u.shutLeft(f)==1?" more day":" more days")+" after a raid";
        text.addPara(state,level==0&&f!=u.work?gray:Misc.getTextColor(),3);
        t.addImageWithText(8);
        int cost=u.cost(f), goods=u.goods(f), time=u.months(f);
        note(t,f.use,
            level<f.max?"Next level: "+credits(cost)+" and "+goods+" supplies, "+wait(time)+" to build."+holdNote():"This is the highest level.",
            "Upkeep "+credits(f.upkeep)+" a month for each level. Up to "+f.max+(f.max==1?" level.":" levels."));
        if(proposing){
            ButtonAPI b=t.addButton((level>0?"Expand":"Establish")+" - "+credits(cost)+", "+goods+" supplies",PREFIX+"make:"+f.name(),w,ROW,3);
            b.setEnabled(u.hasSite(f)&&u.credits>=cost&&u.supplies>=goods);
        }
    }
    if(!any)t.addPara("No facilities have been established yet.",gray,6);
    if(!command)return;

    t.addSectionHeading("Funding",Alignment.MID,10);
    int cash=treasury();
    t.addPara("You have %s aboard. What you hand over is listed in your movement's accounts.",6,hl,credits(cash));
    for(int g:GRANTS){
        t.addButton("Hand over "+credits(g),PREFIX+"allocate:"+g,w,ROW,4).setEnabled(cash>=g);
    }
    int room=Math.max(0,storage-u.supplies), units=Math.min(COURIER,room), held=fleetSupplies();
    ButtonAPI courier=t.addButton(units>0?"Hand over "+units+" supplies":"The depot is full",PREFIX+"deliver:"+Math.max(1,units),w,ROW,4);
    courier.setEnabled(units>0&&held>=units);
    note(t,"The supplies come out of your fleet's hold. Your fleet must be within reach of "+where+".",
        "Your fleet carries "+String.format("%,d",held)+" supplies.");
 }

 /** What the player's chapter or the rumour mill knows of another movement's administration. No controls. */
 private static void summary(TooltipMakerAPI t,Underground u){
    Color hl=Misc.getHighlightColor(), gray=Misc.getGrayColor();
    t.addSectionHeading(name(u)+" - intelligence summary",Alignment.MID,8);
    if(!visible(u)){t.addPara("No reliable reports.",gray,6);return;}
    t.addPara("Sources place its fund near %s and its stores near %s supplies.",6,hl,
        credits(estimate(u.credits)),String.format("%,d",estimate(u.supplies)));
    Personnel n=u.personnel;
    if(n.committed>0)t.addPara("About %s trained fighters are held back. About %s are in the field.",4,hl,
        String.format("%,d",estimate(n.reserve)),String.format("%,d",estimate(n.committed)));
    else t.addPara("About %s trained fighters are held in reserve.",4,hl,String.format("%,d",estimate(n.reserve)));
    StringJoiner sites=new StringJoiner(", ");
    for(Facility f:Facility.BUILT)if(u.level(f)>0)sites.add(f.title);
    t.addPara(sites.length()==0?"No permanent sites have been identified.":"Known sites: "+sites+".",4);
    if(u.work!=null)t.addPara("Construction activity suggests a new "+u.work.title+".",4);
    t.addPara(exposure(Math.max(0,Math.min(100,u.exposure))),gray,4);
    State s=data();
    Politics v=s==null?null:s.worlds.get(u.market);
    String report=u.report();
    if(v!=null&&v.network&&report!=null&&!report.isEmpty())t.addPara("Your cell intercepted: "+report,4);
 }

 // ---------------------------------------------------------------------------------------------------------
 // Actions
 // ---------------------------------------------------------------------------------------------------------

 /**
  * Handles a "ward:" button for the player's administration. Returns the notice to show: the confirmation when
  * the administration accepted the order, its own refusal otherwise, and never null.
  */
 public static String act(Underground u,String id){
    if(id==null||!id.startsWith(PREFIX))return "";
    Action a=parse(id);
    if(a==null)return "The instruction did not reach the network.";
    if(u==null)return "There's no answer from the local network.";
    if(!u.command())return "This network doesn't take orders from you.";
    if(u.frozen)return "The world has just changed hands and the network is in hiding. It can't take orders until the end of the month.";
    switch(a.verb){
        case "make": {
            Facility f=facility(a.arg);
            int time=u.months(f);
            String refusal=u.start(f);
            return refusal!=null?refusal:f.title+" started. "+eta(time);
        }
        case "cancel": {
            Facility f=u.work;
            int before=u.credits;
            String refusal=u.cancel();
            if(refusal!=null)return refusal;
            int back=u.credits-before;
            return (f==null?"The project":f.title)+" abandoned. "+(back>0?credits(back)+" returned to the fund.":"Nothing could be recovered.");
        }
        case "auto": {
            boolean on=a.arg.equals("on");
            String no=on?handBackRefusal(u):null;
            if(no!=null)return no;
            // The first press on a network that needs no agent yet only warns.
            String warning=on||u.warned?null:recallWarning(u);
            if(warning!=null){u.warned=true;return warning;}
            u.warned=false;
            RunCell held=on?null:RunCell.holder(u.market);
            if(held!=null)held.abort();
            u.delegate(on);
            return policy(on);
        }
        case "allocate": {
            int before=u.credits;
            String refusal=u.allocate(number(a.arg));
            if(refusal!=null)return refusal;
            return credits(Math.max(0,u.credits-before))+" paid into the network fund.";
        }
        case "deliver": {
            int before=u.supplies;
            String refusal=u.deliver(number(a.arg));
            if(refusal!=null)return refusal;
            int got=u.supplies-before;
            return got>0?got+" supplies delivered to the network.":"The supplies have been delivered.";
        }
        default: return "The instruction did not reach the network.";
    }
 }
}
