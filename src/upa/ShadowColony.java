package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.DialogCreatorUI;
import com.fs.starfarer.api.campaign.listeners.IndustryOptionProvider;
import com.fs.starfarer.api.campaign.listeners.IndustryOptionProvider.IndustryOptionData;
import com.fs.starfarer.api.campaign.listeners.ListenerManagerAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.characters.AdminData;
import com.fs.starfarer.api.characters.FullName;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import java.awt.Color;
import java.util.*;
import static upa.Rebels.*;

/**
 * The underground side of a world, shown on the real vanilla colony screen.
 *
 * Opening builds a ghost colony for this visit only: a copy of the planet or station far out in the same system (so the
 * screen draws the same world against the same sky) carrying a player-owned market whose structures are the council's
 * facilities (UndergroundFacility). The market is never added to the economy, so it is not one of the player's
 * colonies, earns and costs nothing, and is invisible to Nexerelin. Upgrades are booked by UndergroundFacility.
 * Closing the screen submits new orders from the vanilla queue, then discards the temporary market.
 * Ghosts left behind by a crash are swept on load by sweep(), and again before every save (beforeSave), so a ghost
 * whose removal failed can never be written into a save.
 */
public final class ShadowColony {
    private ShadowColony(){}
    static final String PREFIX="upa_ghost_", KEY="$upa_ghost_of";
    /** True while the ghost is being filled or torn down, so facilities do not report those steps as player orders. */
    static boolean stocking;
    /** The council whose screen is open, for preview instances that are not attached to the ghost market. */
    static Underground open;

    /**
     * While the underground screen is open the whole interface wears the black market's red, and the banner carries
     * the movement's name. Both are presentation-only changes to the player faction's spec, which is never saved,
     * and are put back exactly when the screen closes (and on load, in case a crash interrupted the visit).
     */
    private static Color[] saved;
    private static String savedName,savedLogo;
    /** Saved memory key holding the faction's original name override while the screen is open ("" for none). */
    private static final String BANNER="$upa_banner_original";
    private static final String CREST="$upa_crest_original";
    private static final Color BASE=new Color(220,60,52),BRIGHT=new Color(255,110,96),DARK=new Color(78,12,14,175),
        GRID=new Color(170,36,36,75),SECOND=new Color(190,48,44);

