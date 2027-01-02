package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCustomUIPanelPlugin;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipCreator;
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipLocation;
import com.fs.starfarer.api.ui.UIComponentAPI;
import com.fs.starfarer.api.util.Misc;
import java.awt.Color;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.*;
import org.apache.log4j.Logger;

import static upa.Rebels.*;

/**
 * Council tooltips for the stat tiles of the underground screen (ShadowColony), in place of the vanilla colony ones
 * ("Stability: %s", "Fleet size: %s", "Accessibility", "Ground defense strength", income, hazard).
 *
 * How vanilla attaches them (0.98.5a bytecode):
 * - The stat row (campaign.ui.o0oO..., built in sizeChanged) creates each tooltip once per rebuild and stores it with
 *   the public OOOo.setTooltip(float, ui.publicsuper): Stability on the campaign.ui.interfacesuper box
 *   (ui.impl.Objectsuper.o00000), Access/Fleets/Defenses on their o0O0 buttons (Objectsuper and MarketTooltipFactory).
 *   Credits/month and Hazard rating (campaign.ui.marketinfo.o0OO) use StandardTooltipV2Expandable.addTooltipLeft,
 *   which is also a plain setTooltip. Nothing re-sets them until the panel rebuilds.
 * - The public API reaches the same field: TooltipMakerAPI.addTooltipTo(TooltipCreator, UIComponentAPI,
 *   TooltipLocation) wraps the creator in StandardTooltipV2Expandable$18 and calls setTooltip on any component that
 *   is a ui.OOOo (every panel and button is). $18.createImpl only calls creator.createTooltip; it never touches the
 *   TooltipMakerAPI it was created from, so a detached host element is enough to call it.
 * So replacing is a public-API call per tile, re-checked every frame because a rebuild brings the vanilla tooltip back.
 * OOOo.getTooltip() (public) tells ours from vanilla's. If any lookup fails, the vanilla tooltip simply stays.
 */
final class CouncilTooltips {
    private static final Logger LOG=Global.getLogger(CouncilTooltips.class);
    private static final float WIDTH=420f;

    /** The council tiles, keyed by the vanilla title and the underground one (a tile is seen under both). */
    enum Tile {
        COVER("Stability","Cover",TooltipLocation.BELOW),
        RECRUITS("Access","Recruits",TooltipLocation.BELOW),
        SUPPORT("Growth",Bars.LOYALTY,TooltipLocation.BELOW),
        ARMED("Fleets","Armed",TooltipLocation.BELOW),
        RESERVE("Defenses","Reserve",TooltipLocation.BELOW),
        // Vanilla shows these two to the left (addTooltipLeft); kept, so they do not cover the stat row.
        EXPOSURE("Hazard rating","Exposure",TooltipLocation.LEFT),
        UPKEEP("Credits/month","Upkeep/month",TooltipLocation.LEFT),
        STORES("Commodities","Hidden stores",TooltipLocation.LEFT),
        // The fund in the bottom bar. No tile is titled this, so it is only ever attached by hand.
        FUND("Network fund line","Network fund line",TooltipLocation.ABOVE),
        SITES("Facility sites","Facility sites",TooltipLocation.ABOVE);
        final String vanilla, council;
        final TooltipLocation where;
        Tile(String vanilla,String council,TooltipLocation where){this.vanilla=vanilla;this.council=council;this.where=where;}
        static Tile of(String trimmed){
            if(trimmed==null)return null;
            // The Exposure title carries its direction.
            if(trimmed.startsWith("Exposure, "))return EXPOSURE;
            for(Tile t:values())if(t!=STORES&&(t.vanilla.equals(trimmed)||t.council.equals(trimmed)))return t;
            return null;
        }
    }

    private static final MethodHandles.Lookup LOOKUP=MethodHandles.publicLookup();
    /** Failure kinds already logged, so a broken lookup is reported once per session, not every frame. */
    private static final Set<String> WARNED=new HashSet<>();
    private static final Class<?> BASE, STAT_BOX;
    private static final MethodHandle GET_TOOLTIP, FORCE_REMOVE, NAME_LABEL;
    static{
        Class<?> base=null,box=null;
        MethodHandle get=null,remove=null,name=null;
        try{
            base=Class.forName("com.fs.starfarer.ui.OOOo");
            get=LOOKUP.findVirtual(base,"getTooltip",MethodType.methodType(Class.forName("com.fs.starfarer.ui.publicsuper")));
            remove=LOOKUP.findVirtual(base,"forceRemoveTooltip",MethodType.methodType(void.class));
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){base=null;warnOnce("lookup:base","component tooltip field (OOOo.getTooltip)",e);}
        try{
            box=Class.forName("com.fs.starfarer.campaign.ui.interfacesuper");
            name=LOOKUP.findVirtual(box,"getNameLabel",MethodType.methodType(Class.forName("com.fs.starfarer.ui.d")));
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){box=null;warnOnce("lookup:statBox","stability box (interfacesuper.getNameLabel)",e);}
        BASE=base;GET_TOOLTIP=get;FORCE_REMOVE=remove;
        STAT_BOX=box;NAME_LABEL=name;
    }

