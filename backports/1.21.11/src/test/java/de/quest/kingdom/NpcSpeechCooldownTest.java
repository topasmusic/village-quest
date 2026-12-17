package de.quest.kingdom;

import static org.junit.jupiter.api.Assertions.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;

final class NpcSpeechCooldownTest {
    @Test void privateConversationProtectsListenerFromEveryAmbientSpeaker() {
        var gate=new NpcSpeechCooldown(); var listener=UUID.randomUUID();
        assertTrue(gate.allow(UUID.randomUUID(),listener,"Important",100,false));
        assertFalse(gate.allow(UUID.randomUUID(),listener,"Arrival",499,true));
        assertTrue(gate.allow(UUID.randomUUID(),listener,"Arrival",500,true));
        assertTrue(gate.allow(UUID.randomUUID(),UUID.randomUUID(),"Arrival",101,true));
    }
    @Test void clickFloodDoesNotExtendWaitAndRepeatsWaitThirtySeconds() {
        var gate=new NpcSpeechCooldown(); var npc=UUID.randomUUID();var player=UUID.randomUUID();
        assertTrue(gate.allow(npc,player,"Welcome",0,false));
        for(int tick=1;tick<160;tick++) assertFalse(gate.allow(npc,player,"Different",tick,false));
        assertTrue(gate.allow(npc,player,"Different",160,false));
        assertFalse(gate.allow(npc,player,"Different",759,false));
        assertTrue(gate.allow(npc,player,"Different",760,false));
    }
    @Test void listenersRemainIndependentAndAmbientSpeakersTakeTurns() {
        var gate=new NpcSpeechCooldown();var a=UUID.randomUUID();var b=UUID.randomUUID();var p=UUID.randomUUID();
        assertTrue(gate.allow(a,p,"Hello",100,true));
        assertFalse(gate.allow(b,p,"News",499,true));
        assertTrue(gate.allow(b,p,"News",500,true));
        assertTrue(gate.allow(a,UUID.randomUUID(),"Hello",101,true));
        assertTrue(gate.allow(a,p,"Trade",101,false));
        assertTrue(gate.allow(a,p,"After clock reset",0,false));
    }
    @Test void aReplyCanFollowOnlyTheDeliveredQuestionAndYieldsToPrivateSpeech() {
        var gate = new NpcSpeechCooldown();
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        var listener = UUID.randomUUID();
        var other = UUID.randomUUID();
        assertTrue(gate.allow(first, listener, "Question", 500, true));
        assertFalse(gate.allowReply(second, other, "Answer", 600, 500));
        assertTrue(gate.allowReply(second, listener, "Answer", 600, 500));
        assertFalse(gate.allowReply(second, listener, "Answer", 601, 500));
        assertTrue(gate.allow(first, other, "Question", 700, true));
        assertTrue(gate.allow(first, other, "Private", 750, false));
        assertFalse(gate.allowReply(second, other, "Answer", 800, 700));
    }

    @Test void anExplicitTopicCanFollowItsInvitationImmediatelyWithoutFloodingChat() {
        var gate = new NpcSpeechCooldown();
        var speaker = UUID.randomUUID();
        var listener = UUID.randomUUID();
        assertTrue(gate.allow(speaker, listener, "Invitation", 500, false));
        assertTrue(gate.allowTopic(speaker, listener, "The old board", 500));
        assertFalse(gate.allowTopic(speaker, listener, "The old board", 520));
        assertFalse(gate.allow(UUID.randomUUID(), listener, "Ambient", 600, true));
    }
}