    /*
     * The bottom tab bar (Character ... Command) does not read the faction spec. Each showCore builds a new core UI
     * (CoreUIV2), whose tab buttons are made by the button factory from the public static colours
     * com.fs.starfarer.UIColors.BUTTON_BG_DARK ("buttonBgDark" in settings.json) and BUTTON_TEXT ("buttonText"),
     * copied into each button when it is built (verified with javap on 0.98.5a). So the colours are swapped before
     * showCore and put back when the screen closes; buttons built later (the contact's dialog options) get the originals.
     * These are plain JVM statics: never saved, and reset by the game itself on restart. The class is obfuscated
     * internals, so access is by name through public MethodHandles; if it ever changes the tab bar just stays teal.
     */
    private static final String UI_COLORS="com.fs.starfarer.UIColors";
    private static final String[] TAB_FIELDS={"BUTTON_BG_DARK","BUTTON_TEXT"};
    private static final Color[] TAB_RED={new Color(112,24,22,175),new Color(255,196,186)};
    private static Color[] savedTabs;
    private static void wearRedTabs(){
        try{
            Class<?> ui=Class.forName(UI_COLORS);
            var lookup=java.lang.invoke.MethodHandles.publicLookup();
            Color[] originals=new Color[TAB_FIELDS.length];
            for(int i=0;i<TAB_FIELDS.length;i++)
                originals[i]=(Color)lookup.findStaticGetter(ui,TAB_FIELDS[i],Color.class).invoke();
            // Keep the first originals: a second open without a close must not save red as "original".
            if(savedTabs==null)savedTabs=originals;
            for(int i=0;i<TAB_FIELDS.length;i++)
                lookup.findStaticSetter(ui,TAB_FIELDS[i],Color.class).invoke(TAB_RED[i]);
        }catch(Throwable t){
            Global.getLogger(ShadowColony.class).warn("Rebels: tab bar colours unavailable, it stays in the default theme",t);
            restoreTabs();
        }
    }
    private static void restoreTabs(){
        if(savedTabs==null)return;
        Color[] originals=savedTabs;
        savedTabs=null;
        try{
            Class<?> ui=Class.forName(UI_COLORS);
            var lookup=java.lang.invoke.MethodHandles.publicLookup();
            for(int i=0;i<TAB_FIELDS.length;i++)
                if(originals[i]!=null)lookup.findStaticSetter(ui,TAB_FIELDS[i],Color.class).invoke(originals[i]);
        }catch(Throwable t){
            // Only reachable if the class changed between open and close; the next game start reloads the defaults.
            Global.getLogger(ShadowColony.class).error("Rebels: could not restore the tab bar colours",t);
        }
    }
    /**
     * The game's stockpile panel skips goods marked as outside the economy, and Insurgents carry that mark so no port
     * ever sells them. It comes off only while the red screen is up; every way out of the screen puts it back.
     */
    private static void listInsurgents(boolean on){
        var spec=Global.getSettings().getCommoditySpec("upa_insurgents");
        if(spec==null)return;
        String mark=com.fs.starfarer.api.impl.campaign.ids.Commodities.TAG_NON_ECONOMIC;
        if(on)spec.getTags().remove(mark);else spec.getTags().add(mark);
    }
    private static void wearRed(){
        listInsurgents(true);
        wearRedTabs();
        var spec=sector().getPlayerFaction().getFactionSpec();
        if(saved==null){
            saved=new Color[]{spec.getBaseUIColor(),spec.getBrightUIColor(),spec.getDarkUIColor(),spec.getGridUIColor(),spec.getSecondaryUIColor()};
            savedName=spec.getDisplayName();savedLogo=spec.getLogo();
        }
        // Always the black market's red: it is what tells the player this is the hidden side of the world.
        Color base=BASE;
        spec.setBaseUIColor(base);spec.setBrightUIColor(base.brighter());
        spec.setDarkUIColor(base.darker().darker());spec.setGridUIColor(base);spec.setSecondaryUIColor(base.darker());
        // The banner reads the faction's display-name override, which is saved with the faction: restored on close.
        var pf=sector().getPlayerFaction();
        // A faction the player has named already carries the movement's name and flag.
        var mem=sector().getMemoryWithoutUpdate();
        if(founded()&&pf.getDisplayNameOverride()==null&&!mem.contains(BANNER)){
            spec.setDisplayName(data().name);spec.setLogo(Founding.flag());
            String original=pf.getDisplayNameOverride();
            mem.set(BANNER,original==null?"":original);
            pf.setDisplayNameOverride(data().name);
            String originalCrest=pf.getFactionCrestOverride();
            mem.set(CREST,originalCrest==null?"":originalCrest);
            pf.setFactionCrestOverride(Founding.crest());
        }
    }
    /**
     * Puts back everything the open screen changed outside the ghost: the other mods' industry options (see
     * screenOptions), the tab bar, the banner and the faction colours. Runs on close, on a failed open and on load.
     */
    static void restoreColors(){
        listInsurgents(false);
        // Own guard: a failure putting the option providers back must not leave the interface red.
        try{unscreenOptions();}
        catch(RuntimeException ex){Global.getLogger(ShadowColony.class).error("Rebels: could not restore other mods' industry options",ex);}
        // First, and independent of the faction spec below, so a missing sector can never leave the tab bar red.
        restoreTabs();
        var mem=sector().getMemoryWithoutUpdate();
        // A flag chosen while the screen was open means the player named the faction there. That choice stays.
        if(sector().getPlayerFaction().getFactionLogoOverride()!=null){mem.unset(BANNER);mem.unset(CREST);}
        if(mem.contains(BANNER)){
            String original=mem.getString(BANNER);
            sector().getPlayerFaction().setDisplayNameOverride(original==null||original.isEmpty()?null:original);
            mem.unset(BANNER);
        }
        if(mem.contains(CREST)){
            String original=mem.getString(CREST);
            sector().getPlayerFaction().setFactionCrestOverride(original==null||original.isEmpty()?null:original);
            mem.unset(CREST);
        }
        if(saved==null)return;
        var spec=sector().getPlayerFaction().getFactionSpec();
        spec.setBaseUIColor(saved[0]);spec.setBrightUIColor(saved[1]);spec.setDarkUIColor(saved[2]);spec.setGridUIColor(saved[3]);spec.setSecondaryUIColor(saved[4]);
        if(savedName!=null)spec.setDisplayName(savedName);
        if(savedLogo!=null)spec.setLogo(savedLogo);
        saved=null;savedName=null;savedLogo=null;
    }

    /*
     * Other mods' options on the ghost's structures. Vanilla builds a structure's click menu (marketinfo.o0oo, 0.98.5a)
     * from ListenerUtil.getIndustryOptions, which asks every IndustryOptionProvider in the listener manager and has no
     * per-market filter; the chosen option is dispatched to IndustryOptionData.provider. Two installed providers reach
     * the ghost (verified with javap):
     * - Industrial.Evolution's RelicBuildTimeReductionButtonAdder, "Speed up construction...", offered on any
     *   BaseIndustry that is building, or upgrading with an upgrade spec. The council's project on the ghost is
     *   building (UndergroundFacility.showProgress), so it qualifies. It spends IndEvo relic components
     *   (IndEvo_rare_parts) from the ghost's storage and the player's cargo, never credits or story points, and only
     *   moves the ghost's throwaway progress bar: Underground.remaining is untouched, so the components would be lost
     *   for nothing. With the default allowRemoteIndustryItemManagement=false it is already disabled on the ghost
     *   ("Must be present at colony to manage": the ghost's market id is not the dialog's market), but a setting or
     *   mod that allows remote management would enable it.
     * - GrandColonies' PageMovingOptionProvider, "Move to next Page" (legacy mode), on any player-owned market.
     * While the ghost is open each of these is swapped for a GhostOptionFilter, which answers nothing for the ghost's
     * structures and delegates everything else unchanged, so real colonies keep their options; closing the screen (or
     * a failed open, or a load) puts the originals back. Only providers verified to register themselves as transient
     * are swapped, and they are put back as transient: the listener API cannot tell whether an unknown listener is
     * saved, and guessing wrong would either drop it from saves or write it into them.
     */
    static final String INDEVO_SPEEDUP_COOLDOWN="$IndEvo_reduceBuildTimeCooldown";
    /** Exact class names (javap: each register() calls addListener(provider, true), i.e. transient). */
    private static final Set<String> SCREENED_PROVIDERS=Set.of(
        "indevo.economy.listeners.RelicBuildTimeReductionButtonAdder",
        "grandcolonies.listeners.PageMovingOptionProvider");
    /** Providers swapped out for the open screen, and the listener manager they came from; null when none are. */
    private static List<IndustryOptionProvider> screened;
    private static ListenerManagerAPI screenedIn;

