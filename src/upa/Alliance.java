package upa;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.campaign.BaseCampaignEventListener;
import com.fs.starfarer.api.campaign.BattleAPI;
import com.fs.starfarer.api.campaign.CampaignEventListener;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.RepLevel;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.util.Misc;
import exerelin.campaign.AllianceManager;
import exerelin.campaign.PlayerFactionStore;
import exerelin.campaign.SectorManager;
import exerelin.campaign.ai.StrategicDefManager;
import exerelin.campaign.diplomacy.VassalManager;
import exerelin.campaign.intel.diplomacy.AllianceOfferIntel;
import com.fs.starfarer.api.Global;
import exerelin.campaign.alliances.AllianceEventListener;
import exerelin.campaign.intel.AllianceVoteIntel;
import exerelin.campaign.intel.diplomacy.DiplomacyIntel;
import exerelin.utilities.NexConfig;
import exerelin.utilities.NexFactionConfig;
import exerelin.utilities.NexUtilsFaction;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import exerelin.utilities.NexUtilsReputation;
import java.util.*;
import static upa.Rebels.*;

/**
 * Alliances among freed nations come from inclination (AllianceRules): every pair of powers leans together or apart
 * as events push them, one asks and the other may refuse, and a member that stops wanting it leaves. There can be
 * several, or none. The first bears the name United Persean Alliance. The player never decides; standing with the
 * members and between them is what moves it. Also warms pairs released by the same former ruler, and keeps
 * Independents out of the United Persean Alliance's wars unless directly attacked.
 */
final class Alliance {
    static boolean enabled() {
        return p != null && p.on("alliance") && p.on("nations");
    }

    private static Set<String> welded() {
        State s = data();
        if (s.weldedPairs == null) s.weldedPairs = new HashSet<>();
        return s.weldedPairs;
    }

    static void onLoad() {
        if (data() == null) return;
        holdNexerelin();
        if (enabled()) {
            keepExisting();
            ensureWatch();
            return;
        }
        // Without the Watch a passed war vote would turn every Independent port hostile, so they leave with the switch.
        exerelin.campaign.alliances.Alliance upa = AllianceManager.getManager() == null ? null : united();
        if (upa != null && upa.getMembersCopy().contains(AllianceRules.IND))
            AllianceManager.leaveAlliance(AllianceRules.IND, true, true);
    }

    /**
     * Nexerelin's strategic AI makes alliances through one action, named in its config. Swapped for ours, which asks
     * both sides first. The swap lasts as long as the game is running and passes everything through with the switch off.
     */
    private static void holdNexerelin() {
        try {
            var def = StrategicDefManager.getActionDef("enterAlliance");
            if (def == null) Global.getLogger(Alliance.class).error("Rebels: Nexerelin has no enterAlliance action; its AI can ally free nations unasked.");
            else def.classPath = NationAllianceAction.class.getName();
        } catch (Throwable e) {
            Global.getLogger(Alliance.class).error("Rebels: could not hold Nexerelin's alliance action", e);
        }
    }

    /** Alliances a save already had when consent arrived are kept: nobody in them walks out over cooling feelings. */
    private static void keepExisting() {
        War.Book book = War.book();
        if (book.alliancesSeen || AllianceManager.getManager() == null) return;
        for (exerelin.campaign.alliances.Alliance a : AllianceManager.getAllianceList())
            for (String m : a.getMembersCopy())
                if (NationSlots.contains(m))
                    for (String other : a.getMembersCopy()) if (!other.equals(m)) bond(m, other).old = true;
        book.alliancesSeen = true;
    }

    /** The living alliance Rebels founded, whatever its members call it now; null when there is none. */
    static exerelin.campaign.alliances.Alliance united() {
        State s = data();
        exerelin.campaign.alliances.Alliance named = null;
        // Only the list is trusted: Nexerelin's name and id lookups go on returning alliances that have ended.
        for (exerelin.campaign.alliances.Alliance a : AllianceManager.getAllianceList()) {
            if (a.getMembersCopy().isEmpty()) continue;
            if (s.unitedId != null && s.unitedId.equals(a.uuId)) return a;
            if (AllianceRules.NAME.equals(a.getName())) named = a;
        }
        // A save from before ids were kept, or an alliance that ended and was founded again.
        s.unitedId = named == null ? null : named.uuId;
        return named;
    }

