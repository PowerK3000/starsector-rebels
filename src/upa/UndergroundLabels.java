package upa;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.econ.CommodityOnMarketAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.ui.UIComponentAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.api.util.Misc;
import java.awt.Color;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.*;
import org.apache.log4j.Logger;

/**
 * Renames the colony screen's labels to the underground's while the underground screen is open (ShadowColony), and
 * hides the colony-only controls. The labels are hardcoded in the obfuscated core (0.98.5a), not in strings.json, so
 * this walks the live component tree every frame and rewrites matching text. Everything it touches belongs to the
 * ghost market's screen, which is thrown away on close, so nothing needs restoring.
 *
 * How the screen is built (from the core jar's bytecode), and why the walk looks the way it does:
 * - Scope. The colony screen opened by showCore(CARGO, ghost) lives inside the trade panel
 *   (com.fs.starfarer.campaign.ui.o0OO, "TradePanelV2"): its sizeChanged adds the market header and the market-info
 *   container as children. That panel exposes public getEntity(). Only subtrees of a trade panel whose entity is our
 *   ghost are touched, so a real colony's screen (Colonies tab, another dock) is never relabelled.
 * - Plain labels (Stability, Administrator, Colony conditions, Commodities) are com.fs.starfarer.ui.d children of
 *   ordinary panels and implement LabelAPI. Stabilize, Abandon and "   Add industry or structure..." are text
 *   buttons (ButtonAPI whose getText works).
 * - Panel-faced buttons. Access, Fleets, Defenses, Colony size, Growth, Credits/month, Hazard rating and the three
 *   checkboxes (Free Port, Hazard Pay, Use stockpiles during shortages) are buttons (com.fs.starfarer.ui.o0O0) whose
 *   face is a private panel drawn by the button's renderer and never added to the tree. The button is not a panel,
 *   and its getText() returns null, so a child walk stops at it. The public o0O0.getButtonPanel() returns that face
 *   panel (null for text buttons; verified it never throws), and its children are the title and value labels.
 * - Hiding acts on the owning button, never on its label: OOOo.render skips drawing and OOOo.processInput returns
 *   before click and tooltip handling when opacity is 0, which is how vanilla hides its own colony controls.
 *   setEnabled(false) is also asserted, though G.advanceImpl re-enables Free Port and Hazard Pay each frame; opacity
 *   is what holds, and only a rebuild resets it, which the next walk re-applies.
 * - Every panel here clearChildren()s and rebuilds on sizeChanged and after orders, with vanilla text. Title labels
 *   are never re-set otherwise, and a renamed title no longer matches, so walking every frame costs little and leaves
 *   no visible flash of vanilla text.
 * - The Chair portrait. The administrator panel (campaign.ui.marketinfo.u) builds the portrait as an o0O0 button,
 *   public u.getPortrait(), and enables it whenever the market is player-owned, which the ghost is. A click opens
 *   vanilla's AdminPickerDialog on the ghost, which can unseat a real colony's administrator and spend an AI core.
 *   So the portrait is disabled, the same state vanilla gives a foreign colony's portrait, and its face
 *   (coreui.voidsuper, public setDisabledAlphaStrength) is told to draw at full strength, exactly as vanilla does
 *   for foreign colonies, so the chair still looks like a person rather than a grayed control. Nothing but a rebuild
 *   re-enables it (u.advanceImpl only calls super), and every walk re-asserts it. A portrait that refuses the
 *   disabled state is hidden instead. If the lookup itself fails (another game version), the portrait stays live
 *   and ShadowColony.AdminGuard repairs anything the picker did when the screen closes.
 * - Hover tooltips. Vanilla stores each tile's tooltip with the public OOOo.setTooltip, so the tiles this walk already
 *   meets (the stability box, and the buttons owning the Access, Fleets, Defenses, Credits/month and Hazard rating
 *   titles) get council tooltips through the public TooltipMakerAPI.addTooltipTo; see CouncilTooltips.
 * - Money. Nothing on this screen is paid from the player's wallet, so vanilla's "Credits: n" (ui.d.createCreditsLabel)
 *   shows the network's fund instead, on the screen's bottom bar and in the facility picker. It is that label and not
 *   the counter that carries it: on the 830 wide list the counter (inBR 40) would have to grow left across the credits,
 *   and with Grand Colonies, which re-lays both, it would grow off the right edge. The wallet's place has the room, and
 *   its vanilla tooltip ("Credits available.") stays true.
 * - The facility picker (marketinfo.IndustryPickerDialog) hangs off the core UI, not off the trade panel, and has no
 *   market getter. It counts as the ghost's only while the ghost's trade panel is on screen, no other trade panel is,
 *   and every row it lists is a structure of the ghost.
 * - The Resources button (o0OO.getMarketInfo) flips between the colony and the cargo view. It is hidden only while the
 *   colony view shows, so nobody can be left in the cargo view without it. OOOo.processInput returns at opacity 0
 *   before the button sees any key, so its shortcut stops as well. Leaving the screen is the core UI's own Escape.
 * The obfuscated names (o0O0, o0OO) are specific to 0.98.5a. If a lookup fails it is logged once and the screen simply
 * keeps vanilla labels; nothing is thrown into the game.
 */
final class UndergroundLabels implements EveryFrameScript {
    private static final Logger LOG=Global.getLogger(UndergroundLabels.class);