    private final MarketAPI ghost;
    private TooltipMakerAPI host;
    /** Tooltips this instance installed, by identity, so a tile already carrying ours is left alone. */
    private final Set<Object> ours=Collections.newSetFromMap(new IdentityHashMap<>());
    /** Components that did not take a replacement; not retried every frame. Dropped with the screen. */
    private final Set<Object> refused=Collections.newSetFromMap(new IdentityHashMap<>());
    final Set<Tile> replaced=EnumSet.noneOf(Tile.class);

    CouncilTooltips(MarketAPI ghost){this.ghost=ghost;}
    MarketAPI ghost(){return ghost;}

    /** The Cover tile when node is the stability box (its name label reads Stability or Cover); null otherwise. */
    static Tile statBox(UIComponentAPI node){
        if(STAT_BOX==null||!STAT_BOX.isInstance(node))return null;
        try{
            Object label=NAME_LABEL.invoke(node);
            if(!(label instanceof LabelAPI l)||l.getText()==null)return null;
            return Tile.of(l.getText().trim())==Tile.COVER?Tile.COVER:null;
        }catch(Throwable t){
            rethrowFatal(t);
            warnOnce("statBox","reading the stability box's name",t);
            return null;
        }
    }

    /** Puts the council tooltip for tile on target unless it already has it. Never throws into the game. */
    void attach(UIComponentAPI target,Tile tile){
        attach(target,tile,-1);
    }
    void attach(UIComponentAPI target,Tile tile,int stock){
        if(target==null||tile==null||BASE==null||!BASE.isInstance(target)||refused.contains(target))return;
        try{
            Object current=GET_TOOLTIP.invoke(target);
            if(current!=null&&ours.contains(current))return;
            TooltipMakerAPI h=host();
            if(h==null)return;
            // Drops a faded-out vanilla tooltip still parked on the screen root, so it cannot linger after the swap.
            FORCE_REMOVE.invoke(target);
            h.addTooltipTo(new Creator(tile,stock),target,tile.where);
            Object now=GET_TOOLTIP.invoke(target);
            if(now==null||now==current){
                // addTooltipTo returns silently when the component is not one it can carry a tooltip on.
                refused.add(target);
                warnOnce("refused:"+tile,"the "+tile.council+" tile ("+target.getClass().getName()+") did not take a tooltip",null);
                return;
            }
            ours.add(now);
            replaced.add(tile);
        }catch(Throwable t){
            rethrowFatal(t);
            refused.add(target);
            warnOnce("attach:"+tile+":"+t.getClass().getName(),"replacing the "+tile.council+" tooltip",t);
        }
    }

    /** A detached UI element, used only as the receiver of addTooltipTo (see the class comment). */
    private TooltipMakerAPI host(){
        if(host!=null)return host;
        try{
            host=Global.getSettings().createCustom(WIDTH,10f,new BaseCustomUIPanelPlugin()).createUIElement(WIDTH,10f,false);
        }catch(RuntimeException e){
            warnOnce("host","creating the tooltip host element",e);
        }
        return host;
    }

    /** Builds the tooltip at hover time, so it always shows the council's current books. */
    private final class Creator implements TooltipCreator {
        private final Tile tile;
        private final int stock;
        Creator(Tile tile,int stock){this.tile=tile;this.stock=stock;}
        @Override public boolean isTooltipExpandable(Object param){return false;}
        @Override public float getTooltipWidth(Object param){return WIDTH;}
        @Override public void createTooltip(TooltipMakerAPI t,boolean expanded,Object param){
            try{
                write(t,tile,stock);
            }catch(RuntimeException e){
                // A tooltip that throws would take the screen down with it; show a line instead and log once.
                warnOnce("write:"+tile,"writing the "+tile.council+" tooltip",e);
                t.addPara("The network's figures are not available right now.",0f);
            }
        }
    }

