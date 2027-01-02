package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.loading.*;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.*;
import exerelin.campaign.intel.groundbattle.*;
import exerelin.campaign.intel.groundbattle.GBDataManager.AbilityDef;
import exerelin.campaign.intel.groundbattle.plugins.AbilityPlugin;
import java.awt.Color;
import java.util.*;

/**
 * A strafing or bombing run by the player's own carriers, in any Nexerelin ground battle the player has joined. Its
 * reach and waiting time are those of Nexerelin's Fire Support; it is paid for in the carriers' readiness, not fuel.
 */
final class CarrierRun extends AbilityPlugin {
    static final String STRAFE="upa_carrier_strafe", BOMB="upa_carrier_bomb";
    private final boolean bombs;
    private transient AbilityDef def;

    CarrierRun(GroundBattleSide side,boolean bombs){this.bombs=bombs;init(bombs?BOMB:STRAFE,side);}

    /** Once for each battle, on the side the player takes. */
    static void offer(GroundBattleIntel b){
        if(Rebels.p==null||!Rebels.p.on("carriers")||b.isPlayerAttacker()==null)return;
        GroundBattleSide side=b.getSide(b.isPlayerAttacker());
        if(side.getAbilities().stream().anyMatch(a->a instanceof CarrierRun))return;
        side.getAbilities().add(new CarrierRun(side,false));
        side.getAbilities().add(new CarrierRun(side,true));
    }
    @Override public AbilityDef getDef(){
        if(def==null){
            def=new AbilityDef(id);
            def.name=bombs?"Carrier Bombing Run":"Carrier Strafing Run";
            def.icon=bombs?AirRun.BOMB_ICON:AirRun.STRAFE_ICON;
            def.color=new Color(120,170,220);
            def.order=bombs?53:52;
            def.cooldown=2;def.cooldownGlobal=1;
            def.sound=bombs?"upa_air_bomb":"upa_air_engine";
        }
        return def;
    }
    /** The carriers that can launch now, with how many wings of the right kind each has. */
    private Map<FleetMemberAPI,Integer> carriers(){return carriers(true);}
    private Map<FleetMemberAPI,Integer> carriers(boolean ready){
        Map<FleetMemberAPI,Integer> out=new LinkedHashMap<>();
        CampaignFleetAPI fleet=Global.getSector().getPlayerFleet();
        if(fleet==null)return out;
        for(FleetMemberAPI ship:fleet.getFleetData().getMembersListCopy()){
            if(ready&&(ship.isMothballed()||ship.getRepairTracker().getCR()<AirRules.CARRIER_READY))continue;
            int wings=0;
            for(String wing:ship.getVariant().getFittedWings()){
                FighterWingSpecAPI spec=Global.getSettings().getFighterWingSpec(wing);
                if(spec!=null&&spec.getRole()!=WingRole.SUPPORT&&bombs==bomber(spec))wings++;
            }
            if(wings>0)out.put(ship,wings);
        }
        return out;
    }
    /** The game calls the Warthog a fighter, but it is what the Stronghold bombs with. */
    private static boolean bomber(FighterWingSpecAPI wing){return wing.getRole()==WingRole.BOMBER||wing.getId().startsWith("warthog");}
    private int wings(){int n=0;for(int w:carriers().values())n+=w;return n;}
    private int needed(){return AirRules.wings(getIntel().getMarket().getSize());}
    private String kind(){return bombs?"bomber":"fighter";}

    @Override public Pair<String,Map<String,Object>> getDisabledReason(PersonAPI user){
        if(carriers(false).isEmpty())return AirRun.no("noCarrier","No carrier with "+kind()+"s in the fleet");
        if(wings()==0)return AirRun.no("notReady","The carriers' combat readiness is below "+AirRun.pct(AirRules.CARRIER_READY));
        var why=super.getDisabledReason(user);
        if(why!=null)return why;
        return getTargetIndustries().isEmpty()?AirRun.no("noTargets","No enemy troops in reach"):null;
    }
    /** A fleet without the right aircraft has no use for the button. */
    @Override public boolean showIfDisabled(Pair<String,Map<String,Object>> why){return why==null||!"noCarrier".equals(why.one);}
    @Override public boolean targetsIndustry(){return true;}
    @Override public List<IndustryForBattle> getTargetIndustries(){return AirRun.targets(getIntel(),side.isAttacker());}
    @Override public boolean shouldCloseDialogOnActivate(){return false;}
    @Override public float getAIUsePriority(GroundBattleAI ai){return 0;}

