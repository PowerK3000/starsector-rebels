package upa;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Engine-free decision rules for the United Persean Alliance.
 * Kept free of Starsector and Nexerelin types so AllianceTrial can verify every rule standalone.
 */
final class AllianceRules {
    static final String NAME = "United Persean Alliance";
    static final String IND = "independent";
    static final int IND_MIN_NATIONS = 3;
    /** Matches Starsector RepLevel.FRIENDLY.getMin(). */
    static final float FRIENDLY_MIN = 0.49f;
    /** Matches Starsector RepLevel.WELCOMING.getMin(). */
    static final float WELCOMING_MIN = 0.24f;
    static final float WELCOMING_TARGET = 0.25f;
    /** Matches Nexerelin AllianceManager.HOSTILE_THRESHOLD. */
    static final float HOSTILE_THRESHOLD = 0.49f;

    /**
     * Pairwise relation lookup supplied by the campaign layer or tests.
     * {@code hostile} defaults to {@code <= -HOSTILE_THRESHOLD} so lambdas work cleanly, while campaign adapters can
     * override it to report explicit war/hostility state.
     */
    @FunctionalInterface
    interface Relations {
        float rel(String a, String b);

        default boolean hostile(String a, String b) {
            return rel(a, b) <= -HOSTILE_THRESHOLD;
        }
    }

    /** Canonical symmetric key for a distinct pair of faction IDs. */
    static String pairKey(String a, String b) {
        if (a == null || b == null || a.equals(b)) return null;
        return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
    }

    /**
     * Two freed nations that broke from the same ruler start Welcoming once; weldedPairs prevents re-nudging
     * if their relationship later drifts apart.
     */
    static boolean shouldWelcomeSameRuler(String slotA, String slotB, String rulerA, String rulerB,
                                          Set<String> weldedPairs) {
        if (!NationSlots.contains(slotA) || !NationSlots.contains(slotB)) return false;
        if (rulerA == null || rulerA.isBlank() || !rulerA.equals(rulerB)) return false;
        if (weldedPairs == null) return false;
        String key = pairKey(slotA, slotB);
        return key != null && !weldedPairs.contains(key);
    }

    /** True if factionId is hostile to any other non-null member in members. */
    static boolean anyHostile(String factionId, Collection<String> members, Relations r) {
        if (factionId == null || members == null || r == null) return false;
        for (String member : members) {
            if (member != null && !member.equals(factionId) && r.hostile(factionId, member)) return true;
        }
        return false;
    }

    /** Arithmetic mean relation of factionId toward other non-null members; 0f when empty or null (fail-closed). */
    static float averageRel(String factionId, Collection<String> members, Relations r) {
        if (factionId == null || members == null || r == null) return 0f;
        double sum = 0d;
        int count = 0;
        for (String member : members) {
            if (member != null && !member.equals(factionId)) {
                sum += r.rel(factionId, member);
                count++;
            }
        }
        return count == 0 ? 0f : (float) (sum / count);
    }

    /**
     * Picks the highest-relation unaligned pair of living freed nations to found the single UPA.
     * Returns null when the UPA already exists or no eligible pair reaches FRIENDLY_MIN.
     */
    static String[] pickFounders(String existingUpaName, List<String> livingNations,
                                 Map<String, String> existingAllianceByFaction, Relations r) {
        if (existingUpaName != null || livingNations == null || r == null) return null;
        String[] best = null;
        float bestRel = 0f;
        int n = livingNations.size();
        for (int i = 0; i < n; i++) {
            String a = livingNations.get(i);
            if (!freeNation(a, existingAllianceByFaction)) continue;
            for (int j = i + 1; j < n; j++) {
                String b = livingNations.get(j);
                if (a.equals(b) || !freeNation(b, existingAllianceByFaction)) continue;
                if (r.hostile(a, b)) continue;
                float rel = r.rel(a, b);
                if (rel >= FRIENDLY_MIN && (best == null || rel > bestRel)) {
                    best = new String[] {a, b};
                    bestRel = rel;
                }
            }
        }
        return best;
    }

    /** Returns unaligned living freed nations in list order that are friendly on average and hostile to no member. */
    static List<String> pickJoiners(Set<String> upaMembers, List<String> livingNations,
                                    Map<String, String> existingAllianceByFaction, Relations r) {
        List<String> joiners = new ArrayList<>();
        if (upaMembers == null || upaMembers.isEmpty() || livingNations == null || r == null) return joiners;
        for (String nation : livingNations) {
            if (!freeNation(nation, existingAllianceByFaction)) continue;
            if (upaMembers.contains(nation) || joiners.contains(nation)) continue;
            if (friendlyToAll(nation, upaMembers, r)) joiners.add(nation);
        }
        return joiners;
    }

    /** Counts distinct freed-nation slots, excluding "independent", "player", and major factions. */
    static int countFreedMembers(Collection<String> members) {
        if (members == null || members.isEmpty()) return 0;
        Set<String> freed = new HashSet<>();
        for (String member : members) {
            if (NationSlots.contains(member)) freed.add(member);
        }
        return freed.size();
    }

    /** Independents join only once at least IND_MIN_NATIONS freed nations belong and they are unaligned and friendly. */
    static boolean canInviteIndependents(Collection<String> upaMembers, String indAllianceName,
                                         boolean indExists, Relations r) {
        if (!indExists || upaMembers == null || upaMembers.isEmpty() || r == null) return false;
        if (indAllianceName != null || upaMembers.contains(IND)) return false;
        if (countFreedMembers(upaMembers) < IND_MIN_NATIONS) return false;
        return friendlyToAll(IND, upaMembers, r);
    }

    /** Reverts war hostility dragged in by an alliance vote so Independents sit out unless already hostile or attacked. */
    static boolean shouldRevertVoteHostility(boolean wasHostileBefore, boolean isHostileNow, boolean directlyAttacked) {
        return !wasHostileBefore && isHostileNow && !directlyAttacked;
    }

    /** True when a recorded diplomatic event is between the Independents and one of the powers a vote set against them. */
    static boolean warOnIndependents(Set<String> parties, Collection<String> foes) {
        if (parties == null || foes == null || !parties.contains(IND)) return false;
        for (String foe : foes) if (parties.contains(foe)) return true;
        return false;
    }

    /** Prevents Independent ports from triggering an accidental Nexerelin alliance victory. */
    static boolean countsForVictory(String factionId, boolean playableFaction) {
        return playableFaction && !IND.equals(factionId);
    }

    private static boolean freeNation(String id, Map<String, String> existingAllianceByFaction) {
        return NationSlots.contains(id)
            && (existingAllianceByFaction == null || existingAllianceByFaction.get(id) == null);
    }

    private static boolean friendlyToAll(String factionId, Collection<String> members, Relations r) {
        return !anyHostile(factionId, members, r) && averageRel(factionId, members, r) >= FRIENDLY_MIN;
    }
}