    /** The good's own description, then what this cell's Insurgents have become, the way marines are described. */
    private static void insurgents(TooltipMakerAPI t,Underground u,Color hl){
        t.addPara(com.fs.starfarer.api.Global.getSettings().getDescription("upa_insurgents",com.fs.starfarer.api.loading.Description.Type.RESOURCE).getText1(),10f);
        float drill=u.personnel.drill;
        var rank=com.fs.starfarer.api.impl.PlayerFleetPersonnelTracker.PersonnelRank.getRankForXP(drill);
        Gunmen.heading(t,rank.name+" Insurgents");
        t.addPara(switch(rank){
            case REGULAR->"These Insurgents are local volunteers with basic weapons training and little experience of combat.";
            case EXPERIENCED->"These Insurgents have taken part in several raids and can operate without close supervision.";
            case VETERAN->"These Insurgents are veterans of repeated fighting against the garrison, and are often put in charge of newer recruits.";
            case ELITE->"These Insurgents are among the most capable fighters in the movement, able to match professional soldiers on familiar ground.";
        },10f);
        t.addPara("Each one is worth %s of a marine. A Training Center raises that up to a point. After that it takes raids and battles.",6f,hl,
            Math.round(100*Personnel.worth(drill))+"%");
    }

    private void write(TooltipMakerAPI t,Tile tile,int stock){
        Underground u=ShadowColony.books(ghost);
        t.addTitle(tile==Tile.STORES&&stock>=0&&u!=null
            ? ShadowColony.STORES[stock][0]+" in storage  "+String.format("%,d",ShadowColony.storeCount(u,stock))
            : tile.council);
        if(u==null){t.addPara("No contact with the network.",10f);return;}
        Color hl=Misc.getHighlightColor(), bad=Misc.getNegativeHighlightColor(), gray=Misc.getGrayColor();
        Personnel n=u.personnel;
        Politics v=data().worlds.get(realMarketId());
        int size=ghost.getSize(), keep=WardView.keep(u,v,size), willing=WardView.willing(v,size);
        switch(tile){
            case SITES->t.addPara(WardView.sitesLine(u),10f);
            case STORES->{
                // One row, one thing. A row is only listed while it holds something, so no line has to say zero.
                switch(stock){
                    case 0->{
                        t.addPara("Volunteers raised on this world, waiting in reserve.",10f);
                        if(n.committed>0)t.addPara("%s more fighters are in the field. Survivors come back to the reserve when the fighting ends.",6f,hl,
                            String.format("%,d",n.committed));
                    }
                    case 1->t.addPara("Handed over by your fleet, and here for good. In an uprising one marine is worth about 3 militia. It takes two to crew a heavy weapon.",10f);
                    case 4->insurgents(t,u,hl);
                    case 6->{
                        t.addPara("Handed over and still training. Each one fights like %s of a marine.",10f,hl,Math.round(100*Gunmen.WORTH)+"%");
                        t.addPara(u.level(Facility.TRAINING)>0?"They are Insurgents after a month at the Training Center.":"They are Insurgents after two months. A Training Center makes it one.",6f);
                    }
                    case 5->{
                        t.addPara("Each crate turns %s recruits into Insurgents, a few more every month, with or without a Training Center.",10f,hl,
                            String.valueOf(RaidBooks.ARMED_PER_CRATE));
                        t.addPara("At most %s of the reserve can be armed this way. The Training Center raises that.",6f,hl,
                            Math.round(100*RaidBooks.RIFLED*(1+u.level(Facility.TRAINING)))+"%");
                        t.addPara(CellVoice.trained(n.marines,CellVoice.armsLimit(u)),6f);
                    }
                    case 2->{
                        t.addPara("Each one needs two marines to crew it. Without a crew it stays in the store.",10f);
                        t.addPara("These belong to the network. Heavy armaments you hand over become its heavy weapons. Hand over more through the Cell Leader in the comm directory.",6f);
                    }
                    case 3->{
                        t.addPara("There is room for %s. Supplies build facilities and arm fighters when they march, %s fighters to each one.",10f,hl,
                            String.valueOf(u.storage()),String.valueOf(u.armedPerSupply()));
                        t.addPara("These belong to the network. Hand over more through the Cell Leader in the comm directory.",6f);
                    }
                    default->t.addPara("What the network keeps hidden on this world.",10f);
                }
            }
            case COVER->{
                int cover=clamp(u.cover(),0,10);
                t.addPara("Cover %s of 10.",10f,hl,String.valueOf(cover));
                t.addPara("How well hidden the network is. Cover lowers Exposure each month, while war and government repression raise it.",6f);
                t.addPara("Safe Houses level %s of %s. Each level raises cover, softens raids and may give warning of one.",6f,hl,
                    String.valueOf(u.level(Facility.SAFE_HOUSES)),String.valueOf(Facility.SAFE_HOUSES.max));
            }
            case RECRUITS->{
                t.addPara("%s joined last month.",10f,hl,String.valueOf(u.intake));
                quiet(t,hl);
                t.addPara(WardView.reserveLine(u.enlisted(),willing,keep),6f);
                t.addPara("Each month %s of the open places are filled. The Rallying Point raises that, and a port brings in half again as many, or 80%% more as a Ghost Port.",6f,hl,Math.round(100*u.intakeRate())+"%");
                t.addPara("Fewer join when the fund cannot carry their pay. Nobody joins in a month with a raid or an unpaid bill.",6f);
            }
            case SUPPORT->{
                t.addPara(Bars.LOYALTY+" %s.",10f,hl,Bars.loyaltyPct(v));
                t.addPara(Bars.LOYALTY_HELP,6f);
                if(v==null)t.addPara("There's nothing on record for this world yet.",gray,6f);
                else t.addPara("About %s of its people would fight. Every network on this world recruits from the same people.",6f,hl,
                    String.format("%,d",willing));
            }
            case ARMED->{
                RaidRules.Force f=u.armed();
                int ready=f.people(), unarmed=Math.max(0,n.reserve-ready), more=u.mobilization(unarmed);
                t.addPara("%s of %s fighters in reserve could march today (%s).",10f,hl,
                    String.valueOf(ready),String.valueOf(n.reserve),n.reserve<=0?"0%":Math.round(100f*ready/n.reserve)+"%");
                quiet(t,hl);
                t.addPara("%s militia, %s trained fighters and %s crewed heavy weapons. In an uprising one marine is worth about 3 militia, and one crewed weapon about 19.",6f,hl,
                    String.valueOf(f.militia()),String.valueOf(f.marines()),String.valueOf(f.weapons()));
                if(unarmed>0)t.addPara("%s more supplies would arm the other %s.",6f,bad,String.valueOf(more),String.valueOf(unarmed));
                if(n.committed>0)t.addPara("%s more are already in the field.",6f,hl,String.valueOf(n.committed));
            }
            case RESERVE->{
                t.addPara("Reserve %s.",10f,hl,String.valueOf(n.reserve));
                quiet(t,hl);
                t.addPara(WardView.reserveLine(u.enlisted(),willing,keep,u.intake),6f);
                t.addPara("Reserve fighters are sworn in and paid but not yet committed to a fight. "+Bars.LOYALTY_ROLE,6f);
                if(n.committed>0)t.addPara("%s in the field.",6f,hl,String.valueOf(n.committed));
                if(n.losses>0)t.addPara("%s lost so far.",6f,hl,String.valueOf(n.losses));
                t.addPara(WardView.fighterCostLine(),6f);
            }
            case EXPOSURE->{
                int e=clamp(u.exposure,0,100);
                t.addPara("Exposure %s. "+WardView.exposure(e),10f,e>=WardView.VISIBLE_EXPOSURE?bad:hl,e+"%");
                t.addPara(CellVoice.trend(u.exposure,CellVoice.next(u,realMarket())).equals("holding")?"It is holding where it is."
                    :"Next month it goes "+(CellVoice.next(u,realMarket())>u.exposure?"up":"down")+" by "+Math.abs(CellVoice.next(u,realMarket())-u.exposure)+".",6f);
                t.addPara(CellVoice.chanceHelp(u,realMarket()),6f);
                t.addPara("How much the security services know about the network. The higher it is, the more likely an audit, sweep or raid. Cover brings it down each month.",6f);
                t.addPara("From %s the network counts as under surveillance. It can still be raided below that.",6f,hl,WardView.VISIBLE_EXPOSURE+"%");
            }
            case UPKEEP->{
                // The one monthly bill: the box itself sums the facilities and the hidden payroll row, and
                // these three lines say what it is made of, what pays it and what households give.
                int bill=u.upkeep();
                para(t,WardView.billLine(bill,u.enlisted(),u.facilityUpkeep()),10f,hl,
                    String.format("%,d",bill),String.format("%,d",u.enlisted()),String.format("%,d",u.facilityUpkeep()));
                para(t,WardView.fundLine(u.credits,u.net),6f,u.credits<bill?bad:hl,
                    String.format("%,d",u.credits),String.format("%+,d",u.net));
                int give=households(v,size);
                para(t,WardView.householdLine(give),6f,hl,String.format("%,d",give));
                t.addPara(CellVoice.moneyHelp(u,realMarket()),6f);
            }
            case FUND->t.addPara(CellVoice.moneyHelp(u,realMarket()),0f);
        }
    }

