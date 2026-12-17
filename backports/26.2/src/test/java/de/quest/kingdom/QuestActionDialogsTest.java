package de.quest.kingdom;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import de.quest.network.InnQuestChoicesPayload;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

final class QuestActionDialogsTest {
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(value=InnQuestChoicesPayload.Kind.class,names={"NEW","TURN_IN"})
    void immediateQuestReplyBypassesGreetingPaceAndConsumesSelectionOnlyOnce(InnQuestChoicesPayload.Kind kind) {
        var actor=mock(net.minecraft.server.level.ServerPlayer.class);
        var npc=mock(de.quest.entity.KingdomNpcEntity.class);
        var level=mock(net.minecraft.server.level.ServerLevel.class);
        var server=mock(net.minecraft.server.MinecraftServer.class);
        var commands=mock(net.minecraft.commands.Commands.class);
        var source=mock(net.minecraft.commands.CommandSourceStack.class);
        when(actor.level()).thenReturn(level);
        when(actor.isAlive()).thenReturn(true);
        when(actor.getUUID()).thenReturn(java.util.UUID.randomUUID());
        when(npc.level()).thenReturn(level);
        when(npc.isAlive()).thenReturn(true);
        when(npc.getDisplayName()).thenReturn(Component.literal("Juna"));
        when(npc.getUUID()).thenReturn(java.util.UUID.randomUUID());
        when(actor.hasLineOfSight(npc)).thenReturn(true);
        when(level.getEntity(npc.getUUID())).thenReturn(npc);
        when(level.getServer()).thenReturn(server);
        when(server.overworld()).thenReturn(level);
        when(server.isSameThread()).thenReturn(true);
        when(server.getCommands()).thenReturn(commands);
        when(actor.createCommandSourceStack()).thenReturn(source);
        var greeting=Component.literal("Ready to return?");
        var conclusion=Component.literal("Thank you for the drawing.");
        var command="/vq drawing owner quest "+(kind==InnQuestChoicesPayload.Kind.NEW?"accept":"return");
        var callback = new java.util.concurrent.atomic.AtomicReference<net.minecraft.commands.CommandResultCallback>();
        when(source.withCallback(any(net.minecraft.commands.CommandResultCallback.class))).thenAnswer(call -> {
            callback.set(call.getArgument(0));
            return source;
        });
        doAnswer(call -> {
            callback.get().onResult(true, 1);
            assertTrue(NpcSpeechService.privateLine(actor,npc,conclusion,conclusion));
            return null;
        }).when(commands).performPrefixedCommand(source,command);
        var sent=new java.util.ArrayList<InnQuestChoicesPayload>();
        try (var networking=mockStatic(net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.class);
             var portrait=mockStatic(NpcPortrait.class);
             var identities=mockStatic(KingdomNpcService.class)) {
            identities.when(() -> KingdomNpcService.available(level,npc)).thenReturn(java.util.Optional.empty());
            portrait.when(() -> NpcPortrait.texture(npc)).thenReturn(InnQuestChoicesPayload.NO_PORTRAIT);
            networking.when(() -> net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(eq(actor),any()))
                    .thenAnswer(call -> { sent.add(call.getArgument(1)); return null; });
            assertTrue(NpcSpeechService.privateLine(actor,npc,greeting,greeting));
            assertFalse(NpcSpeechService.privateLine(actor,npc,conclusion,conclusion));
            var option=new InnQuestChoicesPayload.Choice(Component.literal("Quest action"),command,false,kind);
            QuestActionDialogs.send(actor,new InnQuestChoicesPayload(List.of(option)),npc);
            String token=sent.getFirst().choices().getFirst().command().split(" ")[2];
            assertEquals(1,QuestActionDialogs.choose(actor,token,0));
            assertEquals(0,QuestActionDialogs.choose(actor,token,0));
            verify(actor,times(1)).sendSystemMessage(conclusion);
            assertFalse(QuestActionDialogs.selectedReply(actor,npc));
        }
    }

    @Test void oneInteractionKeepsExplicitCharterDestinationWhenMoreTopicsAreAdded() {
        var charter = new InnQuestChoicesPayload(Component.literal("Leader"), Component.literal("The charter is ready."),
                InnQuestChoicesPayload.NO_PORTRAIT, List.of(),true,false,InnQuestChoicesPayload.Destination.CHARTER);
        var trade = new InnQuestChoicesPayload(List.of(new InnQuestChoicesPayload.Choice(
                Component.literal("Trade"),KingdomNpcService.TRADE_DIALOG_ACTION,false,InnQuestChoicesPayload.Kind.TRADE)));
        var merged = QuestActionDialogs.merge(charter, trade);
        assertEquals(InnQuestChoicesPayload.Destination.CHARTER, merged.destination());
        assertEquals("The charter is ready.", merged.dialogue().getString());
        assertEquals(List.of(KingdomNpcService.TRADE_DIALOG_ACTION),
                merged.choices().stream().map(InnQuestChoicesPayload.Choice::command).toList());
    }

    @Test void dialogKeepsTheInformationAndCollectsUniqueQuestActionsFromArgumentsAndSiblings() {
        var action=Component.literal("Accept").withStyle(style->style.withClickEvent(new ClickEvent.RunCommand("/vq daily accept")));
        var external=Component.literal("Help").withStyle(style->style.withClickEvent(new ClickEvent.RunCommand("/help")));
        var original=Component.translatableWithFallback("test.dialog","Offer %s",action).append(action).append(external);
        var choices=new LinkedHashMap<String,InnQuestChoicesPayload.Choice>();
        var clean=QuestActionDialogs.strip(original,choices,0);
        assertEquals(List.of("/vq daily accept"),List.copyOf(choices.keySet()));
        assertEquals("Accept",choices.values().iterator().next().label().getString());
        assertEquals("Offer Help",clean.getString());
        assertEquals(external.getStyle(),clean.getSiblings().getLast().getStyle());
    }

    @Test void hallDedicationAndSpecialistTrialsCarryTheirActualRoles() {
        var label = Component.literal("Action");
        var dedication = InnQuestChoices.choice(label,"/vq local_story person hall_bless");
        var workplace = InnQuestChoices.choice(label,"/vq local_story person lw2_through");
        var recovery = InnQuestChoices.choice(label,"/vq local_story person ferry.realm.wizard.rune_recovery");
        assertEquals(InnQuestChoicesPayload.Kind.TURN_IN,dedication.kind());
        assertEquals(InnQuestChoicesPayload.Kind.ACTIVE,workplace.kind());
        assertEquals(InnQuestChoicesPayload.Kind.ACTIVE,recovery.kind());
        assertTrue(recovery.mapIcon());
    }

    @Test void rapidNpcClicksAreTrackedPerPlayerAndNpc() {
        var pace=new NpcSpeechCooldown();
        var actor=java.util.UUID.randomUUID();
        var speaker=java.util.UUID.randomUUID();
        assertTrue(pace.allowInteraction(speaker,actor,100));
        assertFalse(pace.allowInteraction(speaker,actor,102));
        assertTrue(pace.allowInteraction(speaker,java.util.UUID.randomUUID(),102));
        assertTrue(pace.allowInteraction(java.util.UUID.randomUUID(),actor,102));
        assertTrue(pace.allowInteraction(speaker,actor,124));
    }
}