    /** On-screen vanilla title (exact constant from the core jar, compared after trimming) to the underground's. */
    private static final Map<String,String> RENAME=new LinkedHashMap<>();
    static{
        RENAME.put("Stability","Cover");
        // The stat row reads "Access", "Fleets", "Defenses"; the longer forms exist only in tooltips.
        RENAME.put("Access","Recruits");
        RENAME.put("Fleets","Armed");
        RENAME.put("Defenses","Reserve");
        RENAME.put("Administrator","Cell Leader");
        RENAME.put("Colony size","World size");
        RENAME.put("Growth",Bars.LOYALTY);
        RENAME.put("Credits/month","Upkeep/month");
        RENAME.put("Hazard rating","Exposure");
        RENAME.put("Commodities","Hidden stores");
        RENAME.put("Colony conditions","Network conditions");
    }
    /** Vanilla text carrying a suffix ("   Add industry or structure..."): only the prefix is swapped, the rest kept. */
    private static final Map<String,String> RENAME_PREFIX=Map.of("Add industry or structure","Add facility");
    /**
     * The bottom bar's industry counter. ui.d.createMaxIndustriesLabel (javap, 0.98.5a) builds it as ONE label whose
     * text is "Industries: " + num + " / " + max (constants "Industries: " and " / ", from Misc.getNumIndustries and
     * Misc.getMaxIndustries) and then calls highlightLast on the "num / max" part; there are no separate value spans.
     * The ghost's facilities are structures (isIndustry() false) and the ghost has no industry limit, so vanilla reads
     * "Industries: 0 / 0". On the ghost only, the whole label becomes "Facilities: built / 5": distinct facilities at
     * level 1 or more (Underground.facilitiesBuilt) of Facility.BUILT, with the count highlighted as vanilla does.
     * "Facilities:" is matched too, so a count that changes without a rebuild is brought up to date. The text and the
     * match live in ShadowColony (facilitiesCounter, facilitiesText), which tests can load without the core UI classes.
     */
    static final String COUNTER_KEY="Industries";
    /** Controls with no underground meaning (exact constants; note the capital P in Free Port and Hazard Pay). */
    private static final Set<String> HIDE=Set.of("Free Port","Hazard Pay","Stabilize","Abandon","Use stockpiles during shortages");

    private static final MethodHandles.Lookup LOOKUP=MethodHandles.publicLookup();
    private static final int MAX_DEPTH=60, SEARCH_GRACE_FRAMES=120;
    /** Failure kinds already logged, so a broken lookup or a throwing component is reported once, not every frame. */
    private static final Set<String> WARNED=new HashSet<>();

    // Resolved once against the public declaring classes, never a component's runtime class (which may be a
    // non-public subclass that publicLookup cannot see).
    private static final MethodHandle APP_INSTANCE, CURRENT_STATE;
    private static final Class<?> PANEL_CLASS, BUTTON_CLASS, TRADE_PANEL_CLASS;
    private static final MethodHandle BUTTON_PANEL, TRADE_ENTITY;
    /** Administrator panel, its portrait getter, and the portrait face's full-strength switch (null if not found). */
    private static final Class<?> ADMIN_PANEL_CLASS, PORTRAIT_FACE_CLASS;
    private static final MethodHandle PORTRAIT, FACE_FULL_ALPHA;
    /** A framed dialog and the getter of the panel that holds its contents. */
    private static final Class<?> DIALOG_CLASS;
    /** One industry or structure card. */
    private static final Class<?> CARD_CLASS;
    private static final MethodHandle DIALOG_PANEL;
    /** The trade panel's view switch, whether the colony view shows, and what it returns to (null here). */
    private static final MethodHandle VIEW_SWITCH, COLONY_VIEW, OUTPOST_PARAMS;
    /** The facility picker, its table, and a row's structure and cells. Null when any of them is missing. */
    private static final Class<?> PICKER_CLASS, TABLE_CLASS, ROW_CLASS;
    private static final MethodHandle TABLE_ROWS, ROW_INDUSTRY, ROW_CELL;
    /** Takes vanilla's tooltip off a label. */
    private static final MethodHandle LABEL_TOOLTIP;
    static{
        MethodHandle app=null,state=null,buttonPanel=null,entity=null;
        Class<?> panel=null,button=null,trade=null;
        try{
            Class<?> driver=Class.forName("com.fs.state.AppDriver");
            app=LOOKUP.findStatic(driver,"getInstance",MethodType.methodType(driver));
            state=LOOKUP.findVirtual(driver,"getCurrentState",MethodType.methodType(Class.forName("com.fs.state.AppState")));
            panel=Class.forName("com.fs.starfarer.ui.interfacenew");
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){warnOnce("lookup:root","screen root (AppDriver.getCurrentState)",e);}
        try{
            button=Class.forName("com.fs.starfarer.ui.o0O0");
            buttonPanel=LOOKUP.findVirtual(button,"getButtonPanel",MethodType.methodType(Class.forName("com.fs.starfarer.ui.m$o")));
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){button=null;warnOnce("lookup:buttonPanel","button face panel (o0O0.getButtonPanel)",e);}
        try{
            trade=Class.forName("com.fs.starfarer.campaign.ui.o0OO");
            entity=LOOKUP.findVirtual(trade,"getEntity",MethodType.methodType(SectorEntityToken.class));
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){trade=null;warnOnce("lookup:tradePanel","trade panel scope (o0OO.getEntity)",e);}
        Class<?> admin=null,face=null;
        MethodHandle portrait=null,alpha=null;
        try{
            admin=Class.forName("com.fs.starfarer.campaign.ui.marketinfo.u");
            portrait=LOOKUP.findVirtual(admin,"getPortrait",MethodType.methodType(Class.forName("com.fs.starfarer.ui.o0O0")));
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){admin=null;warnOnce("lookup:portrait","chair portrait (marketinfo.u.getPortrait)",e);}
        try{
            face=Class.forName("com.fs.starfarer.coreui.voidsuper");
            alpha=LOOKUP.findVirtual(face,"setDisabledAlphaStrength",MethodType.methodType(void.class,float.class));
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){face=null;warnOnce("lookup:portraitFace","chair portrait face (voidsuper.setDisabledAlphaStrength); the disabled portrait draws dimmed",e);}
        Class<?> dialog=null;MethodHandle contents=null;
        try{
            dialog=Class.forName("com.fs.starfarer.ui.impl.class");
            contents=LOOKUP.findVirtual(dialog,"getInnerPanel",MethodType.methodType(Class.forName("com.fs.starfarer.ui.interfacenew")));
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){dialog=null;warnOnce("lookup:dialogPanel","dialog contents (ui.impl.class.getInnerPanel)",e);}
        DIALOG_CLASS=dialog;DIALOG_PANEL=contents;
        Class<?> card=null;
        try{card=Class.forName("com.fs.starfarer.campaign.ui.marketinfo.r");}
        catch(ReflectiveOperationException|LinkageError e){warnOnce("lookup:card","facility cards (marketinfo.r); no trains are shown",e);}
        CARD_CLASS=card;
        MethodHandle viewSwitch=null,colonyView=null,params=null;
        try{
            Class<?> panelClass=Class.forName("com.fs.starfarer.campaign.ui.o0OO");
            viewSwitch=LOOKUP.findVirtual(panelClass,"getMarketInfo",MethodType.methodType(Class.forName("com.fs.starfarer.ui.o0O0")));
            colonyView=LOOKUP.findVirtual(panelClass,"isShowingMarketInfo",MethodType.methodType(boolean.class));
            params=LOOKUP.findVirtual(panelClass,"getOutpostPanelParams",MethodType.methodType(Class.forName("com.fs.starfarer.campaign.command.OutpostListPanel$Oo")));
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){viewSwitch=null;warnOnce("lookup:viewSwitch","Resources button (o0OO.getMarketInfo)",e);}
        VIEW_SWITCH=viewSwitch;COLONY_VIEW=colonyView;OUTPOST_PARAMS=params;
        Class<?> picker=null,table=null,row=null;
        MethodHandle rows=null,industry=null,cell=null;
        try{
            table=Class.forName("com.fs.starfarer.campaign.ui.UITable");
            row=Class.forName("com.fs.starfarer.campaign.ui.marketinfo.OO0o");
            rows=LOOKUP.findVirtual(table,"getRows",MethodType.methodType(List.class));
            industry=LOOKUP.findVirtual(row,"getIndustry",MethodType.methodType(Industry.class));
            cell=LOOKUP.findVirtual(Class.forName("com.fs.starfarer.campaign.ui.new"),"getCol",MethodType.methodType(Class.forName("com.fs.starfarer.ui.interfacenew"),int.class));
            picker=Class.forName("com.fs.starfarer.campaign.ui.marketinfo.IndustryPickerDialog");
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){picker=null;warnOnce("lookup:picker","facility picker (IndustryPickerDialog)",e);}
        PICKER_CLASS=picker;TABLE_CLASS=table;ROW_CLASS=row;TABLE_ROWS=rows;ROW_INDUSTRY=industry;ROW_CELL=cell;
        MethodHandle tooltip=null;
        try{
            tooltip=LOOKUP.findVirtual(Class.forName("com.fs.starfarer.ui.d"),"setTooltip",
                MethodType.methodType(void.class,float.class,Class.forName("com.fs.starfarer.ui.publicsuper")));
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){warnOnce("lookup:labelTooltip","label tooltips (ui.d.setTooltip)",e);}
        LABEL_TOOLTIP=tooltip;
        ADMIN_PANEL_CLASS=admin;PORTRAIT=portrait;PORTRAIT_FACE_CLASS=face;FACE_FULL_ALPHA=alpha;
        APP_INSTANCE=app;CURRENT_STATE=state;PANEL_CLASS=panel;
        BUTTON_CLASS=button;BUTTON_PANEL=buttonPanel;
        TRADE_PANEL_CLASS=trade;TRADE_ENTITY=entity;
    }
    /** getScreenPanel resolved per state class (campaign, combat...), with failures cached so they are logged once. */
    private static final Map<Class<?>,Optional<MethodHandle>> SCREEN_PANEL=new HashMap<>();

