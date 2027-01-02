package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.ai.CampaignFleetAIAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.MilitaryResponseScript;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;
import com.fs.starfarer.api.impl.campaign.econ.RecentUnrest;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import exerelin.campaign.intel.groundbattle.*;
import exerelin.campaign.intel.rebellion.RebellionIntel;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Locale;
import static upa.Rebels.*;

/** Government attack on a network's serialized facilities. The real market remains the political objective. */
public final class UndergroundAssault extends LocalBattle {
    private final MarketAPI siteMarket;
    private int quiet, lastHeld=-1;
    /** Government troops sent down at the start. Zero in older saves, whose losses then cost the garrison nothing. */
    private int sent;
    /** The part of the whole garrison they were, and the part of it lost, read before Nexerelin clears the units. */
    private float party;
    private transient float lost;
    private boolean ceasefire;
    private transient boolean hadGarrison;
    private transient Object oldGarrison;
    private transient int oldUnrest;
    private transient Boolean joinedSide;
    private transient boolean snapshotTaken;

    private UndergroundAssault(MarketAPI real,FactionAPI resistance,MarketAPI sites,Underground u,String name,int epoch){
        super(real,real.getFaction(),resistance,u.key(),name,epoch);
        siteMarket=sites;
    }
    @Override boolean localAttacker(){return false;}
    @Override boolean allowPlayerJoin(){return true;}
    /**
     * Nex takes any attacker for an invader: it sours relations with the other side, here our own hidden faction, and
     * marks the world as raided by the player. Helping a government on its own world is neither. Joining the network is
     * a hostile act against the owner, and stays one.
     */
    @Override public void playerJoinBattle(boolean attacker,boolean repChange){
        if(!attacker){super.playerJoinBattle(false,repChange);return;}
        var memory=getMarket().getMemoryWithoutUpdate();String key=MemFlags.MEMORY_KEY_PLAYER_HOSTILE_ACTIVITY_NEAR_MARKET;
        boolean marked=memory.contains(key);float left=marked?memory.getExpire(key):0;
        super.playerJoinBattle(true,false);
        if(marked)memory.set(key,true,left);else memory.unset(key);
    }
    /** Nex warns that joining will anger the other side. Here the other side is a hidden faction nobody deals with. */
    @Override public void createConfirmationPrompt(Object id,TooltipMakerAPI prompt){
        if(id!=BUTTON_JOIN_ATTACKER){super.createConfirmationPrompt(id,prompt);return;}
        FactionAPI owner=getSide(true).getFaction();
        prompt.addPara("Join the battle on the side of %s? Your marines will fight the underground network.",0,
            owner.getBaseUIColor(),owner.getDisplayNameWithArticle());
    }
    static UndergroundAssault ongoing(MarketAPI m){
        GroundBattleIntel b=m==null?null:GroundBattleIntel.getOngoing(m);
        return b instanceof UndergroundAssault&&b.getOutcome()==null?(UndergroundAssault)b:null;
    }
    static boolean start(MarketAPI m,Politics v){
        if(m==null||v==null||!v.war||!target(m)||GroundBattleIntel.getOngoing(m)!=null)return false;
        if(m.getFaction().getCustomBoolean(Factions.CUSTOM_NO_WAR_SIM))return false;
        FactionAPI resistance=sector().getFaction(Uprising.RESISTANCE);
        if(resistance==null||resistance.getId().equals(m.getFactionId()))return false;
        boolean player=founded()&&data().name.equals(v.cause);
        Underground u=player?Underground.player(m):v.cell==null?null:Underground.get(m.getId(),v.cell);
        if(u==null||u.available()<Muster.SMALLEST){
            data().note(m.getName()+" - No network could hold the underground. The government won.");
            conclude(m,v,false);
            return false;
        }
        MarketAPI sites;
        try{
        sites=Global.getFactory().createMarket(ShadowColony.PREFIX+"final_sites_"+m.getId(),
            m.getName()+" Underground Sites",Math.max(3,m.getSize()));
        sites.setFactionId(resistance.getId());sites.setHidden(true);
        sites.setPrimaryEntity(m.getPrimaryEntity());
        sites.getMemoryWithoutUpdate().set(ShadowColony.KEY,u.key());
        boolean stocking=ShadowColony.stocking;
        ShadowColony.stocking=true;
        try{
            sites.addIndustry("upa_u_hideout");
            for(Facility f:Facility.BUILT)if(u.level(f)>0)
                sites.addIndustry(UndergroundFacility.PREFIX+f.name().toLowerCase(Locale.ROOT));
        }finally{ShadowColony.stocking=stocking;}
        }catch(RuntimeException ex){LOG.error("Rebels: could not prepare underground sites at "+m.getId(),ex);return false;}
        UndergroundAssault b=new UndergroundAssault(m,resistance,sites,u,player?data().name:v.party==null?Uprising.UNNAMED:v.party,v.epoch);
        boolean prepared=false;
        try{
            float estimate=GBUtils.estimateTotalDefenderStrength(m,resistance,true)*Muster.loyal(v);
            if(!Float.isFinite(estimate)||estimate<=0)throw new IllegalStateException("No government garrison estimate");
            b.init();prepared=true;b.start();
            for(boolean attacking:new boolean[]{true,false}){
                GroundBattleSide side=b.getSide(attacking);
                for(GroundUnit unit:new ArrayList<>(side.getUnits()))unit.setLocation(null);
                side.getUnits().clear();
            }
            int attackers=Math.max(Muster.SMALLEST,Math.round(estimate*FinalBattleRules.garrisonShare()));
            // In formations, as Nex fields every force: one unit can only be at one site.
            b.raise(b.getSide(true),GroundUnitDef.MARINE,attackers);
            b.sent=attackers;b.party=FinalBattleRules.garrisonShare()*Muster.loyal(v);b.opened=v.control;
            int raised=b.muster(u.available());
            if(raised<Muster.SMALLEST)throw new IllegalStateException("No defenders could be mobilized");
            b.train(u.level(Facility.TRAINING));
            b.tunnels();b.defences();
            launched().put(m.getId(),data().turn);
            v.fought=true;
            data().note(m.getName()+" - Security forces attacked the underground. "+raised+" defenders are holding it.");
            return true;
        }catch(RuntimeException ex){
            LOG.error("Rebels: underground assault at "+m.getId()+" could not start",ex);
            if(prepared&&b.getOutcome()==null)b.endBattle(BattleOutcome.CANCELLED);
            return false;
        }
    }
    @Override public void init(){
        super.init();
        industries.clear();
        for(Industry ind:siteMarket.getIndustries())industries.add(new IndustryForBattle(this,ind));
        reapply();
    }
    /** The owner attacks its own citizens; its fleets must not respond as defenders. */
    @Override protected void addMilitaryResponse(){
        var params=new MilitaryResponseScript.MilitaryResponseParams(CampaignFleetAIAPI.ActionType.HOSTILE,
            "upa_final_"+getMarket().getId(),getSide(false).getFaction(),getMarket().getPrimaryEntity(),0f,0f);
        responseScript=new MilitaryResponseScript(params);
    }
    private void train(int level){
        float mult=Muster.training(level);
        if(mult>1)getSide(false).getDamageDealtMod().modifyMult("upa_training",mult,"Training");
    }
    /** Match the tunnel penalty to each side's current heavy weapon share after casualties and reinforcements. */
    private void tunnels(){
        for(boolean attacker:new boolean[]{true,false}){
            GroundBattleSide side=getSide(attacker);
            float all=0,heavy=0;
            for(GroundUnit unit:side.getUnits()){
                float strength=Math.max(0,unit.getAttackStrength());
                all+=strength;
                if(GroundUnitDef.HEAVY.equals(unit.getUnitDefId()))heavy+=strength;
            }
            float mult=FinalBattleRules.tunnelDamage(heavy,all);
            side.getDamageDealtMod().modifyMult("upa_tunnels",mult,"Tight passages");
        }
    }
    @Override void beforeTurn(){tunnels();}
    static void month(MarketAPI m,Politics v){
        UndergroundAssault b=ongoing(m);
        if(b==null||b.front()!=v)return;
        Underground u=b.books();
        if(u!=null)b.incoming=Muster.reinforce(u.available(),b.present(),Math.max(b.committed,b.present()));
    }
    /** Section leaders hold the tunnels. A player who wants a say joins with a fleet and commands that force through Nex. */
    @Override boolean commandable(){return false;}
    @Override void reportTurn(int held,int sites,int dead,int scattered){
        Politics v=front();if(v==null)return;
        v.damage=Politics.cap(v.damage+Muster.damage(dead,present()+dead));
        quiet=Muster.quiet(quiet,lastHeld<0||held!=lastHeld||dead>0||scattered>0);
        lastHeld=held;
        Dispatch.field(v,"Fighting underground","Day "+turnNum+" at "+getMarket().getName()+": government forces hold "+held+" of "+sites+" sites.");
        if(Muster.exhausted(turnNum,quiet)){ceasefire=true;endBattle(BattleOutcome.OTHER);}
    }
    @Override void reportEnd(BattleOutcome result){
        MarketAPI m=getMarket();Politics v=front();
        if(v==null)return;
        Boolean government=Muster.settlement(result==null?null:result.name());
        if(government==null){
            launched().put(m.getId(),data().turn);
            v.finalWarningTurn=0;
            data().note(m.getName()+" - "+(ceasefire?"The fighting underground has stopped.":"The battle ended with no clear winner."));
            return;
        }
        if(FinalBattleRules.ends(government,true)){
            data().note(m.getName()+" - Security forces have beaten the underground network.");
            concludeUndergroundGovernment(m,v,books());
        }else{
            // Only a winning attacker ends the war.
            launched().put(m.getId(),data().turn);v.finalWarningTurn=0;
            float fought=v.control;v.control=FinalBattleRules.repelled(opened(v),true);
            String news=m.getName()+" - The network held its ground and the troops have pulled out.";
            data().note(news);
            Dispatch.field(v,v.control<fought?"Government forces regroup":"The underground held",news);
        }
    }
    @Override boolean valid(){
        return front()!=null&&books()!=null&&getMarket().isInEconomy()
            &&getMarket().getFactionId().equals(getSide(true).getFaction().getId())
            &&!RebellionIntel.isOngoing(getMarket());
    }
    @Override protected String getName(){return getSmallDescriptionTitle();}
    @Override public String getSmallDescriptionTitle(){return "Government assault at "+getMarket().getName();}
    // The real world's economy and owner are settled by Rebels, never by Nex's site battle.
    @Override public void updateStability(){}
    @Override public void disruptIndustries(){}
    @Override public void loot(IndustryForBattle site){}
    @Override void beforeNativeEnd(){
        var memory=getMarket().getMemoryWithoutUpdate();
        hadGarrison=memory.contains("$nex_garrisonDamage");
        oldGarrison=hadGarrison?memory.get("$nex_garrisonDamage"):null;
        oldUnrest=RecentUnrest.getPenalty(getMarket());
        joinedSide=playerIsAttacker;
        lost=0;
        if(sent>0){
            int left=0;
            for(GroundUnit unit:getSide(true).getUnits())if(!unit.isPlayer())left+=unit.getPersonnelCount();
            lost=party*Math.max(0,1-left/(float)sent);
        }
        // Nex treats a joined player as an invader for loot and reputation. Neither applies to this civil battle.
        playerIsAttacker=null;
        snapshotTaken=true;
    }
    /** Nex writes these two entries only for a side it still sees the player on, which beforeNativeEnd hides from it. */
    private void reportOwnForce(){
        var lost=playerData.getLossesV2();
        GroundBattleLog losses=new GroundBattleLog(this,GroundBattleLog.TYPE_LOSS_REPORT,turnNum);
        losses.params.put("lostCommodities",new LinkedHashSet<>(lost.keySet()));
        for(var e:lost.entrySet())losses.params.put("lost_"+e.getKey(),e.getValue());
        addLogEvent(losses);
        GroundBattleLog used=new GroundBattleLog(this,GroundBattleLog.TYPE_COMMODITIES_USED_REPORT,turnNum);
        used.params.put("supplies",playerData.suppliesUsed);
        used.params.put("fuel",playerData.fuelUsed);
        addLogEvent(used);
    }
    @Override void afterNativeEnd(){
        if(!snapshotTaken)return;
        var memory=getMarket().getMemoryWithoutUpdate();
        if(hadGarrison)memory.set("$nex_garrisonDamage",oldGarrison);
        else memory.unset("$nex_garrisonDamage");
        // The assault party came out of the real garrison, so its dead are missing from the surface until they are replaced.
        if(lost>0&&getOutcome()!=BattleOutcome.CANCELLED&&getOutcome()!=BattleOutcome.DESTROYED)
            GBUtils.setGarrisonDamageMemory(getMarket(),1-(1-GBUtils.getGarrisonDamageMemory(getMarket()))*(1-lost));
        RecentUnrest unrest=RecentUnrest.get(getMarket());
        if(unrest!=null)unrest.setPenalty(oldUnrest);
        playerIsAttacker=joinedSide;
        snapshotTaken=false;
        if(joinedSide!=null)reportOwnForce();
    }
}