    /** The slot is about to pass to another nation, which must be able to earn its own welcomes. */
    static void forget(String slot) {
        State s = data();
        if (s != null) War.book().bonds().keySet().removeIf(k -> k.startsWith(slot + "|") || k.endsWith("|" + slot));
        if (s != null && s.weldedPairs != null)
            s.weldedPairs.removeIf(k -> k.startsWith(slot + "|") || k.endsWith("|" + slot));
    }

    /** Warms the new nation once towards every other that broke from the same ruler. Runs after its relations are set. */
    static void freed(String slot) {
        if (!enabled() || data() == null || !NationSlots.contains(slot)) return;
        FactionAPI nation = sector().getFaction(slot);
        String ruler = Nations.ruler(slot);
        if (nation == null || ruler == null) return;
        Set<String> welded = welded();
        for (int i = 1; i <= NationSlots.COUNT; i++) {
            String other = NationSlots.id(i);
            if (!AllianceRules.shouldWelcomeSameRuler(slot, other, ruler, Nations.ruler(other), welded)) continue;
            if (sector().getFaction(other) == null) continue;
            welded.add(AllianceRules.pairKey(slot, other));
            nation.ensureAtWorst(other, RepLevel.WELCOMING);
        }
    }

    /** What two powers remember of each other. Saved in War.Book; a field left 0 means never. */
    static final class Bond {
        float pull;
        boolean known, old;
        int friendMonths, aidTurn, brokenTurn, refusedTurn;
    }

    private static Bond bond(String a, String b) {
        return War.book().bonds().computeIfAbsent(AllianceRules.pairKey(a, b), k -> new Bond());
    }
    private static int age(int turn) {
        return turn <= 0 ? -1 : Math.max(0, data().turn - turn);
    }

    /** Living free nations: read from the markets, so one freed this month is seen before Nex's own recheck. */
    private static List<String> living() {
        Set<String> active = new HashSet<>();
        for (MarketAPI m : sector().getEconomy().getMarketsCopy())
            if (m != null && !m.isHidden() && m.getFactionId() != null) active.add(m.getFactionId());
        List<String> out = new ArrayList<>();
        for (int i = 1; i <= NationSlots.COUNT; i++) {
            String slot = NationSlots.id(i);
            if (active.contains(slot) && sector().getFaction(slot) != null) out.add(slot);
        }
        return out;
    }

    /** Everything a month's judgment needs, gathered once. */
    private static final class Month implements AllianceRules.Ground {
        final List<String> nations = living();
        final List<exerelin.campaign.alliances.Alliance> alliances = new ArrayList<>();
        final List<List<String>> blocs = new ArrayList<>();
        final Map<String, Integer> worlds = new HashMap<>();
        final Map<String, SectorEntityToken> prize = new HashMap<>();
        final List<String> powers = new ArrayList<>();

        Month() {
            for (exerelin.campaign.alliances.Alliance a : AllianceManager.getAllianceList()) {
                if (a.getMembersCopy().isEmpty()) continue;
                alliances.add(a);
                blocs.add(new ArrayList<>(new TreeSet<>(a.getMembersCopy())));
            }
            for (MarketAPI m : sector().getEconomy().getMarketsCopy())
                if (m != null && !m.isHidden() && m.getFactionId() != null) worlds.merge(m.getFactionId(), 1, Integer::sum);
            for (String id : worlds.keySet())
                if (sector().getFaction(id) != null && !NexUtilsFaction.isPirateFaction(id) && !AllianceRules.IND.equals(id))
                    powers.add(id);
            Collections.sort(powers);
        }