    private boolean done, sawGhost, reported, chairLocked;
    private int frames;
    private final Set<String> renamed=new TreeSet<>(), hidden=new TreeSet<>();
    /** Council tooltips for the ghost market on screen; replaced if the walk ever finds a different ghost. */
    private CouncilTooltips tips;
    /** The ghost market whose trade panel this walk last found, for the facilities counter. */
    private MarketAPI ghost;
    private MethodHandle getCommodity,setSprite,sizeStockWidth,sizeStockHeight;
    private final Set<UIComponentAPI> stockPictures=Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<String> shownStocks=new TreeSet<>();
    private boolean stockLookupFailed;
    private final TrainPanel trains=new TrainPanel();
    /** Facility pickers met on this frame's walk, and whether a real market's trade panel was met as well. */
    private final List<UIComponentAPI> pickers=new ArrayList<>();
    private boolean foreign;
    /** The panels around the node being walked, innermost first. */
    private final Deque<UIPanelAPI> path=new ArrayDeque<>();
    /** The full fund text each label was last written for, which may be longer than what fitted on it. */
    private final Map<LabelAPI,String> funds=new IdentityHashMap<>();

    @Override public boolean isDone(){return done;}
    @Override public boolean runWhilePaused(){return true;}
    @Override public void advance(float amount){
        if(done)return;
        if(ShadowColony.open==null){done=true;trains.end(null);summarize();return;}
        if(APP_INSTANCE==null||PANEL_CLASS==null||TRADE_PANEL_CLASS==null)return; // logged once at class init; vanilla labels remain
        frames++;
        UIPanelAPI root=root();
        if(root==null)return;
        try{
            trains.begin();
            pickers.clear();path.clear();foreign=false;
            boolean found=find(root,0);
            if(found)trains.end(ShadowColony.books(ghost));
            if(found&&!foreign)for(UIComponentAPI p:pickers)picker(p);
            if(found){
                sawGhost=true;
            }else if(!sawGhost&&frames==SEARCH_GRACE_FRAMES){
                // Only when the ghost was never seen: after that, its absence just means another core tab is in front.
                warnOnce("scope:none","no trade panel showing the ghost market was found after "+SEARCH_GRACE_FRAMES+" frames; vanilla labels remain",null);
            }
        }catch(Throwable t){
            // The child-list walks sit outside the per-node guards; this script runs inside the campaign loop, so
            // nothing it hits may escape into the game.
            rethrowFatal(t);
            warnOnce("walk:"+t.getClass().getName(),"walking the screen tree",t);
        }
    }

