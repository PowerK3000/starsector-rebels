package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCustomUIPanelPlugin;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.ui.*;
import com.fs.starfarer.api.util.Misc;
import java.awt.Color;
import java.util.*;
import static upa.Rebels.*;
import static upa.WardView.*;

/**
 * The underground administration drawn as a twin of the vanilla colony management screen: banner and stat boxes
 * across the top, the chair where the administrator sits, facilities as an industry grid, stores in place of the
 * commodity column, and the add-facility bar at the bottom. Used by the docked council window and by Intel.
 *
 * Presentation only. Every number comes from the Underground read model and every button is a WardView "ward:"
 * id (or "plans" / "id:" handled by the caller), so the administration lane keeps sole ownership of the books.
 */
final class CouncilScreen {
 private CouncilScreen(){}

 /** Underground accent: a dim red that marks this as the hidden twin of the colony screen. */
 static final Color ACCENT=new Color(150,40,48), ACCENT_DARK=new Color(48,14,18);
 private static final float GAP=10, TOP=92, BAND=118, BOTTOM=34;

 /**
  * Button events reach only the plugin of the panel that directly holds a button, so every nested panel that holds
  * buttons is created with this relay. Set by the docked window; null in Intel, which routes buttons itself.
  */
 private static com.fs.starfarer.api.campaign.CustomUIPanelPlugin relay;
 private static CustomPanelAPI sub(CustomPanelAPI parent,float w,float h){return parent.createCustomPanel(w,h,relay);}

 /** Draws the whole screen into panel. docked: opened from the port; plans: show every facility as a proposal. */
 static void draw(CustomPanelAPI panel,float w,float h,MarketAPI m,Underground u,String notice,boolean docked,boolean plans){
    draw(panel,w,h,m,u,notice,docked,plans,null);
 }
 static void draw(CustomPanelAPI panel,float w,float h,MarketAPI m,Underground u,String notice,boolean docked,boolean plans,
                  com.fs.starfarer.api.campaign.CustomUIPanelPlugin events){
    relay=events;
    try{layout(panel,w,h,m,u,notice,docked,plans);}finally{relay=null;}
 }
 private static void layout(CustomPanelAPI panel,float w,float h,MarketAPI m,Underground u,String notice,boolean docked,boolean plans){
    Politics v=data().worlds.get(m.getId());
    boolean command=target(m);
    float right=Math.max(240,Math.min(300,w*.26f)), left=w-right-GAP;
    banner(panel,m,u);
    stats(panel,m,u,v,268,left);
    conditions(panel,m,u,v,left+GAP,right);
    chair(panel,m,u,v,command,0,TOP+8,left);
    stores(panel,m,u,left+GAP,TOP+8,right,h-TOP-8-BOTTOM-6);
    float gridTop=TOP+8+BAND+8;
    facilities(panel,m,u,command,plans,0,gridTop,left,h-gridTop-BOTTOM-46);
    footer(panel,m,u,notice,command,docked,plans,0,h-BOTTOM,w);
 }

 // ---------------------------------------------------------------- top band

 /** The owner banner of the colony screen, here the movement that runs the council. */
 private static void banner(CustomPanelAPI panel,MarketAPI m,Underground u){
    var box=box(panel,0,0,258,64,true);
    var t=box.createUIElement(250,60,false);
    String crest=founded()?Founding.crest():sector().getPlayerFaction().getCrest();
    var text=t.beginImageWithText(crest==null?"graphics/icons/intel/analyze_entity.png":crest,48);
    text.setParaFont(Fonts.INSIGNIA_LARGE);
    text.addPara(name(u),Misc.getTextColor(),0);
    text.setParaFontDefault();
    text.addPara("Underground  |  "+m.getFaction().getDisplayName()+" rule",Misc.getGrayColor(),2);
    t.addImageWithText(6);
    box.addUIElement(t).inTL(4,0);
 }

