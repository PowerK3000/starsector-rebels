package upa;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.EconomyTickListener;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Conditions;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Submarkets;
import com.fs.starfarer.api.util.Misc;
import exerelin.campaign.SectorManager;
import exerelin.utilities.NexUtilsMarket;
import java.util.*;
import static upa.Rebels.*;

/**
 * The game side of {@link HomeRules}: watches the player's colonies, carries out the player's answers and, at the end of a
 * long lost war, lets the colony go. It runs beside the mod's other wars and never makes a player world an ordinary
 * target, so nothing written for somebody else's war reaches a colony of the player's.
 */
public final class HomeUnrest implements EveryFrameScript,EconomyTickListener {
    static final String KEY="rebels.home";
    private static final String[] GOODS={Commodities.SUPPLIES,Commodities.FOOD,Commodities.DOMESTIC_GOODS,Commodities.FUEL};
    private transient float days;

    static void install(){
        HomeUnrest watch=new HomeUnrest();
        sector().getListenerManager().addListener(watch,true);
        sector().addTransientScript(watch);
        sweep();
    }

    @SuppressWarnings("unchecked")
    static Map<String,HomeRules.Colony> records(){
        Map<String,HomeRules.Colony> all=(Map<String,HomeRules.Colony>)sector().getPersistentData().get(KEY);
        if(all==null){all=new LinkedHashMap<>();sector().getPersistentData().put(KEY,all);}
        return all;
    }
    static HomeRules.Colony record(MarketAPI m){return m==null?null:records().get(m.getId());}
    static boolean on(){return p!=null&&p.on("movement")&&p.on("ownColonies")&&data()!=null;}

    /** A colony of the player's own that unrest may grow on. The story setting protects these as it does any other. */
    static boolean watched(MarketAPI m){
        return m!=null&&m.isInEconomy()&&!m.isHidden()&&m.getSize()>=3&&m.getPrimaryEntity()!=null&&m.getStarSystem()!=null
            &&m.isPlayerOwned()&&m.getFaction().isPlayerFaction()&&!m.hasCondition(Conditions.DECIVILIZED)
            &&!ShadowColony.isGhost(m)&&!Sanctuary.ID.equals(m.getId())
            &&!protectedSystem(m.getStarSystem())&&!Misc.isStoryCritical(m);
    }

    static HomeRules.Causes causes(MarketAPI m,HomeRules.Colony r){
        int shortages=0;
        for(String id:GOODS){
            var c=m.getCommodityData(id);
            if(c!=null&&c.getDeficitQuantity()>0)shortages++;
        }
        String first=NexUtilsMarket.getOriginalOwner(m);
        boolean conquered=first!=null&&!Factions.PLAYER.equals(first)&&!Factions.NEUTRAL.equals(first)&&!Factions.INDEPENDENT.equals(first);
        // From the unclamped figure: adding the penalty back to a stability already at 0 would flatter the colony.
        float stability=m.getStability().getModifiedValue()+(r==null||!m.isPlayerOwned()?0:HomeRules.penalty(r.stage));
        return new HomeRules.Causes(Math.max(0,Math.min(10,stability)),shortages,conquered,m.getSize());
    }

    /** Drops every record whose colony is no longer the player's to defend, and repairs what the others show. */
    static void sweep(){
        if(data()==null)return;
        for(var entry:new ArrayList<>(records().entrySet()))try{
            MarketAPI m=sector().getEconomy().getMarket(entry.getKey());
            String why=HomeRules.gone(m!=null&&m.isInEconomy(),m!=null&&m.getFaction().isPlayerFaction(),
                m!=null&&m.hasCondition(Conditions.DECIVILIZED));
            if(why==null&&!on())why="Rebellions on your colonies are switched off.";
            if(why==null&&(protectedSystem(m.getStarSystem())||Misc.isStoryCritical(m)))why="This world is protected.";
            if(why!=null)drop(entry.getValue(),m,why);
            else show(m,entry.getValue());
        }catch(RuntimeException ex){
            Global.getLogger(HomeUnrest.class).error("Rebels: could not check the unrest at "+entry.getKey(),ex);
        }
    }

