package de.quest.party;

import java.util.Map;
import java.util.LinkedHashSet;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import de.quest.quest.story.StoryLane;

/** NBT codec for party membership, shared sessions, pending offers, and reconnect grace. */
public final class QuestPartyPersistence {
    private QuestPartyPersistence() {}

    /** Future/damaged lane data must never be rebuilt by this reader. */
    public static boolean storyLanesWritable(CompoundTag root) {
        if (root == null || root.isEmpty()) return true;
        if (root.contains("parties") && !(root.get("parties") instanceof ListTag)) return false;
        for (var raw : root.getListOrEmpty("parties")) {
            if (!(raw instanceof CompoundTag party)) return false;
            if (!party.contains("storyLaneFormat")) {
                if (party.contains("kingdomStory") || party.contains("kingdomStoryOffers")
                        || party.contains("story") && !validLane(party, "story", null)
                        || party.contains("storyOffers") && !validOffers(party, "storyOffers", null)) return false;
                continue;
            }
            if (!(party.get("storyLaneFormat") instanceof net.minecraft.nbt.IntTag)
                    || party.getIntOr("storyLaneFormat", -1) != 1
                    || !validLane(party, "story", StoryLane.CORE)
                    || !validLane(party, "kingdomStory", StoryLane.KINGDOM)
                    || !validOffers(party, "storyOffers", StoryLane.CORE)
                    || !validOffers(party, "kingdomStoryOffers", StoryLane.KINGDOM)) return false;
        }
        return true;
    }

    private static boolean validLane(CompoundTag party, String key, StoryLane lane) {
        if (!(party.get(key) instanceof CompoundTag session)) return false;
        if (session.isEmpty()) return true;
        return validStoryIdentity(session, lane)
                && session.get("ints") instanceof ListTag && session.get("flags") instanceof ListTag
                && session.get("synced") instanceof ListTag;
    }

    private static boolean validOffers(CompoundTag party, String key, StoryLane lane) {
        if (!(party.get(key) instanceof ListTag list)) return false;
        var recipients = new java.util.HashSet<UUID>();
        for (var raw : list) {
            if (!(raw instanceof CompoundTag offer) || !validStoryIdentity(offer, lane)) return false;
            UUID target = parseUuid(offer.getStringOr("target", ""));
            if (target == null || !recipients.add(target)
                    || offer.contains("source") && parseUuid(offer.getStringOr("source", "")) == null) return false;
        }
        return true;
    }

    private static boolean validStoryIdentity(CompoundTag record, StoryLane lane) {
        String id = record.getStringOr("questId", "");
        var arc = QuestPartySessions.parseStoryType(id);
        int chapter = QuestPartySessions.parseStoryChapter(id);
        return arc != null && (lane == null || StoryLane.forArc(arc) == lane)
                && chapter >= 0 && chapter < arc.chapterCount()
                && id.equals(QuestPartySessions.storySessionId(arc, chapter))
                && record.get("revision") instanceof net.minecraft.nbt.LongTag
                && record.getLongOr("revision", Long.MIN_VALUE) == chapter;
    }