        @Override public List<String> nations() { return nations; }
        @Override public List<List<String>> blocs() { return blocs; }
        @Override public float temper(String id) {
            if (!NationSlots.contains(id)) return 0;
            Nations.Identity nation = Nations.holder(id);
            return AllianceRules.temper(nation == null ? null : nation.character, worlds.getOrDefault(id, 0));
        }
        @Override public boolean hostile(String a, String b) {
            FactionAPI f = sector().getFaction(a);
            return f != null && sector().getFaction(b) != null && f.isHostileTo(b);
        }
        @Override public float pull(String a, String b) {
            Bond known = War.book().bonds().get(AllianceRules.pairKey(a, b));
            return known != null && known.known ? known.pull : AllianceRules.target(facts(a, b));
        }
        @Override public boolean tied(String id) {
            VassalManager vassals = VassalManager.getInstance();
            return vassals != null && vassals.isVassal(id);
        }
        @Override public boolean fits(String asker, int bloc) {
            return AllianceManager.isAlignmentCompatible(asker, alliances.get(bloc));
        }
        @Override public boolean bound(String id, int bloc) {
            for (String other : blocs.get(bloc)) {
                Bond known = War.book().bonds().get(AllianceRules.pairKey(id, other));
                if (known != null && known.old) return true;
            }
            return false;
        }
        @Override public boolean cooling(String asker, String other) {
            Bond known = War.book().bonds().get(AllianceRules.pairKey(asker, other));
            return known != null && known.refusedTurn > 0 && age(known.refusedTurn) < AllianceRules.COOLDOWN;
        }

        /** The power both are at war with, the one a player would name first; null when there is none. */
        String sharedFoe(String a, String b) {
            for (String id : powers)
                if (!id.equals(a) && !id.equals(b) && hostile(a, id) && hostile(b, id)) return id;
            return hostile(a, Factions.PLAYER) && hostile(b, Factions.PLAYER) ? Factions.PLAYER : null;
        }
        /** The nearest empty world worth settling to a power's first world; null for a power with none near. */
        SectorEntityToken prize(String id) {
            if (prize.containsKey(id)) return prize.get(id);
            SectorEntityToken home = null, best = null;
            for (MarketAPI m : sector().getEconomy().getMarketsCopy())
                if (id.equals(m.getFactionId()) && !m.isHidden() && m.getPrimaryEntity() != null) {
                    home = m.getPrimaryEntity();
                    break;
                }
            float near = 10;
            if (home != null) for (StarSystemAPI system : sector().getStarSystems()) {
                float d = Misc.getDistanceLY(home.getLocationInHyperspace(), system.getLocation());
                if (d >= near) continue;
                for (PlanetAPI planet : system.getPlanets()) {
                    MarketAPI m = planet.getMarket();
                    if (planet.isStar() || m == null || !m.isPlanetConditionMarketOnly() || m.getHazardValue() > 1.5f) continue;
                    near = d;
                    best = planet;
                    break;
                }
            }
            prize.put(id, best);
            return best;
        }
        boolean sameRuler(String a, String b) {
            String mine = Nations.ruler(a);
            return mine != null && mine.equals(Nations.ruler(b));
        }
        AllianceRules.Facts facts(String a, String b) {
            Bond bond = War.book().bonds().get(AllianceRules.pairKey(a, b));
            FactionAPI f = sector().getFaction(a), player = sector().getPlayerFaction();
            SectorEntityToken mine = NationSlots.contains(a) && NationSlots.contains(b) ? prize(a) : null;
            return new AllianceRules.Facts(sameRuler(a, b), sharedFoe(a, b) != null,
                bond == null ? -1 : age(bond.aidTurn), f == null ? 0 : f.getRelationship(b),
                bond == null ? 0 : bond.friendMonths, mine != null && mine == prize(b),
                bond == null ? -1 : age(bond.brokenTurn),
                player.isAtWorst(a, RepLevel.WELCOMING) && player.isAtWorst(b, RepLevel.WELCOMING), hostile(a, b));
        }
        /** Every pair a decision can turn on: nations with each other, with the Independents and with anyone allied. */
        Set<String> others() {
            Set<String> out = new LinkedHashSet<>(nations);
            if (sector().getFaction(AllianceRules.IND) != null) out.add(AllianceRules.IND);
            for (List<String> bloc : blocs) out.addAll(bloc);
            out.addAll(powers);
            out.remove(Factions.PLAYER);
            return out;
        }
        /** Moves every pair a month closer to what events justify. */
        void feel(java.util.Random dice) {
            Set<String> seen = new HashSet<>();
            for (String a : nations) for (String b : others()) {
                String key = AllianceRules.pairKey(a, b);
                if (key == null || !seen.add(key) || sector().getFaction(b) == null) continue;
                Bond bond = bond(a, b);
                bond.friendMonths = sector().getFaction(a).getRelationship(b) >= AllianceRules.WELCOMING_MIN
                    ? bond.friendMonths + 1 : 0;
                float target = AllianceRules.target(facts(a, b));
                if (!bond.known) {
                    // Allies from before this was kept stay as willing as they were.
                    int in = AllianceRules.blocOf(blocs, a);
                    bond.pull = in >= 0 && blocs.get(in).contains(b) ? Math.max(target, AllianceRules.ASK) : AllianceRules.BASE;
                    bond.known = true;
                }
                bond.pull = AllianceRules.drift(bond.pull, target, dice.nextFloat());
            }
        }
    }

