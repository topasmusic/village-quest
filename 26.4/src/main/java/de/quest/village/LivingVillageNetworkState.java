package de.quest.village;

import de.quest.shrine.VillageBondType;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * Versioned 2.3 state for village supply conditions. The separate file keeps
 * mutable network conditions independent from the compatible 2.2 trust data.
 */
public final class LivingVillageNetworkState extends SavedData {
    private static final int MAX_RENOWN = 1_000_000;
    static final int CURRENT_SCHEMA_VERSION = 2;
    private static final int DEFAULT_SUPPORT = 50;
    private static final int SUPPORT_CYCLE_TARGET = 100;
    private static final int SUPPORT_AFTER_CYCLE = 55;
    private static final String ID = "village_quest_living_network";

    public static final SavedDataType<LivingVillageNetworkState> TYPE = new SavedDataType<>(
            Identifier.withDefaultNamespace(ID),
            LivingVillageNetworkState::new,
            CompoundTag.CODEC.xmap(LivingVillageNetworkState::fromNbt, LivingVillageNetworkState::toNbt),
            DataFixTypes.LEVEL);

    private final Map<VillageKey, MutableVillage> villages = new HashMap<>();
    private final Map<UUID, MutableNetwork> networks = new HashMap<>();
    private final Map<UUID, VillageSupplyProof> supplyProjects = new HashMap<>();
    private final Map<UUID, VillageSupplyProof> supplyContracts = new HashMap<>();
    // One receipt for the authored one-time shortage story per participant.
    private final Map<UUID, String> shortageReceipts = new HashMap<>();
    private Tag noticeReceipts = new CompoundTag();
    private Tag preservedSupplyProofs;
    private int schemaVersion = CURRENT_SCHEMA_VERSION;
    // Older network migration must not turn unknown future input into a fresh market quota.
    private boolean marketDemandCompatible = true;
    private CompoundTag unsupported;
    public boolean readOnly() { return unsupported!=null || !marketDemandCompatible; }

    LivingVillageNetworkState() {}

    public static LivingVillageNetworkState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public int schemaVersion() {
        return schemaVersion;
    }

    public Map<VillageKey, VillageSnapshot> villagesView() {
        Map<VillageKey, VillageSnapshot> result = new HashMap<>();
        villages.forEach((key, value) -> result.put(key, value.snapshot(key.index())));
        return Collections.unmodifiableMap(result);
    }

    public int removeOwner(UUID ownerId) {
        if(readOnly())throw new IllegalStateException("Unknown personal village network");
        if (ownerId == null) return 0;
        int before = villages.size();
        villages.keySet().removeIf(key -> key.ownerId().equals(ownerId));
        int removed = before - villages.size();
        boolean networkRemoved = networks.remove(ownerId) != null;
        boolean noticeRemoved = noticeReceipts instanceof CompoundTag receipts && receipts.contains(ownerId.toString());
        if (removed > 0 || networkRemoved || shortageReceipts.containsKey(ownerId) || noticeRemoved) {
            shortageReceipts.remove(ownerId);
            if (noticeRemoved) ((CompoundTag) noticeReceipts).remove(ownerId.toString());
            setDirty();
        }
        return removed;
    }
    public boolean hasOwner(UUID ownerId) {
        return networks.containsKey(ownerId) || villages.keySet().stream().anyMatch(k -> k.ownerId().equals(ownerId));
    }

    public boolean hasProgress(UUID ownerId) {
        if (ownerId == null) return false;
        // Reading the journal can create a default network without any gameplay.
        MutableNetwork network = networks.get(ownerId);
        return (network != null && (network.renown != 0
                || network.specialization != NetworkSpecialization.NONE || network.revision != 0))
                || villages.keySet().stream().anyMatch(key -> key.ownerId().equals(ownerId))
                || shortageReceipts.containsKey(ownerId)
                || (noticeReceipts instanceof CompoundTag receipts && receipts.contains(ownerId.toString()));
    }

    public void resetAllProgress() {
        if (villages.isEmpty() && networks.isEmpty() && shortageReceipts.isEmpty()
                && noticeReceipts instanceof CompoundTag receipts && receipts.isEmpty()) return;
        villages.clear();
        networks.clear();
        shortageReceipts.clear();
        noticeReceipts = new CompoundTag();
        setDirty();
    }

