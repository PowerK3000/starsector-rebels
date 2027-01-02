package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.*;
import com.fs.starfarer.api.campaign.listeners.*;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.combat.MutableStat;
import com.fs.starfarer.api.impl.PlayerFleetPersonnelTracker;
import com.fs.starfarer.api.impl.PlayerFleetPersonnelTracker.PersonnelRank;
import com.fs.starfarer.api.impl.campaign.econ.impl.PopulationAndInfrastructure;
import com.fs.starfarer.api.impl.campaign.econ.impl.MilitaryBase;
import com.fs.starfarer.api.impl.campaign.graid.GroundRaidObjectivePlugin;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.MarketCMD.RaidDangerLevel;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.MarketCMD.RaidType;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import java.util.*;
import static upa.Rebels.*;

/**
 * Gunmen: hired fighters sold in every port, half a marine each. They go on raids beside the marines, fight in
 * Nexerelin's ground battles as a unit of their own, and become Insurgents when a cell takes them in. They gain
 * experience the way marines do, on the base game's ranks, but never past Experienced.
 * The commodity and unit ids are in saves, so they are permanent.
 */
final class Gunmen {
    static final String ID="upa_gunmen", UNIT="upa_gunman";
    static final float WORTH=.5f, CEILING=.49f;
    /** Experience for each one left standing after a turn of a ground battle. */
    static final float TURN=.03f;
    private Gunmen(){}

    /**
     * The player's gunmen: those in the hold, and those last seen leaving it for storage or a battle, so that whoever
     * comes back is who left. xp is the sum over everyone, as the base game keeps it for marines.
     */
    static final class Band {
        float num,xp,away,awayXp;
        float level(){return num<=0?0:Math.min(CEILING,xp/num);}
        float awayLevel(){return away<=0?0:Math.min(CEILING,awayXp/away);}
        /** Brings the books up to what the hold holds now, given what was bought and sold since. */
        void settle(int now,int bought,int sold){
            float change=now-num;
            if(change<0){
                float gone=-change, share=gone/num, left=xp*share, kept=Math.max(0,gone-Math.max(0,sold-bought));
                xp-=left;away+=kept;awayXp+=left*kept/gone;
            }else if(change>0){
                float back=Math.min(away,Math.max(0,change-Math.max(0,bought-sold)));
                if(back>0){float with=awayXp*back/away;xp+=with;awayXp-=with;away-=back;}
            }
            num=now;
            if(num<=0)xp=0;
            if(away<.5f)away=awayXp=0;
        }
        void fall(int n){
            if(n<=0||num<=0)return;
            float left=Math.max(0,num-n);
            xp*=left/num;num=left;
        }
        void learn(float sum){xp=Math.min(num*CEILING,xp+Math.max(0,sum));}
        Band copy(){Band b=new Band();b.num=num;b.xp=xp;b.away=away;b.awayXp=awayXp;return b;}
    }
    private static Band band(){
        State s=data();
        if(s==null)return new Band();
        if(s.gunmen==null)s.gunmen=new Band();
        return s.gunmen;
    }
    static int carried(){return (int)Sanctuary.cargo().getCommodityQuantity(ID);}
    static float level(){return band().level();}
    static float fielded(){return band().awayLevel();}
    static void fought(int n){Band b=band();b.awayXp=Math.min(b.away*CEILING,b.awayXp+Math.min(n,b.away)*TURN);}
    static float effect(float level){return Math.round(level*PlayerFleetPersonnelTracker.MAX_EFFECTIVENESS_PERCENT);}
    static float spared(float level){return Math.round(level*PlayerFleetPersonnelTracker.MAX_LOSS_REDUCTION_PERCENT);}
    static float strength(int n,float level){return Math.max(0,n)*WORTH*(1+effect(level)*.01f);}
    static String rank(float level){return PersonnelRank.getRankForXP(level).name;}
    /** How many fall in a raid that costs the marines this share. swing is -1 to 1, a quarter either way. */
    static int fallen(int n,float share,float swing){
        return Math.max(0,Math.min(n,Math.round(n*Math.max(0,share)*(1+.25f*swing))));
    }