    /** Monthly pass: feelings move, then at most one power asks, or walks out. */
    static void month() {
        if (!enabled() || data() == null) return;
        AllianceManager manager = AllianceManager.getManager();
        if (manager == null || !NexConfig.enableAlliances) return;
        Watch watch = ensureWatch();
        Month now = new Month();
        if (now.nations.isEmpty()) return;
        java.util.Random dice = SpaceRules.dice("alliances", data().turn, 60);
        now.feel(dice);
        AllianceBoard.install();
        AllianceRules.Move move = AllianceRules.decide(now, dice);
        if (move != null) carry(manager, now, move);
        inviteIndependents(manager, watch);
    }

    private static void carry(AllianceManager manager, Month now, AllianceRules.Move move) {
        String a = factionName(move.a());
        exerelin.campaign.alliances.Alliance bloc = move.bloc() < 0 ? null : now.alliances.get(move.bloc());
        switch (move.kind()) {
            case LEAVE -> {
                for (String m : now.blocs.get(move.bloc())) if (!m.equals(move.a())) bond(move.a(), m).brokenTurn = data().turn;
                String name = bloc.getName();
                manager.leaveAlliance(move.a(), bloc, false, true);
                report(a + " has left the " + name + ". Its partners call it a broken promise.");
            }
            case REFUSED -> {
                bond(move.a(), move.b()).refusedTurn = data().turn;
                report(bloc == null ? a + " asked " + factionName(move.b()) + " to stand with it. The answer was no."
                    : a + " asked to join the " + bloc.getName() + ". The answer was no.");
            }
            case FOUND -> {
                friends(move.a(), List.of(move.b()));
                // The first of them carries the name; any other is named the way Nexerelin names alliances.
                var made = united() == null
                    ? AllianceManager.createAlliance(move.a(), move.b(), exerelin.campaign.alliances.Alliance.Alignment.DIPLOMATIC, AllianceRules.NAME)
                    : AllianceManager.createAlliance(move.a(), move.b(), exerelin.campaign.alliances.Alliance.Alignment.DIPLOMATIC);
                if (made == null) return;
                if (AllianceRules.NAME.equals(made.getName())) data().unitedId = made.uuId;
                report(a + " asked " + factionName(move.b()) + " to stand with it, and together they formed the " + made.getName() + ".");
            }
            case JOIN -> {
                if (bloc.requirePlayerApproval()) {
                    offer(now, move, bloc);
                    return;
                }
                friends(move.a(), now.blocs.get(move.bloc()));
                manager.joinAlliance(move.a(), bloc);
                report(a + " asked to join the " + bloc.getName() + " and was welcomed.");
            }
        }
    }
    /** The player's alliance is the player's to open: ask through Nexerelin's own offer, at most once in a while. */
    private static void offer(Month now, AllianceRules.Move move, exerelin.campaign.alliances.Alliance bloc) {
        FactionAPI asker = sector().getFaction(move.a());
        if (asker == null || !NexConfig.npcAllianceOffers
                || asker.getMemoryWithoutUpdate().getBoolean(AllianceOfferIntel.MEM_KEY_COOLDOWN)) return;
        for (String m : now.blocs.get(move.bloc())) if (!m.equals(move.a())) bond(move.a(), m).refusedTurn = data().turn;
        new AllianceOfferIntel(move.a(), bloc, null).init();
    }

