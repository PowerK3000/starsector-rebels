package upa;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.*;
import com.fs.starfarer.api.campaign.comm.IntelInfoPlugin.ArrowData;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.impl.campaign.submarkets.StoragePlugin;
import com.fs.starfarer.api.ui.*;
import com.fs.starfarer.api.util.Misc;
import java.util.*;
import com.fs.starfarer.api.characters.PersonAPI;
import org.lwjgl.util.vector.Vector2f;
import java.awt.Color;
import static upa.Rebels.*;

public class Sanctuary implements CampaignEntityPickerListener {
    static final String ID="upa_sanctuary", DRIVE="upa_drive", TO="$upa_to", BEGIN="$upa_begin", LAST="$upa_jump";
    final InteractionDialogAPI dialog;
    Sanctuary(InteractionDialogAPI d){dialog=d;}
    static MarketAPI home(){return sector().getEconomy().getMarket(ID);}
    static final String NAV="upa_sanctuary_commander";
    static void staff(MarketAPI m){
        if(!owned(m) || !p.on("hq"))return;
        PersonAPI nav=null;
        for(PersonAPI person:m.getPeopleCopy())if(NAV.equals(person.getId()))nav=person;
        if(nav==null){
            nav=sector().getPlayerFaction().createRandomPerson();
            nav.setId(NAV);
            nav.setRankId(Ranks.SPACE_CAPTAIN);
            nav.setPostId(Ranks.POST_STATION_COMMANDER);
            m.addPerson(nav);
        }
        nav.getMemoryWithoutUpdate().set("$upa_navigator",true);
        if(m.getCommDirectory().getEntryForPerson(nav)==null)m.getCommDirectory().addPerson(nav,0);
    }
    static CargoAPI cargo(){return sector().getPlayerFleet().getCargo();}
    static boolean safe(StarSystemAPI sys){
        return sys!=null && !protectedSystem(sys) && sys.getStar()!=null && sys.getHyperspaceAnchor()!=null
            && !sys.hasTag(Tags.THEME_HIDDEN) && !sys.hasTag(Tags.SYSTEM_CUT_OFF_FROM_HYPER)
            && !sys.getStar().hasTag(Tags.STAR_HIDDEN_ON_MAP) && !sys.getStar().isBlackHole()
            && !sys.getStar().getTypeId().contains("neutron");
    }
    static void orbit(SectorEntityToken token,StarSystemAPI sys){
        float radius=Math.max(3500,sys.getStar().getRadius()+2500);
        for(PlanetAPI body:sys.getPlanets())
            radius=Math.max(radius,Misc.getDistance(sys.getStar(),body)+body.getRadius()+1100);
        token.setCircularOrbitPointingDown(sys.getStar(),(float)(Math.random()*360),radius,180);
    }
    static MarketAPI restore(StarSystemAPI sys){
        if(!p.on("hq") || !safe(sys) || home()!=null || sector().getEntityById(ID)!=null)return null;
        int size=(int)p.n("size");
        MarketAPI m=Global.getFactory().createMarket(ID,"Sanctuary",size);
        SectorEntityToken token=sys.addCustomEntity(ID,"Sanctuary","upa_station",Factions.PLAYER);
        try{
            orbit(token,sys);
            m.setFactionId(Factions.PLAYER);m.setPlayerOwned(true);m.setPrimaryEntity(token);token.setMarket(m);
            m.setSurveyLevel(MarketAPI.SurveyLevel.FULL);
            m.addCondition("population_"+size);
            m.addSubmarket(Submarkets.SUBMARKET_STORAGE);
            for(String id:new String[]{Industries.POPULATION,Industries.SPACEPORT,Industries.WAYSTATION})m.addIndustry(id);
            m.setAdmin(sector().getPlayerPerson());
            sector().getEconomy().addMarket(m,true);
            // Skip the 100-cycle historical growth pass on a newly commissioned habitat.
            m.setIncoming(new com.fs.starfarer.api.impl.campaign.population.PopulationComposition());
            m.getHazard().modifyFlat(ID,1f-m.getHazardValue(),"Sanctuary");
            if(m.getSubmarket(Submarkets.SUBMARKET_STORAGE).getPlugin() instanceof StoragePlugin)
                ((StoragePlugin)m.getSubmarket(Submarkets.SUBMARKET_STORAGE).getPlugin()).setPlayerPaidToUnlock(true);
            if(home()!=m || token.getMarket()!=m)throw new IllegalStateException("Sanctuary registration failed");
            staff(m);

            return m;
        }catch(RuntimeException ex){
            Global.getLogger(Sanctuary.class).error("Commission failed",ex);
            if(home()==m)sector().getEconomy().removeMarket(m);
            sys.removeEntity(token);return null;
        }
    }
    static boolean owned(MarketAPI m){
        return m!=null && m.isPlayerOwned() && Factions.PLAYER.equals(m.getFactionId()) && m.getPrimaryEntity()!=null;
    }
    static float left(MarketAPI m,String key,String rate){
        if(!mem(m).contains(key))return 0;
        return Math.max(0,p.n(rate)-sector().getClock().getElapsedDaysSince(mem(m).getLong(key)));
    }
    static String destinationName(MarketAPI m){
        for(var system:sector().getStarSystems())if(system.getId().equals(mem(m).getString(TO)))return system.getName();
        return "Signal lost";
    }
    static String blocked(MarketAPI m){
        if(!owned(m) || !p.on("hq"))return "Player control required.";
        if(!m.hasIndustry(DRIVE) || !m.getIndustry(DRIVE).isFunctional())return "Drive offline.";
        if(mem(m).contains(TO))return "Destination "+destinationName(m)+" - "+
            Words.count((int)Math.ceil(left(m,BEGIN,"prep")),"day","days")+" until ready. Stay in close orbit to travel with us.";
        float cool=left(m,LAST,"cooldown");
        if(cool>0)return "Drive cooling down for "+Words.count((int)Math.ceil(cool),"day","days")+".";
        if(cargo().getFuel()<p.n("fuel"))return "Fleet requires "+(int)p.n("fuel")+" fuel.";
        return null;
    }
    static boolean order(MarketAPI m,StarSystemAPI dest){
        if(blocked(m)!=null || !safe(dest) || dest==m.getStarSystem())return false;
        mem(m).set(TO,dest.getId());mem(m).set(BEGIN,sector().getClock().getTimestamp());
        cargo().removeFuel(p.n("fuel"));return true;
    }
    static void cancel(MarketAPI m){
        mem(m).unset(TO);mem(m).unset(BEGIN);
    }
    private final static Color BLUE=new Color(105,175,255);
    // Transient script state only. A reload retains the paid course and restarts the flash.
    static class Charge {
        float remaining;
        void advance(float dt,boolean daily){
            if(remaining<=0 && !daily)return;
            MarketAPI m=home();
            if(m==null || !mem(m).contains(TO)){remaining=0;return;}
            if(!owned(m)){remaining=0;cancel(m);say("Sanctuary lost. Course cancelled.");return;}
            CampaignFleetAPI fleet=sector().getPlayerFleet();
            SectorEntityToken root=m.getPrimaryEntity();
            boolean local=fleet.getContainingLocation()==root.getContainingLocation();
            if(left(m,BEGIN,"prep")>0 || sector().getCampaignUI().isShowingDialog()
                || !m.hasIndustry(DRIVE) || !m.getIndustry(DRIVE).isFunctional()
                || (local && (fleet.isInHyperspaceTransition() || fleet.getBattle()!=null))){
                remaining=0;return;
            }
            StarSystemAPI dest=null;
            for(StarSystemAPI sys:sector().getStarSystems())if(sys.getId().equals(mem(m).getString(TO)))dest=sys;
            if(!safe(dest) || dest==m.getStarSystem()){remaining=0;cancel(m);say("Sanctuary destination invalid. Course cancelled.");return;}
            if(local){
                if(remaining<=0){
                    remaining=2.5f;
                    sector().addPing(root,Pings.TRANSVERSE_JUMP);
                    say("Sanctuary charging. Stay within 100 units of the hull to jump with us.");
                }
                remaining=Math.max(0,remaining-dt);
                burst(root,remaining>0);
                if(remaining>0)return;
            }
            remaining=0;
            boolean ride=local && (fleet.getOrbitFocus()==root ||
                Misc.getDistance(fleet,root)<=root.getRadius()+fleet.getRadius()+100f);
            if(!move(m,dest))return;
            cancel(m);mem(m).set(LAST,sector().getClock().getTimestamp());
            if(ride){
                if(fleet.getOrbitFocus()==root)fleet.setOrbit(null);
                fleet.setInteractionTarget(null);
                Vector2f at=Misc.getPointAtRadius(root.getLocation(),root.getRadius()+fleet.getRadius()+100f);
                SectorEntityToken exit=dest.createToken(at.x,at.y);
                sector().doHyperspaceTransition(fleet,fleet,new JumpPointAPI.JumpDestination(exit,null));
            }
            if(ride || fleet.getStarSystem()==dest)burst(root,false);
            say("Sanctuary has arrived in "+dest.getName()+". Drive cooldown: "+(int)p.n("cooldown")+" days.");
        }
        void burst(SectorEntityToken root,boolean inward){
            LocationAPI loc=root.getContainingLocation();
            Vector2f center=new Vector2f(root.getLocation());
            float size=Math.max(150f,root.getRadius());
            if(!inward)loc.addHitParticle(center,new Vector2f(),size*7,1f,1.2f,Color.WHITE);
            int count=inward?4:96;
            for(int i=0;i<count;i++){
                Vector2f dir=Misc.getUnitVectorAtDegreeAngle((float)Math.random()*360);
                float radius=inward?size*(1+remaining):0f;
                Vector2f start=new Vector2f(center.x+radius*dir.x,center.y+radius*dir.y);
                dir.scale(inward?-radius*2:size*4);
                loc.addHitParticle(start,dir,inward?22:44,0.9f,inward?0.5f:0.85f,BLUE);
            }
        }
    }
    // Keep the original entity, market, industry objects and inventory. Never rebuild defenses.
    static boolean move(MarketAPI m,StarSystemAPI dest){
        StarSystemAPI old=m.getStarSystem();
        SectorEntityToken root=m.getPrimaryEntity();
        if(old==null || !safe(dest) || old==dest || root.getContainingLocation()!=old)return false;
        Set<SectorEntityToken> group=new LinkedHashSet<>();
        group.add(root);
        for(SectorEntityToken node:m.getConnectedEntities()){
            if(node==root)continue;
            if(node instanceof PlanetAPI || node.getContainingLocation()!=old || node.getOrbitFocus()!=root){
                say("Sanctuary held. An attached facility cannot move safely.");cancel(m);return false;
            }
            group.add(node);
        }
        for(SectorEntityToken node:new ArrayList<>(group)){
            CampaignFleetAPI guard=Misc.getStationFleet(node);
            if(guard!=null){
                if(guard.getBattle()!=null || guard.getContainingLocation()!=old)return false;
                group.add(guard);
            }
        }
        OrbitAPI previous=root.getOrbit();
        float x=root.getLocation().x,y=root.getLocation().y;
        List<SectorEntityToken> touched=new ArrayList<>();
        try{
            for(SectorEntityToken node:group){
                touched.add(node);old.removeEntity(node);node.setExpired(false);dest.addEntity(node);
                if(node==root)orbit(node,dest);
                else node.setLocation(root.getLocation().x,root.getLocation().y);
            }
            if(home()!=m || m.getPrimaryEntity()!=root || root.getMarket()!=m || m.getStarSystem()!=dest)
                throw new IllegalStateException("Post-jump identity check failed");
            return true;
        }catch(RuntimeException ex){
            Global.getLogger(Sanctuary.class).error("Relocation rolled back",ex);
            for(SectorEntityToken node:touched){
                if(node.getContainingLocation()==dest)dest.removeEntity(node);
                node.setExpired(false);
                if(!old.getAllEntities().contains(node))old.addEntity(node);
                node.setLocation(x,y);
            }
            root.setOrbit(previous);cancel(m);say("Sanctuary jump aborted. Check the game log.");return false;
        }
    }
    public static boolean menu(InteractionDialogAPI d,String op){
        if(!p.on("hq") || d==null || d.getInteractionTarget()==null)return false;
        MarketAPI local=d.getInteractionTarget().getMarket(),m=home();
        boolean officer=owned(m) && m==local && d.getInteractionTarget().getActivePerson()!=null
            && NAV.equals(d.getInteractionTarget().getActivePerson().getId());
        if(op.equals("here"))return officer;
        TextPanelAPI t=d.getTextPanel();
        if(!officer)return false;
        String reason=blocked(m);
        if(reason!=null){t.addPara(reason);return true;}
        List<SectorEntityToken> stars=new ArrayList<>();
        for(StarSystemAPI sys:sector().getStarSystems())if(sys!=m.getStarSystem() && safe(sys))stars.add(sys.getStar());
        if(stars.isEmpty()){t.addPara("No valid destination.");return true;}
        d.showCampaignEntityPicker("Sanctuary - select a star","Destination","Commit fuel",sector().getPlayerFaction(),stars,new Sanctuary(d));
        return true;
    }
    public void pickedEntity(SectorEntityToken star){
        if(star!=null && order(home(),star.getStarSystem()))
            dialog.getTextPanel().addPara("Course set for "+star.getStarSystem().getName()+". Close comms. Stay in close orbit to ride or move away to remain here.");
    }
    public boolean canConfirmSelection(SectorEntityToken star){return star!=null && safe(star.getStarSystem()) && star.getStarSystem()!=home().getStarSystem();}
    public void createInfoText(TooltipMakerAPI t,SectorEntityToken star){
        t.addPara((int)p.n("fuel")+" fleet fuel paid now. "+(int)p.n("prep")+" days preparation, "+(int)p.n("cooldown")+
            " days cooldown. Ring shows fleet range only. Stay within 100 units of the hull to ride.",5);
    }
    public String getMenuItemNameOverrideFor(SectorEntityToken e){return null;}
    public String getSelectedTextOverrideFor(SectorEntityToken e){return null;}
    public void cancelledEntityPicking(){}
    public float getFuelColorAlphaMult(){return 1f;}
    public float getFuelRangeMult(){return 1f;}
    public List<ArrowData> getArrows(){return null;}
    public List<MarkerData> getMarkers(){return null;}
    public Set<StarSystemAPI> getStarSystemsToShow(){return null;}
}