    static void read(CompoundTag root,
                     Map<UUID, PartyRuntime> partiesById,
                     Map<UUID, UUID> partyByMember,
                     Map<UUID, PartyInvite> invitesByTarget) {
        if (root == null || root.isEmpty() || !storyLanesWritable(root)) return;
        ListTag parties = root.getListOrEmpty("parties");
        for (int i = 0; i < parties.size(); i++) {
            CompoundTag partyNbt = parties.getCompoundOrEmpty(i);
            UUID partyId = parseUuid(partyNbt.getStringOr("id", ""));
            UUID leaderId = parseUuid(partyNbt.getStringOr("leader", ""));
            if (partyId == null || leaderId == null || partiesById.containsKey(partyId)) continue;

            PartyRuntime party = new PartyRuntime(partyId, leaderId);
            LinkedHashSet<UUID> acceptedMembers = new LinkedHashSet<>();
            ListTag members = partyNbt.getListOrEmpty("members");
            for (int memberIndex = 0; memberIndex < members.size(); memberIndex++) {
                UUID memberId = parseUuid(members.getCompoundOrEmpty(memberIndex).getStringOr("id", ""));
                if (memberId == null || partyByMember.containsKey(memberId)) continue;
                acceptedMembers.add(memberId);
            }
            if (acceptedMembers.isEmpty()) continue;
            party.members().addAll(acceptedMembers);
            for(int index=0;index<members.size();index++) {
                var member=members.getCompoundOrEmpty(index);
                party.rememberName(parseUuid(member.getStringOr("id","")),member.getStringOr("name",""));
            }
            if (!party.members().contains(leaderId)) party.setLeaderId(party.members().iterator().next());

            readSharedSession(partyNbt.getCompoundOrEmpty("daily"), party.daily());
            readSharedSession(partyNbt.getCompoundOrEmpty("weekly"), party.weekly());
            readSharedSession(partyNbt.getCompoundOrEmpty("story"), party.story());
            readSharedSession(partyNbt.getCompoundOrEmpty("pilgrim"), party.pilgrim());
            readOfferMap(partyNbt.getListOrEmpty("dailyOffers"), party.dailyOffers());
            readOfferMap(partyNbt.getListOrEmpty("weeklyOffers"), party.weeklyOffers());
            readOfferMap(partyNbt.getListOrEmpty("storyOffers"), party.storyOffers());
            if (!partyNbt.contains("storyLaneFormat")) {
                if (isKingdomStory(party.story().questId())) {
                    readSharedSession(partyNbt.getCompoundOrEmpty("story"), party.kingdomStory());
                    party.story().clear();
                }
                for (var entry : party.storyOffers().entrySet()) {
                    if (isKingdomStory(entry.getValue().questId()))
                        party.kingdomStoryOffers().put(entry.getKey(), entry.getValue());
                }
                party.storyOffers().entrySet().removeIf(entry ->
                        isKingdomStory(entry.getValue().questId()));
            } else {
                readSharedSession(partyNbt.getCompoundOrEmpty("kingdomStory"), party.kingdomStory());
                readOfferMap(partyNbt.getListOrEmpty("kingdomStoryOffers"), party.kingdomStoryOffers());
            }
            readOfferMap(partyNbt.getListOrEmpty("pilgrimOffers"), party.pilgrimOffers());
            readDisconnectMap(partyNbt.getListOrEmpty("disconnects"), party.disconnectDeadlines());
            sanitizePartyRuntime(party);
            partiesById.put(partyId, party);
            acceptedMembers.forEach(memberId -> partyByMember.put(memberId, partyId));
        }

        ListTag invites = root.getListOrEmpty("invites");
        for (int i = 0; i < invites.size(); i++) {
            CompoundTag inviteNbt = invites.getCompoundOrEmpty(i);
            UUID targetId = parseUuid(inviteNbt.getStringOr("target", ""));
            UUID partyId = parseUuid(inviteNbt.getStringOr("party", ""));
            UUID inviterId = parseUuid(inviteNbt.getStringOr("inviter", ""));
            long expiresAt = inviteNbt.getLongOr("expiresAt", 0L);
            if (targetId != null && partyId != null && inviterId != null && expiresAt > 0L
                    && partiesById.containsKey(partyId) && partyId.equals(partyByMember.get(inviterId))
                    && !partyByMember.containsKey(targetId)) {
                invitesByTarget.put(targetId, new PartyInvite(partyId, inviterId, expiresAt));
            }
        }
    }

    private static boolean isKingdomStory(String questId) {
        return StoryLane.forArc(QuestPartySessions.parseStoryType(questId)) == StoryLane.KINGDOM;
    }

    private static void sanitizePartyRuntime(PartyRuntime party) {
        party.daily().syncedMembers().retainAll(party.members());
        party.weekly().syncedMembers().retainAll(party.members());
        party.story().syncedMembers().retainAll(party.members());
        party.kingdomStory().syncedMembers().retainAll(party.members());
        party.pilgrim().syncedMembers().retainAll(party.members());
        party.dailyOffers().keySet().retainAll(party.members());
        party.weeklyOffers().keySet().retainAll(party.members());
        party.storyOffers().keySet().retainAll(party.members());
        party.kingdomStoryOffers().keySet().retainAll(party.members());
        party.pilgrimOffers().keySet().retainAll(party.members());
        party.disconnectDeadlines().keySet().retainAll(party.members());
        party.memberNames().keySet().retainAll(party.members());
    }

    static CompoundTag write(Map<UUID, PartyRuntime> partiesById,
                             Map<UUID, PartyInvite> invitesByTarget) {
        CompoundTag root = new CompoundTag();
        ListTag parties = new ListTag();
        for (PartyRuntime party : partiesById.values()) {
            CompoundTag partyNbt = new CompoundTag();
            partyNbt.putString("id", party.id().toString());
            partyNbt.putString("leader", party.leaderId().toString());
            ListTag members = new ListTag();
            for (UUID memberId : party.members()) {
                CompoundTag memberNbt = new CompoundTag();
                memberNbt.putString("id", memberId.toString());
                String name=party.memberNames().get(memberId);
                if(name!=null) memberNbt.putString("name",name);
                members.add(memberNbt);
            }
            partyNbt.put("members", members);
            partyNbt.put("daily", writeSharedSession(party.daily()));
            partyNbt.put("weekly", writeSharedSession(party.weekly()));
            partyNbt.put("story", writeSharedSession(party.story()));
            partyNbt.putInt("storyLaneFormat", 1);
            partyNbt.put("kingdomStory", writeSharedSession(party.kingdomStory()));
            partyNbt.put("pilgrim", writeSharedSession(party.pilgrim()));
            partyNbt.put("dailyOffers", writeOfferMap(party.dailyOffers()));
            partyNbt.put("weeklyOffers", writeOfferMap(party.weeklyOffers()));
            partyNbt.put("storyOffers", writeOfferMap(party.storyOffers()));
            partyNbt.put("kingdomStoryOffers", writeOfferMap(party.kingdomStoryOffers()));
            partyNbt.put("pilgrimOffers", writeOfferMap(party.pilgrimOffers()));
            partyNbt.put("disconnects", writeDisconnectMap(party.disconnectDeadlines()));
            parties.add(partyNbt);
        }
        root.put("parties", parties);

        ListTag invites = new ListTag();
        for (var entry : invitesByTarget.entrySet()) {
            PartyInvite invite = entry.getValue();
            CompoundTag inviteNbt = new CompoundTag();
            inviteNbt.putString("target", entry.getKey().toString());
            inviteNbt.putString("party", invite.partyId().toString());
            inviteNbt.putString("inviter", invite.inviterId().toString());
            inviteNbt.putLong("expiresAt", invite.expiresAtMillis());
            invites.add(inviteNbt);
        }
        root.put("invites", invites);
        return root;
    }