    /** Keeps the condition on the colony exactly while there is something to show. */
    static void show(MarketAPI m,HomeRules.Colony r){
        if(r.stage!=HomeRules.Stage.CALM&&m.isPlayerOwned()){
            if(!m.hasCondition(HomeCondition.ID))m.addCondition(HomeCondition.ID);
            var condition=m.getCondition(HomeCondition.ID);
            if(condition!=null)condition.setSurveyed(true);
            HomeCondition.refresh(m);
        }else{
            if(m.hasCondition(HomeCondition.ID))m.removeCondition(HomeCondition.ID);
            HomeCondition.clear(m);
        }
    }

    /** Ends the matter: marines come back, the colony screen is cleared and the report closes with the reason. */
    static void drop(HomeRules.Colony r,MarketAPI m,String why){
        returnMarines(r,m);
        records().remove(r.market);
        if(m!=null){
            if(m.hasCondition(HomeCondition.ID))m.removeCondition(HomeCondition.ID);
            HomeCondition.clear(m);
        }
        HomeIntel.close(r.market,why);
    }

    /** Never silently lost: to the colony's storage while it is still the player's, otherwise to the fleet. */
    static void returnMarines(HomeRules.Colony r,MarketAPI m){
        int count=r.garrison;
        if(count<=0)return;
        CargoAPI cargo=m!=null&&m.getFaction().isPlayerFaction()?storage(m):null;
        if(cargo==null)cargo=sector().getPlayerFleet().getCargo();
        cargo.addMarines(count);
        r.garrison=0;
    }
    static CargoAPI storage(MarketAPI m){
        var sub=m.getSubmarket(Submarkets.SUBMARKET_STORAGE);
        return sub==null?null:sub.getCargo();
    }
    /** The fleet can hand over marines only while it is in the colony's system. */
    static CargoAPI aboard(MarketAPI m){
        var fleet=sector().getPlayerFleet();
        return fleet!=null&&fleet.getContainingLocation()==m.getContainingLocation()?fleet.getCargo():null;
    }
    static int marinesAtHand(MarketAPI m){
        CargoAPI kept=storage(m),fleet=aboard(m);
        return (kept==null?0:kept.getMarines())+(fleet==null?0:fleet.getMarines());
    }
    /** Storage first, then the fleet. Returns how many went ashore. */
    static int station(MarketAPI m,HomeRules.Colony r,int wanted){
        int left=Math.max(0,Math.min(wanted,HomeRules.marinesLimit(m.getSize())-r.garrison)),taken=0;
        for(CargoAPI cargo:new CargoAPI[]{storage(m),aboard(m)}){
            if(cargo==null||left<=0)continue;
            int some=Math.min(left,cargo.getMarines());
            cargo.removeMarines(some);left-=some;taken+=some;
        }
        r.garrison+=taken;
        if(taken>0)r.unpaid=false;
        return taken;
    }

    /** Takes replacements for the fallen: storage first, then the fleet. */
    static void spend(MarketAPI m,int count){
        for(CargoAPI cargo:new CargoAPI[]{storage(m),aboard(m)}){
            if(cargo==null||count<=0)continue;
            int some=Math.min(count,cargo.getMarines());
            cargo.removeMarines(some);count-=some;
        }
    }

    /** One month for every colony. */
    static void month(){
        sweep();
        if(!on())return;
        for(MarketAPI m:markets())try{
            HomeRules.Colony r=record(m);
            if(r!=null&&!m.isPlayerOwned()){
                if(++r.away>HomeRules.AUTONOMY_MEMORY)drop(r,m,m.getName()+" has governed itself for a year and the unrest is over.");
                continue;
            }
            if(!watched(m))continue;
            if(r!=null)r.away=0;
            // An invasion or another mod's battle owns the colony until it ends.
            if(foreignBattle(m)||exerelin.campaign.intel.rebellion.RebellionIntel.isOngoing(m))continue;
            boolean fresh=r==null;
            if(fresh)r=new HomeRules.Colony(m.getId());
            pay(r);
            HomeRules.Event event=HomeRules.step(r,causes(m,r));
            if(fresh&&r.support<=0)continue;
            records().put(m.getId(),r);
            settle(m,r,event);
        }catch(RuntimeException ex){
            Global.getLogger(HomeUnrest.class).error("Rebels: could not run the unrest at "+m.getId(),ex);
        }
    }
    private static void pay(HomeRules.Colony r){
        int bill=r.garrison*HomeRules.MARINE_PAY;
        if(bill<=0){r.unpaid=false;return;}
        var credits=sector().getPlayerFleet().getCargo().getCredits();
        r.unpaid=credits.get()<bill;
        if(!r.unpaid)credits.subtract(bill);
    }

