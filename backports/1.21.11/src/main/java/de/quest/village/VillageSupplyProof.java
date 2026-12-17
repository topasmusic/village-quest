package de.quest.village;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

/** Actual support gained from a matching direct freight contract against a recorded shortage. */
public record VillageSupplyProof(UUID project, UUID contract, UUID route, UUID carrier,
                                 UUID origin, UUID target, UUID owner, int index, int x, int z,
                                 VillageNeed need, int cycle, int priorRevision, int priorSupport, int support, int sequence) {
    public VillageSupplyProof {
        if (project == null || contract == null || route == null || carrier == null || origin == null
                || target == null || owner == null || origin.equals(target) || index < 0 || index >= 1024
                || need == null || cycle < 0 || priorRevision < 0 || priorRevision == Integer.MAX_VALUE
                || priorSupport < 0 || priorSupport >= 40 || support <= priorSupport || support - priorSupport > 24
                || sequence <= 0) throw new IllegalArgumentException("Invalid village supply proof");
    }

    public CompoundTag toNbt() {
        var tag = new CompoundTag();
        tag.putString("project", project.toString());
        tag.putString("contract", contract.toString());
        tag.putString("route", route.toString());
        tag.putString("carrier", carrier.toString());
        tag.putString("origin", origin.toString());
        tag.putString("target", target.toString());
        tag.putString("owner", owner.toString());
        tag.putInt("index", index);
        tag.putInt("x", x);
        tag.putInt("z", z);
        tag.putString("need", need.name());
        tag.putInt("cycle", cycle);
        tag.putInt("priorRevision", priorRevision);
        tag.putInt("priorSupport", priorSupport);
        tag.putInt("support", support);
        tag.putInt("sequence", sequence);
        return tag;
    }

    public static VillageSupplyProof fromNbt(CompoundTag tag) {
        return new VillageSupplyProof(id(tag, "project"), id(tag, "contract"), id(tag, "route"), id(tag, "carrier"),
                id(tag, "origin"), id(tag, "target"), id(tag, "owner"), tag.getIntOr("index", -1),
                tag.getIntOr("x", Integer.MAX_VALUE), tag.getIntOr("z", Integer.MAX_VALUE),
                VillageNeed.valueOf(tag.getStringOr("need", "")), tag.getIntOr("cycle", -1),
                tag.getIntOr("priorRevision", -1), tag.getIntOr("priorSupport", -1),
                tag.getIntOr("support", -1), tag.getIntOr("sequence", -1));
    }

    private static UUID id(CompoundTag tag, String key) { return UUID.fromString(tag.getStringOr(key, "")); }
}