    /** True for the council's structures: those on a ghost market, and upgrade previews that have no market yet. */
    static boolean ghostIndustry(Industry ind){
        return ind instanceof UndergroundFacility||ind!=null&&books(ind.getMarket())!=null;
    }
    /** Swaps the screened providers for filters while the ghost is open. Idempotent within one visit. */
    static void screenOptions(){
        if(screened!=null)return;
        ListenerManagerAPI lm=sector().getListenerManager();
        List<IndustryOptionProvider> out=new ArrayList<>();
        try{
            for(IndustryOptionProvider provider:lm.getListeners(IndustryOptionProvider.class)){
                if(provider==null||provider instanceof GhostOptionFilter||!SCREENED_PROVIDERS.contains(provider.getClass().getName()))continue;
                lm.removeListener(provider);
                // Recorded before the filter goes in, so a failure below still gets the original put back on close.
                out.add(provider);
                lm.addListener(new GhostOptionFilter(provider),true);
            }
        }catch(RuntimeException ex){
            // The screen still opens; the IndEvo cooldown key set on the ghost keeps the speed-up refused.
            Global.getLogger(ShadowColony.class).error("Rebels: could not screen other mods' industry options from the underground screen",ex);
        }finally{screened=out;screenedIn=lm;}
        if(!out.isEmpty())Global.getLogger(ShadowColony.class).info("Rebels: screened "+out.size()+" industry option provider(s) from the underground screen");
    }
    /** Removes the filters and puts the screened providers back, as transient, where they were registered. */
    static void unscreenOptions(){
        List<IndustryOptionProvider> originals=screened;
        ListenerManagerAPI lm=screenedIn;
        screened=null;screenedIn=null;
        if(originals==null)return;
        // A load replaces the sector and its listener manager: the transient filters went with the old one and the
        // other mods register fresh providers, so putting the old instances back would duplicate their options.
        if(sector()==null||lm!=sector().getListenerManager())return;
        for(GhostOptionFilter filter:lm.getListeners(GhostOptionFilter.class))lm.removeListener(filter);
        for(IndustryOptionProvider provider:originals)if(!lm.hasListener(provider))lm.addListener(provider,true);
    }
    /**
     * Stands in for one screened provider while the ghost is open: nothing for the council's structures, the original
     * for everything else. Options it lets through carry the original as their provider, so vanilla dispatches clicks
     * and tooltips straight to it.
     */
    static final class GhostOptionFilter implements IndustryOptionProvider {
        final IndustryOptionProvider inner;
        GhostOptionFilter(IndustryOptionProvider inner){this.inner=inner;}
        @Override public List<IndustryOptionData> getIndustryOptions(Industry ind){
            return ghostIndustry(ind)?null:inner.getIndustryOptions(ind);
        }
        @Override public void createTooltip(IndustryOptionData opt,TooltipMakerAPI tooltip,float width){inner.createTooltip(opt,tooltip,width);}
        @Override public void optionSelected(IndustryOptionData opt,DialogCreatorUI ui){inner.optionSelected(opt,ui);}
        @Override public void addToIndustryTooltip(Industry ind,Industry.IndustryTooltipMode mode,TooltipMakerAPI tooltip,float width,boolean expanded){
            if(!ghostIndustry(ind))inner.addToIndustryTooltip(ind,mode,tooltip,width,expanded);
        }
        @Override public void addToIndustryTooltipIfIndustryNotPresent(Industry ind,Industry.IndustryTooltipMode mode,TooltipMakerAPI tooltip,float width,boolean expanded){
            if(!ghostIndustry(ind))inner.addToIndustryTooltipIfIndustryNotPresent(ind,mode,tooltip,width,expanded);
        }
    }

    /** The council whose ghost this market is, or null for any other market. */
    static Underground books(MarketAPI ghost){
        if(ghost==null||ghost.getId()==null||!ghost.getId().startsWith(PREFIX))return null;
        Object key=ghost.getMemoryWithoutUpdate().get(KEY);
        return key instanceof String s?Underground.byKey(s):null;
    }

    /** Detached previews can read the open books, but never submit orders or cancel a live project. */
    static Underground active(MarketAPI ghost){
        if(stocking||open==null)return null;
        Underground u=books(ghost);
        return u==open&&Board.contact(sector().getEconomy().getMarket(u.market))?u:null;
    }

