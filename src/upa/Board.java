package upa;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.*;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.ui.*;
import com.fs.starfarer.api.util.Misc;
import java.util.*;
import static upa.Rebels.*;

/**
 * The two Rebels Intel entries: the player's movement ("charter") and Sanctuary ("salvage", when the station
 * feature is on). Everything about a single world is reached through that world's underground chair in the comm
 * directory and its underground colony screen; Rebels adds no options to the port menu.
 * The serialized fields (mode, focus, notice, section) are kept exactly as they were so every existing save,
 * including ones that still hold retired directory pages, keeps loading; install() removes those pages.
 */
public class Board extends BaseIntelPlugin {
 String mode="overview",focus="",notice="";
 transient TextFieldAPI name;
 String section;
 static final String CHARTER="charter",SALVAGE="salvage",WARD="ward";
 /**
  * Only two sections remain. The old directory pages (movements, foreign involvement, affiliated worlds, bases
  * and the politics overview) are retired, so saves that still hold them lose them cleanly on load.
  */
 static final Set<String> KEPT=Set.of(CHARTER,SALVAGE);
 static void install(){
    var manager=sector().getIntelManager();
    Set<String> retained=new HashSet<>();
    for(var item:new ArrayList<>(manager.getIntel(Board.class))){
        Board b=(Board)item;
        if(b.section==null||!KEPT.contains(b.section)||(SALVAGE.equals(b.section)&&!p.on("hq"))
            ||!retained.add(b.section)){manager.removeIntel(b);continue;}
        // A save may hold a kept entry parked on a retired page (overview, a world, a directory); those pages no
        // longer render, so every load starts the entry on its own section.
        b.mode=b.section;b.focus="";b.notice="";
    }
    for(String section:KEPT){
        if(section.equals(SALVAGE)&&!p.on("hq"))continue;
        if(!retained.contains(section)){Board b=new Board();b.mode=b.section=section;manager.addIntel(b,true);}
    }
    // Sanctuary used to have a second entry (Refit, "Sanctuary - Restoration"); its stages now live in the salvage
    // entry. Retire it on every load, whether or not the station feature is on, so saves end with one entry.
    Refit.retire();
    migrate();
 }
 /**
  * One-time cleanup of features whose controls are gone (runs on every load, changes something only on old saves).
  * Standing orders and compacts are cleared (Politics.retireLegacyCompact). The chapter depot (Politics.depot)
  * lost its outlet, so what it holds is folded into the player's council stores on that world through the ledger,
  * as the aid deliveries it came from; units the council cannot hold are dropped, which removes value and never
  * mints it. A frozen council keeps its depot until a later load, when couriers can reach it again.
  */
 static void migrate(){
    State s=data();
    if(s==null)return;
    int records=0,folded=0,dropped=0,failed=0;
    for(Map.Entry<String,Politics> e:s.worlds.entrySet()){
        Politics v=e.getValue();
        if(v==null)continue;
        try{
            if(v.retireLegacyCompact())records++;
            if(v.depot<=0)continue;
            MarketAPI m=sector().getEconomy().getMarket(e.getKey());
            Underground u=m==null?null:Underground.player(m);
            if(u!=null&&u.frozen)continue;
            int kept=u==null?0:Ledger.depositSupplies(u,Ledger.Source.AID_DELIVERY,Math.min(v.depot,Ledger.room(u)),"Donated supplies from the cell depot");
            folded+=kept;dropped+=v.depot-kept;v.depot=0;
        }catch(RuntimeException ex){
            // One damaged record must not stop the load or the other worlds' migration; it is retried next load.
            failed++;
            Global.getLogger(Board.class).error("Rebels: legacy migration failed for "+e.getKey(),ex);
        }
    }
    if(records+folded+dropped+failed>0)Global.getLogger(Board.class).info("Rebels: retired standing orders and compacts on "
        +records+" worlds; chapter depots folded "+folded+" supplies into councils, dropped "+dropped+"; "+failed+" failed.");
 }
 /**
  * The Board entry switched to the underground view ("ward") of a market, preferring the charter entry.
  * Returns null when Rebels is not running in this campaign, the market is unknown or the mode is not "ward".
  * "world" is still accepted for callers written against the old pages and opens the same underground view,
  * because the separate world page has been retired.
  */
 public static Board focus(String marketId,String mode){
    if(data()==null||marketId==null||sector().getEconomy().getMarket(marketId)==null)return null;
    if(!"world".equals(mode)&&!WARD.equals(mode))return null;
    Board best=null;
    for(var item:sector().getIntelManager().getIntel(Board.class)){
        Board b=(Board)item;
        if(CHARTER.equals(b.section)){best=b;break;}
        if(best==null)best=b;
    }
    if(best==null)return null;
    best.focus=marketId;best.mode=WARD;best.notice="";
    return best;
 }
 /** True when the player's organization can deliver aid on this market. */
 public static boolean aid(MarketAPI m){
    if(m==null||data()==null||!target(m)||Uprising.engaged(m))return false;
    Politics v=data().worlds.get(m.getId());
    return v!=null&&v.nativeSide==null&&v.truce==0&&(v.war||Politics.fin(v.support)>=Politics.ORGANIZED||v.network);
 }
 /** True when the player's organization keeps an underground administration on this market. */
 public static boolean contact(MarketAPI m){
    return m!=null&&data()!=null&&founded()&&Underground.player(m)!=null&&target(m);
 }
 /** Administrations on a world the player knows of, the player's own first. */
 static List<Underground> known(MarketAPI m){
    List<Underground> out=new ArrayList<>();
    Underground own=Underground.player(m);
    if(own!=null)out.add(own);
    for(Underground u:Underground.at(m))if(u!=own&&WardView.visible(u))out.add(u);
    return out;
 }
 boolean salvage(){return SALVAGE.equals(section);}
 protected String getName(){
    if(salvage())return data().recovery.found?"Sanctuary":"Domain survey";
    return founded()?data().name:"Rebels";
 }
 public String getIcon(){
    String icon=salvage()?(data().recovery.found?"gate_hauler":"remote_survey_data"):"fleet_log";
    return !salvage()&&founded()?Founding.crest():"graphics/icons/intel/"+icon+".png";
 }
 public Set<String> getIntelTags(SectorMapAPI map){Set<String> tags=super.getIntelTags(map);tags.add(Tags.INTEL_EXPLORATION);tags.add("Rebels");return tags;}
 public SectorEntityToken getMapLocation(SectorMapAPI map){
    if(salvage())return data().recovery.target();
    MarketAPI m=sector().getEconomy().getMarket(focus);
    return m==null?null:m.getPrimaryEntity();
 }
 static void button(TooltipMakerAPI t,float w,String id,String label){t.addButton(label,id,w,22,4);}
 static void title(TooltipMakerAPI t,String text){t.addSectionHeading(text,Alignment.MID,9);}
 /** Worlds where the player's movement runs a chapter, lowest Loyalty first (ties keep the market order). */
 static List<MarketAPI> chapters(){
    List<MarketAPI> out=new ArrayList<>();
    for(MarketAPI m:markets())if(target(m)&&record(m).network)out.add(m);
    // Sorted on the displayed (clamped) value, so a corrupt NaN record cannot break the comparator's contract.
    out.sort(Comparator.comparingInt(m->Bars.loyalty(record(m))));return out;
 }
 @Override public boolean hasLargeDescription(){
    return WARD.equals(mode)&&sector()!=null&&contact(sector().getEconomy().getMarket(focus));
 }
 @Override public boolean hasSmallDescription(){return !hasLargeDescription();}
 @Override public void createLargeDescription(CustomPanelAPI panel,float width,float height){
    MarketAPI m=sector().getEconomy().getMarket(focus);
    Underground local=Underground.player(m);
    if(local!=null)WardView.manage(panel,width,height,m,local,notice);
    else{
        var t=panel.createUIElement(width,height,true);
        t.addPara("Contact with the network has been lost.",6);
        button(t,width-15,"return","Return");
        panel.addUIElement(t).inTL(0,0);
    }
 }
 public void createSmallDescription(TooltipMakerAPI t,float w,float h){
    name=null;
    if(!notice.isEmpty())t.addPara(notice,Misc.getHighlightColor(),6);
    if(WARD.equals(mode))ward(t,w);
    else if(salvage())sanctuary(t,w);
    else charter(t,w);
 }
 void charter(TooltipMakerAPI t,float w){
    State s=data();
    if(!founded()){
        t.addPara("To found your movement, meet someone in a bar where "+Bars.LOYALTY+" is "+Bars.loyalty(Politics.ORGANIZED)+"% or below, or order an agent to Establish Local Presence.",8);
        return;
    }
    t.addImage(Founding.crest(),48,6);
    t.addPara("Leader  /  "+sector().getPlayerPerson().getNameString(),5);
    t.addPara("Aim  /  "+(s.objective==null?Founding.DEFAULT_AIM:s.objective),Misc.getHighlightColor(),8);
    if(p.on("nations")&&s.nations!=null){
        boolean heading=false;
        for(var entry:s.nations.entrySet()){
            Nations.Identity identity=entry.getValue();
            MarketAPI world=sector().getEconomy().getMarket(entry.getKey());
            if(identity==null||world==null||!identity.slot.equals(world.getFactionId()))continue;
            FactionAPI nation=sector().getFaction(identity.slot);
            if(nation==null)continue;
            if(!heading){title(t,"Independent nations");heading=true;}
            t.addImage(nation.getCrest(),32,4);
            t.addPara(nation.getDisplayName()+"  /  "+world.getName(),5);
        }
    }
    if(Founding.pending())button(t,w,"setup","Choose a name and flag");
    title(t,"Accounts");
    // Compact contributions are a legacy account that new campaigns cannot earn; show it only when it holds money.
    if(s.paid!=0)t.addPara("World contributions   "+s.paid+" cr",6);
    t.addPara("Foreign grants   "+s.grants+" cr",5);
    t.addPara("Cell expenses   "+s.expenses+" cr",5);
    t.addPara("Handed to your networks   "+s.allocated+" cr",5);
    // Allocations are spending from the same books, so they reduce the balance like any other expense.
    t.addPara("Operating balance   "+(s.paid+s.grants-s.expenses-s.allocated)+" cr",Misc.getHighlightColor(),6);
    title(t,"Regional cells");
    List<MarketAPI> list=chapters();
    for(MarketAPI m:list){
        Politics v=record(m);
        // A war reads as its Control bar, the same percentage the Civil War entry shows.
        t.addPara("%s   "+Bars.LOYALTY+" %s"+(v.war?"   civil war, Control "+Bars.pct(v.control)+"%%":"")+(Underground.player(m)!=null?"   underground":""),5,
            Misc.getHighlightColor(),m.getName(),Bars.loyaltyPct(v));
    }
    for(MarketAPI m:markets())if(target(m)&&!record(m).network&&Underground.player(m)!=null)
        t.addPara("%s   sleeper cell",5,Misc.getGrayColor(),Misc.getHighlightColor(),m.getName());
    // Founding goes through a meeting in a bar (Contact) or Nexerelin's agent order (Establish).
    if(list.isEmpty())t.addPara("No cells yet. Meet someone in a bar where "+Bars.LOYALTY+" is "+Bars.loyalty(Politics.ORGANIZED)+"% or below, or order an agent to Establish Local Presence.",Misc.getGrayColor(),5);
    t.addPara("Each cell costs 750 credits a month. Manage each underground through its Cell Leader in the world's comm directory.",8);
 }
 /**
  * Sanctuary's single entry: restoration progress with every stage and its requirements (formerly the separate
  * Refit event entry), the repair order, the cargo cache used before the docks open, and the station once restored.
  */
 void sanctuary(TooltipMakerAPI t,float w){
    Recovery a=data().recovery;
    t.addImage(getIcon(),64,10);
    t.addPara("Restoration   "+a.stage+" / 5",Misc.getHighlightColor(),8);
    t.addPara(a.status(),8);
    if(a.found){
        title(t,"Restoration stages");
        for(int i=0;i<Recovery.labels.length;i++){
            String state=i<a.stage?"Done":i==a.stage?"Next":"Pending";
            t.addPara("%s   "+Recovery.labels[i],5,i==a.stage?Misc.getHighlightColor():Misc.getGrayColor(),state);
            if(i>=a.stage)t.addPara("   "+p.cost(i,0)+" credits, "+p.cost(i,1)+" supplies, "+p.cost(i,2)+" heavy machinery, "+p.cost(i,3)+" crew",Misc.getGrayColor(),2);
        }
    }
    var home=Sanctuary.home();
    if(a.stage>=4&&Sanctuary.owned(home)){
        t.addPara("Sanctuary - "+home.getStarSystem().getName(),Misc.getHighlightColor(),7);
        t.addPara("Population size "+home.getSize()+"  /  "+home.getIndustries().size()+" facilities",4);
        t.addPara("Manage industries through Command. Open the comm directory at Sanctuary for navigation.",5);
        if(a.stage==5){
            String status=Sanctuary.blocked(home);
            t.addPara(status==null?"Drive ready. A jump requires "+(int)p.n("fuel")+" fleet fuel.":status,6);
        }
    }
    if(a.found&&a.stage<5){
        t.addPara(a.quote(),6);button(t,w,"repair",Recovery.labels[a.stage]);
        if(a.stage>=2&&a.stage<4)for(String id:new String[]{"supplies","heavy_machinery"}){
            t.addPara(Misc.ucFirst(Words.goods(id))+" stored: "+a.cache.getOrDefault(id,0),6);
            button(t,w,"put"+id,"Store 25");button(t,w,"take"+id,"Withdraw 25");
        }
    }
 }
 /** The underground view of the focused world: the player's administration with controls, then what is known of others. */
 void ward(TooltipMakerAPI t,float w){
    button(t,w,"return","Return");
    MarketAPI m=sector().getEconomy().getMarket(focus);
    if(m==null){t.addPara("Contact with this world has been lost.",6);return;}
    title(t,m.getName()+" - underground");
    List<Underground> list=known(m);
    if(list.isEmpty()){t.addPara("Your contacts know of no underground organization on "+m.getName()+".",6);return;}
    boolean reachable=target(m);
    if(!reachable)t.addPara("Other forces contest "+m.getName()+". Couriers can't get through, so nothing here changes until the fighting ends.",Misc.getGrayColor(),6);
    for(Underground u:list)WardView.draw(t,w,u,reachable&&u.command());
 }
 String act(String id){
    State s=data();

    // The ward view draws CouncilScreen, whose "Return to <world>" button still sends "id:<market>"; the world page
    // it used to open is retired, so it returns to the entry's own section like "return".
    if(id.equals("return")||id.startsWith("id:")){mode=section==null?CHARTER:section;focus="";return "";}
    if(id.startsWith(WardView.PREFIX)){
        MarketAPI w=sector().getEconomy().getMarket(focus);
        if(w==null)return "Contact with this world has been lost.";
        // Same rule as the view: while another force owns the fighting, the councils' books are frozen.
        if(!target(w))return "Couriers cannot reach the local network while other forces contest "+w.getName()+".";
        return WardView.act(Underground.player(w),id);
    }
    if(id.equals("setup")){Founding.queue();return "The name and flag window opens when you close this screen.";}
    if(id.equals("repair"))return s.recovery.repair();
    if(id.startsWith("put")||id.startsWith("take"))return s.recovery.store(id.substring(id.startsWith("put")?3:4),id.startsWith("put"));
    return "Unknown instruction.";
 }
 /**
  * Whether the player's chapter on this world can be stood down through its underground chair: there is one, and no
  * war or ground battle is running there. (Founding a chapter has no counterpart here: it is the Establish Local
  * Presence agent order, upa.Establish.) Mid-war the chapter is what lets the player command the council's fighters
  * (Uprising.commandable) and what settles a victory, so it cannot be withdrawn until the fighting ends.
  */
 public static boolean dissolvable(MarketAPI m){
    if(m==null||data()==null||!founded()||!target(m))return false;
    Politics v=record(m);
    return v.network&&!v.war&&!Uprising.engaged(m);
 }
 /**
  * Stands the chapter down, as the retired Board "Stand down the chapter" did: it stops the 750 credit monthly
  * chapter cost and the chapter's political pull. Local sympathizers and the underground council remain, and
  * a new cell can be founded later through another Establish Local Presence order or a meeting in the bar, after a six-month cooldown.
  */
 public static String standDown(MarketAPI m){
    if(!dissolvable(m))return "There is no cell here that can go to sleep now.";
    record(m).network=false;
    // Starts the re-founding cooldown (six months) so standing down and re-founding cannot farm Support.
    record(m).stoodDown=data().turn+1;
    data().note(m.getName()+" - the cell of "+data().name+" is now a sleeper cell.");
    return "The cell on "+m.getName()+" is now a sleeper cell. Its people, money and stores are still there. It won't build, recruit or raid until you wake it.";
 }
 public void buttonPressConfirmed(Object id,IntelUIAPI ui){
    boolean wide=hasLargeDescription();
    notice=act(String.valueOf(id));
    if(ui==null)return;
    if(wide!=hasLargeDescription()){
        ui.recreateIntelUI();
        ui.selectItem(this);
    }else ui.updateUIForItem(this);
 }
}
