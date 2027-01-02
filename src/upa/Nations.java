package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import exerelin.campaign.SectorManager;
import exerelin.campaign.intel.groundbattle.GBUtils;
import exerelin.utilities.NexUtilsMarket;
import java.util.*;
import static upa.Rebels.*;

/** Persistent identity for worlds that have won independence. */
final class Nations {
    static final int SLOTS=NationSlots.COUNT;
    /** Faction memory: the world whose rising founded the nation now in this slot. */
    static final String FOUNDER="$upaNationFounder";

    static final class Identity {
        /** The slot this nation holds or last held; empty once another nation has taken it over. */
        String slot;
        String name, article, crest, logo;
        /** The power it last broke from. Null in older saves, which fall back to the world's original owner. */
        String ruler;
        /** The base game flag it flies, 1 to 18 (NationRules.art). 0: none, or not chosen yet. */
        int flag;
        /** The player led the rising and chose the name and flag, so no picture of ours replaces them. */
        boolean led;
        /** A NationCharacter by name. Null in older saves until the next load gives it one. */
        String character;
        /** Its history, for its page. Cycle 0: not free yet. -1: founded before this was kept. */
        int cycle, regained, months;
        float damage;
        /** It won its last battle. False: the war ran out of time and the ruler let go. */
        boolean won;
        /** The powers it broke from first and last, by the names they had then. */
        String from, conqueror;
        /** Its home world by name, for its page: the nation's own name does not contain it. */
        String world;
        /** Which of its character's two pages it has, 1 or 2. 0 in older saves until the next load. */
        int page;
        /** It broke from the Independents, whom its page cannot call a former power. */
        boolean unaligned;
        /** The player accepted the leadership (Leadership). False in older saves. */
        boolean governed;
        /** It has come of age (ComingOfAge): no longer a newborn. False in older saves until it has held the mark again. */
        boolean grown;
        /** Months in a row it has met the mark. */
        int grownMonths;
        /** Powers it gave a reason to notice it early (BeneathNotice). Null until there is one. */
        Set<String> provoked;
        /** Powers whose war with it the protection leaves alone until peace (BeneathNotice). Null until there is one. */
        Set<String> standing;
        /** When the old ruler's truce began (OldRulerTruce). Null when there is none, as for every nation in an older save. */
        Long truceFrom;
        /** The start of the truce this nation broke by attacking. */
        Long broke;
        /** For a nation with no founding year: the cycle its Frontier Rush is counted from. */
        int rushFrom;
        Identity(String slot,String name,String article,String crest,String logo){
            this.slot=slot;this.name=name;this.article=article;this.crest=crest;this.logo=logo;
        }
    }

