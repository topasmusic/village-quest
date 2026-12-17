package de.quest.kingdom;

import java.util.*;
import net.minecraft.nbt.*;

/** Shared earned recognition, independent of population, personal prestige and current building validity. */
public final class KingdomRecognition {
    public enum Evidence { COUNCIL, INN, MARKET, STOREHOUSE, VOICES, TRADE, FREIGHT, TWO_STANDS,
        THREE_STANDS, FOUR_STANDS, FIVE_STANDS, ACTIVE_VISIT, ROUTE_AGREEMENT, MEETING, AID, TWO_PAIRS, WORKSITE, POPULATION }
    private final LivingKingdomsState state;
    private final Map<UUID,CompoundTag> records=new HashMap<>();
    private final Map<UUID, EnumMap<KingdomStoryProgress.Deed, Contribution>> contributions = new HashMap<>();
    private Tag retained=new CompoundTag();
    private boolean opaque;
    private boolean contributionsOpaque;
    private record Contribution(UUID actor, UUID receipt) {}
    KingdomRecognition(LivingKingdomsState state) { this.state=state; }
    public boolean readOnly() { return opaque || state.readOnly(); }
    public int level(UUID village) { return readOnly() || state.village(village).isEmpty()?0:records.getOrDefault(village,new CompoundTag()).getIntOr("level",0); }
    public long revision(UUID village) { return readOnly()?0:records.getOrDefault(village,new CompoundTag()).getLongOr("revision",0); }
    public int capacity(UUID village) { return Math.max(1,level(village)); }

    /** Only native completion paths can submit a contribution. One confirmed proof per village and task suffices. */
    boolean contribute(UUID village, KingdomStoryProgress.Deed deed, UUID actor, UUID receipt) {
        if (readOnly() || contributionsOpaque || state.village(village).isEmpty() || deed == null
                || deed == KingdomStoryProgress.Deed.FIRST_PROJECT || !valid(actor) || !valid(receipt)) return false;
        var villageProofs = contributions.computeIfAbsent(village, ignored -> new EnumMap<>(KingdomStoryProgress.Deed.class));
        if (villageProofs.putIfAbsent(deed, new Contribution(actor, receipt)) != null) return false;
        state.setDirty();
        return true;
    }

    boolean contributed(UUID village, KingdomStoryProgress.Deed deed) {
        var villageProofs = contributions.get(village);
        return !readOnly() && !contributionsOpaque && villageProofs != null && villageProofs.containsKey(deed);
    }