 /** Title and the four stat boxes that stand in for stability, access, fleets and defenses. */
 private static void stats(CustomPanelAPI panel,MarketAPI m,Underground u,Politics v,float x,float limit){
    var title=panel.createUIElement(limit-x,26,false);
    title.setParaFont(Fonts.ORBITRON_20AABOLD);
    title.addPara(m.getName()+", Underground",Misc.getTextColor(),0);
    panel.addUIElement(title).inTL(x,0);
    int cover=Math.max(0,Math.min(10,u.cover())), exposure=Math.max(0,Math.min(100,u.exposure));
    // One Loyalty figure everywhere: the world's share loyal to the government, not a per-movement number.
    int loyalty=loyalty(v);
    float y=28, bw=Math.max(60,Math.min(84,(limit-x-200)/3));
    float cx=x;
    cx=stat(panel,cx,y,158,""+cover,"Cover",cover/10f,10,Misc.getHighlightColor(),
        "Cover "+cover+" of 10. It takes that much off Exposure each month.",
        "Safe Houses add 4 per level, soften raids and may give warning of one.");
    int then=CellVoice.next(u,m);
    cx=stat(panel,cx,y,bw,exposure+"%",then==u.exposure?"Exposure":"Exposure "+String.format("%+d",then-u.exposure),-1,0,exposure>=VISIBLE_EXPOSURE?Misc.getNegativeHighlightColor():Misc.getHighlightColor(),
        exposure(exposure),CellVoice.trend(u.exposure,then).replaceFirst("^.",CellVoice.trend(u.exposure,then).substring(0,1).toUpperCase(Locale.ROOT))+". "+CellVoice.chanceHelp(u,m),
        "Activity, war and government repression all raise it. If the network is found, it can be raided.");
    cx=stat(panel,cx,y,bw,loyalty+"%",Bars.LOYALTY,-1,0,Misc.getHighlightColor(),
        LOYALTY_HELP,"Every network on this world recruits from the same people.");
    stat(panel,cx,y,bw,String.format("%,d",u.personnel.reserve),"Reserve",-1,0,Misc.getTextColor(),
        u.available()+" are equipped and ready to take the field.",u.personnel.committed+" in the field, "+u.personnel.losses+" lost.");
 }

 /** One framed stat: big value, optional fill bar or segments, label underneath. Returns the next x. */
 private static float stat(CustomPanelAPI panel,float x,float y,float bw,String value,String label,float fill,int segments,Color hl,String... help){
    float bh=30;
    var box=box(panel,x,y,bw,bh,false);
    if(fill>=0){
        // The bar sits beside the value when there is room, like the stability box; otherwise under it.
        var bar=panel.createCustomPanel(bw-44,10,new Frame(Misc.getDarkPlayerColor(),null,Math.max(0,Math.min(1,fill)),segments,hl));
        panel.addComponent(bar).inTL(x+38,y+bh/2-5);
    }
    var t=box.createUIElement(bw,bh,false);
    t.setParaFont(Fonts.INSIGNIA_LARGE);
    LabelAPI l=t.addPara(value,hl,4);
    if(fill<0)l.setAlignment(Alignment.MID);
    box.addUIElement(t).inTL(fill>=0?4:0,0);
    var cap=panel.createUIElement(bw,16,false);
    LabelAPI c=cap.addPara(label,Misc.getGrayColor(),2);
    c.setAlignment(Alignment.MID);
    note(cap,help);
    panel.addUIElement(cap).inTL(x,y+bh);
    return x+bw+GAP;
 }

