package de.quest.kingdom;

import java.util.LinkedHashMap;
import java.util.UUID;

/** Per-recipient speech pacing. Rejects do not extend the wait; gameplay actions are independent. */
final class NpcSpeechCooldown {
    private record Key(UUID speaker,UUID listener,boolean ambient,boolean topic) {}
    private record Said(long tick,String line) {}
    private final LinkedHashMap<Key,Said> last=new LinkedHashMap<>();
    private final LinkedHashMap<UUID,Long> ambient=new LinkedHashMap<>();
    private final LinkedHashMap<UUID,Long> privateSpeech=new LinkedHashMap<>();
    private record Interaction(UUID speaker, UUID player) {}
    private final LinkedHashMap<Interaction,Long> interactions=new LinkedHashMap<>();
    boolean allowInteraction(UUID speaker,UUID player,long tick) {
        var key=new Interaction(speaker,player);
        var last=interactions.get(key);
        if (last!=null && tick>=last && tick-last<24) return false;
        interactions.remove(key);
        interactions.put(key,tick);
        if (interactions.size()>512) interactions.remove(interactions.keySet().iterator().next());
        return true;
    }
    boolean allow(UUID speaker,UUID listener,String line,long now,boolean nearby) {
        return allow(speaker, listener, line, now, nearby, false, -1);
    }
    boolean allowReply(UUID speaker, UUID listener, String line, long now, long question) {
        if (question < 0 || now <= question || !Long.valueOf(question).equals(ambient.get(listener))) return false;
        return allow(speaker, listener, line, now, true, false, question);
    }
    boolean allowTopic(UUID speaker, UUID listener, String line, long now) {
        return allow(speaker, listener, line, now, false, true, -1);
    }
    private boolean allow(UUID speaker, UUID listener, String line, long now, boolean nearby, boolean topic, long question) {
        if(speaker==null || listener==null || line==null || line.isBlank() || now<0) return false;
        Key key=new Key(speaker,listener,nearby,topic); Said previous=last.get(key);
        if(previous!=null && now>=previous.tick && now-previous.tick<(previous.line.equals(line)?600:topic?20:160)) return false;
        Long around=ambient.get(listener);
        if(nearby && around!=null && now>=around && now-around<400 && around!=question) return false;
        Long addressed=privateSpeech.get(listener);
        if(nearby && addressed!=null && now>=addressed && now-addressed<400) return false;
        last.remove(key); last.put(key,new Said(now,line));
        while(last.size()>512) last.remove(last.keySet().iterator().next());
        if(nearby) {
            ambient.remove(listener); ambient.put(listener,now);
            while(ambient.size()>128) ambient.remove(ambient.keySet().iterator().next());
        } else {
            privateSpeech.remove(listener); privateSpeech.put(listener,now);
            while(privateSpeech.size()>128) privateSpeech.remove(privateSpeech.keySet().iterator().next());
        }
        return true;
    }
}
