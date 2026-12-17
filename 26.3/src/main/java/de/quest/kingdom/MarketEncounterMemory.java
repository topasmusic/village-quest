package de.quest.kingdom;

import de.quest.data.PlayerQuestData;
import java.util.*;

/** Last successfully delivered market occasion per stable person, bounded per listener. */
final class MarketEncounterMemory {
    static final String KEY="kingdoms.market.heard.v1";
    record Heard(UUID person,UUID visit,UUID host,long tick) {}
    static List<Heard> read(PlayerQuestData data) {
        return read(data, KEY);
    }
    private static List<Heard> read(PlayerQuestData data, String key) {
        var result=new ArrayList<Heard>();
        String saved=data.getTradeRouteString(key);
        if(saved.length()>4096) return List.of();
        for(String row:saved.split(";")) {
            try {
                var fields=row.split("/"); if(fields.length!=4) continue;
                var heard=new Heard(UUID.fromString(fields[0]),UUID.fromString(fields[1]),UUID.fromString(fields[2]),Long.parseLong(fields[3]));
                if(heard.tick>=0 && result.stream().noneMatch(h -> h.person.equals(heard.person))) result.add(heard);
                if(result.size()==16) break;
            } catch(IllegalArgumentException malformed) { /* Old or incomplete markers prove nothing. */ }
        }
        return List.copyOf(result);
    }
    static boolean ready(PlayerQuestData data,UUID person,UUID visit,long now) {
        return ready(data, person, visit, now, KingdomPersonRegistry.Role.INNKEEPER);
    }
    static boolean ready(PlayerQuestData data, UUID person, UUID visit, long now, KingdomPersonRegistry.Role role) {
        return now>=0 && read(data, key(role)).stream().filter(h -> h.person.equals(person))
                .noneMatch(h -> h.visit.equals(visit) || now>=h.tick && now-h.tick<24000);
    }
    static void delivered(PlayerQuestData data,UUID person,UUID visit,UUID host,long now) {
        delivered(data, person, visit, host, now, KingdomPersonRegistry.Role.INNKEEPER);
    }
    static void delivered(PlayerQuestData data, UUID person, UUID visit, UUID host, long now, KingdomPersonRegistry.Role role) {
        if(now<0) return;
        String key = key(role);
        var heard=new ArrayList<>(read(data, key)); heard.removeIf(h -> h.person.equals(person));
        heard.addFirst(new Heard(person,visit,host,now));
        data.setTradeRouteString(key,String.join(";",heard.stream().limit(16)
                .map(h -> h.person+"/"+h.visit+"/"+h.host+"/"+h.tick).toList()));
    }
    private static String key(KingdomPersonRegistry.Role role) {
        return role == KingdomPersonRegistry.Role.STOREKEEPER ? KEY + ".storekeeper" : KEY;
    }
}
