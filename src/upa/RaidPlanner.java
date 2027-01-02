package upa;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCustomUIPanelPlugin;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.GroundRaidTargetPickerDelegate;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.combat.MutableStat;
import com.fs.starfarer.api.impl.campaign.graid.BaseGroundRaidObjectivePluginImpl;
import com.fs.starfarer.api.impl.campaign.graid.GroundRaidObjectivePlugin;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.MarketCMD.RaidDangerLevel;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.UIComponentAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.api.util.Misc;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import static upa.Rebels.*;

/**
 * The raid a player orders from the cell leader: vanilla's own raid target picker, filled with the network's fighters
 * instead of the fleet's marines. Every figure it shows comes from Raids and RaidRules, the same ones that decide the
 * raid, so the screen cannot promise something else. Only the conversation holds the chosen plan; nothing is saved.
 */
public final class RaidPlanner {
    private RaidPlanner(){}
    /** Targets picked and waiting for the player's yes, with the network and month they were picked for. */
    private static List<Raids.Order> chosen;
    private static String chosenBy;
    private static int chosenTurn;

    /** True when the player's network here can be asked about raids at all. */
    public static boolean offered(MarketAPI m){return Raids.on()&&Board.contact(m)&&Underground.playerAt(m)!=null;}

    /** A loaded save must not keep the last campaign's plan alive. */
    static void forget(){chosen=null;}

    /** Opens the picker. Returns null when it opened, otherwise the reason no raid can be planned. */
    public static String open(InteractionDialogAPI dialog,MarketAPI m,Runnable picked,Runnable cancelled){
        chosen=null;
        if(!offered(m))return "There's no answer from the network.";
        Underground u=Underground.playerAt(m);Politics v=data().worlds.get(m.getId());int turn=Raids.current();
        // What the player can't change right now comes first: taking control only to be refused again wastes the trip.
        String refusal=Raids.refusal(m,v,u,turn);
        if(refusal!=null)return refusal;
        if(u.automatic)return "The network plans its own raids while it runs itself. To plan one yourself, choose "+WardView.ORDERS+" and take direct control first.";
        Raids.Plan plan=Raids.plan(m,v,u,turn);
        if(plan==null)return "We can't tell how many guards there are.";
        RaidRules.Force f=plan.force();
        TextPanelAPI text=dialog.getTextPanel();
        text.addPara("A third of our armed fighters would go: "+party(f)+". The rest stay to protect the network. "
            +"Raid effectiveness against the guards at one site is %s.",Misc.getHighlightColor(),percent(plan.effectiveness()));
        if(plan.teams()<=0)return "Below "+percent(RaidRules.FAILS)+" no team would get through. We need more fighters, Insurgents or heavy weapons.";
        List<GroundRaidObjectivePlugin> targets=targets(m,u);
        if(targets.isEmpty())return "There is nothing here worth raiding. Every industry is already down.";
        Picker picker=new Picker(m,u,turn,plan,text,picked,cancelled);
        dialog.showGroundRaidTargetPicker("Select raid objectives","Select",m,targets,picker);
        sector().addTransientScript(new Labels(picker));
        Personnel n=u.personnel;int trained=Math.max(1,n.insurgents+n.regulars());
        float each=f.marines()/(float)trained;
        var worth=RaidRules.Units.STOCK;
        TeamIcons.show(List.of(new TeamIcons.Kind(Commodities.CREW,f.militia()*worth.militia()),new TeamIcons.Kind("upa_insurgents",n.insurgents*each*n.insurgentWorth()),
            new TeamIcons.Kind(Commodities.MARINES,n.regulars()*each),new TeamIcons.Kind(Commodities.HAND_WEAPONS,f.weapons()*worth.weaponAttack())),plan.teams(),null);
        return null;
    }
    /** Launches what was picked. Everything is checked again, because only this moment counts. */
    public static String launch(MarketAPI m){
        List<Raids.Order> orders=chosen;String by=chosenBy;int when=chosenTurn;
        chosen=null;
        if(!offered(m)||orders==null)return "No raid was ordered.";
        Underground u=Underground.playerAt(m);Politics v=data().worlds.get(m.getId());int turn=Raids.current();
        String refusal=!u.key().equals(by)||turn!=when?"The plan is out of date.":Raids.refusal(m,v,u,turn);
        if(refusal!=null)return refusal;
        Raids.Plan plan=Raids.plan(m,v,u,turn);
        int sent=0;for(Raids.Order o:orders)sent+=o.teams();
        if(plan==null||sent>plan.teams())return "The garrison has changed since we made the plan. We have to start again.";
        try{String report=Raids.strike(m,v,u,turn,plan,orders);Wrath.add(m.getFactionId(),SpaceRules.WRATH_RAID);return report;}
        catch(RuntimeException ex){
            // Never out of a rule command: the conversation would be left without options.
            Global.getLogger(RaidPlanner.class).error("Rebels: ordered raid failed at "+m.getId(),ex);
            return "Something went wrong and the raid was broken off. Starsector's log has the details.";
        }
    }