 /** The colony-conditions strip: what is happening to the council right now, as icons with hover notes. */
 private static void conditions(CustomPanelAPI panel,MarketAPI m,Underground u,Politics v,float x,float width){
    var list=new ArrayList<String[]>();
    if(v!=null&&v.war)list.add(new String[]{COND,"Civil war","The world is at war. Exposure rises faster. Households still give, as if stability were "+Underground.WAR_STABILITY+"."});
    if(Uprising.engaged(m))list.add(new String[]{"recent_unrest","Fighting in the streets","Volunteers are in the field. They are paid from the monthly bill, like the reserve."});
    if(u.exposure>=VISIBLE_EXPOSURE)list.add(new String[]{"pather_cells","Under surveillance",exposure(u.exposure)});
    if(u.work!=null)list.add(new String[]{"organized_crime",u.work.title+" under construction",WardView.wait(u.remaining)+" to completion."+holdNote()});
    if(list.isEmpty())return;
    var t=panel.createUIElement(width,64,false);
    LabelAPI head=t.addPara("Network conditions",Misc.getGrayColor(),0);
    head.setAlignment(Alignment.RMID);
    var icons=new ArrayList<String>();
    for(String[] c:list){String i=conditionIcon(c[0]);if(i!=null)icons.add(i);}
    if(!icons.isEmpty()){
        float size=38;
        var row=panel.createCustomPanel(width,size,null);
        float cx=width-icons.size()*(size+4);
        int k=0;
        for(String[] c:list){
            String icon=conditionIcon(c[0]);
            if(icon==null)continue;
            var one=row.createUIElement(size,size,false);
            one.addImage(icon,size,size,0);
            note(one,c[1],c[2]);
            row.addUIElement(one).inTL(cx+k*(size+4),0);
            k++;
        }
        t.addCustom(row,4);
    }
    panel.addUIElement(t).inTL(x,0);
 }
 private static String conditionIcon(String id){
    try{
        var spec=Global.getSettings().getMarketConditionSpec(id);
        return spec==null?null:spec.getIcon();
    }catch(RuntimeException ex){return null;}
 }

 // ---------------------------------------------------------------- administrator band

 /** The administrator block: the chair's portrait, the fund in place of size and growth, and the small controls. */
 private static void chair(CustomPanelAPI panel,MarketAPI m,Underground u,Politics v,boolean command,float x,float y,float width){
    var listed=Chair.of(m);
    var who=listed!=null?listed:sector().getPlayerPerson();
    var portrait=box(panel,x,y,96,96,false);
    var p=portrait.createUIElement(96,96,false);
    p.addImage(who.getPortraitSprite(),94,94,1);
    portrait.addUIElement(p).inTL(1,0);

    var id=panel.createUIElement(170,BAND,false);
    id.addPara("Cell Leader",Misc.getGrayColor(),0);
    id.addPara(who.getNameString(),Misc.getTextColor(),2);
    id.addPara("Aim: "+aim(),Misc.getHighlightColor(),2);
    if(command){
        String refusal=handBackRefusal(u);
        small(id,u.automatic?"Take direct control":"Delegate to the network",PREFIX+(u.automatic?"auto:off":"auto:on"),150,8)
            .setEnabled(refusal==null);
        note(id,refusal!=null?refusal:policy(!u.automatic));
        int send=Math.min(COURIER,Math.min(fleetSupplies(),Ledger.room(u)));
        small(id,send>0?"Hand over "+send+" supplies":"Cannot hand over",PREFIX+"deliver:"+Math.max(1,send),150,4)
            .setEnabled(send>0&&Recovery.near(sector().getEconomy().getMarket(u.market).getPrimaryEntity()));
        note(id,"Hands supplies from your fleet to the depot. Your fleet must be within 400 units. Free storage: "+Ledger.room(u)+".");
    }
    panel.addUIElement(id).inTL(x+106,y);

    float cx=x+286, col=Math.max(120,(width-cx-10)/3);
    String lasts=CellVoice.runwayWords(u,m);
    figure(panel,cx,y,col,"Network fund",String.format("%,d",u.credits)+(lasts==null?"":", "+lasts),
        CellVoice.shortNow(u,m)?Misc.getNegativeHighlightColor():Misc.getHighlightColor(),
        "What this network has to spend. It counts toward your movement's accounts. "+CellVoice.moneyHelp(u,m));
    figure(panel,cx+col,y,col,"Last month",String.format("%+,d",u.net),u.net<0?Misc.getNegativeHighlightColor():Misc.getPositiveHighlightColor(),
        "Change in the network fund at the last month-end.");
    figure(panel,cx+2*col,y,col,"Monthly bill",String.format("%,d",u.upkeep()),Misc.getTextColor(),
        billLine(u.upkeep(),u.enlisted(),u.facilityUpkeep()));
    if(command){
        var grants=panel.createUIElement(width-cx,26,false);
        var row=sub(panel,width-cx,24);
        float bx=0;
        for(int g:GRANTS){
            var b=row.createUIElement(150,24,false);
            small(b,"Hand over "+String.format("%,d",g),PREFIX+"allocate:"+g,146,0).setEnabled(treasury()>=g);
            note(b,"Moves "+credits(g)+" from your fleet wallet into the network fund.","Listed as Handed to your networks in your movement's accounts.");
            row.addUIElement(b).inTL(bx,0);
            bx+=154;
        }
        grants.addCustom(row,0);
        panel.addUIElement(grants).inTL(cx,y+62);
    }
 }
 private static void figure(CustomPanelAPI panel,float x,float y,float width,String label,String value,Color hl,String help){
    var t=panel.createUIElement(width,56,false);
    t.addPara(label,Misc.getGrayColor(),0);
    t.setParaFont(Fonts.INSIGNIA_LARGE);
    t.addPara(value,hl,2);
    t.setParaFontDefault();
    note(t,help);
    panel.addUIElement(t).inTL(x,y);
 }