    /** Allies are friends: without this Nexerelin would put a new member straight back out. */
    private static void friends(String id, List<String> others) {
        FactionAPI f = sector().getFaction(id);
        if (f != null) for (String other : others) if (!other.equals(id)) f.ensureAtWorst(other, RepLevel.FRIENDLY);
    }

    private static void inviteIndependents(AllianceManager manager, Watch watch) {
        exerelin.campaign.alliances.Alliance upa = united();
        FactionAPI ind = sector().getFaction(AllianceRules.IND);
        if (upa == null || ind == null || AllianceManager.getFactionAlliance(AllianceRules.IND) != null) return;
        Month now = new Month();
        List<String> members = new ArrayList<>(upa.getMembersCopy());
        boolean reason = false;
        for (String m : members) {
            AllianceRules.Facts f = now.facts(AllianceRules.IND, m);
            if (f.hostile()) return;
            reason |= f.sharedFear() || f.aidAge() >= 0 && f.aidAge() <= AllianceRules.AID_MEMORY || f.friendMonths() >= 12;
        }
        if (!AllianceRules.independentsJoin(members, reason, AllianceRules.will(now, AllianceRules.IND, members))) return;
        // joinAlliance checks victory, and non-playable Independents must stay out of liveFactionIds.
        NexFactionConfig cfg = NexConfig.getFactionConfig(AllianceRules.IND);
        if ((cfg == null || !cfg.playableFaction) && SectorManager.isFactionAlive(AllianceRules.IND))
            SectorManager.removeLiveFactionId(AllianceRules.IND);
        if (watch != null) watch.snapshot();
        friends(AllianceRules.IND, members);
        manager.joinAlliance(AllianceRules.IND, upa);
        report("Independents joined the " + upa.getName() + ".");
    }

    /** Whether two powers want each other enough for the first to ask and the second to agree. */
    static boolean inclined(String a, String b) {
        return enabled() && data() != null && consents(List.of(a), List.of(b), false);
    }

    /** The same judgment for whole sides. With the feature off, Nexerelin decides as it always did. */
    static boolean consents(Collection<String> askers, Collection<String> asked, boolean playerAsks) {
        if (!enabled() || data() == null) return true;
        return AllianceRules.consents(new Month(), askers, asked, playerAsks);
    }

    /** One line per nation that leans somewhere, with why, in words. */
    static List<String> leanings() {
        List<String> out = new ArrayList<>();
        if (!enabled() || data() == null) return out;
        Month now = new Month();
        for (String id : now.nations) {
            String best = null;
            float most = -1;
            for (String other : now.nations) {
                if (other.equals(id)) continue;
                float pull = now.pull(id, other);
                if (pull > most) { most = pull; best = other; }
            }
            if (best == null) continue;
            float will = most + now.temper(id);
            String how = will >= AllianceRules.ASK ? " would stand with " : will >= AllianceRules.LEAVE ? " is warming to " : " is cool toward ";
            if (now.hostile(id, best)) how = " is at war with ";
            var bloc = AllianceManager.getFactionAlliance(id);
            StringBuilder line = new StringBuilder(factionName(id)
                + (bloc == null ? "" : ", of the " + bloc.getName() + ",") + how + factionName(best) + ".");
            AllianceRules.Facts f = now.facts(id, best);
            if (f.sameRuler()) line.append(" They broke from the same ruler.");
            String foe = now.sharedFoe(id, best);
            if (foe != null) line.append(Factions.PLAYER.equals(foe) ? " Both are at war with you." : " Both are at war with " + factionName(foe) + ".");
            if (f.aidAge() >= 0 && f.aidAge() <= AllianceRules.AID_MEMORY) line.append(" Their fleets have fought side by side.");
            if (f.friendMonths() >= 12) line.append(" They have been friends a long while.");
            if (f.sameWorld()) line.append(" Both want to settle " + now.prize(id).getName() + ".");
            if (f.brokenAge() >= 0 && f.brokenAge() <= AllianceRules.BROKEN_MEMORY) line.append(" A promise between them was broken.");
            if (f.playerFriend()) line.append(" You are on good terms with both, which helps.");
            Nations.Identity nation = Nations.holder(id);
            String kind = nation == null ? null : nation.character;
            if ("RECLUSE".equals(kind)) line.append(" It would rather be left alone.");
            if ("FEDERALIST".equals(kind) || "LIBERATOR".equals(kind)) line.append(" Its government looks for company.");
            if (now.worlds.getOrDefault(id, 0) >= 3) line.append(" It is strong enough to stand alone.");
            out.add(line.toString());
        }
        return out;
    }