    public VillageSnapshot ensureVillage(UUID ownerId, int index, int x, int z, VillageBondType type) {
        if (ownerId == null) throw new IllegalArgumentException("ownerId must not be null");
        int safeIndex = Math.max(0, index);
        VillageBondType safeType = type == null ? VillageBondType.GRANARY : type;
        VillageKey key = new VillageKey(ownerId, safeIndex);
        MutableVillage existing = villages.get(key);
        if (existing == null) {
            VillageNeed need = VillageNeed.forVillage(safeType, initialNeedSeed(ownerId, safeIndex, x, z));
            existing = new MutableVillage(x, z, safeType, need, DEFAULT_SUPPORT, 0, 0L,
                    0, 0, 0, 0);
            villages.put(key, existing);
            networks.computeIfAbsent(ownerId, ignored -> new MutableNetwork(0, NetworkSpecialization.NONE, 0));
            setDirty();
        } else if (existing.x != x || existing.z != z || existing.type != safeType) {
            existing.x = x;
            existing.z = z;
            existing.type = safeType;
            if (existing.need.villageType() != safeType) {
                existing.need = VillageNeed.forVillage(safeType, initialNeedSeed(ownerId, safeIndex, x, z));
                existing.support = DEFAULT_SUPPORT;
                existing.cyclesCompleted = 0;
            }
            existing.revision++;
            setDirty();
        }
        return existing.snapshot(safeIndex);
    }

    public Optional<VillageSnapshot> snapshot(UUID ownerId, int index) {
        if (ownerId == null || index < 0) return Optional.empty();
        MutableVillage village = villages.get(new VillageKey(ownerId, index));
        return village == null ? Optional.empty() : Optional.of(village.snapshot(index));
    }

    public Optional<VillageSnapshot> marketSnapshot(UUID ownerId, int index) {
        return marketDemandCompatible ? snapshot(ownerId, index) : Optional.empty();
    }

    public String shortageReceipt(UUID owner) {
        return readOnly() ? "" : shortageReceipts.getOrDefault(owner, "");
    }

    public void rememberShortageReceipt(UUID owner, String receipt) {
        if (readOnly() || owner == null || receipt.isEmpty() || receipt.length() > 320) return;
        if (!receipt.equals(shortageReceipts.put(owner, receipt))) setDirty();
    }

    public boolean canApplyNotice(UUID actor) {
        if (readOnly() || !(noticeReceipts instanceof CompoundTag receipts)) return false;
        var key = actor.toString();
        if (!receipts.contains(key)) return true;
        var row = receipts.getCompoundOrEmpty(key);
        var previous = NoticeDeliveryEffect.decode(row.getStringOr("effect", ""));
        return previous != null && actor.equals(previous.actor())
                && row.get("advanced") instanceof net.minecraft.nbt.ByteTag;
    }

    /** One receipt per actor is sufficient because the next intake waits for a verified quest acknowledgement. */
    public SupportResult applyNotice(NoticeDeliveryEffect effect) {
        if (!canApplyNotice(effect.actor())) return null;
        var receipts = (CompoundTag) noticeReceipts;
        String key = effect.actor().toString();
        var row = receipts.getCompoundOrEmpty(key);
        var previous = NoticeDeliveryEffect.decode(row.getStringOr("effect", ""));
        var current = snapshot(effect.actor(), effect.index()).orElse(null);
        if (!effect.targets(current)) return null;
        if (previous != null && effect.transaction().equals(previous.transaction())) {
            return effect.equals(previous)
                    ? new SupportResult(current, row.getBooleanOr("advanced", false), effect.support()) : null;
        }
        if (current.revision() == Integer.MAX_VALUE || current.cyclesCompleted() == Integer.MAX_VALUE) return null;
        var result = addSupport(effect.actor(), effect.index(), effect.support(), effect.day());
        var applied = new CompoundTag();
        applied.putString("effect", effect.encode());
        applied.putBoolean("advanced", result.needAdvanced());
        receipts.put(key, applied);
        rememberShortageReceipt(effect.actor(), effect.shortageReceipt());
        return result;
    }

    public boolean canRecordProjectSupport() {
        return !readOnly() && preservedSupplyProofs == null;
    }