 // ---------------------------------------------------------------- facilities grid

 /** The industry grid: four columns of captioned artwork; construction shows a progress bar under the art. */
 private static void facilities(CustomPanelAPI panel,MarketAPI m,Underground u,boolean command,boolean plans,float x,float y,float width,float height){
    var sites=new ArrayList<Facility>();
    // Only the four buildable facilities; retired ones are folded into them on load (Underground.migrate).
    for(var f:Facility.BUILT)if(plans||u.level(f)>0||u.work==f)sites.add(f);
    var scroll=panel.createUIElement(width,height,true);
    if(sites.isEmpty()){
        scroll.addPara(u.automatic?"The network is planning its first facility.":"Nothing built yet. Choose Add facility or upgrade to see what you can build.",Misc.getGrayColor(),10);
        panel.addUIElement(scroll).inTL(x,y);
        return;
    }
    float inner=width-14;
    int cols=inner>=600?4:inner>=440?3:2;
    float cw=(inner-(cols-1)*GAP)/cols, img=cw*.52f, ch=18+img+30;
    var grid=sub(panel,inner,(float)Math.ceil(sites.size()/(float)cols)*(ch+GAP));
    for(int i=0;i<sites.size();i++){
        Facility f=sites.get(i);
        float cx=(i%cols)*(cw+GAP), cy=(i/cols)*(ch+GAP);
        card(grid,m,u,f,command,cx,cy,cw,img);
    }
    scroll.addCustom(grid,0);
    panel.addUIElement(scroll).inTL(x,y);
 }
 private static void card(CustomPanelAPI grid,MarketAPI m,Underground u,Facility f,boolean command,float x,float y,float cw,float img){
    int level=u.level(f);
    boolean busy=u.work==f, full=level>=f.max;
    var t=grid.createUIElement(cw,18+img+30,false);
    LabelAPI name=t.addPara(caption(f),level>0||busy?Misc.getTextColor():Misc.getGrayColor(),0);
    name.setAlignment(Alignment.LMID);
    t.addImage(WardView.art(f),cw,img,2);
    int price=u.cost(f),goods=u.goods(f);
    note(t,f.title,f.use,"Per level: "+benefit(f,m.getSize())+"."+(f==Facility.TRAINING&&level>0?" "+CellVoice.centerLine(u):""),"Upkeep "+credits(f.upkeep)+" per level each month.",
        full?"Fully developed.":"Next level: "+credits(price)+", "+goods+" supplies, "+WardView.wait(u.months(f))+"."+holdNote());
    if(busy){
        // Progress under the art, like the population growth bar on the colony screen.
        float done=1f-u.remaining/(float)Math.max(1,u.months(f)-0);
        var bar=grid.createCustomPanel(cw,12,new Frame(Misc.getDarkPlayerColor(),null,Math.max(.05f,Math.min(1,done)),0,Misc.getBasePlayerColor()));
        grid.addComponent(bar).inTL(x,y+18+img+5);
        var label=grid.createUIElement(cw,14,false);
        LabelAPI l=label.addPara((level>0?"Upgrading":"Building")+", "+WardView.wait(u.remaining)+" left",Misc.getTextColor(),0);
        l.setAlignment(Alignment.MID);
        grid.addUIElement(label).inTL(x,y+18+img+3);
        if(command){
            var cancel=grid.createUIElement(cw,20,false);
            small(cancel,"Cancel, recover "+String.format("%,d",u.refund()),PREFIX+"cancel",cw,0);
            note(cancel,"Returns "+credits(u.refund())+" and "+u.fits(u.refundSupplies(),null)+" supplies to the fund. Never more than was paid.");
            grid.addUIElement(cancel).inTL(x,y+18+img+18);
        }
    }else if(!full&&command&&!u.automatic&&u.work==null){
        boolean afford=u.credits>=price&&u.supplies>=goods;
        small(t,level>0?"Upgrade  "+level+" > "+(level+1):"Build  "+String.format("%,d",price),PREFIX+"make:"+f.name(),cw,6).setEnabled(afford);
        note(t,credits(price)+" and "+goods+" supplies. Completion in "+WardView.wait(u.months(f))+"."+holdNote(),benefit(f,m.getSize()),
            afford?"":"Needs the funds and the supplies.");
    }else{
        LabelAPI s=t.addPara(level==0?"Proposed":full?"Level "+level+", fully developed":"Level "+level+" of "+f.max,Misc.getGrayColor(),6);
        s.setAlignment(Alignment.LMID);
    }
    grid.addUIElement(t).inTL(x,y);
 }
 /** The card caption: the facility's own title, now short enough for every card. */
 private static String caption(Facility f){return f.title;}

