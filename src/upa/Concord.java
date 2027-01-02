package upa;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import exerelin.campaign.intel.rebellion.*;
import static upa.Rebels.*;

/** Keeps Nex's unrest clock while routing rebellion starts into local Support. */
public final class Concord extends RebellionCreator {
    static boolean unified(){return p!=null&&p.on("movement")&&p.on("coordinate");}
    static void install(){
        RebellionCreator old=getInstance();
        if(old==null||old.getClass()!=RebellionCreator.class||!sector().getScripts().contains(old))return;
        Concord next=new Concord();
        sector().removeScript(old);
        sector().getPersistentData().put(PERSISTENT_DATA_KEY,next);
        sector().addScript(next);
    }
    static boolean blocked(Politics v,int count,int cap){
        return count>=cap||v!=null&&(v.war||v.truce>0||v.nativeSide!=null);
    }
    static float control(float rebel,float govt){
        rebel=Math.max(0,Politics.fin(rebel));govt=Math.max(0,Politics.fin(govt));
        return rebel+govt>0?Politics.cap(100*rebel/(rebel+govt)):50;
    }
    static void prime(Politics v){if(v.support>=Politics.BOILING)v.hot=Math.max(v.hot,2);}
    @Override protected void incrementRebellionPoints(MarketAPI m,float points){
        if(!unified()){super.incrementRebellionPoints(m,points);return;}
        float next=Math.max(0,Math.min(100,getRebellionPoints(m)+points));
        if(next==0)m.getMemoryWithoutUpdate().unset(MEMORY_KEY_REBELLION_POINTS);
        else m.getMemoryWithoutUpdate().set(MEMORY_KEY_REBELLION_POINTS,next);
    }
    @Override public RebellionIntel createRebellion(MarketAPI m,String id,boolean instant){
        if(!unified())return super.createRebellion(m,id,instant);
        if(data()==null||sector().isInNewGameAdvance()||!eligible(m))return null;
        String caller=StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE)
            .walk(frames->frames.skip(1).findFirst().map(f->f.getDeclaringClass().getName()).orElse(""));
        // A conquest. record() inside add() first hands the world to its new owner, halving old Support, so the shock
        // lands whole. Federation.assess names the former rulers from Nex's original owner, which stays right when
        // that owner later retakes the world.
        if(caller.equals("exerelin.campaign.SectorManager"))add(m,30);
        else if(caller.equals("exerelin.campaign.intel.missions.SupplyRebellion"))add(m,5);
        else if(!caller.equals("exerelin.campaign.intel.agents.InstigateRebellion"))add(m,15);
        return null;
    }
    static void clearNativePrices(MarketAPI m){
        for(String id:new String[]{Commodities.MARINES,Commodities.HAND_WEAPONS,Commodities.SUPPLIES}){
            m.getCommodityData(id).getPlayerSupplyPriceMod().unmodify(RebellionIntel.COMMODITY_STAT_MOD_ID);
            m.getCommodityData(id).getPlayerDemandPriceMod().unmodify(RebellionIntel.COMMODITY_STAT_MOD_ID);
        }
    }
    @Override public RebellionIntel createRebellion(MarketAPI m,boolean instant){
        if(unified())return null;
        return super.createRebellion(m,instant);
    }
    /** Retire a loaded Nex event without its transfer, unrest or reputation effects. */
    static void reconcile(MarketAPI m,RebellionIntel event){
        if(!unified()||data()==null)return;
        Politics v=data().worlds.get(m.getId());
        if(event==null){if(v!=null)v.nativeSide=null;return;}
        if(!eligible(m)){
            if(v!=null)v.nativeSide=null;
            clearNativePrices(m);
            m.removeCondition("nex_rebellion_condition");
            event.endImmediately();
            sector().getIntelManager().removeIntel(event);
            return;
        }
        v=record(m);
        float balance=control(event.getRebelStrength(),event.getGovtStrength());
        v.support=Math.max(v.support,Politics.BOILING);
        String side=event.getRebelFaction()==null?null:event.getRebelFaction().getId();
        v.sponsor=side!=null&&!side.equals(m.getFactionId())&&sector().getFaction(side)!=null?side:null;
        if(v.war)v.control=balance;
        else{
            v.open(balance);
            data().wars++;
            Council.organize(m,v);
            Mobilization.start(m,v);
            Chronicle.begin(m,v);
            data().note(m.getName()+" - the ongoing uprising joined the local civil war.");
        }
        v.nativeSide=null;
        clearNativePrices(m);
        m.removeCondition("nex_rebellion_condition");
        event.endImmediately();
        sector().getIntelManager().removeIntel(event);
        sync(m,v);
    }
}
