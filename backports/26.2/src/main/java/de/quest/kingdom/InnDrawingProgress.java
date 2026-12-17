package de.quest.kingdom;

import de.quest.data.PlayerQuestData;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.BlockPos;

/** A personal copy remains readable even if the world binding or the original NPC is absent. */
final class InnDrawingProgress {
    static final String KEY="kingdoms.inn_drawing.record";
    enum Stage { INVESTIGATING, BLOCKED, ENDED, COMPLETE }
    record Entry(UUID id,UUID person,UUID village,String name,BlockPos center,int observations,Stage stage,boolean recalled) {
        boolean matches(InnDrawingMemory.Binding binding) {
            return binding!=null && id.equals(binding.id()) && person.equals(binding.person()) && village.equals(binding.village()) && center.equals(binding.site().center());
        }
        Entry observed(int bit) { return new Entry(id,person,village,name,center,observations|bit,Stage.INVESTIGATING,recalled); }
        Entry stage(Stage value) { return new Entry(id,person,village,name,center,observations,value,recalled); }
        Entry recall() { return new Entry(id,person,village,name,center,observations,stage,true); }
    }
    static Entry read(PlayerQuestData data) {
        String saved=data.getTradeRouteString(KEY);
        if(saved.length()>1024) return null;
        try {
            var fields=saved.split("/",-1); if(fields.length!=12 || !fields[0].equals("1")) return null;
            String name=new String(Base64.getUrlDecoder().decode(fields[4]),StandardCharsets.UTF_8);
            var center=new BlockPos(Integer.parseInt(fields[5]),Integer.parseInt(fields[6]),Integer.parseInt(fields[7]));
            int observations=Integer.parseInt(fields[8]); var stage=Stage.valueOf(fields[9]);
            if(name.isBlank() || name.length()>96 || observations<0 || observations>3 || !fields[10].equals("minecraft:overworld")
                    || !Set.of("0","1").contains(fields[11]) || stage==Stage.COMPLETE && observations!=3
                    || Math.abs((long)center.getX())>29_999_984 || Math.abs((long)center.getZ())>29_999_984 || center.getY()< -63 || center.getY()>317) return null;
            return new Entry(UUID.fromString(fields[1]),UUID.fromString(fields[2]),UUID.fromString(fields[3]),name,center,observations,stage,fields[11].equals("1"));
        } catch(IllegalArgumentException invalid) { return null; }
    }
    static boolean empty(PlayerQuestData data) { return data.getTradeRouteString(KEY).isEmpty(); }
    static Entry begin(InnDrawingMemory.Binding binding) {
        return new Entry(binding.id(),binding.person(),binding.village(),binding.name(),binding.site().center(),0,Stage.INVESTIGATING,false);
    }
    static InnDrawingMemory.Binding recoverBinding(Entry entry,KingdomPersonRegistry.View person,List<InnDrawingMemory.Site> sites) {
        if(entry==null || person==null || person.role()!=KingdomPersonRegistry.Role.INNKEEPER || person.guest()>=0
                || !entry.person.equals(person.id()) || !entry.village.equals(person.village()) || !entry.name.equals(person.name())) return null;
        return sites.stream().filter(s -> s.verified() && s.center().equals(entry.center)).findFirst()
                .map(site -> new InnDrawingMemory.Binding(entry.id,entry.person,entry.village,entry.name,site)).orElse(null);
    }
    static void save(PlayerQuestData data,Entry entry) {
        data.setTradeRouteString(KEY,"1/"+entry.id+"/"+entry.person+"/"+entry.village+"/"+Base64.getUrlEncoder().withoutPadding().encodeToString(entry.name.getBytes(StandardCharsets.UTF_8))
                +"/"+entry.center.getX()+"/"+entry.center.getY()+"/"+entry.center.getZ()+"/"+entry.observations+"/"+entry.stage+"/minecraft:overworld/"+(entry.recalled?1:0));
    }
}