    /** The current screen panel: AppDriver.getInstance().getCurrentState().getScreenPanel(). */
    /** The panel a panel-faced button draws, which a walk over children never reaches; null for anything else. */
    static UIPanelAPI face(UIComponentAPI node){
        if(BUTTON_PANEL==null||BUTTON_CLASS==null||!BUTTON_CLASS.isInstance(node))return null;
        try{return BUTTON_PANEL.invoke(node) instanceof UIPanelAPI p?p:null;}
        catch(Throwable t){rethrowFatal(t);warnOnce("face","reading a button's face",t);return null;}
    }
    /** What a framed dialog shows. It is not among the dialog's children, so a walk has to ask for it; null for anything else. */
    static UIPanelAPI contents(UIComponentAPI node){
        if(DIALOG_PANEL==null||DIALOG_CLASS==null||!DIALOG_CLASS.isInstance(node))return null;
        try{return DIALOG_PANEL.invoke(node) instanceof UIPanelAPI p?p:null;}
        catch(Throwable t){rethrowFatal(t);warnOnce("contents","reading a dialog's contents",t);return null;}
    }
    /** The rows of a table, which are not among its children either; empty for anything else. */
    static List<?> rows(UIComponentAPI node){
        if(TABLE_ROWS==null||TABLE_CLASS==null||!TABLE_CLASS.isInstance(node))return List.of();
        try{return (List<?>)TABLE_ROWS.invoke(node);}
        catch(Throwable t){rethrowFatal(t);warnOnce("rows","reading a table's rows",t);return List.of();}
    }
    static UIPanelAPI root(){
        try{
            Object state=CURRENT_STATE.invoke(APP_INSTANCE.invoke());
            if(state==null)return null;
            Optional<MethodHandle> h=SCREEN_PANEL.computeIfAbsent(state.getClass(),k->{
                try{return Optional.of(LOOKUP.findVirtual(k,"getScreenPanel",MethodType.methodType(PANEL_CLASS)));}
                catch(ReflectiveOperationException|RuntimeException|LinkageError e){warnOnce("lookup:screenPanel:"+k.getName(),"getScreenPanel on "+k.getName(),e);return Optional.empty();}
            });
            if(h.isEmpty())return null;
            Object panel=h.get().invoke(state);
            return panel instanceof UIPanelAPI p?p:null;
        }catch(Throwable t){
            rethrowFatal(t);
            warnOnce("root","reading the screen root",t);
            return null;
        }
    }

    /** Searches for the ghost's trade panel; returns true when one was found and relabelled. */
    private boolean find(UIComponentAPI node,int depth){
        if(node==null||depth>MAX_DEPTH)return false;
        if(DIALOG_CLASS!=null&&DIALOG_CLASS.isInstance(node))trains.cover();
        if(PICKER_CLASS!=null&&PICKER_CLASS.isInstance(node))pickers.add(node);
        if(TRADE_PANEL_CLASS.isInstance(node)){
            // Another trade panel (a real market) is skipped whole: nothing under it may change.
            MarketAPI ghost=ghostMarket(node);
            if(ghost==null){foreign=true;return false;}
            if(tips==null||tips.ghost()!=ghost)tips=new CouncilTooltips(ghost);
            this.ghost=ghost;
            closeCargoView(node);
            relabel(node,null,depth);
            return true;
        }
        boolean found=false;
        if(node instanceof UIPanelAPI p)for(UIComponentAPI c:p.getChildrenCopy2())found|=find(c,depth+1);
        return found;
    }
    /** The ghost market a trade panel shows, or null when it shows any other market. */
    private static MarketAPI ghostMarket(UIComponentAPI tradePanel){
        try{
            SectorEntityToken e=(SectorEntityToken)TRADE_ENTITY.invoke(tradePanel);
            if(e==null||e.getId()==null||!e.getId().startsWith(ShadowColony.PREFIX))return null;
            MarketAPI m=e.getMarket();
            return m!=null&&ShadowColony.books(m)!=null?m:null;
        }catch(Throwable t){
            rethrowFatal(t);
            warnOnce("scope:entity","reading the trade panel's entity",t);
            return null;
        }
    }

    /**
     * Applies renames and hides under the ghost's trade panel. owner is the nearest panel-faced button enclosing this
     * node, so a hidden checkbox's label hides its whole button.
     */
    private void relabel(UIComponentAPI node,ButtonAPI owner,int depth){
        if(node==null||depth>MAX_DEPTH)return;
        try{
            if(ADMIN_PANEL_CLASS!=null&&ADMIN_PANEL_CLASS.isInstance(node)){
                // Own guard: a failure here must not stop the panel's labels from being walked below.
                try{lockChair(node);}
                catch(Throwable t){rethrowFatal(t);warnOnce("chair:"+t.getClass().getName(),"locking the chair portrait",t);}
            }
            if(node instanceof LabelAPI l){
                String text=l.getText();
                if(text!=null)applyLabel(l,text,owner);
            }else if(node instanceof ButtonAPI b){
                String text=b.getText(); // null for panel-faced buttons
                if(text!=null)applyButton(b,text);
                if(BUTTON_CLASS!=null&&BUTTON_CLASS.isInstance(node)){
                    Object face=BUTTON_PANEL.invoke(node);
                    if(face instanceof UIPanelAPI fp){figures(fp);relabel(fp,b,depth+1);}
                }
                return; // buttons have no children of their own
            }else if(tips!=null){
                // The stability box is a panel carrying its own tooltip, not a button; its title is a child label.
                CouncilTooltips.Tile box=CouncilTooltips.statBox(node);
                if(box!=null)tips.attach(node,box);
            }
        }catch(Throwable t){
            rethrowFatal(t);
            warnOnce("node:"+node.getClass().getName()+":"+t.getClass().getName(),"relabelling "+shortName(node.getClass()),t);
            return;
        }
        if(node instanceof UIPanelAPI p){
            // RC10 CommodityPanel adds each stock row as a direct button. Identity follows the actual
            // commodity on its face, not row order (empty stocks are omitted).
            if(PICKER_CLASS!=null&&PICKER_CLASS.isInstance(node))pickers.add(node);
            boolean stores=tips!=null&&node.getClass().getName().equals("com.fs.starfarer.campaign.ui.marketinfo.CommodityPanel");
            path.push(p);
            for(UIComponentAPI c:p.getChildrenCopy2()){
                if(stores&&c instanceof ButtonAPI b)tips.attach(c,CouncilTooltips.Tile.STORES,stockRow(b));
                if(CARD_CLASS!=null&&CARD_CLASS.isInstance(c))trains.meet(c);
                relabel(c,owner,depth+1);
            }
            path.pop();
        }
    }

