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
import exerelin.campaign.alliances.AllianceEventListener;
import exerelin.campaign.diplomacy.VassalManager;
import exerelin.campaign.intel.AllianceVoteIntel;
import exerelin.campaign.intel.diplomacy.DiplomacyIntel;
import exerelin.utilities.NexConfig;
import exerelin.utilities.NexFactionConfig;
import exerelin.utilities.NexUtilsReputation;
import java.util.*;
import static upa.Rebels.*;

/**
 * Forms and grows the United Persean Alliance among freed nations (and eventually Independents),
 * warms pairs released by the same former ruler, and keeps Independents out of alliance wars
 * unless directly attacked.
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
        if (enabled()) {
            ensureWatch();
            return;
        }
        // Without the Watch a passed war vote would turn every Independent port hostile, so they leave with the switch.
        exerelin.campaign.alliances.Alliance upa = AllianceManager.getManager() == null ? null : united();
        if (upa != null && upa.getMembersCopy().contains(AllianceRules.IND))
            AllianceManager.leaveAlliance(AllianceRules.IND, true, true);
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

    /** Monthly pass: founds or grows the United Persean Alliance and invites Independents when ready. */
    static void month() {
        if (!enabled() || data() == null) return;
        AllianceManager manager = AllianceManager.getManager();
        if (manager == null || !NexConfig.enableAlliances) return;
        Watch watch = ensureWatch();

        // Scan markets directly so nations freed this month are visible before Nex's 0.5-day live-faction recheck.
        Set<String> activeFactions = new HashSet<>();
        for (MarketAPI m : sector().getEconomy().getMarketsCopy()) {
            if (m != null && !m.isHidden() && m.getFactionId() != null) {
                activeFactions.add(m.getFactionId());
            }
        }
        List<String> livingNations = new ArrayList<>();
        for (int i = 1; i <= NationSlots.COUNT; i++) {
            String slot = NationSlots.id(i);
            if (activeFactions.contains(slot) && sector().getFaction(slot) != null) {
                livingNations.add(slot);
            }
        }

        Map<String, String> existingAllianceByFaction = new HashMap<>();
        for (String id : livingNations) {
            exerelin.campaign.alliances.Alliance a = AllianceManager.getFactionAlliance(id);
            if (a != null) existingAllianceByFaction.put(id, a.getName());
        }
        exerelin.campaign.alliances.Alliance indAlliance = AllianceManager.getFactionAlliance(AllianceRules.IND);
        if (indAlliance != null) existingAllianceByFaction.put(AllianceRules.IND, indAlliance.getName());

        AllianceRules.Relations rel = new AllianceRules.Relations() {
            @Override public float rel(String a, String b) {
                FactionAPI fa = a == null ? null : sector().getFaction(a);
                FactionAPI fb = b == null ? null : sector().getFaction(b);
                return fa == null || fb == null ? 0f : fa.getRelationship(b);
            }
            @Override public boolean hostile(String a, String b) {
                FactionAPI fa = a == null ? null : sector().getFaction(a);
                FactionAPI fb = b == null ? null : sector().getFaction(b);
                return fa != null && fb != null && fa.isHostileTo(b);
            }
        };

        exerelin.campaign.alliances.Alliance upa = united();
        if (upa == null) {
            String[] founders = AllianceRules.pickFounders(null, livingNations, existingAllianceByFaction, rel);
            if (founders != null && founders.length >= 2) {
                upa = AllianceManager.createAlliance(
                    founders[0], founders[1],
                    exerelin.campaign.alliances.Alliance.Alignment.DIPLOMATIC,
                    AllianceRules.NAME
                );
                if (upa != null) {
                    data().unitedId = upa.uuId;
                    for (String m : upa.getMembersCopy()) existingAllianceByFaction.put(m, upa.getName());
                    report(factionName(founders[0]) + " and " + factionName(founders[1]) + " formed the " + AllianceRules.NAME + ".");
                }
            }
        }

        if (upa != null) {
            Set<String> fullMembers = upa.getMembersCopy();
            Set<String> nonVassalAvgMembers = nonVassalMembers(fullMembers);
            List<String> joiners = nonVassalAvgMembers.isEmpty()
                ? AllianceRules.pickJoiners(fullMembers, livingNations, existingAllianceByFaction, averageRelations(upa, rel))
                : AllianceRules.pickJoiners(nonVassalAvgMembers, livingNations, existingAllianceByFaction, rel);
            if (joiners != null) {
                for (String id : joiners) {
                    Set<String> currentMembers = upa.getMembersCopy();
                    if (existingAllianceByFaction.get(id) != null || currentMembers.contains(id)) continue;
                    if (AllianceRules.anyHostile(id, currentMembers, rel) || !upa.isAlignmentCompatible(id)) continue;
                    if (upa.getAverageRelationshipWithFaction(id) < AllianceManager.MIN_RELATIONSHIP_TO_JOIN) continue;
                    manager.joinAlliance(id, upa);
                    for (String m : upa.getMembersCopy()) existingAllianceByFaction.put(m, upa.getName());
                    report(factionName(id) + " joined the " + upa.getName() + ".");
                }
            }

            FactionAPI ind = sector().getFaction(AllianceRules.IND);
            Set<String> membersAfterJoins = upa.getMembersCopy();
            if (AllianceRules.canInviteIndependents(
                    membersAfterJoins,
                    existingAllianceByFaction.get(AllianceRules.IND),
                    ind != null,
                    averageRelations(upa, rel))
                && !AllianceRules.anyHostile(AllianceRules.IND, membersAfterJoins, rel)) {
                // Belt-and-suspenders: joinAlliance checks victory, and non-playable Independents must stay out of liveFactionIds.
                NexFactionConfig cfg = NexConfig.getFactionConfig(AllianceRules.IND);
                if ((cfg == null || !cfg.playableFaction) && SectorManager.isFactionAlive(AllianceRules.IND)) {
                    SectorManager.removeLiveFactionId(AllianceRules.IND);
                }
                if (watch != null) watch.snapshot();
                manager.joinAlliance(AllianceRules.IND, upa);
                existingAllianceByFaction.put(AllianceRules.IND, upa.getName());
                report("Independents joined the " + upa.getName() + ".");
            }
        }
    }

    private static Set<String> nonVassalMembers(Set<String> members) {
        VassalManager vm = VassalManager.getInstance();
        if (vm == null) return members;
        Set<String> out = new HashSet<>();
        for (String m : members) if (!vm.isVassal(m)) out.add(m);
        return out;
    }

    /**
     * Mirrors Nex's Alliance.getAverageRelationshipWithFaction by excluding vassals from the average
     * while preserving full membership for hostility checks and freed-nation counts.
     */
    private static AllianceRules.Relations averageRelations(
            final exerelin.campaign.alliances.Alliance upa, final AllianceRules.Relations base) {
        VassalManager vm = VassalManager.getInstance();
        if (vm == null) return base;
        final Set<String> members = upa.getMembersCopy();
        boolean hasVassal = false;
        for (String m : members) if (vm.isVassal(m)) { hasVassal = true; break; }
        if (!hasVassal) return base;
        return new AllianceRules.Relations() {
            @Override public float rel(String a, String b) {
                if (members.contains(a) && !members.contains(b)) {
                    return sector().getFaction(b) != null ? upa.getAverageRelationshipWithFaction(b) : 0f;
                }
                if (members.contains(b) && !members.contains(a)) {
                    return sector().getFaction(a) != null ? upa.getAverageRelationshipWithFaction(a) : 0f;
                }
                return base.rel(a, b);
            }
            @Override public boolean hostile(String a, String b) {
                return base.hostile(a, b);
            }
        };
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
            if (!enabled() || battle == null) return;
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
