package de.quest.network;

import de.quest.VillageQuest;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** A read-only personal view. It has no mutation or authorization fields. */
public record StoryRewardOverviewPayload(Component title, List<Component> lines, boolean tradeMap, List<RewardRow> rewards,
                                         Component speaker, Identifier portrait)
        implements CustomPacketPayload {
    private static final int MAX_LINES = 32;
    public static final Type<StoryRewardOverviewPayload> ID =
            new Type<>(Identifier.fromNamespaceAndPath(VillageQuest.MOD_ID, "story_reward_overview_v3"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StoryRewardOverviewPayload> CODEC = StreamCodec.of(
            (out, view) -> {
                ComponentSerialization.TRUSTED_STREAM_CODEC.encode(out, view.title);
                ComponentSerialization.TRUSTED_STREAM_CODEC.encode(out,view.speaker);
                out.writeIdentifier(view.portrait);
                out.writeBoolean(view.tradeMap);
                out.writeVarInt(view.lines.size());
                for (var line : view.lines) ComponentSerialization.TRUSTED_STREAM_CODEC.encode(out, line);
                out.writeVarInt(view.rewards.size());
                for (var reward:view.rewards) {
                    ItemStack.OPTIONAL_STREAM_CODEC.encode(out,reward.icon());
                    ComponentSerialization.TRUSTED_STREAM_CODEC.encode(out,reward.name());
                    ComponentSerialization.TRUSTED_STREAM_CODEC.encode(out,reward.status());
                    out.writeBoolean(reward.delivered());
                }
            }, in -> {
                var title = ComponentSerialization.TRUSTED_STREAM_CODEC.decode(in);
                var speaker = ComponentSerialization.TRUSTED_STREAM_CODEC.decode(in);
                var portrait = in.readIdentifier();
                boolean map = in.readBoolean();
                int count = in.readVarInt();
                if (count < 0 || count > MAX_LINES) throw new IllegalArgumentException("Overview too large");
                var lines = new ArrayList<Component>(count);
                for (int i = 0; i < count; i++) lines.add(ComponentSerialization.TRUSTED_STREAM_CODEC.decode(in));
                int rewards=in.readVarInt();
                if (rewards<0 || rewards>MAX_LINES) throw new IllegalArgumentException("Too many reward rows");
                var rows=new ArrayList<RewardRow>(rewards);
                for(int i=0;i<rewards;i++) rows.add(new RewardRow(ItemStack.OPTIONAL_STREAM_CODEC.decode(in),
                        ComponentSerialization.TRUSTED_STREAM_CODEC.decode(in),ComponentSerialization.TRUSTED_STREAM_CODEC.decode(in),in.readBoolean()));
                return new StoryRewardOverviewPayload(title, lines, map, rows, speaker, portrait);
            });

    public StoryRewardOverviewPayload(Component title,List<Component> lines,boolean tradeMap) {
        this(title,lines,tradeMap,List.of());
    }

    public StoryRewardOverviewPayload(Component title,List<Component> lines,boolean tradeMap,List<RewardRow> rewards) {
        this(title,lines,tradeMap,rewards,Component.empty(),de.quest.kingdom.NpcPortrait.NONE);
    }

    public record RewardRow(ItemStack icon,Component name,Component status,boolean delivered) {}

    public StoryRewardOverviewPayload {
        lines = List.copyOf(lines);
        rewards=List.copyOf(rewards);
        if (lines.size() > MAX_LINES || rewards.size()>MAX_LINES) throw new IllegalArgumentException("Overview too large");
    }

    @Override public Type<StoryRewardOverviewPayload> type() { return ID; }
}