 // ---------------------------------------------------------------- stores column

 /** The commodity column of the colony screen, listing the council's hidden stores and personnel. */
 private static void stores(CustomPanelAPI panel,MarketAPI m,Underground u,float x,float y,float width,float height){
    var box=box(panel,x,y,width,height,true);
    var t=box.createUIElement(width-8,height-4,true);
    LabelAPI head=t.addPara("Stores",Misc.getTextColor(),2);
    head.setAlignment(Alignment.MID);
    Personnel n=u.personnel;
    int storage=Math.max(1,u.storage());
    // The same rows as the ghost screen's hidden stores (ShadowColony.STORES).
    // The bar runs against what the Depot can keep: Training no longer sets a ceiling, it makes fighters better.
    Politics v=data().worlds.get(m.getId());
    int size=m.getSize(), keep=keep(u,v,size);
    int militia=ShadowColony.storeCount(u,0), marines=ShadowColony.storeCount(u,1), insurgents=ShadowColony.storeCount(u,4), rifles=ShadowColony.storeCount(u,5);
    line(t,width-20,"crew",militia,Math.min(1,militia/Math.max(1f,keep)),militia+" militia: local volunteers in reserve.",
        reserveLine(u.enlisted(),willing(v,size),keep,u.intake),
        Bars.LOYALTY_ROLE);
    line(t,width-20,"upa_insurgents",insurgents,Math.min(1,insurgents/Math.max(1f,keep)),insurgents+" Insurgents, trained and armed here, in reserve.",
        Gunmen.rank(n.drill)+". Each one fights like "+Math.round(100*Personnel.worth(n.drill))+"% of a marine.");
    int gunmen=ShadowColony.storeCount(u,6);
    if(gunmen>0)line(t,width-20,Gunmen.ID,gunmen,Math.min(1,gunmen/Math.max(1f,keep)),gunmen+" Gunmen, in reserve and still training.",
        "They fight as Gunmen until they are Insurgents.");
    if(rifles>0)line(t,width-20,SmallArms.ID,rifles,Math.min(1,rifles/(float)storage),rifles+" crates of small arms.",
        "Each crate turns "+RaidBooks.ARMED_PER_CRATE+" recruits into Insurgents, a few more every month.",
        CellVoice.armsLine(u));
    line(t,width-20,"marines",marines,Math.min(1,marines/Math.max(1f,keep)),marines+" marines, handed over by the fleet, in reserve.",
        n.committed+" fighters are in the field and rejoin the reserve when the fighting ends. "+n.losses+" have been lost so far.");
    line(t,width-20,"hand_weapons",ShadowColony.storeCount(u,2),Math.min(1,u.kits/400f),ShadowColony.storeCount(u,2)+" heavy weapons.","Each needs two marines to crew it, and is then worth about 19 militia in an uprising.");
    line(t,width-20,"supplies",u.supplies,u.supplies/(float)storage,"Supplies "+u.supplies+" of "+storage+".",
        "Supplies build facilities and arm fighters when they take the field: each supply arms "+u.armedPerSupply()+". A Depot raises storage, and a port brings in more.");
    t.addSpacer(8);
    LabelAPI cap=t.addPara("Monthly bill  "+String.format("%,d",u.upkeep()),Misc.getTextColor(),4);
    cap.setAlignment(Alignment.MID);
    note(t,billLine(u.upkeep(),u.enlisted(),u.facilityUpkeep()),fighterCostLine());
    LabelAPI tx=t.addPara("Recent transactions",Misc.getGrayColor(),12);
    tx.setAlignment(Alignment.MID);
    var journal=Ledger.journal(u);
    if(journal.isEmpty())t.addPara("Nothing recorded yet.",Misc.getGrayColor(),4);
    for(int i=Math.max(0,journal.size()-6);i<journal.size();i++)t.addPara(journal.get(i),4);
    for(var other:Board.known(m))if(!other.command())WardView.draw(t,width-20,other,false);
    box.addUIElement(t).inTL(4,2);
 }
 /** One commodity-style row like the colony screen: "N" in a fixed column, then up to five icons scaled to fullness. */
 private static void line(TooltipMakerAPI t,float width,String commodity,int count,float share,String... help){
    String icon=icon(commodity);
    int shown=Math.max(1,Math.min(5,Math.round(share*5)));
    var row=Global.getSettings().createCustom(width,28,null);
    var num=row.createUIElement(54,28,false);
    num.setParaFont(Fonts.ORBITRON_12);
    LabelAPI l=num.addPara(String.format("%,d",count),count>0?Misc.getHighlightColor():Misc.getGrayColor(),7);
    l.setAlignment(Alignment.RMID);
    row.addUIElement(num).inTL(0,0);
    var pics=row.createUIElement(width-62,28,false);
    String[] icons=new String[shown];
    Arrays.fill(icons,icon);
    pics.addImages(shown*28f,26,1,2,icons);
    row.addUIElement(pics).inTL(62,0);
    t.addCustom(row,4);
    note(t,help);
 }

