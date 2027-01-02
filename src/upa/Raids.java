package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MarketConditionAPI;
import com.fs.starfarer.api.impl.campaign.econ.CommodityIconCounts;
import com.fs.starfarer.api.impl.campaign.econ.RecentUnrest;
import com.fs.starfarer.api.impl.campaign.econ.ShippingDisruption;
import com.fs.starfarer.api.impl.campaign.graid.CommodityGroundRaidObjectivePluginImpl;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Conditions;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import exerelin.campaign.intel.groundbattle.GBDataManager;
import exerelin.campaign.intel.groundbattle.GBUtils;
import exerelin.campaign.intel.groundbattle.GroundBattleIntel;
import exerelin.campaign.intel.groundbattle.GroundUnitDef;
import java.util.ArrayList;
import java.util.List;
import upa.RaidRules.Danger;
import upa.RaidRules.Force;
import static upa.Rebels.*;

/**
 * The game side of raids, both directions. Reads the garrison, the industries and the base-game
 * conditions that matter, hands them to RaidRules and RaidBooks, and applies what comes back. Everything here is
 * behind the "raids" switch in upa.json; with it off, Sabotage and Underground.sweep run as before.
 */
final class Raids {
    private Raids(){}
    static final String SWITCH="raids";
    /**
     * Pirate activity: as much cover as one level of Safe Houses, and quiet purchases as large as one
     * more Depot level would allow. Set by comparison with those levels; to be tuned.
     */
    static final int PIRATE_COVER=4;
    /** Exposure a month from a working Patrol HQ, Military Base and High Command: less than one Safe Houses level hides. */
    static final int PATROL=1, BASE=2, COMMAND=3;

    static boolean on(){return p!=null&&p.on(SWITCH);}

    /**
     * Prepares a network for the month: how the government can raid it, and what the world does for either side. The
     * garrison is read only if a raid happens, because Nexerelin builds a whole trial battle to estimate it.
     */
    static void arm(Underground u){
        u.government=null;u.sheltered=0;u.hunted=0;u.smuggled=0;
        if(!on())return;
        MarketAPI m=sector().getEconomy().getMarket(u.market);
        if(m==null)return;
        // Before the month's estimates: the government's raid, the rising and the rebels' raid all read the garrison.
        hold(m,data().worlds.get(m.getId()));
        u.government=()->Uprising.engaged(m)?null:site(m,data().worlds.get(m.getId()));
        if(m.hasCondition(Conditions.PIRATE_ACTIVITY))u.smuggled=Underground.PROCURE_PER_LEVEL*Underground.scale(m.getSize());
        int[] around=around(m);
        u.sheltered=around[0];u.hunted=around[1];
    }

    /** What the world itself does to Exposure each month: {cover from pirates, heat from the military}. */
    static int[] around(MarketAPI m){
        if(!on())return new int[]{0,0};
        int hunted=0;
        for(Industry i:m.getIndustries()){
            if(i==null||i.getSpec()==null||!i.isFunctional())continue;
            hunted=Math.max(hunted,i.getSpec().hasTag(Industries.TAG_COMMAND)?COMMAND
                :i.getSpec().hasTag(Industries.TAG_MILITARY)?BASE:i.getSpec().hasTag(Industries.TAG_PATROL)?PATROL:0);
        }
        return new int[]{m.hasCondition(Conditions.PIRATE_ACTIVITY)?PIRATE_COVER:0,hunted};
    }