    /**
     * RC10's red gear is a source marker, separate from the count and the small cargo stacks. Its
     * marketinfo.i panel owns a ui.l image. setSprite(String,true) allocates a fresh sprite in that
     * image with the same sizing mode and no production tint. Never alter the shared commodity spec.
     * The panel can rebuild its children even while the same row is open, so key by image identity.
     */
    private int stockRow(ButtonAPI button){
        if(stockLookupFailed||BUTTON_PANEL==null)return -1;
        int row=-1;
        try{
            if(!(BUTTON_PANEL.invoke(button) instanceof UIPanelAPI face))return -1;
            if(getCommodity==null)getCommodity=LOOKUP.findVirtual(face.getClass(),"getCommodity",
                MethodType.methodType(Class.forName("com.fs.starfarer.campaign.econ.CommodityOnMarket")));
            if(!(getCommodity.invoke(face) instanceof CommodityOnMarketAPI c)||c.getMarket()!=ghost)return -1;
            for(int i=0;i<ShadowColony.STORES.length;i++){
                if(ShadowColony.STORES[i][1].equals(c.getId())){row=i;break;}
            }
            if(row<0)return -1;
            for(UIComponentAPI part:face.getChildrenCopy2())if(part instanceof LabelAPI count)fit(count);
            for(UIComponentAPI part:face.getChildrenCopy2()){
                if(!(part instanceof UIPanelAPI marker)||!part.getClass().getName().equals("com.fs.starfarer.campaign.ui.marketinfo.i"))continue;
                for(UIComponentAPI icon:marker.getChildrenCopy2()){
                    if(!icon.getClass().getName().equals("com.fs.starfarer.ui.l"))continue;
                    if(stockPictures.add(icon)){
                        if(setSprite==null)setSprite=LOOKUP.findVirtual(icon.getClass(),"setSprite",
                            MethodType.methodType(void.class,String.class,boolean.class));
                        setSprite.invoke(icon,c.getCommodity().getIconName(),true);
                        // setSprite retains the old component bounds. Fit the new sprite within the row.
                        if(sizeStockWidth==null){
                            sizeStockWidth=LOOKUP.findVirtual(icon.getClass(),"autoSizeToWidth",MethodType.methodType(void.class,float.class));
                            sizeStockHeight=LOOKUP.findVirtual(icon.getClass(),"autoSizeToHeight",MethodType.methodType(void.class,float.class));
                        }
                        sizeStockWidth.invoke(icon,20f);
                        if(icon.getPosition().getHeight()>20f)sizeStockHeight.invoke(icon,20f);
                        shownStocks.add(c.getId());
                    }
                    return row;
                }
            }
        }catch(Throwable t){
            rethrowFatal(t);
            stockLookupFailed=true;
            warnOnce("stocks","matching the hidden stores pictures",t);
        }
        return row;
    }

    /** Vanilla's stock count, "24×", in a box made for two digits. */
    private static final java.util.regex.Pattern STOCK=java.util.regex.Pattern.compile("([\\d,]+)\\s*[x×]");
    /** Three digits and more wrap onto a second line there, so they are written shorter; the tooltip has the figure. */
    private static void fit(LabelAPI count){
        if(count.getText()==null)return;
        var m=STOCK.matcher(count.getText().trim());
        if(!m.matches())return;
        String digits=m.group(1).replace(",","");
        if(digits.length()<3||digits.length()>9)return;
        float width=count.getPosition().getWidth();
        count.setText(WardView.compact(Integer.parseInt(digits)));
        // Same width again: only so that the second line's height goes.
        count.autoSizeToWidth(width);
    }

    /** A vanilla percentage: "14%", "+3%", "---" on a world at its largest size, or this walk's own figure once written. */
    private static final java.util.regex.Pattern FIGURE=java.util.regex.Pattern.compile("[+-]?[\\d,.]+%?|-{2,}");
    /**
     * Writes the council's number into the two tiles vanilla has no matching stat for: recruits a month under Access
     * (vanilla prints a percentage) and Loyalty under Growth. Runs before the titles are renamed and again on every
     * later frame, when they already read Recruits and Loyalty. If Growth has no figure to write on, its title stays
     * vanilla's: a tile that says Loyalty over the wrong number is worse than one that says Growth.
     */
    private void figures(UIPanelAPI face){
        LabelAPI title=null,figure=null;
        for(UIComponentAPI c:face.getChildrenCopy2())if(c instanceof LabelAPI l&&l.getText()!=null){
            String s=l.getText().trim();
            if(s.equals("Access")||s.equals("Growth")||s.equals("Recruits")||s.equals(Bars.LOYALTY))title=l;
            else if(FIGURE.matcher(s).matches())figure=l;
        }
        if(title==null)return;
        String name=title.getText().trim();
        boolean loyalty=name.equals("Growth")||name.equals(Bars.LOYALTY);
        Underground u=ShadowColony.books(ghost);
        if(figure==null||u==null){
            miss(name,"no figure on its tile");
            if(loyalty)unwritten=title;
            return;
        }
        String to=loyalty?Bars.loyaltyPct(Rebels.data().worlds.get(u.market)):String.format("%,d",u.intake);
        if(to.equals(figure.getText().trim()))return;
        figure.setText(to);
        float need=figure.computeTextWidth(to);
        if(need>figure.getPosition().getWidth())figure.autoSizeToWidth(need+2f);
    }
    /** The Growth title whose tile had no figure; it keeps vanilla's word. */
    private LabelAPI unwritten;