    private static List<GroundRaidObjectivePlugin> targets(MarketAPI m,Underground u){
        List<GroundRaidObjectivePlugin> all=new ArrayList<>();
        Industry armoury=Raids.armoury(m);
        if(armoury!=null&&Raids.loot(m,Commodities.HAND_WEAPONS,1)+Raids.loot(m,Commodities.SUPPLIES,1)>0)all.add(new Target(m,armoury,true,Ledger.room(u)));
        for(Industry i:Sabotage.targets(m))all.add(new Target(m,i,false,0));
        return all;
    }
    /** "120 militia, 30 trained fighters and 8 heavy weapons", without the kinds that are not there. */
    static String party(RaidRules.Force f){
        List<String> parts=new ArrayList<>();
        if(f.militia()>0)parts.add(String.format("%,d militia",f.militia()));
        if(f.marines()>0)parts.add(String.format("%,d ",f.marines())+(f.marines()==1?"trained fighter":"trained fighters"));
        if(f.weapons()>0)parts.add(String.format("%,d ",f.weapons())+(f.weapons()==1?"heavy weapon":"heavy weapons"));
        return parts.isEmpty()?"nobody":Misc.getAndJoined(parts);
    }
    static String percent(float share){return (int)(share*100)+"%";}
    /** Vanilla's name for a share of losses: the danger level whose own figure it is nearest to. */
    static RaidDangerLevel level(float share){
        for(RaidDangerLevel l:RaidDangerLevel.values()){
            float edge=l==RaidDangerLevel.NONE?0:l.marineLossesMult+(l.next().marineLossesMult-l.marineLossesMult)*.5f;
            if(edge>=share)return l;
        }
        return RaidDangerLevel.EXTREME;
    }