 // ---------------------------------------------------------------- bottom bar

 private static void footer(CustomPanelAPI panel,MarketAPI m,Underground u,String notice,boolean command,boolean docked,boolean plans,float x,float y,float w){
    var t=panel.createUIElement(w,BOTTOM,false);
    var row=sub(panel,w,BOTTOM);
    var add=row.createUIElement(320,28,false);
    if(!command)add.addPara("The network has suspended operations.",Misc.getGrayColor(),6);
    else if(docked||!plans)wide(add,plans?"Show local facilities":"Add facility or upgrade...","plans",300,2);
    else wide(add,"Show local facilities","plans",300,2);
    row.addUIElement(add).inTL(0,0);
    var money=row.createUIElement(420,28,false);
    money.addPara("Fund: %s     Facilities: %s",6,Misc.getHighlightColor(),String.format("%,d",u.credits),u.built()+" / "+maxBuilt());
    row.addUIElement(money).inTL(330,0);
    var back=row.createUIElement(200,28,false);
    if(docked)wide(back,"Return to port",CouncilDialog.CLOSE,196,2);
    else wide(back,"Return to "+m.getName(),"id:"+m.getId(),196,2);
    row.addUIElement(back).inTL(w-200,0);
    t.addCustom(row,0);
    panel.addUIElement(t).inTL(x,y);
    var said=panel.createUIElement(w-210,20,false);
    var chair=Chair.of(m);
    said.addPara((chair==null?"Cell Leader":chair.getNameString())+": \""+CellVoice.line(u,m)+"\"",Misc.getTextColor(),0);
    panel.addUIElement(said).inTL(x,y-38);
    // The latest order or council report sits on its own line above the bar, like the colony screen's notices.
    String report=notice!=null&&!notice.isBlank()?notice:u.report();
    if(report!=null&&!report.isBlank()){
        var r=panel.createUIElement(w-210,20,false);
        r.addPara(report,Misc.getHighlightColor(),0);
        panel.addUIElement(r).inTL(x,y-20);
    }
 }