    private void applyLabel(LabelAPI l,String text,ButtonAPI owner){
        if(l==unwritten)return;
        String trimmed=text.trim();
        // A tile title (vanilla or already renamed) inside a panel-faced button: the tooltip lives on that button.
        // Checked before renaming so it holds on later frames too, when the title already reads the council's word.
        if(owner!=null&&tips!=null){
            CouncilTooltips.Tile tile=CouncilTooltips.Tile.of(trimmed);
            if(tile!=null)tips.attach(owner,tile);
        }
        if(ShadowColony.facilitiesCounter(trimmed)){
            counter(l,text);
            siteCover=hover((UIComponentAPI)l,siteCover,CouncilTooltips.Tile.SITES);
            return;
        }
        if(owner==null&&CouncilTooltips.Lines.money(trimmed)){
            fund(l,outer(),false);over=hover((UIComponentAPI)l,over,CouncilTooltips.Tile.FUND);return;
        }
        if(owner!=null&&(trimmed.equals("Hazard rating")||trimmed.equals("Exposure")||trimmed.startsWith("Exposure, "))){direction(l,trimmed);return;}
        if(HIDE.contains(trimmed)){
            if(owner!=null)hide(owner,trimmed);
            else{
                // Not seen in 0.98.5a (every hidden text sits on a button); blanking the label is the closest fallback.
                l.setOpacity(0f);
                miss(trimmed,"no owning button; only the label was hidden");
            }
            return;
        }
        String to=renamed(text);
        if(to==null)return;
        l.setText(to);
        if(!to.equals(l.getText())){miss(trimmed,"label did not accept new text");return;}
        // ui.d.setText keeps the box sized to the old text; grow it so a longer name (Loyalty, Hidden stores) is not cut.
        float need=l.computeTextWidth(to);
        if(need>l.getPosition().getWidth())l.autoSizeToWidth(need+2f);
        renamed.add(trimmed);
    }
    /** Rewrites the industry counter as the facilities counter; only rewrites when the text differs. */
    private void counter(LabelAPI l,String text){
        Underground u=ShadowColony.books(ghost);
        if(u==null){miss(COUNTER_KEY,"no council books for the ghost on screen");return;}
        String value=ShadowColony.facilitiesValue(u);
        String to=ShadowColony.facilitiesText(u);
        if(!to.equals(text.trim())){
            l.setText(to);
            if(!to.equals(l.getText())){miss(COUNTER_KEY,"label did not accept new text");return;}
            // Vanilla's highlightLast marked the old "0 / 0"; mark the new count instead, in the label's highlight color.
            l.setHighlight(value);
            float need=l.computeTextWidth(to);
            if(need>l.getPosition().getWidth())l.autoSizeToWidth(need+2f);
        }
        renamed.add(COUNTER_KEY);
    }
    /** The nearest panel around the node being walked that spans the bottom bar; null if there is none. */
    private UIPanelAPI outer(){
        for(UIPanelAPI p:path)if(p.getPosition().getWidth()>=BAR)return p;
        return null;
    }
    private static final float BAR=600f, GAP=10f;
    /**
     * Writes the network's fund where vanilla shows the player's wallet. Follows the books every frame, so an order or
     * a delivery shows at once. The label keeps its left edge, and the longest text that fits before the next control
     * on its row is used.
     */
    private void fund(LabelAPI l,UIPanelAPI around,boolean supplies){
        Underground u=ShadowColony.books(ghost);
        if(u==null){miss(WALLET_KEY,"no council books for the ghost on screen");return;}
        MarketAPI world=Global.getSector().getEconomy().getMarket(u.market);
        // The facility picker keeps the supplies figure; the bottom bar says how long the money lasts.
        List<String> texts=supplies?CouncilTooltips.Lines.fund(u.fundCredits(),u.fundSupplies(),true)
            :CouncilTooltips.Lines.fund(u.fundCredits(),CellVoice.runwayWords(u,world));
        // Vanilla's text means a fresh label; ours is only touched when the books have moved.
        if(texts.get(0).equals(funds.get(l))&&texts.contains(l.getText()))return;
        float room=around==null?0:room(l,around);
        String to=texts.get(texts.size()-1);
        for(String s:texts)if(l.computeTextWidth(s)+2f<=room){to=s;break;}
        write(l,to);
        if(!to.equals(l.getText())){miss(WALLET_KEY,"label did not accept new text");return;}
        Color figures=Misc.getHighlightColor();
        if(!supplies){
            boolean low=CellVoice.shortNow(u,world);
            // Vanilla's own color is left alone unless the line has to turn red, or has to turn back.
            if(low){l.setColor(Misc.getNegativeHighlightColor());figures=Misc.getNegativeHighlightColor();reddened.add(l);}
            else if(reddened.remove(l))l.setColor(Misc.getTextColor());
        }
        l.setHighlightColor(figures);
        l.setHighlight(CouncilTooltips.Lines.figures(to));
        funds.put(l,texts.get(0));
        renamed.add(WALLET_KEY);
    }
    static final String WALLET_KEY="Credits";
    private final Set<LabelAPI> reddened=Collections.newSetFromMap(new IdentityHashMap<>());
    /** A label cannot carry a tooltip of ours, so an empty panel lies over the line and carries it, hiding vanilla's. */
    private CustomPanelAPI hover(UIComponentAPI label,CustomPanelAPI over,CouncilTooltips.Tile tile){
        if(tips==null||path.isEmpty())return over;
        UIPanelAPI bar=path.peek();
        var at=label.getPosition();
        if(over==null||!bar.getChildrenCopy2().contains(over)){
            over=Global.getSettings().createCustom(at.getWidth(),at.getHeight(),null);
            bar.addComponent(over);
        }
        over.getPosition().setSize(at.getWidth(),at.getHeight());
        over.getPosition().aboveLeft(label,-at.getHeight());
        tips.attach(over,tile);
        return over;
    }
    /** The panels lying over the fund line and the facilities counter. */
    private CustomPanelAPI over, siteCover;
    /** The Exposure title says which way the figure under it is going, as long as its tile has room for that. */
    private void direction(LabelAPI l,String trimmed){
        Underground u=ShadowColony.books(ghost);
        if(u==null||path.isEmpty())return;
        MarketAPI world=Global.getSector().getEconomy().getMarket(u.market);
        String trend=CellVoice.trend(u.exposure,CellVoice.next(u,world));
        float room=path.peek().getPosition().getWidth();
        String to="Exposure";
        for(String s:new String[]{"Exposure, "+trend,"Exposure, "+trend.replace(" a month","")})
            if(l.computeTextWidth(s)+2f<=room){to=s;break;}
        if(to.equals(trimmed))return;
        write(l,to);
        renamed.add("Hazard rating");
    }

