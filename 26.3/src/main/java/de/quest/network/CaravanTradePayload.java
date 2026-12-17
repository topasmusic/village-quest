package de.quest.network;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

public record CaravanTradePayload(UUID session, Component trader, long balance, int remaining,
                                  List<Offer> offers, Component feedback, Identifier portrait) implements CustomPacketPayload {
    private static final int MAX_OFFERS = 16;
    public static final Type<CaravanTradePayload> ID = new Type<>(id("caravan_trade_view_v2"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CaravanTradePayload> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, CaravanTradePayload::session,
            ComponentSerialization.TRUSTED_STREAM_CODEC, CaravanTradePayload::trader,
            ByteBufCodecs.VAR_LONG, CaravanTradePayload::balance,
            ByteBufCodecs.VAR_INT, CaravanTradePayload::remaining,
            Offer.CODEC.apply(ByteBufCodecs.list(MAX_OFFERS)), CaravanTradePayload::offers,
            ComponentSerialization.TRUSTED_STREAM_CODEC, CaravanTradePayload::feedback,
            Identifier.STREAM_CODEC,CaravanTradePayload::portrait,CaravanTradePayload::new);

    public CaravanTradePayload(UUID session,Component trader,long balance,int remaining,List<Offer> offers,Component feedback) {
        this(session,trader,balance,remaining,offers,feedback,de.quest.kingdom.NpcPortrait.NONE);
    }

    public CaravanTradePayload {
        offers = List.copyOf(offers);
        if (balance < 0 || remaining < 0 || offers.size() > MAX_OFFERS) throw new IllegalArgumentException("Invalid caravan shop");
    }

    public record Offer(ItemStack item, long price) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Offer> CODEC = StreamCodec.composite(
                ItemStack.STREAM_CODEC, Offer::item, ByteBufCodecs.VAR_LONG, Offer::price, Offer::new);
    }

    public record Buy(UUID session, int offer) implements CustomPacketPayload {
        public static final int CLOSE = -1;
        public static final Type<Buy> ID = new Type<>(id("caravan_trade_buy"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Buy> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Buy::session, ByteBufCodecs.VAR_INT, Buy::offer, Buy::new);
        public Buy {
            if (offer < CLOSE || offer >= MAX_OFFERS) throw new IllegalArgumentException("Invalid caravan offer");
        }
        @Override public Type<Buy> type() { return ID; }
    }

    @Override public Type<CaravanTradePayload> type() { return ID; }
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("village-quest", name); }
}
