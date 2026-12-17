package de.quest.village;

import de.quest.shrine.VillageBondType;
import java.util.UUID;

/** The exact village-side work owned by an already committed ordinary notice delivery. */
public record NoticeDeliveryEffect(UUID actor, UUID transaction, int generation, UUID village,
        String dimension, int index, int x, int z, VillageBondType type, VillageNeed need,
        int cycle, int support, long day, boolean primary, long gameTime, UUID guild,
        UUID tarin, String shortageReceipt) {
    public NoticeDeliveryEffect {
        if (!valid(actor) || !valid(transaction) || !valid(village) || generation < 1 || index < 0
                || !"minecraft:overworld".equals(dimension) || type == null || need == null
                || need.villageType() != type || cycle < 0 || support < 1 || support > 100 || day < 0
                || gameTime < 0 || guild != null && !valid(guild) || tarin != null && (!valid(tarin) || !primary)
                || shortageReceipt == null || shortageReceipt.length() > 320 || shortageReceipt.contains("|"))
            throw new IllegalArgumentException("Invalid ordinary notice delivery");
    }

    public String encode() {
        return String.join("|", "1", actor.toString(), transaction.toString(), Integer.toString(generation),
                village.toString(), dimension, Integer.toString(index), Integer.toString(x), Integer.toString(z),
                type.name(), need.name(), Integer.toString(cycle), Integer.toString(support), Long.toString(day),
                Boolean.toString(primary), Long.toString(gameTime), guild == null ? "" : guild.toString(),
                tarin == null ? "" : tarin.toString(), shortageReceipt);
    }

    public static NoticeDeliveryEffect decode(String raw) {
        if (raw.length() > 650) return null;
        var fields = raw.split("\\|", -1);
        if (fields.length != 19 || !fields[0].equals("1")) return null;
        try {
            var effect = new NoticeDeliveryEffect(UUID.fromString(fields[1]), UUID.fromString(fields[2]),
                    Integer.parseInt(fields[3]), UUID.fromString(fields[4]), fields[5], Integer.parseInt(fields[6]),
                    Integer.parseInt(fields[7]), Integer.parseInt(fields[8]), VillageBondType.valueOf(fields[9]),
                    VillageNeed.valueOf(fields[10]), Integer.parseInt(fields[11]), Integer.parseInt(fields[12]),
                    Long.parseLong(fields[13]), Boolean.parseBoolean(fields[14]), Long.parseLong(fields[15]),
                    fields[16].isEmpty() ? null : UUID.fromString(fields[16]),
                    fields[17].isEmpty() ? null : UUID.fromString(fields[17]), fields[18]);
            return raw.equals(effect.encode()) ? effect : null;
        } catch (IllegalArgumentException malformed) { return null; }
    }

    private static boolean valid(UUID id) {
        return id != null && (id.getLeastSignificantBits() != 0 || id.getMostSignificantBits() != 0);
    }

    public boolean targets(LivingVillageNetworkState.VillageSnapshot snapshot) {
        return snapshot != null && index == snapshot.index() && x == snapshot.x() && z == snapshot.z()
                && type == snapshot.type();
    }
}