    public VillageSupplyProof projectSupport(UUID project) { return supplyProjects.get(project); }
    public boolean hasSupplyContract(UUID contract) { return supplyContracts.containsKey(contract); }

    public boolean recordProjectSupport(VillageSupplyProof proof) {
        var village = supplyVillage(proof);
        if (!canRecordProjectSupport() || village == null || village.support != proof.support()
                || village.revision <= proof.priorRevision() || hasSupplyContract(proof.contract())
                || supplyProjects.containsKey(proof.project())) return false;
        storeProjectSupport(proof);
        return true;
    }

    /** The quest snapshot may be newer than the network snapshot. Restore only an untouched matching source row. */
    public boolean recoverProjectSupport(VillageSupplyProof proof) {
        var village = supplyVillage(proof);
        if (!canRecordProjectSupport() || village == null || village.revision != proof.priorRevision()
                || village.support != proof.priorSupport() || hasSupplyContract(proof.contract())
                || supplyProjects.containsKey(proof.project())) return false;
        if (!proof.carrier().equals(proof.owner())) {
            String carrier = proof.carrier().toString();
            if (!(village.sharedFreight instanceof CompoundTag receipts) || receipts.getIntOr(carrier, 0) >= proof.sequence()
                    || !receipts.contains(carrier) && receipts.size() >= 1024) return false;
            receipts.putInt(carrier, proof.sequence());
        }
        village.support = proof.support();
        village.revision++;
        storeProjectSupport(proof);
        return true;
    }

    private MutableVillage supplyVillage(VillageSupplyProof proof) {
        var village = villages.get(new VillageKey(proof.owner(), proof.index()));
        return village != null && village.x == proof.x() && village.z == proof.z() && village.need == proof.need()
                && village.cyclesCompleted == proof.cycle() ? village : null;
    }

    private void storeProjectSupport(VillageSupplyProof proof) {
        supplyProjects.put(proof.project(), proof);
        supplyContracts.put(proof.contract(), proof);
        setDirty();
    }

    private void loadSupplyProofs(Tag raw) {
        if (raw == null) return;
        try {
            if (!(raw instanceof CompoundTag section) || section.getIntOr("schema", -1) != 1
                    || !(section.get("records") instanceof ListTag records))
                throw new IllegalArgumentException("Unknown supply proof format");
            for (Tag entry : records) {
                if (!(entry instanceof CompoundTag row)) throw new IllegalArgumentException("Invalid supply proof entry");
                var proof = VillageSupplyProof.fromNbt(row);
                if (supplyProjects.putIfAbsent(proof.project(), proof) != null
                        || supplyContracts.putIfAbsent(proof.contract(), proof) != null)
                    throw new IllegalArgumentException("Duplicate supply proof");
            }
        } catch (IllegalArgumentException invalid) {
            supplyProjects.clear();
            supplyContracts.clear();
            preservedSupplyProofs = raw.copy();
        }
    }

    /** A committed foreign freight delivery changes the pinned physical need only. Personal rewards stay with its original arrival. */
    public boolean sharedFreight(UUID sourceOwner,int index,int x,int z,VillageBondType type,
                                 UUID carrier,int sequence,net.minecraft.world.item.Item cargo,long day) {
        if(!marketDemandCompatible || sourceOwner==null || carrier==null || carrier.equals(sourceOwner)
                || carrier.equals(new UUID(0,0)) || index<0 || type==null || sequence<=0 || cargo==null || day<0) return false;
        var village=villages.get(new VillageKey(sourceOwner,index));
        if(village==null || village.x!=x || village.z!=z || village.type!=type || village.revision==Integer.MAX_VALUE
                || village.cyclesCompleted==Integer.MAX_VALUE || !(village.sharedFreight instanceof CompoundTag previous)) return false;
        String actor=carrier.toString();
        if(sequence<=previous.getIntOr(actor,0) || !previous.contains(actor) && previous.size()>=1024) return false;
        int amount=village.need.matches(cargo)?20:12;
        boolean advanced=village.support+amount>=SUPPORT_CYCLE_TARGET;
        if(advanced) {
            village.need=VillageNeed.next(village.type,village.need); village.support=SUPPORT_AFTER_CYCLE; village.cyclesCompleted++;
        } else village.support+=amount;
        village.lastInteractionDay=Math.max(village.lastInteractionDay,day); village.revision++;
        var receipts=previous.copy(); receipts.putInt(actor,sequence); village.sharedFreight=receipts;
        // Deliberately no addSupport(), recordRouteArrival(), network/renown, energy or charge mutation.
        setDirty(); return true;
    }