    /** What the player is told when something changes, and what changes on the colony. */
    static void settle(MarketAPI m,HomeRules.Colony r,HomeRules.Event event){
        if(event==HomeRules.Event.LOST){lose(m,r);return;}
        if(event==HomeRules.Event.WAR)disrupt(m);
        if(r.stage==HomeRules.Stage.CALM&&event==HomeRules.Event.NONE){
            show(m,r);return;
        }
        String news=HomeIntel.news(event,m.getName());
        if(event==HomeRules.Event.FINAL_WARNING)news+=" "+fate(m);
        if(r.stage!=HomeRules.Stage.CALM)HomeIntel.open(m.getId());
        if(news!=null){
            data().note(m.getName()+" - "+news);
            HomeIntel.tell(m.getId(),news);
        }
        if(r.stage==HomeRules.Stage.CALM){
            returnMarines(r,m);
            HomeIntel.close(m.getId(),news==null?"The colony is calm again.":news);
        }
        show(m,r);
    }

    /** The fighting stops one industry for a while, so the first day of a war is seen on the colony screen. */
    private static void disrupt(MarketAPI m){
        List<com.fs.starfarer.api.campaign.econ.Industry> open=new ArrayList<>();
        for(var i:m.getIndustries())if(i.isIndustry()&&i.canBeDisrupted()&&!i.isDisrupted())open.add(i);
        if(!open.isEmpty())open.get(data().rng.nextInt(open.size())).setDisrupted(30);
    }

    /** Another colony of the player's to take what was stored, the largest first; null when this was the only one. */
    static MarketAPI refuge(MarketAPI lost){
        MarketAPI best=null;
        for(MarketAPI m:markets())if(m!=lost&&m.isPlayerOwned()&&m.getFaction().isPlayerFaction()&&!m.isHidden()&&!ShadowColony.isGhost(m)
            &&storage(m)!=null&&(record(m)==null||record(m).stage==HomeRules.Stage.CALM)&&(best==null||m.getSize()>best.getSize()))best=m;
        return best;
    }
    /** What losing this colony would mean for what the player keeps there. */
    static String fate(MarketAPI m){
        MarketAPI to=refuge(m);
        return "If it falls, your stored cargo and ships, installed items and AI cores "
            +(to==null?"will be held for you in storage there.":"will be moved to storage on "+to.getName()+".")+" Its industries will be lost.";
    }
    /** What the player had fitted on a colony, noted while it is still theirs. */
    record Fitted(com.fs.starfarer.api.campaign.econ.Industry industry,com.fs.starfarer.api.campaign.SpecialItemData item,String core){}

    /**
     * Runs the transfer and takes the player's things out only if the colony really changed hands, noting them first
     * because the transfer may disturb them. True when something of the player's is left behind in storage there.
     */
    static boolean handOver(MarketAPI m,String next,Runnable transfer){
        List<Fitted> fitted=new ArrayList<>();
        for(var i:m.getIndustries())fitted.add(new Fitted(i,i.getSpecialItem(),i.getAICoreId()));
        var admin=m.getAdmin();
        var governor=admin!=null&&admin.isAICore()?admin:null;
        transfer.run();
        return next.equals(m.getFactionId())&&evacuate(m,fitted,governor);
    }
    /**
     * Installed items and AI cores come out, and everything stored goes to another colony when there is one. True when
     * something of the player's is left behind in storage here.
     */
    private static boolean evacuate(MarketAPI m,List<Fitted> fitted,com.fs.starfarer.api.characters.PersonAPI governor){
        var sub=m.getSubmarket(Submarkets.SUBMARKET_STORAGE);
        if(sub==null){m.addSubmarket(Submarkets.SUBMARKET_STORAGE);sub=m.getSubmarket(Submarkets.SUBMARKET_STORAGE);}
        // Paid for, so that the new government can't lock the player out of it.
        if(sub.getPlugin() instanceof com.fs.starfarer.api.impl.campaign.submarkets.StoragePlugin s)s.setPlayerPaidToUnlock(true);
        CargoAPI here=sub.getCargo();
        for(Fitted f:fitted){
            if(f.item()!=null){here.addSpecial(f.item(),1);f.industry().setSpecialItem(null);}
            if(f.core()!=null){here.addCommodity(f.core(),1);f.industry().setAICoreId(null);}
        }
        if(governor!=null){
            here.addCommodity(governor.getAICoreId(),1);
            if(m.getAdmin()==governor)m.setAdmin(null);
        }
        MarketAPI to=refuge(m);
        here.initMothballedShips(Factions.PLAYER);
        if(to==null)return !here.isEmpty()||!here.getMothballedShips().getMembersListCopy().isEmpty();
        CargoAPI there=storage(to);
        there.addAll(here);here.clear();
        there.initMothballedShips(Factions.PLAYER);
        for(var ship:here.getMothballedShips().getMembersListCopy()){
            here.getMothballedShips().removeFleetMember(ship);
            there.getMothballedShips().addFleetMember(ship);
        }
        return false;
    }