    /**
     * Opens the ghost colony over the current dialog (the underground chair's conversation). Returns false when this
     * world cannot have one, so the caller falls back.
     */
    public static boolean open(InteractionDialogAPI dialog,MarketAPI m,Runnable restore){
        Underground u=Underground.player(m);
        SectorEntityToken home=m.getPlanetEntity()!=null?m.getPlanetEntity():m.getPrimaryEntity();
        if(u==null||home==null||home.getStarSystem()==null)return false;
        StarSystemAPI system=home.getStarSystem();
        SectorEntityToken ghost=null;
        MarketAPI market=null;
        try{
            String id=PREFIX+m.getId();
            sweep(system);
            ghost=body(system,id,m.getName(),home);
            ghost.addTag(com.fs.starfarer.api.impl.campaign.ids.Tags.NOT_RANDOM_MISSION_TARGET);
            market=Global.getFactory().createMarket(id,m.getName()+" Underground",Math.max(3,m.getSize()));
            market.setFactionId(Factions.PLAYER);
            market.setPlayerOwned(true);
            market.setPrimaryEntity(ghost);
            market.setSurveyLevel(MarketAPI.SurveyLevel.FULL);
            market.setHidden(true);
            // Market.setAdmin -> addPerson -> Person.setMarket. Never give it the real captain:
            // that would pin this temporary market to the campaign after the planet disappears.
            // Show the world's comm-directory chair here, so the person you talk to is the person in the seat.
            // Only name and face are copied onto a fresh person: seating the listed chair itself would move it
            // onto this temporary market. Falls back to the captain's face where no chair is listed yet.
            var captain=sector().getPlayerPerson();
            var listed=Chair.of(m);
            var face=listed!=null?listed:captain;
            var chair=Global.getFactory().createPerson();
            var name=face.getName();
            chair.setName(new FullName(name.getFirst(),name.getLast(),name.getGender()));
            chair.setFaction(Factions.PLAYER);
            chair.setPortraitSprite(face.getPortraitSprite());
            market.setAdmin(chair);
            market.getMemoryWithoutUpdate().set(KEY,u.key());
            // Backstop for screenOptions: Industrial.Evolution reads this key's expiry as the relic speed-up cooldown
            // and refuses the speed-up while it is above zero, so even if its provider is not screened (renamed
            // class, newer version) no relic components can be spent on the ghost. The ghost never advances, so
            // the expiry never runs down, and it is discarded with the ghost.
            market.getMemoryWithoutUpdate().set(INDEVO_SPEEDUP_COOLDOWN,true,3650f);
            ghost.setMarket(market);
            market.addCondition(CouncilStatus.ID);
            Politics front=data().worlds.get(m.getId());
            if(front!=null&&front.war)market.addCondition(CouncilSignal.WAR);
            if(u.exposure>=WardView.VISIBLE_EXPOSURE)market.addCondition(CouncilSignal.RAID);
            if(u.work!=null)market.addCondition(CouncilSignal.BUILD);
            // Only the council's facilities appear in the build menu; vanilla industries honour this tag.
            market.addTag(com.fs.starfarer.api.impl.campaign.ids.Tags.MARKET_NO_INDUSTRIES_ALLOWED);
            stocking=true;
            try{stock(market,u);}finally{stocking=false;}
            cover(market,u);
            market.reapplyIndustries();
            dress(market,u,data().worlds.get(m.getId()));
            wearRed();
            screenOptions();
            ShadowColony.open=u;
            OldCell.visited(m);
            // Taken last, after every change this method makes, so the guard records only the campaign's own state.
            final AdminGuard guard=new AdminGuard(market,chair);
            final SectorEntityToken g=ghost;final MarketAPI gm=market;
            dialog.getVisualPanel().showCore(CoreUITabId.CARGO,ghost,CampaignUIAPI.CoreUITradeMode.NONE,new CoreInteractionListener(){
                @Override public void coreUIDismissed(){
                    Global.getLogger(ShadowColony.class).info("Rebels: underground colony screen closed for "+u.key());
                    try{book(gm,u);}
                    catch(RuntimeException ex){Global.getLogger(ShadowColony.class).error("Rebels: could not book underground orders",ex);}
                    finally{
                        ShadowColony.open=null;
                        try{restoreColors();}
                        finally{
                            // Before remove(): the repair needs the ghost market to still answer who sits on it.
                            try{guard.verify();}
                            catch(RuntimeException ex){Global.getLogger(ShadowColony.class).error("Rebels: could not verify administrators after the underground screen",ex);}
                            finally{
                                remove(g);
                                try{Founding.resolve();Founding.adopt();}
                                catch(RuntimeException ex){Global.getLogger(ShadowColony.class).error("Rebels: could not read the movement's name",ex);}
                                restore.run();
                            }
                        }
                    }
                }
            });
            // Underground labels on the colony screen; presentation only, so any failure leaves vanilla labels.
            try{sector().addTransientScript(new UndergroundLabels());}
            catch(Throwable t){Global.getLogger(ShadowColony.class).warn("Rebels: underground labels unavailable",t);}
            return true;
        }catch(RuntimeException ex){
            Global.getLogger(ShadowColony.class).error("Rebels: the underground colony screen could not open for "+m.getId(),ex);
            ShadowColony.open=null;
            try{restoreColors();}
            finally{if(ghost!=null)remove(ghost);}
            return false;
        }
    }

    /** The station the ghost borrows when the real one's own type cannot be copied safely (see stationType). */
    private static final String PLAIN_STATION="station_side00";
    /**
     * The temporary body the ghost market stands on: the same kind of planet, or the same kind of station. It sits far
     * outside the system's working space, because the screen only needs the body, never a visible map object.
     */
    private static SectorEntityToken body(StarSystemAPI system,String id,String name,SectorEntityToken home){
        if(home instanceof PlanetAPI planet)
            return system.addPlanet(id,system.getCenter(),name,planet.getTypeId(),0,planet.getRadius(),90000,100000);
        var spec=home.getCustomEntitySpec();
        SectorEntityToken station=system.addCustomEntity(id,name,
            stationType(home.getCustomEntityType(),spec==null?null:spec.getPluginClassName(),spec!=null),Factions.PLAYER);
        station.setCircularOrbit(system.getCenter(),0,90000,100000);
        return station;
    }
    /**
     * The real station's own type, so the screen shows the same station. A type that runs its own plugin is not
     * copied: creating a second one would run another mod's setup code for a body that lives only for this visit.
     */
    static String stationType(String type,String plugin,boolean known){
        return known&&type!=null&&!type.isEmpty()&&(plugin==null||plugin.isEmpty())?type:PLAIN_STATION;
    }