    @Override public void activate(InteractionDialogAPI dialog,PersonAPI user){
        if(target==null||getDisabledReason(user)!=null)return;
        IndustryForBattle site=target;
        Random r=new Random(Misc.genRandomSeed());
        Map<FleetMemberAPI,Integer> ships=carriers();
        int wings=wings();
        float strength=AirRules.carried(wings,getIntel().getMarket().getSize());
        // Three flights whatever their size, so the odds are the ones the player sees on every other run.
        int lost=Integer.bitCount(AirRules.down(AirRules.FLIGHT,AirRun.risk(getIntel(),side.isAttacker(),site),r));
        float share=strength*AirRules.share(AirRules.FLIGHT,lost);
        super.activate(dialog,user);
        for(FleetMemberAPI ship:ships.keySet())ship.getRepairTracker().applyCREvent(-AirRules.CARRIER_COST-lost*AirRules.CARRIER_LOSS,"Flew "+(bombs?"bombing":"strafing")+" runs over "+getIntel().getMarket().getName());
        String fate=lost==0?"All of the aircraft came back.":lost==AirRules.FLIGHT?"None of the aircraft came back.":(lost==1?"A third":"Two thirds")+" of the aircraft were shot down.";
        logActivation(user).params.put("extraDesc",fate);
        GroundBattleRoundResolve resolve=new GroundBattleRoundResolve(getIntel());
        int killed=0;
        for(GroundUnit u:AirRun.enemies(site,side.isAttacker())){
            int before=u.getSize();
            resolve.inflictUnitLosses(u,AirRules.kills(before,bombs?AirRules.BOMB_KILLS:AirRules.STRAFE_KILLS,share,r.nextFloat()));
            killed+=before-Math.max(0,u.getSize());
            if(u.getSize()<=0){u.destroyUnit(0);continue;}
            u.modifyMorale(-share*(bombs?AirRules.BOMB_MORALE:AirRules.STRAFE_MORALE));
            if(!u.isReorganizing())resolve.checkReorganize(u);
        }
        getIntel().reapply();
        LocalBattle.LOG.info("Rebels: "+getDef().name+" at "+getIntel().getMarket().getId()+" with "+wings+" wings, share "+share+", lost "+lost+", killed "+killed);
        if(dialog!=null)dialog.getTextPanel().addPara("The run on the "+Words.literal(site.getName())+" is over. "+fate+" The enemy lost %s in troops and equipment there.",Misc.getHighlightColor(),""+killed);
        target=null;
    }

    // ---- Text ----
    @Override public void dialogAddIntro(InteractionDialogAPI dialog){
        var text=dialog.getTextPanel();
        text.addPara(bombs?"Your deck crews are swapping torpedoes for bombs. The bombers can be over the city in minutes."
            :"Your fighter pilots have been watching the ground battle from orbit. They're already in their cockpits.");
        TooltipMakerAPI t=text.beginTooltip();
        generateTooltip(t);
        t.addPara("Chance for each flight to be shot down from the ground:",10);
        t.setBulletedListMode("    ");
        for(IndustryForBattle site:getTargetIndustries()){
            float risk=AirRun.risk(getIntel(),side.isAttacker(),site);
            t.addPara(Words.literal(site.getName())+": %s",3,risk>=.3f?Misc.getNegativeHighlightColor():Misc.getHighlightColor(),AirRun.pct(risk));
        }
        t.setBulletedListMode(null);
        text.addTooltip();
        addCooldownDialogText(dialog);
    }
    @Override public void generateTooltip(TooltipMakerAPI t){
        Color h=Misc.getHighlightColor();
        int wings=wings(),needed=needed();
        float full=AirRules.carried(wings,getIntel().getMarket().getSize());
        t.addPara(bombs?"Bombers from your own carriers, sent down through the atmosphere against a single target."
            :"Fighters from your own carriers, low over the enemy's positions.",0);
        t.addPara("Every enemy unit on the target loses about %s of its troops and %s morale.",10,h,
            AirRun.pct(full*(bombs?AirRules.BOMB_KILLS:AirRules.STRAFE_KILLS)),AirRun.pct(full*(bombs?AirRules.BOMB_MORALE:AirRules.STRAFE_MORALE)));
        t.addPara("You have %s "+kind()+(wings==1?" wing":" wings")+" ready. A world of this size needs %s for a full run.",10,wings>=needed?h:Misc.getNegativeHighlightColor(),""+wings,""+needed);
        t.addPara("The carriers lose %s combat readiness, and %s more for every flight that is shot down. Ground defenses cover the whole planet, and heavy units on the target shoot back.",10,h,
            AirRun.pct(AirRules.CARRIER_COST),AirRun.pct(AirRules.CARRIER_LOSS));
    }
}