    /** The Cell Leader's one line, above the bar the Add facility button sits in, under the facility cards. */
    private void speak(ButtonAPI add){
        Underground u=ShadowColony.books(ghost);
        if(u==null||path.isEmpty())return;
        UIPanelAPI bar=path.peek();
        MarketAPI world=Global.getSector().getEconomy().getMarket(u.market);
        if(voice==null||!bar.getChildrenCopy2().contains(voice)){
            voice=Global.getSettings().createCustom(VOICE_WIDTH,VOICE_HEIGHT,null);
            var t=voice.createUIElement(VOICE_WIDTH,VOICE_HEIGHT,false);
            said=t.addPara("",Misc.getTextColor(),0f);
            voice.addUIElement(t).inTL(0,0);
            bar.addComponent(voice);
            voice.getPosition().aboveLeft(add,8f);
        }
        var chair=Chair.of(world);
        String text=(chair==null?"Cell Leader":chair.getNameString())+": \""+CellVoice.line(u,world)+"\"";
        if(!text.equals(said.getText()))said.setText(text);
    }
    private static final float VOICE_WIDTH=620f,VOICE_HEIGHT=36f;
    private CustomPanelAPI voice;
    private LabelAPI said;
    /** How wide a label may grow before it meets the next visible control on its row, or the edge of around. */
    private static float room(LabelAPI l,UIPanelAPI around){
        float x=l.getPosition().getX(),edge=around.getPosition().getX()+around.getPosition().getWidth();
        return Math.min(edge,next(l,around,edge,0))-GAP-x;
    }
    private static float next(LabelAPI l,UIPanelAPI p,float edge,int depth){
        var a=l.getPosition();
        for(UIComponentAPI c:p.getChildrenCopy2()){
            if(c==l)continue;
            if(c instanceof LabelAPI||c instanceof ButtonAPI){
                var b=c.getPosition();
                if(c.getOpacity()>0&&b.getX()>a.getX()&&Math.abs(b.getCenterY()-a.getCenterY())<(a.getHeight()+b.getHeight())/2)
                    edge=Math.min(edge,b.getX());
            }else if(depth<5&&c instanceof UIPanelAPI q)edge=next(l,q,edge,depth+1);
        }
        return edge;
    }
    /** New text in a box of its own width. The box goes first: ui.d wraps text to the box it has when it is set. */
    private static void write(LabelAPI l,String to){
        var p=l.getPosition();
        p.setSize(l.computeTextWidth(to)+2f,p.getHeight());
        l.setText(to);
    }

    /**
     * The facility picker opened from the ghost's screen: the network's money in place of the wallet, no industry
     * count (the ghost has none), and what each facility costs the network in place of the wallet's 0.
     */
    private void picker(UIComponentAPI dialog){
        try{
            Underground u=ShadowColony.books(ghost);
            UIPanelAPI inside=contents(dialog);
            if(u==null||u!=ShadowColony.open||inside==null)return;
            List<UIComponentAPI> parts=inside.getChildrenCopy2();
            List<Object> rows=new ArrayList<>();
            for(UIComponentAPI c:parts)if(TABLE_CLASS.isInstance(c))rows.addAll((List<?>)TABLE_ROWS.invoke(c));
            // All of them first: one row of another market means this is a real colony's dialog, and nothing is touched.
            for(Object r:rows){
                if(!ROW_CLASS.isInstance(r))return;
                Industry i=(Industry)ROW_INDUSTRY.invoke(r);
                if(i==null||i.getMarket()!=ghost)return;
            }
            LabelAPI wallet=null;
            for(UIComponentAPI c:parts)if(c instanceof LabelAPI l&&l.getText()!=null){
                String s=l.getText().trim();
                if(CouncilTooltips.Lines.money(s))wallet=l;
                else if(ShadowColony.facilitiesCounter(s)&&l.getOpacity()>0){
                    // Hidden before the fund is written, which needs its room. A label's tooltip outlives its opacity.
                    l.setOpacity(0f);
                    if(LABEL_TOOLTIP!=null)LABEL_TOOLTIP.invoke(l,0f,null);
                }
            }
            if(wallet!=null)fund(wallet,inside,true);
            for(Object r:rows)price(r,u);
        }catch(Throwable t){
            rethrowFatal(t);
            warnOnce("picker:"+t.getClass().getName(),"writing the facility picker",t);
        }
    }
    /** Columns of a picker row (OO0o.sizeChanged): name, type, build time, cost, base upkeep, upkeep. */
    private static final int COST=3, BASE_UPKEEP=4, UPKEEP=5;
    private void price(Object row,Underground u)throws Throwable{
        if(!(ROW_INDUSTRY.invoke(row) instanceof UndergroundFacility uf))return;
        Facility f=uf.facility();
        if(f==null||f.retired||uf.payroll())return;
        String credits=Misc.getDGSCredits(u.cost(f)), upkeep=Misc.getDGSCredits(f.upkeep);
        cell(row,COST,credits+", "+CouncilTooltips.Lines.supplies(u.goods(f)),credits);
        cell(row,BASE_UPKEEP,upkeep,upkeep);
        cell(row,UPKEEP,upkeep,upkeep);
    }
    /** Writes a cell that holds exactly one label: the long text if it fits the column, the short one otherwise. */
    private static void cell(Object row,int column,String full,String brief)throws Throwable{
        if(!(ROW_CELL.invoke(row,column) instanceof UIPanelAPI box))return;
        List<UIComponentAPI> in=box.getChildrenCopy2();
        if(in.size()!=1||!(in.get(0) instanceof LabelAPI l))return;
        String to=l.computeTextWidth(full)+6f<=box.getPosition().getWidth()?full:brief;
        if(!to.equals(l.getText()))write(l,to);
    }