    /** Free nations whose fleets fought on the same side remember it. */
    private static void sidedWith(List<CampaignFleetAPI> fleets) {
        Set<String> ids = new TreeSet<>();
        for (CampaignFleetAPI f : fleets) if (f != null && f.getFaction() != null) ids.add(f.getFaction().getId());
        for (String a : ids) {
            if (!NationSlots.contains(a)) continue;
            for (String b : ids) if (!a.equals(b) && !Factions.PLAYER.equals(b)) bond(a, b).aidTurn = Math.max(1, data().turn);
        }
    }

    private static String factionName(String id) {
        FactionAPI f = id == null ? null : sector().getFaction(id);
        return f == null ? String.valueOf(id) : Misc.ucFirst(f.getDisplayName());
    }

    private static void report(String msg) {
        State s = data();
        if (s != null) s.note(msg);
        say(msg);
    }

    private static Watch findWatch() {
        for (CampaignEventListener l : sector().getAllListeners()) {
            if (l instanceof Watch) return (Watch) l;
        }
        for (Watch w : sector().getListenerManager().getListeners(Watch.class)) {
            return w;
        }
        for (EveryFrameScript s : sector().getTransientScripts()) {
            if (s instanceof Watch) return (Watch) s;
        }
        return null;
    }

    private static Watch ensureWatch() {
        Watch w = findWatch();
        boolean created = w == null;
        if (created) w = new Watch();

        boolean inAll = false;
        for (CampaignEventListener l : sector().getAllListeners()) {
            if (l instanceof Watch) { inAll = true; break; }
        }
        if (!inAll) sector().addTransientListener(w);
        if (!sector().getListenerManager().hasListenerOfClass(Watch.class)) {
            sector().getListenerManager().addListener(w, true);
        }
        if (!sector().hasTransientScript(Watch.class)) {
            sector().addTransientScript(w);
        }
        if (created) w.snapshot();
        return w;
    }

    /** Transient watcher that keeps Independents out of vote-induced alliance wars unless directly attacked. */
    static final class Watch extends BaseCampaignEventListener implements AllianceEventListener, EveryFrameScript {
        transient final Map<String, Float> indSnap = new HashMap<>();
        transient final Set<String> indDirectFoes = new HashSet<>();
        transient Float pendingPlayerRestore = null;
        /** Relations a war vote may have dragged down, and what they were. Settled one frame later, see settle(). */
        transient final Map<String, Float> dragged = new HashMap<>();
        transient final Set<Object> declaredBefore = Collections.newSetFromMap(new IdentityHashMap<>());

        Watch() {
            super(false);
        }

        void snapshot() {
            FactionAPI ind = sector().getFaction(AllianceRules.IND);
            if (ind == null) return;
            indSnap.clear();
            for (FactionAPI f : sector().getAllFactions()) {
                if (f == null) continue;
                String fid = f.getId();
                if (AllianceRules.IND.equals(fid)) continue;
                indSnap.put(fid, ind.getRelationship(fid));
            }
            indDirectFoes.removeIf(fid -> !ind.isHostileTo(fid));
        }

        @Override public boolean isDone() {
            return !enabled();
        }

        @Override public boolean runWhilePaused() {
            return false;
        }

        @Override public void advance(float amount) {
            if (!enabled()) return;
            pendingPlayerRestore = null;
            settle();
            snapshot();
        }