    // ---- The trade ----
    static int offered(int size,boolean pirate){return Math.max(1,size-(pirate?1:2));}
    static int wanted(int size){return Math.max(0,size-3);}
    static void stock(MarketAPI m){
        boolean changed=false;
        for(Industry i:m.getIndustries()){
            if(i instanceof PopulationAndInfrastructure ind)
                changed|=ArmsTrade.put(ind,ID,offered(m.getSize(),Factions.PIRATES.equals(m.getFactionId())),wanted(m.getSize()));
            else if(i instanceof MilitaryBase ind)changed|=ArmsTrade.put(ind,ID,0,ind.isFunctional()?wanted(m.getSize()):0);
        }
        if(changed)ArmsTrade.refresh(m,ID);
    }

    /** What the base game's marine tracker does, for this good. Transient: everything kept is in the Band. */
    static final class Keeper extends BaseCampaignEventListener implements EveryFrameScript, CommodityTooltipModifier,
            CommodityIconProvider, MarineLossesStatModifier, GroundRaidObjectivesListener {
        private int bought,sold;
        private float risk;
        Keeper(){super(false);}
        private Band now(){Band b=band().copy();b.settle(carried(),bought,sold);return b;}

        @Override public void advance(float dt){
            var fleet=sector().getPlayerFleet();
            if(fleet==null||data()==null)return;
            var ui=sector().getCampaignUI();
            var raids=fleet.getStats().getDynamic().getMod(Stats.PLANETARY_OPERATIONS_MOD);
            int n=ui.getCurrentInteractionDialog()==null?0:carried();
            // Only while something is being talked over: that is where raids are planned, and nothing else should see it.
            if(n>0)raids.modifyFlat(ID,strength(n,now().level()),"Gunmen on board");
            else raids.unmodifyFlat(ID);
            if(ui.isShowingDialog())return;
            Band b=band();
            if(b.num!=carried()||bought+sold>0)b.settle(carried(),bought,sold);
            bought=sold=0;
        }
        @Override public boolean runWhilePaused(){return true;}
        @Override public boolean isDone(){return false;}
        @Override public void reportPlayerMarketTransaction(PlayerMarketTransaction t){
            var sub=t.getSubmarket();
            // Storage isn't a sale: those are the same people, and they come back as they left.
            if(sub==null||sub.getPlugin()==null||!sub.getPlugin().isParticipatesInEconomy())return;
            bought+=(int)t.getQuantityBought(ID);sold+=(int)t.getQuantitySold(ID);
        }

        @Override public void modifyMarineLossesStatPreRaid(MarketAPI m,List<GroundRaidObjectivePlugin> objectives,MutableStat stat){
            risk=Math.min(.8f,Math.max(0,stat.getModifiedValue()));
        }
        /** Asked just before the raid screen opens, several times over. */
        @Override public void modifyRaidObjectives(MarketAPI m,SectorEntityToken e,List<GroundRaidObjectivePlugin> o,RaidType type,int tokens,int priority){
            int n=carried();
            if(priority==0&&n>0)TeamIcons.show(List.of(new TeamIcons.Kind(Commodities.MARINES,Sanctuary.cargo().getMarines()),new TeamIcons.Kind(now().level()<PersonnelRank.REGULAR.threshold?ID:"upa_insurgents",strength(n,now().level()))),tokens,this::warn);
        }
        /** The game's own plan counts marines alone: without this it promises no losses and then buries hundreds of Gunmen. */
        private void warn(TextPanelAPI text){
            int n=carried();
            if(text==null||n<=0)return;
            var danger=danger(risk*(1-spared(now().level())*.01f));
            text.addPara("You are sending %s Gunmen as well. Losses among them are projected to be %s.",Misc.getHighlightColor(),Misc.getWithDGS(n),danger.lossesName.toLowerCase())
                .setHighlightColors(Misc.getHighlightColor(),danger.color);
        }
        @Override public void reportRaidObjectivesAchieved(RaidResultData r,InteractionDialogAPI dialog,Map<String,MemoryAPI> memory){
            int n=carried();
            if(n<=0)return;
            Band b=band();
            b.settle(n,bought,sold);bought=sold=0;
            int dead=fallen(n,risk*(1-spared(b.level())*.01f),2*(float)Math.random()-1);
            if(dead>0){
                Sanctuary.cargo().removeCommodity(ID,dead);
                b.fall(dead);
                if(dialog!=null&&dialog.getTextPanel()!=null)AddRemoveCommodity.addCommodityLossText(ID,dead,dialog.getTextPanel());
            }
            b.learn((1-Math.max(0,Math.min(1,r.raidEffectiveness)))*n*PlayerFleetPersonnelTracker.XP_PER_RAID_MULT);
        }

        private static boolean ours(CargoStackAPI s){return s!=null&&ID.equals(s.getCommodityId())&&s.isInPlayerCargo();}
        @Override public void addSectionAfterPrice(TooltipMakerAPI t,float width,boolean expanded,CargoStackAPI stack){
            if(expanded||!ours(stack))return;
            float level=now().level();
            heading(t,rank(level)+" Gunmen");
            t.addPara(level<PersonnelRank.REGULAR.threshold
                ?"These gunmen are recent hires. Most have handled a weapon before, but few have taken part in a planetside operation."
                :"These gunmen have been on several of your operations and came back from all of them. They have started to look after their equipment, and even each other.",10);
            t.addPara("It takes two of them to do the work of one marine. A rebel cell will take them in and train them into Insurgents.",10);
            MutableStat effects=new MutableStat(1);
            effects.modifyPercentAlways("1",effect(level),"increased effectiveness of ground operations");
            effects.modifyPercentAlways("2",-spared(level),"reduction to casualties suffered during ground operations");
            t.addStatModGrid(width,50,10,10,effects,true,null);
        }
        @Override public int getHandlingPriority(Object params){
            return params instanceof PlayerFleetPersonnelTracker.CommodityIconProviderWrapper w&&picture(w.stack)!=null?GenericPluginManagerAPI.CORE_GENERAL:-1;
        }
        @Override public String getRankIconName(CargoStackAPI stack){
            return stack.isPickedUp()||!ours(stack)?null:Global.getSettings().getSpriteName("ui",PersonnelRank.getRankForXP(now().level()).iconKey);
        }
        @Override public String getIconName(CargoStackAPI stack){return picture(stack);}
    }
    /** The word and colour the game's raid screen uses for this share of losses. */
    static RaidDangerLevel danger(float share){
        for(RaidDangerLevel level:RaidDangerLevel.values()){
            float up=level==RaidDangerLevel.NONE?level.marineLossesMult:level.marineLossesMult+(level.next().marineLossesMult-level.marineLossesMult)*.5f;
            if(up>=share)return level;
        }
        return RaidDangerLevel.EXTREME;
    }
    /** The game draws crew and marines as one figure for every 50, up to six. It does so for no other good, so these are pictures. */
    static int figures(float n){return Math.max(1,Math.min(6,(int)(n/50)));}
    /** Gunmen who have seen enough to be Experienced wear the black suit the underground does. */
    static String suit(float level){return level<PersonnelRank.REGULAR.threshold?"gunmen":"insurgents";}
    private static String picture(CargoStackAPI s){
        if(s==null)return null;
        String who=ID.equals(s.getCommodityId())?suit(s.isInPlayerCargo()?band().level():0):"upa_insurgents".equals(s.getCommodityId())?"insurgents":null;
        return who==null?null:"graphics/upa/cargo/"+who+"_"+figures(s.getSize())+".png";
    }
    /** The heading the base game gives marines. */
    static void heading(TooltipMakerAPI t,String text){
        var h=t.addSectionHeading(text,Misc.getBasePlayerColor(),Misc.getDarkPlayerColor(),Alignment.MID,10);
        // Only stack tooltips set this width. Elsewhere it is 0, which stood the heading on end, one letter a line.
        if(t.getTextWidthOverride()>0)h.autoSizeToWidth(t.getTextWidthOverride());
        var p=h.getPosition();
        p.setSize(p.getWidth(),p.getHeight()+3);
    }
}