    public SupportResult addSupport(UUID ownerId, int index, int amount, long interactionDay) {
        if (ownerId == null || index < 0 || amount <= 0) {
            VillageSnapshot unchanged = snapshot(ownerId, index).orElse(null);
            return new SupportResult(unchanged, false, 0);
        }
        VillageKey key = new VillageKey(ownerId, index);
        MutableVillage village = villages.get(key);
        if (village == null) return new SupportResult(null, false, 0);

        int applied = Math.max(0, Math.min(100, amount));
        int accumulated = village.support + applied;
        boolean advanced = accumulated >= SUPPORT_CYCLE_TARGET;
        if (advanced) {
            village.need = VillageNeed.next(village.type, village.need);
            village.support = SUPPORT_AFTER_CYCLE;
            village.cyclesCompleted++;
        } else {
            village.support = Math.min(SUPPORT_CYCLE_TARGET, accumulated);
        }
        village.lastInteractionDay = Math.max(village.lastInteractionDay, Math.max(0L, interactionDay));
        village.revision++;
        MutableNetwork network = networks.computeIfAbsent(
                ownerId, ignored -> new MutableNetwork(0, NetworkSpecialization.NONE, 0));
        network.renown = saturatingRenownAdd(network.renown, Math.max(1, applied / 4) + (advanced ? 5 : 0));
        network.revision++;
        setDirty();
        return new SupportResult(village.snapshot(index), advanced, applied);
    }

    /** Applies a bounded, repairable setback without touching earned trust or completed cycles. */
    public VillageSnapshot addStrain(UUID ownerId, int index, int amount, long interactionDay) {
        if (ownerId == null || index < 0 || amount <= 0) return snapshot(ownerId, index).orElse(null);
        MutableVillage village = villages.get(new VillageKey(ownerId, index));
        if (village == null) return null;
        village.support = Math.max(10, village.support - Math.min(40, amount));
        village.routeFailures++;
        village.lastInteractionDay = Math.max(village.lastInteractionDay, Math.max(0L, interactionDay));
        village.revision++;
        setDirty();
        return village.snapshot(index);
    }

    /** Records a route arrival and converts every three energy steps into one Wayshrine charge. */
    public RouteResult recordRouteArrival(UUID ownerId, int index, int support,
                                          int energySteps, long interactionDay) {
        if (ownerId == null || index < 0) return new RouteResult(null, 0, false);
        MutableVillage village = villages.get(new VillageKey(ownerId, index));
        if (village == null) return new RouteResult(null, 0, false);
        village.routeArrivals++;
        int totalEnergy = village.energyProgress + Math.max(0, energySteps);
        int earnedCharges = totalEnergy / 3;
        village.energyProgress = totalEnergy % 3;
        village.lastInteractionDay = Math.max(village.lastInteractionDay, Math.max(0L, interactionDay));
        village.revision++;
        SupportResult supportResult = addSupport(ownerId, index, Math.max(0, support), interactionDay);
        MutableNetwork network = networks.computeIfAbsent(
                ownerId, ignored -> new MutableNetwork(0, NetworkSpecialization.NONE, 0));
        network.renown = saturatingRenownAdd(network.renown, 2 + Math.max(0, support / 6));
        network.revision++;
        setDirty();
        return new RouteResult(supportResult.village(), earnedCharges, supportResult.needAdvanced());
    }

    public NetworkSnapshot network(UUID ownerId) {
        if (ownerId == null) return new NetworkSnapshot(0, NetworkSpecialization.NONE, 1, 75, 0);
        MutableNetwork value = networks.computeIfAbsent(
                ownerId, ignored -> new MutableNetwork(0, NetworkSpecialization.NONE, 0));
        return value.snapshot();
    }