        /**
         * A vote does not say which member the war began with. Nexerelin records that war just after the vote, so by the
         * next frame it is known: if it names the Independents they were attacked and stay at war with everyone the vote
         * brought in; if not, they were only dragged along and go back to where they stood.
         */
        private void settle() {
            if (dragged.isEmpty()) return;
            FactionAPI ind = sector().getFaction(AllianceRules.IND);
            boolean attacked = false;
            for (EveryFrameScript s : sector().getScripts()) {
                if (!(s instanceof DiplomacyIntel) || declaredBefore.contains(s)) continue;
                Set<String> parties = ((DiplomacyIntel) s).getIntelTags(null);
                if (AllianceRules.warOnIndependents(parties, dragged.keySet())) attacked = true;
            }
            if (ind != null) for (Map.Entry<String, Float> e : dragged.entrySet()) {
                if (!ind.isHostileTo(e.getKey())) continue;
                if (attacked) indDirectFoes.add(e.getKey());
                else ind.setRelationship(e.getKey(), e.getValue());
            }
            dragged.clear();
            declaredBefore.clear();
        }

        @Override public void reportEconomyTick(int iterIndex) {
            if (!enabled()) return;
            snapshot();
        }

        @Override public void reportBattleFinished(CampaignFleetAPI winner, BattleAPI battle) {
            if (!enabled() || data() == null || battle == null) return;
            sidedWith(sideFleets(battle.getSideOne(), battle.getSnapshotSideOne()));
            sidedWith(sideFleets(battle.getSideTwo(), battle.getSnapshotSideTwo()));
            FactionAPI ind = sector().getFaction(AllianceRules.IND);
            if (ind == null) return;

            List<CampaignFleetAPI> sideOne = sideFleets(battle.getSideOne(), battle.getSnapshotSideOne());
            List<CampaignFleetAPI> sideTwo = sideFleets(battle.getSideTwo(), battle.getSnapshotSideTwo());
            if (hasInd(sideOne)) recordOpposingFoes(ind, sideTwo);
            if (hasInd(sideTwo)) recordOpposingFoes(ind, sideOne);
            snapshot();
        }

        private static List<CampaignFleetAPI> sideFleets(List<CampaignFleetAPI> live, List<CampaignFleetAPI> snap) {
            List<CampaignFleetAPI> out = new ArrayList<>();
            if (live != null) out.addAll(live);
            if (snap != null) for (CampaignFleetAPI f : snap) if (f != null && !out.contains(f)) out.add(f);
            return out;
        }

        private static boolean hasInd(List<CampaignFleetAPI> fleets) {
            for (CampaignFleetAPI f : fleets) {
                if (f != null && f.getFaction() != null && AllianceRules.IND.equals(f.getFaction().getId())) return true;
            }
            return false;
        }

        private void recordOpposingFoes(FactionAPI ind, List<CampaignFleetAPI> opposing) {
            String aligned = PlayerFactionStore.getPlayerFactionId();
            for (CampaignFleetAPI f : opposing) {
                if (f == null || f.getFaction() == null) continue;
                String raw = f.getFaction().getId();
                if (AllianceRules.IND.equals(raw)) continue;
                if (f.getFaction().isPlayerFaction()) {
                    if (aligned != null && !AllianceRules.IND.equals(aligned) && ind.isHostileTo(aligned)) {
                        indDirectFoes.add(aligned);
                    }
                    if (ind.isHostileTo(Factions.PLAYER)) {
                        indDirectFoes.add(Factions.PLAYER);
                    }
                } else if (ind.isHostileTo(raw)) {
                    indDirectFoes.add(raw);
                }
            }
        }

        @Override public void reportPlayerReputationChange(String factionId, float delta) {
            if (!enabled()) return;
            if (AllianceRules.IND.equals(factionId)) {
                FactionAPI ind = sector().getFaction(AllianceRules.IND);
                String aligned = PlayerFactionStore.getPlayerFactionId();
                if (ind != null && pendingPlayerRestore != null && delta < 0) {
                    float newRel = Math.max(-1f, Math.min(1f, pendingPlayerRestore + delta));
                    if (RepLevel.getLevelFor(newRel).isAtBest(RepLevel.HOSTILE)) {
                        ind.setRelationship(Factions.PLAYER, newRel);
                        indDirectFoes.add(Factions.PLAYER);
                        if (aligned != null && !Factions.PLAYER.equals(aligned) && !AllianceRules.IND.equals(aligned)) {
                            indDirectFoes.add(aligned);
                            if (NexConfig.syncPlayerRelationsWithCommisioner) {
                                NexUtilsReputation.syncFactionRelationshipToPlayer(aligned, AllianceRules.IND);
                            }
                        }
                    }
                } else if (ind != null && delta < 0 && ind.isHostileTo(Factions.PLAYER)) {
                    indDirectFoes.add(Factions.PLAYER);
                    if (aligned != null && !Factions.PLAYER.equals(aligned) && !AllianceRules.IND.equals(aligned)
                            && (ind.isHostileTo(aligned) || NexConfig.syncPlayerRelationsWithCommisioner)) {
                        indDirectFoes.add(aligned);
                    }
                }
            }
            pendingPlayerRestore = null;
            snapshot();
        }

