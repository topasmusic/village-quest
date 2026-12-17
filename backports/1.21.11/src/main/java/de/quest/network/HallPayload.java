package de.quest.network;

import de.quest.hall.HallPlan;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Rotation;

public final class HallPayload {
    private HallPayload() {}

    private static Identifier id(String path) { return Identifier.parse("village-quest:" + path); }

    public record Row(Component label, Component button, String command) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Row> CODEC = StreamCodec.composite(
                ComponentSerialization.TRUSTED_STREAM_CODEC, Row::label,
                ComponentSerialization.TRUSTED_STREAM_CODEC, Row::button,
                ByteBufCodecs.stringUtf8(160), Row::command, Row::new);
    }

    public record Site(Component title, Component status, List<Row> rows) implements CustomPacketPayload {
        public static final Type<Site> ID = new Type<>(id("hall_site"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Site> CODEC = StreamCodec.composite(
                ComponentSerialization.TRUSTED_STREAM_CODEC, Site::title,
                ComponentSerialization.TRUSTED_STREAM_CODEC, Site::status,
                Row.CODEC.apply(ByteBufCodecs.list(64)), Site::rows, Site::new);

        @Override public Type<Site> type() { return ID; }
    }

    public enum ProjectState { LOCKED, AVAILABLE, BUILDING, COMPLETE }

    public enum BuildingCondition { UNCHECKED, INTACT, DAMAGED }

    public record Funding(int phase, int supplied, int required) {}

    public record ProjectCard(HallPlan.Kind kind, String version, ProjectState state, int built, Component condition,
                              List<Row> actions, Optional<BlockPos> site, BuildingCondition buildingCondition,
                              Optional<Funding> funding) {
        public ProjectCard(HallPlan.Kind kind, String version, ProjectState state, int built, Component condition, List<Row> actions) {
            this(kind,version,state,built,condition,actions,Optional.empty(),BuildingCondition.UNCHECKED);
        }

        public ProjectCard(HallPlan.Kind kind, String version, ProjectState state, int built, Component condition,
                           List<Row> actions, Optional<BlockPos> site, BuildingCondition buildingCondition) {
            this(kind, version, state, built, condition, actions, site, buildingCondition, Optional.empty());
        }

        private static final StreamCodec<RegistryFriendlyByteBuf, ProjectCard> CODEC = StreamCodec.of((out, card) -> {
            out.writeEnum(card.kind);
            out.writeUtf(card.version,64);
            out.writeEnum(card.state);
            out.writeVarInt(card.built);
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(out,card.condition);
            Row.CODEC.apply(ByteBufCodecs.list(3)).encode(out,card.actions);
            out.writeOptional(card.site, (buffer,pos) -> buffer.writeBlockPos(pos));
            out.writeEnum(card.buildingCondition);
            out.writeOptional(card.funding, (buffer, funding) -> {
                buffer.writeVarInt(funding.phase());
                buffer.writeVarInt(funding.supplied());
                buffer.writeVarInt(funding.required());
            });
        }, in -> new ProjectCard(in.readEnum(HallPlan.Kind.class),in.readUtf(64),in.readEnum(ProjectState.class),
                in.readVarInt(),ComponentSerialization.TRUSTED_STREAM_CODEC.decode(in),
                Row.CODEC.apply(ByteBufCodecs.list(3)).decode(in),in.readOptional(buffer -> buffer.readBlockPos()),
                in.readEnum(BuildingCondition.class),
                in.readOptional(buffer -> new Funding(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt()))));
    }

    public record Projects(List<ProjectCard> cards, List<Row> extras) implements CustomPacketPayload {
        public static final Type<Projects> ID = new Type<>(id("hall_projects_v4"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Projects> CODEC = StreamCodec.composite(
                ProjectCard.CODEC.apply(ByteBufCodecs.list(6)), Projects::cards,
                Row.CODEC.apply(ByteBufCodecs.list(64)), Projects::extras, Projects::new);
        @Override public Type<Projects> type() { return ID; }
    }

    public enum ExhibitStatus { UNKNOWN, EARNED, DISPLAYED, LOCKED }

    public record ExhibitSlot(ExhibitStatus status, ItemStack item, Component description, Component displayHint) {
        private static final StreamCodec<RegistryFriendlyByteBuf, ExhibitSlot> CODEC = StreamCodec.of((out, slot) -> {
            out.writeEnum(slot.status);
            if (slot.status != ExhibitStatus.UNKNOWN) {
                ItemStack.OPTIONAL_STREAM_CODEC.encode(out, slot.item);
                ComponentSerialization.TRUSTED_STREAM_CODEC.encode(out, slot.description);
                ComponentSerialization.TRUSTED_STREAM_CODEC.encode(out, slot.displayHint);
            }
        }, in -> {
            var state = in.readEnum(ExhibitStatus.class);
            return state == ExhibitStatus.UNKNOWN ? unknown() : new ExhibitSlot(state, ItemStack.OPTIONAL_STREAM_CODEC.decode(in),
                    ComponentSerialization.TRUSTED_STREAM_CODEC.decode(in), ComponentSerialization.TRUSTED_STREAM_CODEC.decode(in));
        });

        public static ExhibitSlot unknown() {
            return new ExhibitSlot(ExhibitStatus.UNKNOWN, ItemStack.EMPTY, Component.empty(), Component.empty());
        }
    }

    public record CollectionWing(HallPlan.Kind kind, boolean open, int displayed, Component unlock, List<ExhibitSlot> exhibits) {
        private static final StreamCodec<RegistryFriendlyByteBuf, CollectionWing> CODEC = StreamCodec.composite(
                StreamCodec.of((out, kind) -> out.writeEnum(kind), in -> in.readEnum(HallPlan.Kind.class)), CollectionWing::kind,
                ByteBufCodecs.BOOL, CollectionWing::open, ByteBufCodecs.VAR_INT, CollectionWing::displayed,
                ComponentSerialization.TRUSTED_STREAM_CODEC, CollectionWing::unlock,
                ExhibitSlot.CODEC.apply(ByteBufCodecs.list(32)), CollectionWing::exhibits, CollectionWing::new);
    }

    public record Collection(int displayed, int target, int light, List<CollectionWing> wings) implements CustomPacketPayload {
        public static final Type<Collection> ID = new Type<>(id("hall_collection_v2"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Collection> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Collection::displayed, ByteBufCodecs.VAR_INT, Collection::target,
                ByteBufCodecs.VAR_INT, Collection::light, CollectionWing.CODEC.apply(ByteBufCodecs.list(6)), Collection::wings,
                Collection::new);
        public int percent() { return target <= 0 ? 0 : (int) Math.clamp(100L * displayed / target, 0, 100); }
        @Override public Type<Collection> type() { return ID; }
    }

    public enum ExpansionState { FREE, BUILT, RESERVED, BLOCKED, UNLOADED }
    public record SiteShape(HallPlan.Kind kind,BlockPos min,BlockPos max,BlockPos entrance,Rotation rotation,ExpansionState state) {
        private static final StreamCodec<RegistryFriendlyByteBuf,SiteShape> CODEC=StreamCodec.of((out,s) -> {
            out.writeEnum(s.kind()); out.writeBlockPos(s.min()); out.writeBlockPos(s.max());
            out.writeBlockPos(s.entrance()); out.writeEnum(s.rotation()); out.writeEnum(s.state());
        }, in -> new SiteShape(in.readEnum(HallPlan.Kind.class),in.readBlockPos(),in.readBlockPos(),
                in.readBlockPos(),in.readEnum(Rotation.class),in.readEnum(ExpansionState.class)));
    }

    public record Socket(String id,SiteShape shape,Component reason) {
        private static final StreamCodec<RegistryFriendlyByteBuf,Socket> CODEC=StreamCodec.composite(
                ByteBufCodecs.stringUtf8(24),Socket::id,SiteShape.CODEC,Socket::shape,
                ComponentSerialization.TRUSTED_STREAM_CODEC,Socket::reason,Socket::new);
    }

    public record Planner(java.util.UUID token,HallPlan.Kind wing,List<HallPlan.Kind> choices,List<SiteShape> sites,List<Socket> sockets,int request)
            implements CustomPacketPayload {
        public Planner(java.util.UUID token,HallPlan.Kind wing,List<HallPlan.Kind> choices,List<SiteShape> sites,List<Socket> sockets) {
            this(token,wing,choices,sites,sockets,0);
        }
        public static final Type<Planner> ID=new Type<>(id("hall_expansion_planner_v2"));
        private static final StreamCodec<RegistryFriendlyByteBuf,List<HallPlan.Kind>> WINGS=
                StreamCodec.<RegistryFriendlyByteBuf,HallPlan.Kind>of((out,v)->out.writeEnum(v),in -> in.readEnum(HallPlan.Kind.class))
                        .apply(ByteBufCodecs.list(5));
        public static final StreamCodec<RegistryFriendlyByteBuf,Planner> CODEC=StreamCodec.of((out,p)->{
            out.writeUUID(p.token()); out.writeEnum(p.wing()); WINGS.encode(out,p.choices());
            SiteShape.CODEC.apply(ByteBufCodecs.list(6)).encode(out,p.sites());
            Socket.CODEC.apply(ByteBufCodecs.list(5)).encode(out,p.sockets());
            out.writeVarInt(p.request());
        },in -> new Planner(in.readUUID(),in.readEnum(HallPlan.Kind.class),WINGS.decode(in),
                SiteShape.CODEC.apply(ByteBufCodecs.list(6)).decode(in),Socket.CODEC.apply(ByteBufCodecs.list(5)).decode(in),in.readVarInt()));
        @Override public Type<Planner> type() { return ID; }
    }

    public record ExpansionAction(java.util.UUID token,HallPlan.Kind wing,String socket,boolean confirm,int request)
            implements CustomPacketPayload {
        public ExpansionAction(java.util.UUID token,HallPlan.Kind wing,String socket,boolean confirm) {
            this(token,wing,socket,confirm,0);
        }
        public static final Type<ExpansionAction> ID=new Type<>(id("hall_expansion_action_v2"));
        public static final StreamCodec<RegistryFriendlyByteBuf,ExpansionAction> CODEC=StreamCodec.of((out,p)->{
            out.writeUUID(p.token()); out.writeEnum(p.wing()); out.writeUtf(p.socket(),24); out.writeBoolean(p.confirm());
            out.writeVarInt(p.request());
        },in -> new ExpansionAction(in.readUUID(),in.readEnum(HallPlan.Kind.class),in.readUtf(24),in.readBoolean(),in.readVarInt()));
        @Override public Type<ExpansionAction> type() { return ID; }
    }

    public record RepairLine(int index,BlockPos pos,Component name,Optional<Identifier> material,int amount,boolean available) {
        private static final StreamCodec<RegistryFriendlyByteBuf,RepairLine> CODEC=StreamCodec.composite(
                ByteBufCodecs.VAR_INT,RepairLine::index,BlockPos.STREAM_CODEC,RepairLine::pos,
                ComponentSerialization.TRUSTED_STREAM_CODEC,RepairLine::name,
                Identifier.STREAM_CODEC.apply(ByteBufCodecs::optional),RepairLine::material,
                ByteBufCodecs.VAR_INT,RepairLine::amount,
                ByteBufCodecs.BOOL,RepairLine::available,RepairLine::new);

        public RepairLine(int index, BlockPos pos, Component name, Optional<Identifier> material, boolean available) {
            this(index, pos, name, material, material.isPresent() ? 1 : 0, available);
        }
    }

    private static final StreamCodec<io.netty.buffer.ByteBuf,List<Integer>> REPAIR_CHOICES=
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(8192));
    private static final StreamCodec<RegistryFriendlyByteBuf,java.util.Map<Identifier,Integer>> REPAIR_AMOUNTS=
            ByteBufCodecs.map(java.util.HashMap::new,Identifier.STREAM_CODEC,ByteBufCodecs.VAR_INT,64);

    public record Restoration(java.util.UUID project,HallPlan.Kind hall,boolean loaded,List<RepairLine> entries,
                              List<Integer> ordered,java.util.Map<Identifier,Integer> inventory,
                              java.util.Map<Identifier,Integer> delivered,boolean refund,boolean opening) implements CustomPacketPayload {
        public Restoration(java.util.UUID project, HallPlan.Kind hall, boolean loaded, List<RepairLine> entries,
                           List<Integer> ordered, java.util.Map<Identifier,Integer> inventory,
                           java.util.Map<Identifier,Integer> delivered, boolean refund) {
            this(project, hall, loaded, entries, ordered, inventory, delivered, refund, false);
        }
        public static final Type<Restoration> ID=new Type<>(id("hall_restoration_v3"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Restoration> CODEC=StreamCodec.of((out,value) -> {
            out.writeUUID(value.project()); out.writeEnum(value.hall()); out.writeBoolean(value.loaded());
            RepairLine.CODEC.apply(ByteBufCodecs.list(8192)).encode(out,value.entries());
            REPAIR_CHOICES.encode(out,value.ordered()); REPAIR_AMOUNTS.encode(out,value.inventory());
            REPAIR_AMOUNTS.encode(out,value.delivered()); out.writeBoolean(value.refund()); out.writeBoolean(value.opening());
        },in -> new Restoration(in.readUUID(),in.readEnum(HallPlan.Kind.class),in.readBoolean(),
                RepairLine.CODEC.apply(ByteBufCodecs.list(8192)).decode(in),REPAIR_CHOICES.decode(in),
                REPAIR_AMOUNTS.decode(in),REPAIR_AMOUNTS.decode(in),in.readBoolean(),in.readBoolean()));
        @Override public Type<Restoration> type() { return ID; }
    }

    public record RepairStatus(java.util.UUID project,BuildingCondition condition,Component restriction)
            implements CustomPacketPayload {
        public static final Type<RepairStatus> ID=new Type<>(id("hall_repair_status"));
        public static final StreamCodec<RegistryFriendlyByteBuf,RepairStatus> CODEC=StreamCodec.composite(
                net.minecraft.core.UUIDUtil.STREAM_CODEC,RepairStatus::project,
                StreamCodec.of((out,value) -> out.writeEnum(value),in -> in.readEnum(BuildingCondition.class)),RepairStatus::condition,
                ComponentSerialization.TRUSTED_STREAM_CODEC,RepairStatus::restriction,RepairStatus::new);
        @Override public Type<RepairStatus> type() { return ID; }
    }

    public record RepairAction(java.util.UUID project,Kind kind,List<Integer> selected) implements CustomPacketPayload {
        public enum Kind { SUPPLY, BEGIN, CANCEL, CLAIM, REPAIR_SELECTED, REPAIR_ALL, STATUS }
        public static final Type<RepairAction> ID=new Type<>(id("hall_repair_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf,RepairAction> CODEC=StreamCodec.of((out,value) -> {
            out.writeUUID(value.project()); out.writeEnum(value.kind()); REPAIR_CHOICES.encode(out,value.selected());
        },in -> new RepairAction(in.readUUID(),in.readEnum(Kind.class),REPAIR_CHOICES.decode(in)));
        @Override public Type<RepairAction> type() { return ID; }
    }

    public record Material(Identifier item, int index, int supplied, int required, boolean available) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Material> CODEC = StreamCodec.composite(
                Identifier.STREAM_CODEC, Material::item, ByteBufCodecs.VAR_INT, Material::index,
                ByteBufCodecs.VAR_INT, Material::supplied, ByteBufCodecs.VAR_INT, Material::required,
                ByteBufCodecs.BOOL, Material::available, Material::new);
    }

    public record Phase(int built, int total, List<Material> materials) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Phase> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Phase::built, ByteBufCodecs.VAR_INT, Phase::total,
                Material.CODEC.apply(ByteBufCodecs.list(128)), Phase::materials, Phase::new);
    }

    public record Construction(java.util.UUID project, HallPlan.Kind kind, String version, Component status,
                               List<Phase> phases, boolean paused, boolean manage, boolean restore, boolean opening, boolean complete)
            implements CustomPacketPayload {
        public Construction(java.util.UUID project, HallPlan.Kind kind, String version, Component status,
                            List<Phase> phases, boolean paused, boolean manage, boolean restore, boolean opening) {
            this(project,kind,version,status,phases,paused,manage,restore,opening,false);
        }
        public static final Type<Construction> ID = new Type<>(id("construction_project_v2"));
        private static final StreamCodec<RegistryFriendlyByteBuf, List<Phase>> PHASES = Phase.CODEC.apply(ByteBufCodecs.list(4));
        public static final StreamCodec<RegistryFriendlyByteBuf, Construction> CODEC = StreamCodec.of((buf, view) -> {
            buf.writeUUID(view.project); buf.writeEnum(view.kind); buf.writeUtf(view.version, 64);
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, view.status);
            PHASES.encode(buf, view.phases);
            buf.writeBoolean(view.paused); buf.writeBoolean(view.manage); buf.writeBoolean(view.restore); buf.writeBoolean(view.opening);
            buf.writeBoolean(view.complete);
        }, buf -> new Construction(buf.readUUID(), buf.readEnum(HallPlan.Kind.class), buf.readUtf(64),
                ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf), PHASES.decode(buf),
                buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean()));
        @Override public Type<Construction> type() { return ID; }
    }

    public record Preview(PreviewMode mode, HallPlan.Kind kind, BlockPos entrance, Rotation rotation, int chestFlags,
                          Component status, Optional<BlockPos> obstruction) implements CustomPacketPayload {
        public static final Type<Preview> ID = new Type<>(id("hall_preview_v3"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Preview> CODEC = StreamCodec.of(
                (buffer, preview) -> {
                    buffer.writeEnum(preview.mode());
                    buffer.writeEnum(preview.kind());
                    buffer.writeBlockPos(preview.entrance());
                    buffer.writeEnum(preview.rotation());
                    buffer.writeByte(preview.chestFlags());
                    ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buffer, preview.status());
                    buffer.writeBoolean(preview.obstruction().isPresent());
                    preview.obstruction().ifPresent(buffer::writeBlockPos);
                },
                buffer -> new Preview(buffer.readEnum(PreviewMode.class), buffer.readEnum(HallPlan.Kind.class), buffer.readBlockPos(),
                        buffer.readEnum(Rotation.class), buffer.readUnsignedByte(), ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buffer),
                        buffer.readBoolean() ? Optional.of(buffer.readBlockPos()) : Optional.empty()));

        public boolean attached() { return (chestFlags & 1) != 0; }
        public boolean mirrorChest() { return (chestFlags & 2) != 0; }

        @Override public Type<Preview> type() { return ID; }
    }

    public enum PreviewMode {
        CLEARED, VISIBLE, HIDDEN, INACTIVE;

        public boolean editing() { return this == VISIBLE || this == HIDDEN; }
    }

    public record PlacementAction(Kind kind) implements CustomPacketPayload {
        public enum Kind { ROTATE, CONFIRM, EXIT, TOGGLE_VISIBILITY, CANCEL }
        public static final Type<PlacementAction> ID = new Type<>(id("hall_placement_action_v2"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PlacementAction> CODEC = StreamCodec.of(
                (out, action) -> out.writeEnum(action.kind()), in -> new PlacementAction(in.readEnum(Kind.class)));

        @Override public Type<PlacementAction> type() { return ID; }
    }

    public record Figure(BlockPos plinth, ItemStack item, boolean phantom) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Figure> CODEC = StreamCodec.of(
                (buffer, figure) -> {
                    buffer.writeBlockPos(figure.plinth());
                    ItemStack.STREAM_CODEC.encode(buffer, figure.item());
                    buffer.writeBoolean(figure.phantom());
                },
                buffer -> new Figure(buffer.readBlockPos(), ItemStack.STREAM_CODEC.decode(buffer), buffer.readBoolean()));
    }

    public enum ScaffoldKind { STAKES, STOCK, TOWER, BENCH }
    public record Scaffold(BlockPos base, int height, int span, ScaffoldKind kind, net.minecraft.core.Direction facing) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Scaffold> CODEC = StreamCodec.of((out,prop) -> {
            out.writeBlockPos(prop.base());
            out.writeVarInt(prop.height());
            out.writeVarInt(prop.span());
            out.writeEnum(prop.kind());
            out.writeEnum(prop.facing());
        }, in -> new Scaffold(in.readBlockPos(),in.readVarInt(),in.readVarInt(),in.readEnum(ScaffoldKind.class),in.readEnum(net.minecraft.core.Direction.class)));
        public Scaffold {
            if (height < 2 || height > 14 || span < 1 || span > 9 || facing.getAxis().isVertical())
                throw new IllegalArgumentException("Invalid scaffold geometry");
        }
    }

    public record Figures(List<Figure> exhibits, List<Scaffold> scaffolds) implements CustomPacketPayload {
        public static final int MAX_SCAFFOLDS = 36;
        public static final Type<Figures> ID = new Type<>(id("hall_figures_v3"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Figures> CODEC = StreamCodec.composite(
                Figure.CODEC.apply(ByteBufCodecs.list(96)), Figures::exhibits,
                Scaffold.CODEC.apply(ByteBufCodecs.list(MAX_SCAFFOLDS)), Figures::scaffolds, Figures::new);

        @Override public Type<Figures> type() { return ID; }
    }

    public record MemoryStones(List<BlockPos> positions) implements CustomPacketPayload {
        public static final int LIMIT = 12;
        public static final Type<MemoryStones> ID = new Type<>(id("hall_memory_stones"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MemoryStones> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(LIMIT)), MemoryStones::positions, MemoryStones::new);

        @Override public Type<MemoryStones> type() { return ID; }
    }
}