    private static final class Picker implements GroundRaidTargetPickerDelegate {
        private final MarketAPI m; private final Underground u; private final int turn; private final Raids.Plan plan;
        private final TextPanelAPI text; private final Runnable picked, cancelled;
        /** True once the picker is closed. */
        boolean closed;
        /** What is selected right now, from the picker's last question about losses. */
        private List<GroundRaidObjectivePlugin> latest=List.of();
        Picker(MarketAPI m,Underground u,int turn,Raids.Plan plan,TextPanelAPI text,Runnable picked,Runnable cancelled){
            this.m=m;this.u=u;this.turn=turn;this.plan=plan;this.text=text;this.picked=picked;this.cancelled=cancelled;
        }
        private static List<Raids.Order> orders(List<GroundRaidObjectivePlugin> data){
            List<Raids.Order> all=new ArrayList<>();
            if(data!=null)for(GroundRaidObjectivePlugin o:data)
                if(o instanceof Target t&&t.getMarinesAssigned()>0)all.add(new Raids.Order(t.getSource(),t.steal,t.getMarinesAssigned()));
            return all;
        }
        private float share(List<GroundRaidObjectivePlugin> data){latest=data==null?List.of():data;return plan.losses(orders(data));}
        /** Replaces vanilla's casualties tooltip, which reads the marines in the player's fleet. */
        void explain(TooltipMakerAPI t){
            float share=plan.losses(orders(latest));int people=plan.force().people();
            t.addPara("Expected losses are %s of the %s fighters who go.",0,level(share).color,
                String.format("%,d",Math.round(share*people)),String.format("%,d",people));
            if(!orders(latest).isEmpty())t.addStatModGrid(400,50,10,10,getMarineLossesStat(latest));
            t.addPara("Losses never go above "+percent(RaidRules.MOST_LOST)+". Fighters lost on a raid don't come back.",10);
        }
        @Override public void pickedGroundRaidTargets(List<GroundRaidObjectivePlugin> data){
            closed=true;
            List<Raids.Order> orders=orders(data);
            if(orders.isEmpty()){cancelled.run();return;}
            chosen=orders;chosenBy=u.key();chosenTurn=turn;
            List<String> names=new ArrayList<>();
            for(GroundRaidObjectivePlugin o:data)if(o.getMarinesAssigned()>0)names.add(o.getName());
            float share=plan.losses(orders);
            text.addPara("The raiding party is ready. Expected losses are %s, about %s of %s.",level(share).color,
                level(share).lossesName.toLowerCase(),String.format("%,d",Math.round(share*plan.force().people())),
                String.format("%,d fighters",plan.force().people()));
            text.addPara((names.size()==1?"Objective: ":"Objectives: ")+Words.literal(Misc.getAndJoined(names))+".",Misc.getHighlightColor(),names.toArray(new String[0]));
            picked.run();
        }
        @Override public void cancelledGroundRaidTargetPicking(){closed=true;cancelled.run();}
        @Override public int getNumMarineTokens(){return plan.teams();}
        @Override public String getRaidEffectiveness(){return percent(plan.effectiveness());}
        @Override public String getProjectedMarineLosses(List<GroundRaidObjectivePlugin> data){return level(share(data)).lossesName;}
        @Override public Color getMarineLossesColor(List<GroundRaidObjectivePlugin> data){
            return orders(data).isEmpty()?Misc.getGrayColor():level(share(data)).color;
        }
        @Override public int getProjectedCreditsValue(List<GroundRaidObjectivePlugin> data){return 0;}
        @Override public int getCargoSpaceNeeded(List<GroundRaidObjectivePlugin> data){return 0;}
        @Override public int getFuelSpaceNeeded(List<GroundRaidObjectivePlugin> data){return 0;}
        @Override public float getAverageMarineLosses(List<GroundRaidObjectivePlugin> data){return share(data)*plan.force().people();}
        /** The picker's tooltip lists what goes into the figure; the product is Plan.losses before its ceiling. */
        @Override public MutableStat getMarineLossesStat(List<GroundRaidObjectivePlugin> data){
            List<Raids.Order> orders=orders(data);
            float risk=0;int sent=0;
            for(Raids.Order o:orders){risk+=Raids.danger(o.hit()).losses*o.teams();sent+=o.teams();}
            MutableStat stat=new MutableStat(1);
            float danger=sent==0?0:risk/sent, hazard=plan.site().hazard();
            stat.modifyMultAlways("danger",danger,"Danger level of objectives");
            if(sent==0)return stat;
            stat.modifyMult("hazard",hazard,"Colony hazard rating");
            float base=danger*hazard, own=RaidRules.losses(danger,hazard,plan.effectiveness(),0,0)/base;
            if(own<1)stat.modifyMultAlways("effectiveness",own,"High raid effectiveness");
            else if(own>1)stat.modifyMultAlways("effectiveness",own,"Low raid effectiveness");
            float held=Math.max(RaidRules.MOST_HELD,1-RaidRules.HELD_BACK*(plan.teams()-sent));
            if(held<1)stat.modifyMultAlways("held",held,"Forces held in reserve");
            stat.modifyMult("prepared",1+RaidRules.PREPARED*plan.prepared(),"Guards alerted by recent raids");
            return stat;
        }
        @Override public boolean isDisruptIndustryMode(){return true;}
        @Override public boolean isCustomOnlyMode(){return false;}
    }