    private static CompoundTag writeSharedSession(SharedQuestRuntime session) {
        CompoundTag sessionNbt = new CompoundTag();
        if (session == null || session.questId() == null) return sessionNbt;
        sessionNbt.putString("questId", session.questId());
        sessionNbt.putLong("revision", session.revision());
        ListTag ints = new ListTag();
        for (var entry : session.intState().entrySet()) {
            CompoundTag item = new CompoundTag();
            item.putString("key", entry.getKey());
            item.putInt("value", entry.getValue());
            ints.add(item);
        }
        sessionNbt.put("ints", ints);
        ListTag flags = new ListTag();
        for (String flag : session.flags()) {
            CompoundTag item = new CompoundTag();
            item.putString("key", flag);
            flags.add(item);
        }
        sessionNbt.put("flags", flags);
        ListTag synced = new ListTag();
        for (UUID memberId : session.syncedMembers()) {
            CompoundTag item = new CompoundTag();
            item.putString("id", memberId.toString());
            synced.add(item);
        }
        sessionNbt.put("synced", synced);
        return sessionNbt;
    }

    private static void readSharedSession(CompoundTag sessionNbt, SharedQuestRuntime session) {
        if (session == null || sessionNbt == null || sessionNbt.isEmpty()) return;
        String questId = sessionNbt.getStringOr("questId", "");
        long revision = sessionNbt.getLongOr("revision", Long.MIN_VALUE);
        if (questId.isEmpty() || revision == Long.MIN_VALUE) return;
        session.bind(questId, revision);
        for (CompoundTag item : compounds(sessionNbt.getListOrEmpty("ints"))) {
            session.setInt(item.getStringOr("key", ""), item.getIntOr("value", 0));
        }
        for (CompoundTag item : compounds(sessionNbt.getListOrEmpty("flags"))) {
            String key = item.getStringOr("key", "");
            if (!key.isEmpty()) session.setFlag(key, true);
        }
        for (CompoundTag item : compounds(sessionNbt.getListOrEmpty("synced"))) {
            UUID memberId = parseUuid(item.getStringOr("id", ""));
            if (memberId != null) session.markSynced(memberId);
        }
    }

    private static ListTag writeOfferMap(Map<UUID, QuestJoinOffer> offers) {
        ListTag list = new ListTag();
        for (var entry : offers.entrySet()) {
            CompoundTag item = new CompoundTag();
            item.putString("target", entry.getKey().toString());
            item.putString("questId", entry.getValue().questId());
            item.putLong("revision", entry.getValue().revision());
            if (entry.getValue().sourceId() != null) item.putString("source", entry.getValue().sourceId().toString());
            list.add(item);
        }
        return list;
    }

    private static void readOfferMap(ListTag list, Map<UUID, QuestJoinOffer> offers) {
        for (CompoundTag item : compounds(list)) {
            UUID targetId = parseUuid(item.getStringOr("target", ""));
            String questId = item.getStringOr("questId", "");
            long revision = item.getLongOr("revision", Long.MIN_VALUE);
            UUID sourceId = parseUuid(item.getStringOr("source", ""));
            if (targetId != null && !questId.isEmpty() && revision != Long.MIN_VALUE) {
                offers.put(targetId, new QuestJoinOffer(questId, revision, sourceId));
            }
        }
    }

    private static ListTag writeDisconnectMap(Map<UUID, Long> disconnects) {
        ListTag list = new ListTag();
        for (var entry : disconnects.entrySet()) {
            CompoundTag item = new CompoundTag();
            item.putString("id", entry.getKey().toString());
            item.putLong("until", entry.getValue());
            list.add(item);
        }
        return list;
    }

    private static void readDisconnectMap(ListTag list, Map<UUID, Long> disconnects) {
        for (CompoundTag item : compounds(list)) {
            UUID memberId = parseUuid(item.getStringOr("id", ""));
            long until = item.getLongOr("until", 0L);
            if (memberId != null && until > 0L) disconnects.put(memberId, until);
        }
    }

    private static Iterable<CompoundTag> compounds(ListTag list) {
        java.util.List<CompoundTag> result = new java.util.ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) result.add(list.getCompoundOrEmpty(i));
        return result;
    }

    private static UUID parseUuid(String value) {
        try { return value == null || value.isEmpty() ? null : UUID.fromString(value); }
        catch (IllegalArgumentException ignored) { return null; }
    }
}