    /** The war is lost. The colony declares itself free the way any other world in the mod does. */
    static void lose(MarketAPI m,HomeRules.Colony r){
        FactionAPI player=sector().getFaction(Factions.PLAYER);
        returnMarines(r,null);
        MarketAPI to=refuge(m);
        Politics v=new Politics(Factions.PLAYER);
        v.age=r.warAge;v.damage=r.damage;v.control=100;v.victor="Opposition";v.result="Independence";v.platform="Independence";
        v.free=true;v.party=m.getName()+" Sovereignty League";v.truce=(int)p.n("truce");
        data().worlds.put(m.getId(),v);
        String next=p.on("nations")?Nations.successor(m,v):IND;
        boolean nation=!IND.equals(next);
        boolean named=nation&&Nations.prepare(m,next);
        boolean born=nation&&NationIntel.reserve(next);
        float infamy=nation?exerelin.campaign.DiplomacyManager.getBadboy(sector().getFaction(next)):0;
        // The record goes first: the colony screen must not carry the player's penalties to the new government.
        records().remove(r.market);
        if(m.hasCondition(HomeCondition.ID))m.removeCondition(HomeCondition.ID);
        HomeCondition.clear(m);
        boolean left=handOver(m,next,()->SectorManager.transferMarket(m,sector().getFaction(next),player,false,false,new ArrayList<>(),0,nation));
        if(born&&!next.equals(m.getFactionId()))NationIntel.release(next);
        if(nation&&!next.equals(m.getFactionId()))Nations.withdraw(m,named);
        String news;
        if(next.equals(m.getFactionId())){
            if(nation){
                exerelin.campaign.DiplomacyManager.setBadboy(sector().getFaction(next),infamy);
                Nations.transferred(m,next);
                SectorManager.factionRespawned(sector().getFaction(next),m);
                String story=Nations.news(m);
                if(born)NationIntel.announce(m,next,story==null?m.getName()+" is now independent.":story);
                Nations.garrison(m,v);
            }
            v.owner=next;
            // Goods left there must stay reachable, so the new government does not open fire on their owner.
            FactionAPI winner=sector().getFaction(next);
            if(left&&winner.getRelationship(Factions.PLAYER)<Nations.BITTER)winner.setRelationship(Factions.PLAYER,Nations.BITTER);
            // It was the player's colony: its government does not then offer the player its leadership.
            Leadership.refuse(m.getId());
            news=m.getName()+" has been lost. The rebels hold it and have declared it free. "
                +(to!=null?"Your stored goods, items and cores were moved to "+to.getName()+".":"Your storage there is still yours.")
                +" Your marines have rejoined the fleet.";
        }else{
            data().worlds.remove(m.getId());
            news="The rebels at "+m.getName()+" could not take the colony from you.";
            Global.getLogger(HomeUnrest.class).warn("Rebels: the transfer of "+m.getId()+" was refused");
        }
        data().note(news);
        HomeIntel.close(r.market,news);
        say(news);
    }

    @Override public void advance(float amount){
        days+=sector().getClock().convertToDays(amount);
        if(days<1)return;
        days%=1;
        sweep();
    }
    @Override public boolean isDone(){return false;}
    @Override public boolean runWhilePaused(){return false;}
    @Override public void reportEconomyTick(int iterIndex){}
    @Override public void reportEconomyMonthEnd(){
        if(!sector().isInNewGameAdvance()&&data()!=null)month();
    }
}