    private MarketAPI realMarket(){return sector().getEconomy().getMarket(realMarketId());}

    /** Why nobody is joining yet: without this, hundreds of willing people beside 0 recruits reads as a fault. */
    private static void quiet(TooltipMakerAPI t,Color hl){
        int left=WardView.hold();
        String line=Lines.quiet(left,grace());
        if(line!=null)para(t,line,6f,hl,WardView.months(left));
    }
    /** Wording and text matching without the UI, so tests can read it. */
    static final class Lines{
        private Lines(){}
        /** The opening months, when networks neither recruit nor build; null once they are over. */
        static String quiet(int left,int grace){
            return left<=0?null:"Networks lie low at first. They don't recruit or build for the first "+WardView.months(grace)+", with "+WardView.months(left)+" left.";
        }
        static String supplies(int n){return n==1?"1 supply":String.format("%,d supplies",n);}
        /** The fund, longest wording first, for labels of different room. */
        static List<String> fund(int credits,String lasts){
            String c=String.format("%,d",Math.max(0,credits));
            return lasts==null?fund(credits,0,false):List.of("Network fund: "+c+", "+lasts,"Fund: "+c+", "+lasts,"Fund: "+c);
        }
        static List<String> fund(int credits,int supplies,boolean stores){
            String c=String.format("%,d",Math.max(0,credits)), s=supplies(Math.max(0,supplies));
            return stores?List.of("Network fund: "+c+" credits, "+s,"Fund: "+c+" credits, "+s,"Fund: "+c+", "+s)
                :List.of("Network fund: "+c,"Fund: "+c);
        }
        private static final java.util.regex.Pattern MONEY=java.util.regex.Pattern.compile("(?:Credits|Network fund|Fund): -?\\d.*");
        /** Vanilla's wallet label, or the same label already carrying the fund. */
        static boolean money(String trimmed){return trimmed!=null&&MONEY.matcher(trimmed).matches();}
        /** The numbers in a fund text, in order, for highlighting. */
        static String[] figures(String text){
            return java.util.regex.Pattern.compile("\\d+(?:[.,\\p{Zs}]\\d{3})*").matcher(text).results().map(java.util.regex.MatchResult::group).toArray(String[]::new);
        }
    }
    /** A plain line with its figures highlighted; the text is built by WardView so the wording is pinned in WardTrial. */
    private static void para(TooltipMakerAPI t,String text,float pad,Color hl,String... figures){
        LabelAPI l=t.addPara(text,pad);
        l.setHighlightColor(hl);
        l.setHighlight(figures);
    }
    /**
     * What households on this world would give this council this month, before the shared pool and a raid: the
     * subscription at the real world's stability (the ghost's stability box carries cover). In a war Underground
     * collects as if stability were WAR_STABILITY.
     */
    private int households(Politics v,int size){
        if(v==null)return 0;
        MarketAPI real=sector().getEconomy().getMarket(realMarketId());
        if(real==null)return 0;
        return Underground.subscription(Politics.fin(v.support),size,real.getStabilityValue(),v.war,false);
    }
    /** The real world's market id: ShadowColony names the ghost PREFIX + that id. */
    private String realMarketId(){
        String id=ghost.getId();
        return id!=null&&id.startsWith(ShadowColony.PREFIX)?id.substring(ShadowColony.PREFIX.length()):id;
    }
    private static int clamp(int v,int lo,int hi){return Math.max(lo,Math.min(hi,v));}

    private static void warnOnce(String kind,String what,Throwable t){
        if(!WARNED.add(kind))return;
        String msg="Rebels: council tooltips: "+what+(t==null?"":" failed ("+t+")")+"; the vanilla tooltip remains there";
        if(t==null)LOG.warn(msg);else LOG.warn(msg,t);
    }
    private static void rethrowFatal(Throwable t){
        if(t instanceof VirtualMachineError e)throw e;
    }
}