    /**
     * Puts every built facility, and the one under construction, on the ghost market, plus the hidden payroll row
     * that carries the fighters' pay into Upkeep/month. Only Facility.BUILT: a retired facility is folded on load
     * (Underground.migrate) and never shown.
     */
    private static void stock(MarketAPI market,Underground u){
        for(Facility f:Facility.BUILT){
            waits(f,u);
            if(u.level(f)<=0&&u.work!=f)continue;
            market.addIndustry(UndergroundFacility.PREFIX+f.name().toLowerCase(Locale.ROOT));
            Industry ind=market.getIndustry(UndergroundFacility.PREFIX+f.name().toLowerCase(Locale.ROOT));
            if(u.work==f&&ind instanceof UndergroundFacility uf)uf.showProgress(u.months(f),u.remaining);
            // Shut by a raid: vanilla's own "Disrupted" bar and tooltip, on the ghost only. The books keep the clock.
            // Not while an upgrade runs, which goes on regardless: vanilla would hide its bar. The tooltip says both.
            else if(ind!=null&&u.level(f)>0&&u.shutDays(f)>0)ind.setDisrupted(u.shutLeft(f));
        }
        payroll(market,u);
    }
    /**
     * A facility ordered from the picker waits in vanilla's construction queue until the screen closes, and its card
     * there shows the days written in industries.csv, not the industry's own. Only this screen uses these entries, so
     * they can carry what this network would really need, as the picker and the finished order do.
     */
    private static void waits(Facility f,Underground u){
        var spec=Global.getSettings().getIndustrySpec(UndergroundFacility.PREFIX+f.name().toLowerCase(Locale.ROOT));
        if(spec!=null)spec.setBuildTime(buildDays(f,u));
    }
    /** Days from the order to the finished facility or level, with the quiet months at the start of a campaign. */
    static float buildDays(Facility f,Underground u){return (u.months(f)+WardView.hold())*30f;}
    /**
     * The payroll row is present exactly while the council has anyone enlisted, so an empty council's bill shows only
     * facility upkeep and no zero line. Hidden from the structure grid (UndergroundFacility.isHidden).
     */
    private static void payroll(MarketAPI market,Underground u){
        boolean want=u.enlisted()>0, has=market.hasIndustry(UndergroundFacility.PAYROLL);
        if(want&&!has)market.addIndustry(UndergroundFacility.PAYROLL);
        else if(!want&&has)market.removeIndustry(UndergroundFacility.PAYROLL,null,false);
    }
    /**
     * Vanilla puts a new structure in the construction queue rather than building it at once, so orders are read
     * from the queue when the screen closes. The first facility the council accepts becomes its project; the
     * council builds one thing at a time, so any further queued orders are refused with the reason.
     */
    private static void book(MarketAPI market,Underground u){
        if(active(market)!=u||u.automatic)return;
        for(var item:new ArrayList<>(market.getConstructionQueue().getItems())){
            if(item==null||item.id==null||!item.id.startsWith(UndergroundFacility.PREFIX))continue;
            String fid=item.id.substring(UndergroundFacility.PREFIX.length());
            if(fid.endsWith(UndergroundFacility.UP))fid=fid.substring(0,fid.length()-UndergroundFacility.UP.length());
            Facility f=WardView.facility(fid.toUpperCase(Locale.ROOT));
            // The payroll row and retired facilities are never offered; a forged or stale queue entry is skipped.
            if(f==null||f.retired)continue;
            String refusal=u.start(f);
            String msg=refusal==null?f.title+" started. "+WardView.eta(u.months(f)):f.title+": "+refusal;
            sector().getCampaignUI().addMessage(msg);
            data().note(market.getName()+" - "+msg);
            Global.getLogger(ShadowColony.class).info("Rebels: underground order "+f+" at "+u.key()+": "+msg);
        }
    }
    /**
     * Points the colony screen's own boxes at the council: Access shows the recruits of the last month (the number a port
     * raises, as a Spaceport raises Accessibility), Growth the world's Loyalty, Fleets the armed share of the reserve, Defenses the trained reserve, Hazard rating the exposure, and the commodities column the
     * hidden stores, read like an armoury (see STORES). Credits/month is the whole monthly bill: each facility's upkeep
     * plus the hidden payroll row's fighters' pay (UndergroundFacility). Each value is set relative to what the ghost
     * already computes, so the box shows exactly the council's number.
     */
    private static void dress(MarketAPI market,Underground u,Politics v){
        // The box prints a percentage; UndergroundLabels takes the sign off, so it has to carry the same digits.
        market.getAccessibilityMod().modifyFlat("upa_support",u.intake/100f-market.getAccessibilityMod().computeEffective(0f),"Recruits last month");
        float exposure=Math.max(0,Math.min(100,u.exposure))/100f;
        market.getHazard().modifyFlat("upa_exposure",exposure-market.getHazardValue(),"Exposure");
        var dyn=market.getStats().getDynamic();
        dyn.getMod(com.fs.starfarer.api.impl.campaign.ids.Stats.GROUND_DEFENSES_MOD).modifyFlat("upa_reserve",u.personnel.reserve,"Reserve");
        // Of the fighters it has, how many could march today: anything under 100% means supplies are short.
        int limit=Math.max(1,u.personnel.reserve);
        dyn.getMod(com.fs.starfarer.api.impl.campaign.ids.Stats.COMBAT_FLEET_SIZE_MULT).modifyFlat("upa_ready",Math.min(1f,u.available()/(float)limit),"Armed and ready");
        // On open an empty store is simply never created, so no blank row appears.
        stores(market,u,false);
    }
    /**
     * The hidden stores column, read like an armoury. Each row borrows a vanilla commodity for its icon:
     * - Militia, crew icon: the locally raised trained reserve (Personnel.militia()).
     * - Marines, marines icon: marines handed over, in the reserve (Personnel.regulars).
     * - Heavy weapons, hand_weapons icon: heavy weapons, two kits each in the books (Underground.kits).
     * - Supplies, supplies icon.
     * - Insurgents, their own icon: recruits trained and armed here, and Gunmen who joined (Personnel.insurgents).
     * - Small arms, their own icon: crates waiting for recruits (Underground.rifles).
     * - Gunmen, their own icon: handed over and still training (Personnel.greenReserve). Not counted again as Insurgents.
     * Militia, Insurgents and marines are the whole reserve, so the rows never count a fighter twice. Fighters committed to a
     * battle are not in the stores (the Reserve tooltip shows them). Labels are for tooltips and docs; the row itself
     * shows only the icon and the count. Order is display intent; the panel orders rows by its own commodity list.
     */
    static final String[][] STORES={{"Militia","crew"},{"Marines","marines"},{"Heavy weapons","hand_weapons"},{"Supplies","supplies"},
        {"Insurgents","upa_insurgents"},{"Small arms",SmallArms.ID},{"Gunmen",Gunmen.ID}};
    /** The count each STORES row shows, by row index. Never negative. */
    static int storeCount(Underground u,int row){
        Personnel p=u.personnel;
        int n=switch(row){
            case 0->p.militia();
            case 1->Math.min(p.regulars(),Math.max(0,p.reserve));
            case 2->u.kits/RaidRules.KITS_PER_WEAPON;
            case 3->u.supplies;
            case 4->p.insurgents-p.greenReserve();
            case 5->u.rifles;
            case 6->p.greenReserve();
            default->throw new IllegalArgumentException("no hidden stores row "+row);
        };
        return Math.max(0,n);
    }
    /**
     * Writes every STORES row. With exact=false (opening) an empty row is never created; with exact=true (restock)
     * every row is written, zero included, so a row that ran dry drops out (the panel hides rows whose count is 0)
     * and a row that filled appears, both while the screen stays open. The crew row once carried the field force and
     * the marines row the whole reserve: both are overwritten here, so nothing stale survives a restock.
     */
    private static void stores(MarketAPI market,Underground u,boolean exact){
        for(int i=0;i<STORES.length;i++){
            int n=storeCount(u,i);
            if(exact||n>0)stock(market,STORES[i][1],n);
        }
    }
    /** Vanilla's bottom-bar counter on any market, or this one already relabelled (see UndergroundLabels.COUNTER_KEY). */
    private static final java.util.regex.Pattern COUNTER=java.util.regex.Pattern.compile("(?:Industries|Facilities): \\d+ / \\d+");
    static boolean facilitiesCounter(String trimmed){return trimmed!=null&&COUNTER.matcher(trimmed).matches();}
    /** "built / sites", the highlighted part of the facilities counter, as the colony screen counts industries. */
    static String facilitiesValue(Underground u){return u.facilitiesBuilt()+" / "+u.sites();}
    /** The whole counter as the ghost's bottom bar shows it. */
    static String facilitiesText(Underground u){return "Facilities: "+facilitiesValue(u);}
    /** The stability box reads as the council's cover (0 to 10). Same modifier id, so a repeat replaces it. */
    private static void cover(MarketAPI market,Underground u){
        market.getStability().modifyFlat("upa_cover",Math.max(0,Math.min(10,u.cover())),"Underground cover");
    }
    /**
     * Brings the open screen up to date after an order changed the books (start, upgrade, cancel), so the hidden
     * stores show what the fund holds now rather than what it held when the screen opened. Every store is written
     * exactly, zero included: skipping zero would leave the old count on screen after the stores ran dry.
     * Runs under stocking so the facilities' reapply cannot be read as a new order. Presentation only: nothing here
     * changes the books, and the ghost is still never in the economy.
     */
    static void restock(MarketAPI ghost,Underground u){
        if(ghost==null||u==null||books(ghost)!=u){
            Global.getLogger(ShadowColony.class).warn("Rebels: restock skipped, "+(ghost==null?"no ghost market":"market "+ghost.getId()+" is not this council's ghost"));
            return;
        }
        boolean was=stocking;
        stocking=true;
        try{
            stores(ghost,u,true);
            cover(ghost,u);
            payroll(ghost,u);
            // The construction signal follows the project: on when work starts, off when it is cancelled.
            boolean building=u.work!=null;
            if(building&&!ghost.hasCondition(CouncilSignal.BUILD))ghost.addCondition(CouncilSignal.BUILD);
            else if(!building&&ghost.hasCondition(CouncilSignal.BUILD))ghost.removeCondition(CouncilSignal.BUILD);
            ghost.reapplyIndustries();
        }catch(RuntimeException ex){
            // The books are already right; only the screen lags until the next open.
            Global.getLogger(ShadowColony.class).warn("Rebels: could not refresh the underground screen for "+u.key(),ex);
        }finally{stocking=was;}
    }
    /**
     * Takes a structure vanilla added to the ghost back off when the council refused the order, so a refused facility
     * never shows as built while the screen stays open. Under stocking, so the removal is not read as a cancellation.
     */
    static void discard(MarketAPI ghost,String industryId){
        if(ghost==null||books(ghost)==null||industryId==null)return;
        boolean was=stocking;
        stocking=true;
        try{
            if(ghost.hasIndustry(industryId))ghost.removeIndustry(industryId,null,false);
        }catch(RuntimeException ex){
            Global.getLogger(ShadowColony.class).warn("Rebels: could not withdraw refused "+industryId+" from the underground screen",ex);
        }finally{stocking=was;}
    }
    /**
     * One row of the commodities column ("Hidden stores"), showing the council's real count.
     *
     * Why it is written this way (CommodityPanel and its row class, javap on 0.98.5a):
     * - The panel lists market.getCommoditiesCopy() and keeps a row only if it is not "nonecon", is primary, and has
     *   getAvailableStat().getBaseValue() > 0 or getMaxDemand() > 0 or getMaxSupply() > 0. A flat modifier never
     *   counts, so the earlier modifyFlat left the column empty; the base value has to carry the number.
     * - The row prints getAvailable() as its label and draws icon groups from CommodityIconCounts. With available,
     *   supply and demand all equal to n, every group but "demand met locally" is zero, so the row reads as n units in
     *   hand instead of n imports plus n surplus.
     * - Only the economy (CommodityMarketData.updateMaxSupplyAndDemand) recomputes supply and demand, and the ghost is
     *   never in the economy, so the values hold for the visit. The ghost's commodities have no shared market data:
     *   getCommodityMarketData() hands the screen a throwaway instance, and export income is 0. Nothing here reaches
     *   a real market, the economy, trade or Nexerelin, and it all goes with the ghost when the screen closes.
     */
    private static void stock(MarketAPI market,String commodity,int n){
        n=Math.max(0,n);
        try{
            var com=market.getCommodityData(commodity);
            if(com==null)throw new IllegalStateException("no commodity data for "+commodity);
            com.getAvailableStat().setBaseValue(n);
            com.setMaxSupply(n);
            com.setMaxDemand(n);
        }catch(RuntimeException ex){
            Global.getLogger(ShadowColony.class).warn("Rebels: could not show "+commodity+" on the underground screen",ex);
        }
    }
    private static void remove(SectorEntityToken ghost){
        stocking=true;
        try{
            MarketAPI market=ghost.getMarket();
            ghost.setMarket(null);
            if(market!=null)market.setPrimaryEntity(null);
            if(ghost.getContainingLocation()!=null)ghost.getContainingLocation().removeEntity(ghost);
        }catch(RuntimeException ex){
            Global.getLogger(ShadowColony.class).error("Rebels: could not remove an underground ghost colony",ex);
        }finally{stocking=false;}
    }
    /** Removes ghosts a crash or reload left behind. Safe to call any time; ghosts are never meant to persist. */
    static void sweep(LocationAPI location){
        for(SectorEntityToken e:new ArrayList<>(location.getAllEntities()))
            if(e.getId()!=null&&e.getId().startsWith(PREFIX))remove(e);
    }
    /**
     * Older builds installed the player as the temporary administrator. The ghost may have been
     * removed from its system already but still be reachable through the captain. Repair only a
     * marked, off-economy ghost. Do not touch real assignments or invent a new one.
     */
    private static void detachLegacyChair(){
        var captain=sector().getPlayerPerson();
        MarketAPI stale=captain.getMarket();
        if(!isGhost(stale))return;
        MarketAPI home=Sanctuary.home(),prior=null;
        for(MarketAPI candidate:markets()){
            // RC10 getAdmin() creates a default person for unstaffed markets. Check membership first.
            if(!candidate.getPeopleCopy().contains(captain)||candidate.getAdmin()!=captain)continue;
            if(prior==null||candidate==home)prior=candidate;
        }
        captain.setMarket(prior);
        Global.getLogger(ShadowColony.class).info("Rebels: detached player from "+stale.getId()
            +", restored market "+(prior==null?"none":prior.getId()));
    }
    /** A marked, off-economy ghost market: the only kind of market the repairs below may touch. */
    static boolean isGhost(MarketAPI m){
        return m!=null&&m.getId()!=null&&m.getId().startsWith(PREFIX)&&!m.isInEconomy()
            &&m.getMemoryWithoutUpdate().contains(KEY);
    }
    /**
     * Releases hired administrators still assigned to a ghost (reachable through vanilla's picker on the Chair
     * portrait before 0.2.1). Their AdminData would otherwise carry the ghost market into every save. Their former
     * colony is not recorded anywhere, so they return to the roster unassigned rather than to a guessed post.
     */
    private static void releaseGhostAdmins(){
        for(AdminData ad:new ArrayList<>(sector().getCharacterData().getAdmins())){
            MarketAPI m=ad==null?null:ad.getMarket();
            if(!isGhost(m))continue;
            PersonAPI person=ad.getPerson();
            ad.setMarket(null);
            if(person!=null&&person.getMarket()==m)person.setMarket(null);
            // Anyone else the ghost still lists (an AI core, a default person) must not point back at it either.
            for(PersonAPI other:m.getPeopleCopy())if(other!=null&&other.getMarket()==m)other.setMarket(null);
            Global.getLogger(ShadowColony.class).warn("Rebels: released administrator "
                +(person==null?"(unnamed)":person.getNameString())+" from underground ghost "+m.getId()
                +"; reassign them from the colony screen");
        }
    }
    /** Ghosts and ghost references that are never meant to outlive a screen visit. Does not touch an open visit. */
    private static void sweepStray(){
        detachLegacyChair();
        releaseGhostAdmins();
        for(StarSystemAPI s:sector().getStarSystems())sweep(s);
    }
    static void sweepAll(){
        open=null;
        restoreColors();
        sweepStray();
    }
    /**
     * Called by Rebels.beforeGameSave. The game is paused while the screen is open, so open is normally null here;
     * a ghost found now is one whose removal failed, and it is removed before the save can serialize it.
     */
    static void beforeSave(){
        if(open!=null){
            // Not reachable with this mod set (no mod saves from inside the colony screen); the close path cleans up.
            Global.getLogger(ShadowColony.class).warn("Rebels: game saved while the underground screen is open for "+open.key()+"; sweep skipped");
            return;
        }
        sweepStray();
    }