    /** One row of the picker. It only describes the target; Raids.strike does the work. */
    private static final class Target extends BaseGroundRaidObjectivePluginImpl {
        final boolean steal; private final int room;
        /** room: supplies the network's depot can still take. */
        Target(MarketAPI m,Industry hit,boolean steal,int room){super(m,(steal?"upa_steal_":"upa_disrupt_")+hit.getId());this.steal=steal;this.room=room;setSource(hit);}
        @Override public String getName(){return steal?"Weapons and supplies from the "+source.getCurrentName():source.getCurrentName();}
        @Override public String getIconName(){return source.getCurrentImage();}
        @Override public RaidDangerLevel getDangerLevel(){return RaidDangerLevel.valueOf(Raids.danger(source).name());}
        @Override public float getQuantitySortValue(){return QUANTITY_SORT_TIER_4+source.getSpec().getOrder()+(steal?100000:1000);}
        @Override public float getQuantity(int teams){return 0;}
        @Override public int getValue(int teams){return 0;}
        @Override public int getProjectedCreditsValue(){return 0;}
        /** In this mode vanilla's column is "already disrupted for". Sabotage.targets offers only working industries. */
        @Override public String getQuantityString(int teams){return "";}
        @Override public int getDisruptionDaysSort(int teams){return steal?0:RaidRules.days(Raids.danger(source),Math.max(1,teams),source.getDisruptedDays());}
        @Override public String getDisruptionDaysString(int teams){return steal?"---":String.valueOf(getDisruptionDaysSort(teams));}
        @Override public boolean hasTooltip(){return true;}
        @Override public float getTooltipWidth(){return steal?400:source.getTooltipWidth();}
        @Override public void createTooltip(TooltipMakerAPI t,boolean expanded){
            if(!steal){source.createTooltip(Industry.IndustryTooltipMode.NORMAL,t,expanded);return;}
            int teams=Math.max(1,getMarinesAssigned()), supplies=Raids.loot(market,Commodities.SUPPLIES,teams);
            t.addPara("Break into the "+source.getCurrentName()+" and steal what it makes. The goods go to the network, not your fleet, and the industry isn't shut down.",0);
            t.addPara((teams==1?"One team takes ":teams+" teams take ")+"%s.",10,Misc.getHighlightColor(),
                Raids.haul(Raids.loot(market,Commodities.HAND_WEAPONS,teams),Math.min(room,supplies)));
            if(supplies>room)t.addPara("The hidden depot has no room for more supplies than that.",10);
        }
        @Override public int performRaid(CargoAPI loot,Random random,float lootMult,TextPanelAPI text){
            throw new UnsupportedOperationException("Rebels raids are booked by Raids.strike");
        }
    }

    /**
     * The picker's casualties button is written for the player's marines: its label says so, and its tooltip divides
     * by the marines in the fleet. While the picker is open this renames the label and puts our own tooltip on the
     * button, again after every rebuild. If the button is never found, vanilla's stays and the log says so once.
     */
    private static final class Labels implements EveryFrameScript {
        private static final String VANILLA="Projected marine casualties", OURS="Projected casualties";
        private final Picker picker; private int frames; private boolean done, found;
        Labels(Picker picker){this.picker=picker;}
        @Override public boolean isDone(){return done;}
        @Override public boolean runWhilePaused(){return true;}
        @Override public void advance(float amount){
            if(done)return;
            if(picker.closed||sector().getCampaignUI().getCurrentInteractionDialog()==null){done=true;return;}
            try{walk(UndergroundLabels.root(),null,0);}
            catch(RuntimeException ex){
                done=true;
                Global.getLogger(RaidPlanner.class).warn("Rebels: could not relabel the raid screen",ex);
                return;
            }
            if(!found&&++frames==120){
                done=true;
                Global.getLogger(RaidPlanner.class).warn("Rebels: the raid screen's casualties button was not found; its text stays vanilla's");
            }
        }
        private void walk(UIComponentAPI node,UIComponentAPI button,int depth){
            if(node==null||depth>60)return;
            if(node instanceof LabelAPI l&&l.getText()!=null&&l.getText().trim().equals(VANILLA)){
                l.setText(l.getText().replace(VANILLA,OURS));
                if(button!=null)Global.getSettings().createCustom(420,10,new BaseCustomUIPanelPlugin()).createUIElement(420,10,false)
                    .addTooltipTo(new Creator(picker),button,TooltipMakerAPI.TooltipLocation.ABOVE);
                found=true;
            }
            walk(UndergroundLabels.contents(node),null,depth+1);
            UIPanelAPI face=UndergroundLabels.face(node);
            if(face!=null)walk(face,node,depth+1);
            else if(node instanceof UIPanelAPI p)for(UIComponentAPI c:p.getChildrenCopy2())walk(c,button,depth+1);
        }
    }
    private record Creator(Picker picker) implements TooltipMakerAPI.TooltipCreator {
        @Override public boolean isTooltipExpandable(Object p){return false;}
        @Override public float getTooltipWidth(Object p){return 420;}
        @Override public void createTooltip(TooltipMakerAPI t,boolean expanded,Object p){picker.explain(t);}
    }
}