    /** Hides the ghost's Resources button (see the class comment). Re-asserted, as the panel enables it every frame. */
    private void closeCargoView(UIComponentAPI tradePanel){
        if(VIEW_SWITCH==null)return;
        try{
            if(!(VIEW_SWITCH.invoke(tradePanel) instanceof ButtonAPI b))return;
            // With a list to return to, the same button is the way back.
            if((boolean)COLONY_VIEW.invoke(tradePanel)&&OUTPOST_PARAMS.invoke(tradePanel)==null)hide(b,VIEW_KEY);
            else if(b.getOpacity()<=0){b.setOpacity(1f);b.setEnabled(true);}
        }catch(Throwable t){
            rethrowFatal(t);
            warnOnce("viewSwitch","hiding the Resources button",t);
        }
    }
    static final String VIEW_KEY="Resources";

    private void applyButton(ButtonAPI b,String text){
        String trimmed=text.trim();
        if(trimmed.startsWith("Add industry or structure")||trimmed.startsWith("Add facility"))speak(b);
        if(HIDE.contains(trimmed)){hide(b,trimmed);return;}
        String to=renamed(text);
        if(to==null)return;
        b.setText(to);
        if(!to.equals(b.getText())){miss(trimmed,"button did not accept new text");return;}
        renamed.add(trimmed);
    }
    /**
     * Disables the Chair portrait of the ghost's administrator panel so vanilla's administrator picker cannot open on
     * the ghost. Re-asserted every walk because a rebuild makes a new, enabled portrait.
     */
    private void lockChair(UIComponentAPI adminPanel)throws Throwable{
        Object portrait=PORTRAIT.invoke(adminPanel);
        if(!(portrait instanceof ButtonAPI b)){miss("Chair portrait","administrator panel has no portrait button");return;}
        if(b.isEnabled())b.setEnabled(false);
        if(b.isEnabled()){
            // The portrait would not take the disabled state: hide it, as vanilla hides its own colony controls.
            b.setOpacity(0f);
            miss("Chair portrait","portrait did not accept the disabled state; hidden instead");
        }else if(FACE_FULL_ALPHA!=null&&BUTTON_PANEL!=null){
            Object face=BUTTON_PANEL.invoke(portrait);
            if(PORTRAIT_FACE_CLASS.isInstance(face))FACE_FULL_ALPHA.invoke(face,0f);
        }
        chairLocked=true;
    }
    /** Re-asserted every frame: rebuilt controls come back visible, and G re-enables its toggles each frame. */
    private void hide(ButtonAPI b,String text){
        b.setEnabled(false);
        b.setOpacity(0f);
        hidden.add(text);
    }

    /** The underground's text for a vanilla string, keeping surrounding whitespace and any suffix; null if none. */
    static String renamed(String text){
        if(text==null)return null;
        String trimmed=text.trim();
        if(trimmed.isEmpty())return null;
        String to=RENAME.get(trimmed);
        if(to!=null){
            int at=text.indexOf(trimmed);
            return text.substring(0,at)+to+text.substring(at+trimmed.length());
        }
        for(Map.Entry<String,String> e:RENAME_PREFIX.entrySet()){
            if(trimmed.startsWith(e.getKey())){
                int at=text.indexOf(e.getKey());
                return text.substring(0,at)+e.getValue()+text.substring(at+e.getKey().length());
            }
        }
        return null;
    }

    /** Obfuscated class names run to 290 characters; the head is enough to tell them apart in the log. */
    private static String shortName(Class<?> c){
        String n=c.getName().replace("com.fs.starfarer.","");
        return n.length()<=48?n:n.substring(0,40)+"~"+n.length();
    }

    private final Set<String> missed=new HashSet<>();
    private void miss(String text,String why){
        if(missed.add(text+why))LOG.info("Rebels: cannot relabel '"+text+"': "+why);
    }
    /** One line per screen visit: what took and which wanted texts never appeared. */
    private void summarize(){
        if(reported||!sawGhost)return;
        reported=true;
        Set<String> absent=new TreeSet<>(RENAME.keySet());
        absent.addAll(RENAME_PREFIX.keySet());
        absent.addAll(HIDE);
        absent.add(COUNTER_KEY);
        absent.add(WALLET_KEY);
        absent.add(VIEW_KEY);
        absent.removeAll(renamed);absent.removeAll(hidden);
        absent.removeIf(k->renamed.stream().anyMatch(r->r.startsWith(k)));
        Set<CouncilTooltips.Tile> noTip=EnumSet.allOf(CouncilTooltips.Tile.class);
        noTip.remove(CouncilTooltips.Tile.STORES); // No commodity buttons when stores are empty.
        if(tips!=null)noTip.removeAll(tips.replaced);
        LOG.info("Rebels: underground labels renamed "+renamed.size()+", hid "+hidden.size()
            +", chair portrait "+(chairLocked?"locked":ADMIN_PANEL_CLASS==null?"NOT locked (lookup failed)":"never seen")
            +(absent.isEmpty()?"":", never seen "+absent)
            +", council tooltips "+(CouncilTooltips.Tile.values().length-1-noTip.size())
            +", stores tooltip "+(tips!=null&&tips.replaced.contains(CouncilTooltips.Tile.STORES))
            +", stores pictures "+shownStocks
            +(noTip.isEmpty()?"":", vanilla tooltip kept on "+noTip));
    }

    private static void warnOnce(String kind,String what,Throwable t){
        if(!WARNED.add(kind))return;
        String msg="Rebels: underground labels: "+what+(t==null?"":" failed ("+t+")")+"; vanilla text remains there";
        if(t==null)LOG.warn(msg);else LOG.warn(msg,t);
    }
    private static void rethrowFatal(Throwable t){
        if(t instanceof VirtualMachineError e)throw e;
    }
}