    static String id(int n){return NationSlots.id(n);}
    static boolean isSlot(String id){return NationSlots.contains(id);}
    static Map<String,Identity> identities(){
        if(data().nations==null)data().nations=new LinkedHashMap<>();
        return data().nations;
    }
    static boolean on(){return p!=null&&p.on("nations")&&data()!=null;}
    /** The nation in this slot, or the last one if nobody has taken the slot since. Null if there is none. */
    static Identity holder(String slot){
        Identity last=null;
        for(var entry:identities().entrySet()){
            Identity candidate=entry.getValue();
            if(candidate==null||!slot.equals(candidate.slot))continue;
            MarketAPI home=sector().getEconomy().getMarket(entry.getKey());
            // Saves from before slots were handed over cleanly can hold two claims; the one that rules its home wins.
            if(home!=null&&slot.equals(home.getFactionId()))return candidate;
            if(last==null)last=candidate;
        }
        return last;
    }
    /** The power this nation broke from, or null: not a nation, no ruler on record, or it left the Independents. */
    static String ruler(String slot){
        if(!on()||!isSlot(slot))return null;
        Identity nation=holder(slot);
        if(nation==null)return null;
        String id=nation.ruler;
        if(id==null)for(var entry:identities().entrySet())if(entry.getValue()==nation){
            MarketAPI home=sector().getEconomy().getMarket(entry.getKey());
            if(home!=null)id=NexUtilsMarket.getOriginalOwner(home);
        }
        return id==null||id.equals(slot)||id.equals(IND)||sector().getFaction(id)==null?null:id;
    }
    /** Is this world's own nation gone from it, with someone else in power? Then its movement fights to bring it back. */
    static boolean occupied(MarketAPI m,String owner){
        if(!on()||m==null)return false;
        Identity nation=identities().get(m.getId());
        return nation!=null&&NationRules.occupied(nation.slot,owner);
    }
    static Set<String> occupied(String exceptMarket){
        Set<String> used=new HashSet<>();
        for(MarketAPI m:markets())if(!m.getId().equals(exceptMarket)&&isSlot(m.getFactionId()))used.add(m.getFactionId());
        return used;
    }
    static String successor(MarketAPI m,Politics v){
        if(!p.on("nations")||m==null||v==null||!"Independence".equals(v.result))return IND;
        Identity old=identities().get(m.getId());
        Set<String> remembered=new HashSet<>();
        for(Identity other:identities().values())if(other!=null&&other!=old)remembered.add(other.slot);
        boolean reassigned=false;
        if(old!=null)for(MarketAPI market:markets())if(old.slot.equals(market.getFactionId())){
            Identity current=identities().get(market.getId());
            if(current!=null&&current!=old&&old.slot.equals(current.slot)){reassigned=true;break;}
        }
        String slot=NationSlots.claim(old==null?null:old.slot,occupied(m.getId()),reassigned,remembered);
        // Missing faction specs in an existing save must preserve the original settlement path.
        return slot!=null&&sector().getFaction(slot)!=null?slot:IND;
    }
    /**
     * Names the nation before the world changes hands, so Nexerelin's own notices carry the name instead of the slot's
     * placeholder. True when this created the identity; the caller withdraws it if the transfer is blocked.
     */
    static boolean prepare(MarketAPI m,String slot){
        if(!p.on("nations")||m==null||!isSlot(slot))return false;
        boolean created=!identities().containsKey(m.getId());
        Identity identity=identify(m,slot);
        // The same nation rising again is still the one others broke from.
        boolean again=!created&&slot.equals(identity.slot);
        if(!occupied(m.getId()).contains(slot))vacate(slot,identity,again);
        identity.slot=slot;
        identity.ruler=m.getFactionId();
        if(!identity.led&&NationFlags.taken(identity))identity.flag=NationFlags.pick(m.getId(),identity);
        apply(identity);
        return created;
    }
    static void withdraw(MarketAPI m,boolean created){
        if(created)identities().remove(m.getId());
        reconcile();
    }
    /** Clears a dead nation's slot for its next holder. A test replaces it, because it needs all of Nexerelin. */
    static java.util.function.Consumer<String> slate=NationSlate::clear;
    /** Nothing of the slot's last nation may pass to the next: not its claim, and not the grudge others hold against it. */
    private static void vacate(String slot,Identity next,boolean again){
        slate.accept(slot);
        Alliance.forget(slot);
        for(Identity other:identities().values())if(other!=null&&other!=next){
            if(slot.equals(other.slot))other.slot="";
            if(!again&&slot.equals(other.ruler))other.ruler=null;
        }
    }
    private static Identity identify(MarketAPI m,String slot){
        Map<String,Identity> all=identities();
        Identity identity=all.get(m.getId());
        if(identity==null){
            Politics v=data().worlds.get(m.getId());
            // An unfinished setup still holds a placeholder name, which is nobody's choice.
            boolean player=led(v)&&!Founding.pending();
            Set<String> taken=new HashSet<>();
            for(Identity other:all.values())if(other!=null)taken.add(other.name);
            // Two factions on the map must not share a name: with colonies of the player's own, the nation is "... of <world>".
            if(player)for(MarketAPI o:markets())if(o.isPlayerOwned()){taken.add(data().name);break;}
            NationCharacter character=character(m,v);
            String name=player?NationRules.chosen(data().name,m.getName(),taken):NationRules.name(m.getName(),m.getId(),character,known(taken));
            String crest=player?Founding.crest():sector().getFaction(IND).getCrest();
            String logo=player?Founding.flag():sector().getFaction(IND).getLogo();
            identity=new Identity(slot,name,player?NationRules.article(name):NationRules.titled(name),crest,logo);
            identity.led=player;identity.character=character.name();
            identity.world=m.getName();identity.page=page(m.getId(),identity);
            if(!player)identity.flag=NationFlags.pick(m.getId(),identity);
            all.put(m.getId(),identity);
        }
        return identity;
    }
    /** With every other faction's name, so that none of ours doubles one from the player's other mods. */
    private static Set<String> known(Set<String> nations){
        Set<String> all=new HashSet<>(nations);
        for(FactionAPI f:sector().getAllFactions())if(!isSlot(f.getId())&&f.getDisplayName()!=null)all.add(f.getDisplayName());
        if(data().name!=null)all.add(data().name);
        return all;
    }
    private static int page(String world,Identity nation){
        int[] living=new int[3];
        for(String slot:occupied(world)){
            Identity other=holder(slot);
            if(other!=null&&other!=nation&&nation.character.equals(other.character)&&other.page>0&&other.page<3)living[other.page]++;
        }
        return NationRules.page(world,living[1],living[2]);
    }
    /** What the war made of this world, given the nations already living. */
    private static NationCharacter character(MarketAPI m,Politics v){
        List<NationCharacter> living=new ArrayList<>();
        for(String slot:occupied(m.getId())){
            Identity other=holder(slot);
            NationCharacter c=other==null?null:NationCharacter.named(other.character);
            if(c!=null)living.add(c);
        }
        return NationCharacter.of(NationProfile.birth(m,v,data().turn),m.getId(),living);
    }
    /** Writes down how this freedom was won. Called once for each, when the world has really changed hands. */
    private static void remember(Identity nation,Politics v){
        int now=sector().getClock().getCycle();
        FactionAPI old=v==null||v.owner==null?null:sector().getFaction(v.owner);
        String power=old==null?null:old.getDisplayNameWithArticle();
        if(nation.cycle!=0){nation.regained=now;nation.conqueror=power;return;}
        nation.cycle=now;nation.from=power;nation.unaligned=old!=null&&IND.equals(old.getId());
        if(v!=null){nation.months=v.age;nation.damage=v.damage;nation.won="Opposition".equals(v.victor);}
    }
    /** The settlement's line of news for a world that is now its own nation, or null. */
    static String news(MarketAPI m){
        Identity nation=on()&&isSlot(m.getFactionId())?identities().get(m.getId()):null;
        return nation==null||!m.getFactionId().equals(nation.slot)?null:NationStory.news(nation,m.getName());
    }
    /** A living Liberator that broke from this world's ruler and can reach the world: it pays for the rising. */
    static String liberator(MarketAPI m){
        if(!on())return null;
        for(String slot:new TreeSet<>(occupied(null)))if(liberates(slot,m.getFactionId())&&Council.source(m,slot)!=null)return slot;
        return null;
    }
    static boolean liberates(String slot,String owner){
        if(!on()||!isSlot(slot)||owner==null||!owner.equals(ruler(slot)))return false;
        Identity nation=holder(slot);
        return nation!=null&&NationCharacter.LIBERATOR.name().equals(nation.character)
            &&!allied.test(slot,owner)&&!OldRulerTruce.holds(slot,owner);
    }
    /** A test replaces it, because it needs Nexerelin's settings. */
    static java.util.function.BiPredicate<String,String> allied=(a,b)->exerelin.campaign.AllianceManager.areFactionsAllied(a,b);
    /** Hands a nation's character to the game. A test replaces it, because it needs all of Nexerelin. */
    static java.util.function.BiConsumer<String,Identity> profile=NationProfile::apply;
    static java.util.function.Consumer<String> plain=NationProfile::blank;
    /** Factions at war with everybody. A test replaces it, because it needs Nexerelin's settings. */
    static java.util.function.Predicate<String> outlaw=id->{
        var config=exerelin.utilities.NexConfig.getFactionConfig(id);
        return exerelin.utilities.NexUtilsFaction.isFactionHostileToAll(id)||config!=null&&!config.playableFaction;
    };
    /** Where a new nation starts with another faction: neutral, but pirates, the Remnant and their kind are its enemies too. */
    static float opening(String other){
        FactionAPI independents=sector().getFaction(IND);
        if(independents==null||IND.equals(other)||com.fs.starfarer.api.impl.campaign.ids.Factions.PLAYER.equals(other)||isSlot(other))return 0;
        return independents.isHostileTo(other)&&outlaw.test(other)?independents.getRelationship(other):0;
    }
    /** At open war, a little past the line, so one kind word doesn't end it; and merely on bad terms. */
    static final float WAR=-.6f, BITTER=-.25f;
    /**
     * How a freed world stands with the power it left. Beaten in battle, the old ruler is at war with it and comes for
     * its world; a ruler that let go when the war ran out of time is only on bad terms. Never warms anything. The
     * Independents rule nothing as one power, so a world that leaves them starts no war with all the others.
     */
    static void grudge(String winner,Politics v){
        FactionAPI free=sector().getFaction(winner);
        if(free==null||v==null||v.owner==null||winner.equals(v.owner)||IND.equals(v.owner)||IND.equals(winner)||allied.test(winner,v.owner))return;
        float floor="Opposition".equals(v.victor)&&!OldRulerTruce.holds(winner,v.owner)?WAR:BITTER;
        if(free.getRelationship(v.owner)>floor)free.setRelationship(v.owner,floor);
    }
    static void transferred(MarketAPI m,String slot){
        if(!p.on("nations")||m==null||!isSlot(slot)||!slot.equals(m.getFactionId()))return;
        Identity identity=identify(m,slot);
        identity.slot=slot;
        remember(identity,data().worlds.get(m.getId()));
        apply(identity);
        // Born now only if this is the one world it has.
        if(!occupied(m.getId()).contains(slot)){
            // Born or reborn: the enemies the last one made are not this one's.
            identity.provoked=null;identity.standing=null;
        }
        if(!occupied(m.getId()).contains(slot))OldRulerTruce.begin(identity,data().worlds.get(m.getId()));
        NationFlags.offer();
        // A fresh state starts cautiously neutral towards everyone but its former ruler.
        FactionAPI nation=sector().getFaction(slot);
        if(nation!=null&&!m.getId().equals(nation.getMemoryWithoutUpdate().getString(FOUNDER))){
            for(FactionAPI other:sector().getAllFactions()){
                String id=other.getId();
                if(id.equals(slot)||isSlot(id))continue;
                nation.setRelationship(id,id.equals(IND)?.15f:opening(id));
            }
            nation.getMemoryWithoutUpdate().set(FOUNDER,m.getId());
        }
        grudge(slot,data().worlds.get(m.getId()));
        Alliance.freed(slot);
    }
    /**
     * Fighters who survived the rising join the new garrison: they leave the network's books and make good garrison
     * damage in Nexerelin's own figure, which it already lowers for half the column that won (GroundBattleIntel.endBattle).
     */
    static void garrison(MarketAPI m,Politics v){
        int counted=v.veterans;v.veterans=0;
        if(!p.on("nations")||!isSlot(m.getFactionId()))return;
        Underground u=Underground.leading(m,v);
        if(u==null||u.personnel.reserve<=0)return;
        float gap=GBUtils.getGarrisonDamageMemory(m),full=0,fighter=0;
        if(gap>0)try{
            full=GBUtils.estimateTotalDefenderStrength(m,sector().getFaction(Uprising.RESISTANCE),false);
            fighter=Raids.militia();
        }catch(RuntimeException ex){
            // Only the fighters Nexerelin has already counted join then; the damage heals at its own pace.
            Global.getLogger(Nations.class).error("Rebels: could not estimate the new garrison at "+m.getId(),ex);
        }
        NationRules.Join join=NationRules.join(u.personnel.reserve,counted,gap,full,fighter);
        int joined=u.personnel.demobilize(join.fighters());
        if(join.relief()>0)GBUtils.setGarrisonDamageMemory(m,Math.max(0,gap-join.relief()));
        if(joined>0)data().note(String.format("%,d",joined)+(joined==1?" fighter has":" fighters have")+" joined the garrison of "
            +m.getFaction().getDisplayNameWithArticle()+".");
    }
    private static void apply(Identity identity){
        FactionAPI f=sector().getFaction(identity.slot);
        if(f==null)return;
        f.setDisplayNameOverride(identity.name);
        f.setDisplayNameWithArticleOverride(identity.article);
        NationNames.Name known=identity.led?null:NationNames.of(identity.name);
        f.setDisplayIsOrAreOverride(known!=null&&known.plural()?"are":null);
        boolean own=!identity.led&&identity.flag>0&&Art.nation(identity.flag);
        f.setFactionCrestOverride(own?NationRules.art(identity.flag,true):identity.crest);
        f.setFactionLogoOverride(own?NationRules.art(identity.flag,false):identity.logo);
        f.setShowInIntelTab(true);
        profile.accept(identity.slot,identity);
    }
    static void restore(){
        // Whatever the switch says: the slots exist as factions either way, Nexerelin's respawns draw from every
        // faction not alive, and one would invade in the name of an empty slot.
        for(int n=1;n<=SLOTS;n++)SectorManager.DO_NOT_RESPAWN_FACTIONS.add(id(n));
        if(!p.on("nations")){NationFlags.offer();return;}
        String neutral=sector().getFaction(IND).getLogo();
        for(int n=1;n<=SLOTS;n++){
            FactionAPI f=sector().getFaction(id(n));
            if(f==null)continue;
            f.setShowInIntelTab(false);
            plain.accept(id(n));
        }
        // Nations founded before flags were numbered: the Independents' flag meant that nobody had chosen one.
        for(var entry:identities().entrySet()){
            Identity identity=entry.getValue();
            if(identity==null)continue;
            // Nations from before characters and histories: read what is left of the war, and claim no date.
            if(identity.cycle==0)identity.cycle=-1;
            MarketAPI home=sector().getEconomy().getMarket(entry.getKey());
            if(identity.character==null&&home!=null){
                // Under occupation the record is of the conqueror's rule, not of the war that founded the nation.
                Politics war=data().worlds.get(entry.getKey());
                identity.character=character(home,war!=null&&identity.slot.equals(war.owner)?war:null).name();
            }
            if(identity.from==null&&identity.ruler!=null&&sector().getFaction(identity.ruler)!=null)
                identity.from=sector().getFaction(identity.ruler).getDisplayNameWithArticle();
            if(identity.world==null&&home!=null)identity.world=home.getName();
            if(identity.from!=null&&identity.from.equals(sector().getFaction(IND).getDisplayNameWithArticle()))identity.unaligned=true;
            if(identity.page==0&&identity.character!=null)identity.page=page(entry.getKey(),identity);
            if(identity.led||identity.flag!=0)continue;
            if(Objects.equals(neutral,identity.logo))identity.flag=NationFlags.pick(entry.getKey(),identity);
            else identity.led=true;
        }
        reconcile();
    }
    static void reconcile(){
        if(!p.on("nations"))return;
        Set<String> active=occupied(null);
        for(int n=1;n<=SLOTS;n++){
            String slot=id(n);FactionAPI f=sector().getFaction(slot);
            if(f==null)continue;
            if(!active.contains(slot)){
                Identity fallen=holder(slot);
                // A fallen nation keeps its name until the slot is given away: news of its end is still on screen.
                if(fallen!=null)apply(fallen);
                else{
                    f.setDisplayNameOverride(null);f.setDisplayNameWithArticleOverride(null);f.setDisplayIsOrAreOverride(null);
                    f.setFactionCrestOverride(null);f.setFactionLogoOverride(null);
                }
                f.setShowInIntelTab(false);
                f.getMemoryWithoutUpdate().unset(FOUNDER);
            }
        }
        for(String slot:active){
            Identity current=holder(slot);
            if(current!=null)apply(current);
        }
        NationFlags.offer();
    }
}