 // ---------------------------------------------------------------- primitives

 /** Small vanilla-coloured button, like Stabilize or Free Port. */
 static ButtonAPI small(TooltipMakerAPI t,String label,Object id,float w,float pad){
    return t.addButton(label,id,Misc.getBasePlayerColor(),Misc.getDarkPlayerColor(),Alignment.MID,CutStyle.ALL,w,20,pad);
 }
 /** The wide bottom-bar button, like Add industry or structure. */
 static ButtonAPI wide(TooltipMakerAPI t,String label,Object id,float w,float pad){
    return t.addButton(label,id,Misc.getBasePlayerColor(),Misc.getDarkPlayerColor(),Alignment.LMID,CutStyle.TL_BR,w,26,pad);
 }
 /** A framed child panel. filled: the darker body used by the banner and the stores column. */
 private static CustomPanelAPI box(CustomPanelAPI parent,float x,float y,float w,float h,boolean filled){
    var box=parent.createCustomPanel(w,h,new Frame(Misc.getDarkPlayerColor(),filled?new Color(0,0,0,170):null,-1,0,null));
    parent.addComponent(box).inTL(x,y);
    return box;
 }

 /**
  * Draws a one-pixel border, an optional body fill and an optional bar. fill in 0..1 draws a bar across the panel;
  * segments greater than zero splits it into blocks like the stability meter.
  */
 static final class Frame extends BaseCustomUIPanelPlugin {
    private final Color edge, body, bar;
    private final float fill;
    private final int segments;
    private PositionAPI p;
    Frame(Color edge,Color body,float fill,int segments,Color bar){this.edge=edge;this.body=body;this.fill=fill;this.segments=segments;this.bar=bar;}
    @Override public void positionChanged(PositionAPI position){p=position;}
    @Override public void renderBelow(float alpha){
        if(p==null)return;
        if(body!=null)Misc.renderQuad(p.getX(),p.getY(),p.getWidth(),p.getHeight(),body,alpha);
        if(fill>=0){
            Misc.renderQuad(p.getX(),p.getY(),p.getWidth(),p.getHeight(),new Color(0,0,0,200),alpha);
            if(segments>0){
                float gap=2, sw=(p.getWidth()-gap*(segments-1))/segments;
                int lit=Math.round(fill*segments);
                for(int i=0;i<segments;i++)
                    Misc.renderQuad(p.getX()+i*(sw+gap),p.getY(),sw,p.getHeight(),i<lit?bar:edge,alpha*(i<lit?1:.35f));
            }else Misc.renderQuad(p.getX(),p.getY(),p.getWidth()*fill,p.getHeight(),bar,alpha);
        }
    }
    @Override public void render(float alpha){
        if(p==null||edge==null||fill>=0&&segments>0)return;
        float x=p.getX(),y=p.getY(),w=p.getWidth(),h=p.getHeight();
        Misc.renderQuad(x,y,w,1,edge,alpha);
        Misc.renderQuad(x,y+h-1,w,1,edge,alpha);
        Misc.renderQuad(x,y,1,h,edge,alpha);
        Misc.renderQuad(x+w-1,y,1,h,edge,alpha);
    }
 }
}