    public boolean specialize(UUID ownerId, NetworkSpecialization specialization) {
        if (ownerId == null || specialization == null || specialization == NetworkSpecialization.NONE) return false;
        MutableNetwork network = networks.computeIfAbsent(
                ownerId, ignored -> new MutableNetwork(0, NetworkSpecialization.NONE, 0));
        if (network.specialization != NetworkSpecialization.NONE || networkRank(network.renown) < 2) return false;
        network.specialization = specialization;
        network.revision++;
        setDirty();
        return true;
    }

    /** Exact, bounded village condition used only by explicit admin QA fixtures. */
    public VillageSnapshot adminSetVillageSupport(UUID ownerId, int index, int support) {
        if (ownerId == null || index < 0) return null;
        MutableVillage village = villages.get(new VillageKey(ownerId, index));
        if (village == null) return null;
        village.support = Math.max(0, Math.min(100, support));
        village.revision++;
        setDirty();
        return village.snapshot(index);
    }

    /** Exact, bounded prestige used only by explicit admin QA fixtures. */
    public NetworkSnapshot adminSetRenown(UUID ownerId, int renown) {
        if (ownerId == null) return network(null);
        MutableNetwork network = networks.computeIfAbsent(
                ownerId, ignored -> new MutableNetwork(0, NetworkSpecialization.NONE, 0));
        network.renown = Math.max(0, Math.min(MAX_RENOWN, renown));
        network.specialization = NetworkSpecialization.NONE;
        network.revision++;
        setDirty();
        return network.snapshot();
    }

    public static int networkRank(int renown) {
        int safe = Math.max(0, renown);
        if (safe >= 800) return 5;
        if (safe >= 450) return 4;
        if (safe >= 200) return 3;
        if (safe >= 75) return 2;
        return 1;
    }

    public static int nextRankThreshold(int renown) {
        return switch (networkRank(renown)) {
            case 1 -> 75;
            case 2 -> 200;
            case 3 -> 450;
            case 4 -> 800;
            default -> 0;
        };
    }