    /** The part of the garrison that will fight its own people, and the ground, or null when Nexerelin cannot say, in which case nobody raids. */
    static RaidBooks.Site site(MarketAPI m,Politics v){
        FactionAPI side=Uprising.attacker(m,v);
        if(side==null)return null;
        try{
            float garrison=GBUtils.estimateTotalDefenderStrength(m,side,true);
            if(!Float.isFinite(garrison)||garrison<0)throw new IllegalStateException("garrison estimate "+garrison);
            return new RaidBooks.Site(garrison*Muster.loyal(v),m.getHazardValue(),units(m),added->wear(m,v,(float)added));
        }catch(RuntimeException ex){
            Global.getLogger(Raids.class).error("Rebels: could not estimate the garrison at "+m.getId()+"; no raid this month",ex);
            return null;
        }
    }
    /** Books new raid damage on the world's record and on Nexerelin's, which is the one its battles read. */
    private static void wear(MarketAPI m,Politics v,float added){
        int turn=data().turn;
        v.raidWear=RaidRules.worn(worn(v,turn),added);v.wornTurn=turn+1;
        GBUtils.setGarrisonDamageMemory(m,RaidRules.worn(GBUtils.getGarrisonDamageMemory(m),added));
        hold(m,v);
    }
    /** Raid damage this world's garrison still carries. */
    static float worn(Politics v,int turn){return v.wornTurn<=0?0:RaidRules.unhealed(v.raidWear,turn-(v.wornTurn-1));}
    /**
     * Keeps raid damage from healing faster than RaidRules.UNHEALED. A floor, never an addition, so it can run any
     * number of times; damage from battles that already stands higher is left alone.
     */
    private static void hold(MarketAPI m,Politics v){
        if(v==null||Uprising.engaged(m)||GroundBattleIntel.getOngoing(m)!=null)return;
        float left=worn(v,data().turn);
        // Under one percent is nothing anyone could notice, and lets the record go quiet.
        if(left>=.01f&&GBUtils.getGarrisonDamageMemory(m)<left)GBUtils.setGarrisonDamageMemory(m,left);
    }
    /** Strength of one local fighter on the scale of Nexerelin's garrison estimate. */
    static float militia(){
        GroundUnitDef rebel=GroundUnitDef.getUnitDef(GroundUnitDef.REBEL);
        if(rebel==null)throw new IllegalStateException("Nexerelin unit definitions are missing");
        return rebel.strength/Math.max(1,rebel.personnel==null?1:rebel.personnel.mult);
    }
    static RaidRules.Units units(MarketAPI m){
        GroundUnitDef rebel=GroundUnitDef.getUnitDef(GroundUnitDef.REBEL), marine=GroundUnitDef.getUnitDef(GroundUnitDef.MARINE),
            heavy=GroundUnitDef.getUnitDef(GroundUnitDef.HEAVY);
        if(rebel==null||marine==null||heavy==null)throw new IllegalStateException("Nexerelin unit definitions are missing");
        return RaidRules.Units.of(rebel.strength/Math.max(1,rebel.personnel==null?1:rebel.personnel.mult),rebel.damageTakenMult,
            marine.strength,marine.damageTakenMult,heavy.strength,heavy.damageTakenMult,heavy.offensiveStrMult,
            cramped(m)?heavy.crampedStrMult:1);
    }
    /** Nexerelin's own test: no planet, or a condition it tags as cramped (water worlds, tunnels). */
    private static boolean cramped(MarketAPI m){
        if(m.getPlanetEntity()==null)return true;
        for(MarketConditionAPI c:m.getConditions()){
            GBDataManager.ConditionDef def=GBDataManager.getConditionDef(c.getId());
            if(def!=null&&def.tags!=null&&def.tags.contains("cramped"))return true;
        }
        return false;
    }

    /** One target of a raid and the teams sent to it: steal its goods, or shut it down. */
    record Order(Industry hit,boolean steal,int teams){}
    /** A raid worked out but not yet launched: who goes, what they meet, and how many teams would get through. */
    record Plan(Force force,RaidBooks.Site site,float effectiveness,int teams,float prepared){
        /** Share of the party lost on these targets. Teams given no target are held back and lower it. */
        float losses(List<Order> orders){
            float risk=0;int sent=0;
            for(Order o:orders){risk+=danger(o.hit()).losses*o.teams();sent+=o.teams();}
            return sent<=0?0:RaidRules.losses(risk/sent,site.hazard(),effectiveness,teams-sent,prepared);
        }
    }
    /**
     * Why this network cannot raid this month, in words the cell leader can use, or null when it can. The same limits
     * hold for networks that run themselves: organized in peace, a month into a war, one raid a month, never in a
     * ground battle, during a settlement, or in a month the government raided it.
     */
    static String refusal(MarketAPI m,Politics v,Underground u,int turn){
        if(!on()||m==null||v==null||u==null||data().worlds.get(m.getId())!=v||!target(m))return "There is nothing to raid here.";
        if(u.frozen)return "This world has just changed hands and the network is still in hiding.";
        if(Underground.paused(u,v))return Underground.PAUSED;
        if(Uprising.engaged(m))return "Every fighter we can spare is already in the battle.";
        if(v.truce>0)return "There's still a settlement in place, and a raid would break it.";
        if(v.war?v.age<1:v.support<Politics.ORGANIZED)
            return v.war?"The war has only just begun. Give us until the end of the month.":tooLoyal(v.support);
        if(u.raidTurn==turn)return "The government raided us this month. We need time to regroup.";
        if(u.struck==turn+1)return "We have already raided this month. The guards are watching for us.";
        Force f=RaidBooks.force(u).party(RaidRules.SENT);
        if(f.people()<RaidRules.CREW)
            return "A third of our armed fighters go on a raid. That is "+f.people()+" now, and we need at least "+RaidRules.CREW+".";
        return null;
    }
    /** The refusal below Politics.ORGANIZED, with the number to reach. Loyalty is shown rounded, so a near miss must not read as met. */
    static String tooLoyal(float support){
        int limit=Bars.loyalty(Politics.ORGANIZED),now=Bars.loyalty(support);
        return "Not enough people here would hide us afterward. Too many are still loyal to the government. Loyalty must be "+limit
            +"% or less, and it is "+(now>limit?now+"%":"just over "+limit+"%")+" now.";
    }
    /** Null when the garrison cannot be read, in which case nobody raids. */
    static Plan plan(MarketAPI m,Politics v,Underground u,int turn){
        hold(m,v);
        RaidBooks.Site s=site(m,v);
        if(s==null)return null;
        Force f=RaidBooks.force(u).party(RaidRules.SENT);
        float e=RaidRules.effectiveness(f.strength(s.units(),true,u.level(Facility.TRAINING)),s.garrison()*RaidRules.SITE);
        return new Plan(f,s,e,RaidRules.teams(e),RaidRules.prepared(turn,v.raided,v.raidedBefore));
    }