    private static boolean valid(UUID id) {
        return id != null && !id.equals(BuildingSessionPolicy.NONE);
    }
    public static Set<Evidence> requirements(int project) {
        return switch(project) {
            case 0 -> Set.of(Evidence.POPULATION,Evidence.COUNCIL,Evidence.INN,Evidence.MARKET,Evidence.STOREHOUSE,Evidence.VOICES,Evidence.TRADE,Evidence.FREIGHT);
            case 1 -> Set.of(Evidence.COUNCIL,Evidence.INN,Evidence.MARKET,Evidence.STOREHOUSE,Evidence.TRADE,Evidence.FREIGHT,Evidence.TWO_STANDS,Evidence.ACTIVE_VISIT);
            case 2 -> Set.of(Evidence.COUNCIL,Evidence.THREE_STANDS,Evidence.ROUTE_AGREEMENT,Evidence.MEETING);
            case 3 -> Set.of(Evidence.COUNCIL,Evidence.FOUR_STANDS,Evidence.AID);
            case 4 -> Set.of(Evidence.COUNCIL,Evidence.INN,Evidence.MARKET,Evidence.STOREHOUSE,Evidence.FIVE_STANDS,Evidence.TWO_PAIRS,Evidence.WORKSITE);
            default -> Set.of();
        };
    }
    /** Package-only trusted service facts, never accepted from a client action or an item tooltip. */
    boolean complete(UUID actor,UUID village,long villageRevision,long expectedRevision,int project,Set<Evidence> facts) {
        if(readOnly() || project<0 || project>=5 || facts==null || !state.canManageVillage(actor,village)
                || state.village(village).filter(v -> v.revision()==villageRevision).isEmpty()
                || level(village)!=project || revision(village)!=expectedRevision || expectedRevision==Long.MAX_VALUE
                || !facts.containsAll(requirements(project)) || records.size()>=16384 && !records.containsKey(village)) return false;
        var tag=records.getOrDefault(village,new CompoundTag()).copy(); tag.putString("village",village.toString());
        tag.putInt("level",project+1); tag.putLong("revision",expectedRevision+1); tag.putString("actor"+project,actor.toString());
        records.put(village,tag); state.setDirty(); return true;
    }
    void load(Tag payload) {
        if(payload==null) return; retained=payload.copy();
        if(!(payload instanceof CompoundTag root) || !(root.get("schema") instanceof IntTag) || root.getIntOr("schema",0)!=1
                || !(root.get("villages") instanceof ListTag rows) || rows.size()>16384) { opaque=true; return; }
        try {
            for(var value:rows) {
                if(!(value instanceof CompoundTag tag) || !(tag.get("level") instanceof IntTag) || !(tag.get("revision") instanceof LongTag)) throw new IllegalArgumentException();
                var id=UUID.fromString(tag.getStringOr("village","")); int level=tag.getIntOr("level",0); long revision=tag.getLongOr("revision",-1);
                if(state.village(id).isEmpty() || level<1 || level>5 || revision<level || records.containsKey(id)) throw new IllegalArgumentException();
                for(int i=0;i<level;i++) if(UUID.fromString(tag.getStringOr("actor"+i,"")).equals(BuildingSessionPolicy.NONE)) throw new IllegalArgumentException();
                records.put(id,tag.copy());
            }
        } catch(RuntimeException malformed) { records.clear(); opaque=true; }
        loadContributions(root.get("contributions"));
    }

    private void loadContributions(Tag payload) {
        if (payload == null) return;
        if (!(payload instanceof CompoundTag groups) || groups.size() > 16384) {
            contributionsOpaque = true;
            return;
        }
        try {
            for (String key : groups.keySet()) {
                UUID village = UUID.fromString(key);
                if (!village.toString().equals(key) || state.village(village).isEmpty()
                        || !(groups.get(key) instanceof CompoundTag rows) || rows.size() > 5)
                    throw new IllegalArgumentException("Invalid village contribution");
                var proofs = new EnumMap<KingdomStoryProgress.Deed, Contribution>(KingdomStoryProgress.Deed.class);
                for (String name : rows.keySet()) {
                    var deed = KingdomStoryProgress.Deed.valueOf(name);
                    if (deed == KingdomStoryProgress.Deed.FIRST_PROJECT || !(rows.get(name) instanceof CompoundTag row))
                        throw new IllegalArgumentException("Invalid recognition deed");
                    var actor = UUID.fromString(row.getStringOr("actor", ""));
                    var receipt = UUID.fromString(row.getStringOr("receipt", ""));
                    if (!valid(actor) || !valid(receipt)) throw new IllegalArgumentException("Invalid recognition proof");
                    proofs.put(deed, new Contribution(actor, receipt));
                }
                if (!proofs.isEmpty()) contributions.put(village, proofs);
            }
        } catch (IllegalArgumentException malformed) {
            contributions.clear();
            contributionsOpaque = true;
        }
    }

    Tag toNbt() {
        if(opaque) return retained.copy(); var root=retained instanceof CompoundTag tag?tag.copy():new CompoundTag();
        root.putInt("schema",1); var rows=new ListTag(); records.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> rows.add(e.getValue().copy()));
        root.put("villages",rows);
        if (!contributionsOpaque && !contributions.isEmpty()) {
            var saved = new CompoundTag();
            contributions.forEach((village, proofs) -> {
                var group = new CompoundTag();
                proofs.forEach((deed, contribution) -> {
                    var tag = new CompoundTag();
                    tag.putString("actor", contribution.actor().toString());
                    tag.putString("receipt", contribution.receipt().toString());
                    group.put(deed.name(), tag);
                });
                saved.put(village.toString(), group);
            });
            root.put("contributions", saved);
        }
        return root;
    }
}