        @Override public void reportAllianceVote(exerelin.campaign.alliances.Alliance alliance, AllianceVoteIntel intel) {
            if (!enabled() || alliance == null) return;
            if (alliance != united()) return;
            Set<String> members = alliance.getMembersCopy();
            if (!members.contains(AllianceRules.IND)) return;
            FactionAPI ind = sector().getFaction(AllianceRules.IND);
            if (ind == null) return;

            String aligned = PlayerFactionStore.getPlayerFactionId();
            if (dragged.isEmpty()) {
                declaredBefore.clear();
                for (EveryFrameScript s : sector().getScripts()) if (s instanceof DiplomacyIntel) declaredBefore.add(s);
            }
            for (FactionAPI f : sector().getAllFactions()) {
                if (f == null) continue;
                String fid = f.getId();
                if (AllianceRules.IND.equals(fid) || members.contains(fid)) continue;
                Float prev = indSnap.get(fid);
                boolean wasHostile = prev != null && RepLevel.getLevelFor(prev).isAtBest(RepLevel.HOSTILE);
                boolean nowHostile = ind.isHostileTo(fid);
                if (AllianceRules.shouldRevertVoteHostility(wasHostile, nowHostile, indDirectFoes.contains(fid))) {
                    float restore = prev != null ? prev : 0f;
                    // The player's own attacks settle at once below; a war between other powers waits for its record.
                    if (!Factions.PLAYER.equals(fid) && !fid.equals(aligned)) {
                        dragged.putIfAbsent(fid, restore);
                        continue;
                    }
                    ind.setRelationship(fid, restore);
                    if (Factions.PLAYER.equals(fid)) {
                        pendingPlayerRestore = restore;
                    }
                    // Nexerelin syncs the commissioned player to their commissioner inside adjustRelations; revert player too
                    // and hold pendingPlayerRestore in case this vote fired inside a direct player attack on Independents.
                    if (fid.equals(aligned) && !Factions.PLAYER.equals(aligned)) {
                        Float prevPlayer = indSnap.get(Factions.PLAYER);
                        if (prevPlayer != null && !RepLevel.getLevelFor(prevPlayer).isAtBest(RepLevel.HOSTILE)
                                && ind.isHostileTo(Factions.PLAYER)) {
                            ind.setRelationship(Factions.PLAYER, prevPlayer);
                            pendingPlayerRestore = prevPlayer;
                        }
                    }
                }
            }
        }

        @Override public void reportAllianceFormed(exerelin.campaign.alliances.Alliance alliance, FactionAPI f1, FactionAPI f2) {}
        @Override public void reportFactionJoinedAlliance(exerelin.campaign.alliances.Alliance alliance, FactionAPI f) {}
        @Override public void reportFactionLeftAlliance(exerelin.campaign.alliances.Alliance alliance, FactionAPI f) {}
        /** Absorbed by another power's alliance, it is no longer the free worlds' own, and the Independents did not sign up. */
        @Override public void reportAlliancesMerged(exerelin.campaign.alliances.Alliance into, exerelin.campaign.alliances.Alliance other) {
            State s = data();
            if (!enabled() || s == null || into == null || other == null || !other.uuId.equals(s.unitedId)) return;
            s.unitedId = null;
            if (into.getMembersCopy().contains(AllianceRules.IND)) AllianceManager.leaveAlliance(AllianceRules.IND, false, true);
        }
        @Override public void reportAllianceDissolved(exerelin.campaign.alliances.Alliance alliance) {}
    }
}
