package de.quest.kingdom;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;

/** One curated innkeeper and a small list of actually inspected authored ruins. */
public final class InnDrawingMemory {
    public record Site(UUID source,BlockPos center,boolean verified) {
        public Site { Objects.requireNonNull(source); center=center.immutable(); }
    }
    public record Binding(UUID id,UUID person,UUID village,String name,Site site) {}
    private final LivingKingdomsState state;
    private final List<Site> sites=new ArrayList<>();
    private Binding binding;
    private boolean recognized,opaque;
    private Tag retained=new CompoundTag();
    InnDrawingMemory(LivingKingdomsState state) { this.state=state; }
    boolean readOnly() { return opaque || state.readOnly(); }
    List<Site> sites() { return readOnly()?List.of():List.copyOf(sites); }
    Binding binding() { return readOnly()?null:binding; }
    boolean recognized() { return !readOnly() && recognized; }
    void observe(UUID source,BlockPos center,boolean verified) {
        if(readOnly() || source==null || center==null || Math.abs((long)center.getX())>29_999_984 || Math.abs((long)center.getZ())>29_999_984
                || center.getY()< -63 || center.getY()>317) return;
        int index=-1;
        for(int i=0;i<sites.size();i++) if(sites.get(i).center.equals(center)) { index=i; break; }
        if(index<0) {
            if(sites.size()>=8) return;
            sites.add(new Site(source,center,verified)); state.setDirty();
        } else if(sites.get(index).verified!=verified) {
            sites.set(index,new Site(sites.get(index).source,center,verified)); state.setDirty();
        }
    }
    boolean curate(Binding proposed) {
        if(readOnly() || proposed==null) return false;
        if(binding!=null) return binding.equals(proposed);
        var person=state.people().staff(proposed.village,KingdomPersonRegistry.Role.INNKEEPER).orElse(null);
        if(person==null || !person.id().equals(proposed.person) || !person.name().equals(proposed.name)
                || sites.stream().noneMatch(s -> s.equals(proposed.site) && s.verified)) return false;
        binding=proposed; state.setDirty(); return true;
    }
    void recognize(UUID id) {
        if(!readOnly() && binding!=null && binding.id.equals(id) && !recognized) { recognized=true; state.setDirty(); }
    }
    void load(Tag payload) {
        if(payload==null) return;
        retained=payload.copy();
        try {
            if(!(payload instanceof CompoundTag root) || !(root.get("schema") instanceof IntTag) || root.getIntOr("schema",0)!=1
                    || !(root.get("sites") instanceof ListTag rows) || rows.size()>8) throw new IllegalArgumentException();
            for(var row:rows) {
                if(!(row instanceof CompoundTag tag) || !(tag.get("x") instanceof IntTag) || !(tag.get("y") instanceof IntTag)
                        || !(tag.get("z") instanceof IntTag) || !(tag.get("verified") instanceof ByteTag)) throw new IllegalArgumentException();
                var site=new Site(UUID.fromString(tag.getStringOr("source","")),new BlockPos(tag.getIntOr("x",0),tag.getIntOr("y",0),tag.getIntOr("z",0)),tag.getBooleanOr("verified",false));
                if(Math.abs((long)site.center.getX())>29_999_984 || Math.abs((long)site.center.getZ())>29_999_984 || site.center.getY()< -63 || site.center.getY()>317
                        || sites.stream().anyMatch(s -> s.center.equals(site.center))) throw new IllegalArgumentException();
                sites.add(site);
            }
            if(root.contains("binding")) {
                if(!(root.get("binding") instanceof CompoundTag b) || !(b.get("site") instanceof IntTag)) throw new IllegalArgumentException();
                int index=b.getIntOr("site",-1); if(index<0 || index>=sites.size()) throw new IllegalArgumentException();
                String name=b.getStringOr("name",""); if(name.isBlank() || name.length()>96) throw new IllegalArgumentException();
                binding=new Binding(UUID.fromString(b.getStringOr("id","")),UUID.fromString(b.getStringOr("person","")),UUID.fromString(b.getStringOr("village","")),name,sites.get(index));
                recognized=b.getBooleanOr("recognized",false);
            }
        } catch(RuntimeException malformed) { sites.clear(); binding=null; opaque=true; }
    }
    Tag toNbt() {
        if(opaque) return retained.copy();
        var root=retained instanceof CompoundTag tag?tag.copy():new CompoundTag(); root.putInt("schema",1);
        var rows=new ListTag();
        for(var site:sites) {
            var row=new CompoundTag(); row.putString("source",site.source.toString());
            row.putInt("x",site.center.getX()); row.putInt("y",site.center.getY()); row.putInt("z",site.center.getZ()); row.putBoolean("verified",site.verified); rows.add(row);
        }
        root.put("sites",rows);
        if(binding!=null) {
            var b=new CompoundTag(); b.putString("id",binding.id.toString()); b.putString("person",binding.person.toString()); b.putString("village",binding.village.toString()); b.putString("name",binding.name);
            int index=-1; for(int i=0;i<sites.size();i++) if(sites.get(i).center.equals(binding.site.center)) index=i;
            b.putInt("site",index); b.putBoolean("recognized",recognized); root.put("binding",b);
        }
        return root;
    }
}