    /**
     * Vanilla's administrator picker can be reached from the Chair portrait, because the ghost is player-owned.
     * UndergroundLabels disables that portrait; this guard is the backstop if that lookup ever fails.
     * Through the picker, a hired administrator would be unseated from his real colony (unassignHumanAdmin), seated
     * on the ghost with his AdminData pointing at it, so the next save would carry the ghost; an AI core would be
     * taken out of cargo and lost with the ghost. The guard records who governs what when the screen opens and, if
     * anything moved, puts it back before the ghost is removed.
     */
    static final class AdminGuard{
        private final MarketAPI ghost;
        private final PersonAPI chair, captain;
        private final MarketAPI captainMarket;
        // AdminData has no equals: identity is exactly what is meant.
        private final Map<AdminData,MarketAPI> seats=new IdentityHashMap<>(), homes=new IdentityHashMap<>();
        AdminGuard(MarketAPI ghost,PersonAPI chair){
            this.ghost=ghost;this.chair=chair;
            captain=sector().getPlayerPerson();
            captainMarket=captain==null?null:captain.getMarket();
            for(AdminData ad:sector().getCharacterData().getAdmins()){
                if(ad==null)continue;
                seats.put(ad,ad.getMarket());
                homes.put(ad,ad.getPerson()==null?null:ad.getPerson().getMarket());
            }
        }
        void verify(){
            List<String> moved=new ArrayList<>();
            for(AdminData ad:new ArrayList<>(sector().getCharacterData().getAdmins())){
                if(ad==null)continue;
                if(!seats.containsKey(ad)){if(ad.getMarket()==ghost)moved.add(name(ad)+" (new)");}
                else if(ad.getMarket()!=seats.get(ad))moved.add(name(ad));
            }
            if(captain!=null&&captain.getMarket()!=captainMarket)moved.add("captain");
            List<PersonAPI> seated=ghost.getPeopleCopy();
            if(!seated.contains(chair))moved.add("chair replaced");
            List<String> cores=new ArrayList<>();
            for(PersonAPI p:seated)if(p!=null&&p.isAICore()&&p.getAICoreId()!=null)cores.add(p.getAICoreId());
            if(moved.isEmpty()&&cores.isEmpty())return;
            Global.getLogger(ShadowColony.class).error("Rebels: administrator picker used on the underground ghost "
                +ghost.getId()+" "+moved+(cores.isEmpty()?"":" cores "+cores)+"; restoring");
            // 1. Empty the ghost's seat and roster. setAdmin(null) nulls the sitter's AdminData; the snapshot puts it back.
            ghost.setAdmin(null);
            for(PersonAPI p:ghost.getPeopleCopy())ghost.removePerson(p);
            // 2. Every administrator back where he sat. setAdmin re-seats him (people list and person market).
            for(Map.Entry<AdminData,MarketAPI> e:seats.entrySet()){
                AdminData ad=e.getKey();MarketAPI seat=e.getValue();
                PersonAPI person=ad.getPerson();
                boolean seatedThere=seat==null||person==null||seat.getPeopleCopy().contains(person);
                if(ad.getMarket()==seat&&seatedThere)continue;
                if(seat!=null&&person!=null&&!seatedThere)seat.setAdmin(person);
                ad.setMarket(seat);
            }
            for(Map.Entry<AdminData,MarketAPI> e:homes.entrySet()){
                PersonAPI person=e.getKey().getPerson();
                if(person!=null&&person.getMarket()!=e.getValue())person.setMarket(e.getValue());
            }
            // Any AdminData created during the visit still pointing at the ghost.
            for(AdminData ad:sector().getCharacterData().getAdmins())
                if(ad!=null&&ad.getMarket()==ghost)ad.setMarket(null);
            // 3. Last: re-seating above can displace the captain from a colony he governs by default.
            if(captain!=null&&captain.getMarket()!=captainMarket)captain.setMarket(captainMarket);
            // 4. An AI core taken from cargo goes back to the fleet; the ghost it was installed on is about to vanish.
            for(String core:cores){
                sector().getPlayerFleet().getCargo().addCommodity(core,1);
                Global.getLogger(ShadowColony.class).warn("Rebels: returned "+core+" to the fleet's cargo from the underground ghost");
            }
        }
        private static String name(AdminData ad){return ad.getPerson()==null?"(unnamed)":ad.getPerson().getNameString();}
    }
}
