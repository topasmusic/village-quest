package de.quest.ferry;

import de.quest.data.PlayerQuestData;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.server.level.ServerLevel;

/** Positions of the documents inside the exported templates, measured from the placement origin. */
public enum FerryEvidence {
    TOLL("ruin", "toll", new BlockPos(11, 1, 15), new BlockPos(11, 1, 15)),
    MOVE("inn", "move", new BlockPos(8, 5, 18), new BlockPos(8, 5, 18)),
    CHARTER("vault", "charter", new BlockPos(30, 4, 56), new BlockPos(30, 4, 56)),
    REGISTER("vault", "register", new BlockPos(10, 1, 29), new BlockPos(10, 1, 29)),
    INVENTORY("vault", "inventory", new BlockPos(46, 7, 34), new BlockPos(47, 7, 34)),
    MAP("vault", "map", new BlockPos(7, 2, 57), new BlockPos(7, 2, 57));

    public static final String BOOK_MARKER = "vq_ferry_discovery";
    final String site;
    final String key;
    final BlockPos anchor;
    private final BlockPos legacyAnchor;
    private static final List<FerryEvidence> REQUIRED = List.of(TOLL, MOVE, CHARTER);

    FerryEvidence(String site, String key, BlockPos anchor, BlockPos legacyAnchor) {
        this.site = site;
        this.key = key;
        this.anchor = anchor;
        this.legacyAnchor = legacyAnchor;
    }

    BlockPos position(FerrySites.Site placed) {
        BlockPos offset = FerrySites.revision(placed.road()) == 2 ? anchor : legacyAnchor;
        return offset == null ? null : placed.origin().offset(offset.rotate(placed.rotation()));
    }

    static List<FerryEvidence> required() { return REQUIRED; }

    public static boolean isReading(String key) {
        for (var evidence : values()) if (evidence.key.equals(key)) return true;
        return false;
    }

    static Optional<FerryEvidence> at(FerrySites.Site site, BlockPos pos) {
        for (var evidence : values())
            if (evidence.site.equals(site.kind()) && pos.equals(evidence.position(site))) return Optional.of(evidence);
        return Optional.empty();
    }

    public static String marker(LecternBlockEntity lectern) {
        return marker(lectern.getBook());
    }

    private static String marker(ItemStack book) {
        return book.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                .copyTag().getStringOr(BOOK_MARKER, "");
    }

    boolean present(ServerLevel world, FerrySites.Site site) {
        return originalInWorld(world, site)
                && (FerrySites.revision(site.road()) == 2 || FerrySites.survivingFabric(world, site));
    }

    boolean originalInWorld(ServerLevel world, FerrySites.Site site) {
        var blockEntity = world.getBlockEntity(position(site));
        if (isLegacySign(site)) return blockEntity instanceof SignBlockEntity sign && hasLegacyText(sign.getText(SignTextSlot.FRONT));
        return blockEntity instanceof LecternBlockEntity lectern && hasOriginalBook(lectern.getBook(), site);
    }

    boolean isLegacySign(FerrySites.Site site) {
        return FerrySites.revision(site.road()) == 1 && this != CHARTER && this != MAP;
    }

    /** Original .20 inscriptions. These signatures never authorize a site by themselves. */
    boolean hasLegacyText(SignText sign) {
        var expected = switch (this) {
            case TOLL -> List.of("Alte Furt", "I – zu Fuß", "II – am Seil", "III – gesperrt");
            case MOVE -> List.of("Fährstube", "Pegel III", "Betten räumen", "zur Hochstraße");
            case REGISTER -> List.of("Fährregister", "I: Ein Schreiber", "II: Zwei Ufer", "III: Drei Stimmen");
            case INVENTORY -> List.of("Zählbuch", "Drei Stimmen.", "Das Gold blieb", "unter Aufsicht.");
            case CHARTER, MAP -> List.<String>of();
        };
        return !expected.isEmpty() && sign.getMessages(false).stream().map(Component::getString).toList().equals(expected);
    }

    boolean hasOriginalBook(ItemStack book, FerrySites.Site site) {
        if (book.isEmpty() || !book.has(DataComponents.WRITTEN_BOOK_CONTENT)) return false;
        return FerrySites.revision(site.road()) == 2 ? key.equals(marker(book)) : this == CHARTER || this == MAP;
    }

    boolean loaded(ServerLevel world, FerrySites.Site site) {
        var pos = position(site);
        return pos == null || world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    private String evidenceKey(String road) { return "ferry.v1." + road + "." + key; }

    boolean known(PlayerQuestData data, String road) {
        return !road.isEmpty() && data.getTradeRouteInt(evidenceKey(road)) == 1;
    }

    static boolean visited(PlayerQuestData data, String road, String site) {
        for (var evidence : values())
            if (evidence.site.equals(site) && evidence.known(data, road)) return true;
        return false;
    }

    static boolean visitedRoad(PlayerQuestData data, String road) {
        for (var evidence : values()) if (evidence.known(data, road)) return true;
        return false;
    }

    boolean record(PlayerQuestData data, String road) {
        if (!data.storyLanesWritable() || road.isEmpty() || data.getTradeRouteInt(evidenceKey(road)) != 0) return false;
        data.setTradeRouteInt(evidenceKey(road), 1);
        if (FerryDiscovery.road(data).isEmpty()) data.setTradeRouteString(FerryDiscovery.ROAD, road);
        return true;
    }
}