    /**
     * The month a raid ordered now belongs to: the one that closes at the next month end, when data().turn moves on.
     * A month-end raid passes data().turn itself, so both count against the same month.
     */
    static int current(){return data().turn+1;}
    /** Nexerelin heals garrisons on every economy tick, ten times a month; raid damage has to be held as often. */
    static void tick(){
        if(!on()||data()==null)return;
        for(var e:data().worlds.entrySet()){
            if(e.getValue()==null||e.getValue().wornTurn<=0)continue;
            MarketAPI m=sector().getEconomy().getMarket(e.getKey());
            if(m!=null&&e.getValue().owner.equals(m.getFactionId()))hold(m,e.getValue());
        }
    }

    /** Month end: the network leading this world may raid one industry. A player who runs it directly orders its raids. */
    static void month(MarketAPI m,Politics v,int turn){
        if(!on()||m==null||v==null)return;
        Underground u=Underground.leading(m,v);
        if(u==null||!u.autonomous()||refusal(m,v,u,turn)!=null)return;
        try{
            Industry hit=RaidRules.steals(u.personnel.marines,u.kits)?armoury(m):null;
            boolean steal=hit!=null;
            if(!steal){
                List<Industry> targets=Sabotage.targets(m);
                if(targets.isEmpty())return;
                hit=targets.get(data().rng.nextInt(targets.size()));
            }
            Plan plan=plan(m,v,u,turn);
            // The network counts the guards first: only one with a fair chance goes.
            if(plan!=null&&plan.teams()>0&&plan.effectiveness()>=RaidRules.CAUTION)strike(m,v,u,turn,plan,List.of(new Order(hit,steal,plan.teams())));
        }catch(RuntimeException ex){
            // Contained like Underground.month: one bad world must not abort the month for the others.
            Global.getLogger(Raids.class).error("Rebels: raid failed at "+m.getId()+" turn "+turn,ex);
        }
    }
    /** Launches a raid and books everything it does. Returns what happened, for the player who ordered it. */
    static String strike(MarketAPI m,Politics v,Underground u,int turn,Plan plan,List<Order> orders){
        int sent=0;
        for(Order o:orders){
            if(o.hit()==null||o.teams()<=0)throw new IllegalArgumentException("Unusable raid order "+o);
            sent+=o.teams();
        }
        if(sent<=0||sent>plan.teams())throw new IllegalArgumentException(sent+" teams ordered of "+plan.teams());
        Force f=plan.force();float e=plan.effectiveness();
        int lost=RaidBooks.sortie(u,f,plan.losses(orders));
        if(lost<0)throw new IllegalStateException("Stores changed under the raid of "+u.key());
        u.struck=turn+1;
        v.raidedBefore=v.raided;v.raided=turn+1;
        plan.site().wear().accept(e*RaidRules.WEAR);
        int held=RaidRules.unrestHeld(v.raidUnrest,RecentUnrest.getPenalty(m)), unrest=RaidRules.unrestAdded(e,held);
        if(unrest>0)RecentUnrest.get(m).add(unrest,"Rebel raid");
        v.raidUnrest=held+unrest;

        StringBuilder text=new StringBuilder(), log=new StringBuilder();
        boolean stole=false,shut=false;
        for(Order o:orders){
            if(text.length()>0)text.append(' ');
            if(o.steal()){
                stole=true;
                int weapons=loot(m,Commodities.HAND_WEAPONS,o.teams());
                int supplies=Ledger.depositSupplies(u,Ledger.Source.LOOT,loot(m,Commodities.SUPPLIES,o.teams()),"Taken in a raid");
                Ledger.equip(u,Ledger.Source.LOOT,weapons,"Taken in a raid");
                if(weapons>0)shortage(m,Commodities.HAND_WEAPONS,o.teams());
                if(supplies>0)shortage(m,Commodities.SUPPLIES,o.teams());
                text.append("Raiders broke into the ").append(o.hit().getCurrentName()).append(" and carried off ").append(haul(weapons,supplies)).append('.');
            }else{
                shut=true;
                int days=RaidRules.days(danger(o.hit()),o.teams(),o.hit().getDisruptedDays());
                o.hit().setDisrupted(o.hit().getDisruptedDays()+days);
                text.append("Raiders shut down the ").append(o.hit().getCurrentName()).append(" for ").append(days).append(" days.");
            }
            log.append(' ').append(o.hit().getId()).append(o.steal()?" steal ":" disrupt ").append(o.teams());
        }
        // Wartime demand skips industries that are down, so it has to be laid out again.
        if(shut&&v.war)WarEconomy.refresh(m,v);
        if(lost>0)text.append(RaidBooks.fallen(lost));
        news(m,v,stole?"Armory raided":orders.size()==1?"Industry raided":"Industries raided",text.toString());
        Global.getLogger(Raids.class).info("Rebels raid "+m.getId()+log+" of "+plan.teams()+" teams effectiveness "+Math.round(e*100)
            +"% force "+f.militia()+"/"+f.marines()+"/"+f.weapons()+" garrison "+Math.round(plan.site().garrison())
            +" lost "+lost+" unrest "+unrest);
        return text.toString();
    }
    static String haul(int weapons,int supplies){
        String arms=weapons+(weapons==1?" heavy weapon":" heavy weapons");
        if(supplies<=0)return arms;
        return weapons<=0?supplies+" supplies":arms+" and "+supplies+" supplies";
    }
    /** A working heavy industry that makes weapons and can be raided, or null: without one there is nothing to steal. */
    static Industry armoury(MarketAPI m){
        for(Industry i:m.getIndustries())
            if(i!=null&&i.isFunctional()&&i.getSpec().hasTag(Industries.TAG_HEAVYINDUSTRY)&&!i.getSpec().hasTag(Industries.TAG_UNRAIDABLE)
                &&i.getSupply(Commodities.HAND_WEAPONS).getQuantity().getModifiedInt()>0)return i;
        return null;
    }
    static int loot(MarketAPI m,String id,int teams){
        var com=m.getCommodityData(id);
        CommodityIconCounts n=new CommodityIconCounts(com);
        return RaidRules.loot(com.getCommodity().getEconUnit(),n.available,n.extra,n.deficit,teams);
    }
    /**
     * What a raid takes is missing from the market for a while. Vanilla's own objective works out how much, so the
     * figure cannot drift from the game's; performRaid itself is not used because it would roll its own loot.
     * One source per world and good, so a new theft renews the shortage and never stacks on the last: monthly thefts
     * would otherwise starve the batteries that make up most of a garrison (Enigma I, 16,324 to 8,692 in four raids).
     */
    static void shortage(MarketAPI m,String id,int teams){
        var goods=new CommodityGroundRaidObjectivePluginImpl(m,id);
        goods.setMarinesAssigned(teams);
        int missing=goods.getDeficitCaused();
        if(missing>0)m.getCommodityData(id).getAvailableStat().addTemporaryModFlat(ShippingDisruption.ACCESS_LOSS_DURATION,
            "upa_raid_"+id,"Recent raid",-missing);
    }
    static Danger danger(Industry i){
        var level=i.getSpec().getDisruptDanger();
        // Mods may leave the column empty. High is the cautious reading: it never makes a raid free.
        if(level==null||level.marineLossesMult<=0)return Danger.HIGH;
        try{return Danger.valueOf(level.name());}
        catch(IllegalArgumentException ex){
            Global.getLogger(Raids.class).warn("Rebels: unknown danger "+level.name()+" on "+i.getId()+", read as High");
            return Danger.HIGH;
        }
    }

    /** Posts what the government did to this network, once. */
    static void report(MarketAPI m,Politics v,Underground u){
        RaidBooks.News n=u.dispatch;
        u.dispatch=null;
        if(n==null)return;
        news(m,v,n.head(),n.line());
        Global.getLogger(Raids.class).info("Rebels government raid "+u.key()+" - "+n.head()+" - "+n.line());
    }
    /** Every war makes the news. In peace only worlds where the player has people do, or raids would crowd out all else. */
    private static void news(MarketAPI m,Politics v,String head,String line){
        if(v.war||v.network||Underground.player(m)!=null)Dispatch.event(v,head,m.getName()+" - "+line);
    }
}