    static LivingVillageNetworkState fromNbt(CompoundTag root) {
        LivingVillageNetworkState state = new LivingVillageNetworkState();
        if (root == null || root.isEmpty()) return state;

        int sourceVersion = root.getIntOr("schemaVersion", 0);
        if(sourceVersion<0 || sourceVersion>CURRENT_SCHEMA_VERSION
                || root.contains("schemaVersion") && !(root.get("schemaVersion") instanceof net.minecraft.nbt.IntTag)) {
            state.unsupported=root.copy();state.marketDemandCompatible=false;state.schemaVersion=sourceVersion;return state;
        }
        state.marketDemandCompatible = sourceVersion <= CURRENT_SCHEMA_VERSION
                && (!root.contains("schemaVersion") || root.get("schemaVersion") instanceof net.minecraft.nbt.IntTag)
                && (!root.contains("marketDemandDisabled") || root.get("marketDemandDisabled") instanceof net.minecraft.nbt.ByteTag disabled
                    && disabled.byteValue() == 0);
        ListTag entries = root.getListOrEmpty("villages");
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompoundOrEmpty(i);
            UUID ownerId = parseUuid(entry.getStringOr("owner", ""));
            int index = entry.getIntOr("index", -1);
            if (ownerId == null || index < 0) continue;

            int x = entry.getIntOr("x", 0);
            int z = entry.getIntOr("z", 0);
            VillageBondType type = VillageBondType.byId(entry.getIntOr("type", 0));
            int seed = initialNeedSeed(ownerId, index, x, z);
            VillageNeed need = VillageNeed.byId(entry.getIntOr("need", -1), type, seed);
            int support = sourceVersion <= 0 && !entry.contains("support")
                    ? DEFAULT_SUPPORT
                    : Math.max(0, Math.min(100, entry.getIntOr("support", DEFAULT_SUPPORT)));
            int cycles = Math.max(0, entry.getIntOr("cyclesCompleted", 0));
            long lastDay = Math.max(0L, entry.getLongOr("lastInteractionDay", 0L));
            int routeArrivals = Math.max(0, entry.getIntOr("routeArrivals", 0));
            int routeFailures = Math.max(0, entry.getIntOr("routeFailures", 0));
            int energyProgress = Math.max(0, Math.min(2, entry.getIntOr("energyProgress", 0)));
            int revision = Math.max(0, entry.getIntOr("revision", 0));
            var village=new MutableVillage(x,z,type,need,support,cycles,lastDay,routeArrivals,routeFailures,energyProgress,revision);
            if(entry.contains("sharedFreight")) {
                village.sharedFreight=entry.get("sharedFreight").copy();
                if(!(village.sharedFreight instanceof CompoundTag receipts) || receipts.size()>1024) state.marketDemandCompatible=false;
                else for(String actor:receipts.keySet()) {
                    var id=parseUuid(actor);
                    if(id==null || id.equals(new UUID(0,0)) || id.equals(ownerId) || !(receipts.get(actor) instanceof net.minecraft.nbt.IntTag)
                            || receipts.getIntOr(actor,0)<=0) state.marketDemandCompatible=false;
                }
            }
            state.villages.put(new VillageKey(ownerId,index),village);
        }
        ListTag networkEntries = root.getListOrEmpty("networks");
        for (int i = 0; i < networkEntries.size(); i++) {
            CompoundTag entry = networkEntries.getCompoundOrEmpty(i);
            UUID ownerId = parseUuid(entry.getStringOr("owner", ""));
            if (ownerId == null) continue;
            state.networks.put(ownerId, new MutableNetwork(
                    Math.max(0, Math.min(MAX_RENOWN, entry.getIntOr("renown", 0))),
                    NetworkSpecialization.byId(entry.getIntOr("specialization", 0)),
                    Math.max(0, entry.getIntOr("revision", 0))));
        }
        state.villages.keySet().forEach(key -> state.networks.computeIfAbsent(
                key.ownerId(), ignored -> new MutableNetwork(0, NetworkSpecialization.NONE, 0)));
        state.schemaVersion = CURRENT_SCHEMA_VERSION;
        var shortageReceipts = root.getCompoundOrEmpty("shortageReceipts");
        for (var key : shortageReceipts.keySet()) {
            var owner = parseUuid(key);
            var receipt = shortageReceipts.getStringOr(key, "");
            if (owner != null && !receipt.isEmpty() && receipt.length() <= 320) state.shortageReceipts.put(owner, receipt);
        }
        state.loadSupplyProofs(root.get("projectSupport"));
        if (root.contains("noticeReceipts")) state.noticeReceipts = root.get("noticeReceipts").copy();
        if (sourceVersion != CURRENT_SCHEMA_VERSION) state.setDirty();
        return state;
    }

    static CompoundTag toNbt(LivingVillageNetworkState state) {
        if(state.unsupported!=null)return state.unsupported.copy();
        CompoundTag root = new CompoundTag();
        root.putInt("schemaVersion", CURRENT_SCHEMA_VERSION);
        if (!(state.noticeReceipts instanceof CompoundTag notices) || !notices.isEmpty())
            root.put("noticeReceipts", state.noticeReceipts.copy());
        if (!state.shortageReceipts.isEmpty()) {
            var receipts = new CompoundTag();
            state.shortageReceipts.forEach((owner, receipt) -> receipts.putString(owner.toString(), receipt));
            root.put("shortageReceipts", receipts);
        }
        if (state.preservedSupplyProofs != null) root.put("projectSupport", state.preservedSupplyProofs.copy());
        else if (!state.supplyProjects.isEmpty()) {
            var section = new CompoundTag();
            section.putInt("schema", 1);
            var proofs = new ListTag();
            state.supplyProjects.entrySet().stream().sorted(Map.Entry.comparingByKey())
                    .forEach(entry -> proofs.add(entry.getValue().toNbt()));
            section.put("records", proofs);
            root.put("projectSupport", section);
        }
        if (!state.marketDemandCompatible) root.putBoolean("marketDemandDisabled", true);
        ListTag entries = new ListTag();
        state.villages.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(mapEntry -> {
                    VillageKey key = mapEntry.getKey();
                    MutableVillage village = mapEntry.getValue();
                    CompoundTag entry = new CompoundTag();
                    entry.putString("owner", key.ownerId().toString());
                    entry.putInt("index", key.index());
                    entry.putInt("x", village.x);
                    entry.putInt("z", village.z);
                    entry.putInt("type", village.type.id());
                    entry.putInt("need", village.need.id());
                    entry.putInt("support", village.support);
                    entry.putInt("cyclesCompleted", village.cyclesCompleted);
                    entry.putLong("lastInteractionDay", village.lastInteractionDay);
                    entry.putInt("routeArrivals", village.routeArrivals);
                    entry.putInt("routeFailures", village.routeFailures);
                    entry.putInt("energyProgress", village.energyProgress);
                    entry.putInt("revision", village.revision);
                    entry.put("sharedFreight",village.sharedFreight.copy());
                    entries.add(entry);
                });
        root.put("villages", entries);
        ListTag networkEntries = new ListTag();
        state.networks.entrySet().stream()
                .sorted(Map.Entry.comparingByKey((left, right) -> left.toString().compareTo(right.toString())))
                .forEach(mapEntry -> {
                    CompoundTag entry = new CompoundTag();
                    entry.putString("owner", mapEntry.getKey().toString());
                    entry.putInt("renown", mapEntry.getValue().renown);
                    entry.putInt("specialization", mapEntry.getValue().specialization.id());
                    entry.putInt("revision", mapEntry.getValue().revision);
                    networkEntries.add(entry);
                });
        root.put("networks", networkEntries);
        return root;
    }

    private static int saturatingRenownAdd(int current, int amount) {
        return (int) Math.min(MAX_RENOWN, Math.max(0L, (long) current) + Math.max(0L, (long) amount));
    }

    private static int initialNeedSeed(UUID ownerId, int index, int x, int z) {
        return ownerId.hashCode() * 31 + index * 17 + x * 13 + z;
    }

    private static UUID parseUuid(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public record VillageKey(UUID ownerId, int index) implements Comparable<VillageKey> {
        @Override
        public int compareTo(VillageKey other) {
            int ownerOrder = ownerId.toString().compareTo(other.ownerId.toString());
            return ownerOrder != 0 ? ownerOrder : Integer.compare(index, other.index);
        }
    }

    public record VillageSnapshot(int index, int x, int z, VillageBondType type,
                                  VillageNeed need, int support, VillageCondition condition,
                                  int cyclesCompleted, long lastInteractionDay,
                                  int routeArrivals, int routeFailures, int energyProgress, int revision) {}

    public record SupportResult(VillageSnapshot village, boolean needAdvanced, int supportApplied) {}
    public record RouteResult(VillageSnapshot village, int earnedCharges, boolean needAdvanced) {}
    public record NetworkSnapshot(int renown, NetworkSpecialization specialization,
                                  int rank, int nextRankThreshold, int revision) {}

    private static final class MutableVillage {
        private int x;
        private int z;
        private VillageBondType type;
        private VillageNeed need;
        private int support;
        private int cyclesCompleted;
        private long lastInteractionDay;
        private int routeArrivals;
        private int routeFailures;
        private int energyProgress;
        private int revision;
        private net.minecraft.nbt.Tag sharedFreight=new CompoundTag();

        private MutableVillage(int x, int z, VillageBondType type, VillageNeed need,
                               int support, int cyclesCompleted, long lastInteractionDay,
                               int routeArrivals, int routeFailures, int energyProgress, int revision) {
            this.x = x;
            this.z = z;
            this.type = type;
            this.need = need;
            this.support = support;
            this.cyclesCompleted = cyclesCompleted;
            this.lastInteractionDay = lastInteractionDay;
            this.routeArrivals = routeArrivals;
            this.routeFailures = routeFailures;
            this.energyProgress = energyProgress;
            this.revision = revision;
        }

        private VillageSnapshot snapshot(int index) {
            return new VillageSnapshot(index, x, z, type, need, support,
                    VillageCondition.fromSupport(support), cyclesCompleted, lastInteractionDay,
                    routeArrivals, routeFailures, energyProgress, revision);
        }
    }

    private static final class MutableNetwork {
        private int renown;
        private NetworkSpecialization specialization;
        private int revision;

        private MutableNetwork(int renown, NetworkSpecialization specialization, int revision) {
            this.renown = renown;
            this.specialization = specialization == null ? NetworkSpecialization.NONE : specialization;
            this.revision = revision;
        }

        private NetworkSnapshot snapshot() {
            return new NetworkSnapshot(renown, specialization, networkRank(renown),
                    nextRankThreshold(renown), revision);
        }
    }
}
