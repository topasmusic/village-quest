package de.quest.kingdom;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.Tag;

/** Receipt proof stored in the existing QuestState document with the existing currency balance. */
public final class MarketWalletJournal {
    private Tag retained=new CompoundTag();
    private MarketTransferMarker marker;
    private Long balanceAfterOtherOperations;
    private boolean readOnly;
    public boolean readOnly() { return readOnly; }
    public Optional<MarketTransferMarker> marker() { return Optional.ofNullable(marker); }
    public boolean begin(UUID actor,MarketTransferMarker before,long currentBalance) {
        if(readOnly || before==null || !before.actor().equals(actor) || before.stage()!=MarketTransferMarker.Stage.BEFORE
                || before.beforeBalance()!=currentBalance) return false;
        if(marker!=null) {
            if(marker.receipt().equals(before.receipt())) return marker.stage()==MarketTransferMarker.Stage.BEFORE && marker.sameTransfer(before);
            if(marker.stage()!=MarketTransferMarker.Stage.COMMITTED && marker.stage()!=MarketTransferMarker.Stage.CANCELLED) return false;
        }
        marker=before;
        balanceAfterOtherOperations=null;
        return true;
    }

    /** Other currency operations update this proof in the same save as the wallet.
     * An already unexplained mismatch must never be treated as an ordinary credit or debit. */
    public void recordExternalChange(long before, long after) {
        if (marker != null && !readOnly && before != after && expectedBalance() == before) {
            balanceAfterOtherOperations = after;
        }
    }

    boolean confirmsBalance(long balance) {
        return marker != null && !readOnly && balance == expectedBalance();
    }

    private long expectedBalance() {
        if (balanceAfterOtherOperations != null) return balanceAfterOtherOperations;
        return switch (marker.stage()) {
            case AFTER, COMMITTED -> marker.afterBalance();
            case BEFORE, CANCELLED -> marker.beforeBalance();
        };
    }

    public boolean advance(MarketTransferMarker next) {
        if(readOnly || marker==null || next==null || !marker.sameTransfer(next)) return false;
        var old=marker.stage(); var stage=next.stage();
        if(old==stage) return true;
        if(!(old==MarketTransferMarker.Stage.BEFORE && (stage==MarketTransferMarker.Stage.AFTER || stage==MarketTransferMarker.Stage.CANCELLED)
                || old==MarketTransferMarker.Stage.AFTER && stage==MarketTransferMarker.Stage.COMMITTED)) return false;
        if (stage == MarketTransferMarker.Stage.AFTER) balanceAfterOtherOperations = null;
        marker=marker.withStage(stage); return true;
    }
    public Tag toNbt() {
        if(readOnly) return retained.copy(); var root=retained instanceof CompoundTag c?c.copy():new CompoundTag();
        root.putInt("schema",1);
        if(marker!=null) root.put("marker",marker.toNbt());
        if (balanceAfterOtherOperations == null) root.remove("balanceAfterOtherOperations");
        else root.putLong("balanceAfterOtherOperations", balanceAfterOtherOperations);
        return root;
    }
    public static MarketWalletJournal fromNbt(Tag raw) {
        var result=new MarketWalletJournal(); if(raw==null) return result;
        result.retained=raw.copy();
        if(!(raw instanceof CompoundTag root) || !(root.get("schema") instanceof IntTag) || root.getIntOr("schema",-1)!=1) { result.readOnly=true; return result; }
        if(root.contains("marker")) {
            result.marker=MarketTransferMarker.fromNbt(root.get("marker")).orElse(null);
            if(result.marker==null) result.readOnly=true;
        }
        if (root.contains("balanceAfterOtherOperations")) {
            if (result.marker == null || !(root.get("balanceAfterOtherOperations") instanceof net.minecraft.nbt.LongTag)
                    || root.getLongOr("balanceAfterOtherOperations", -1) < 0) result.readOnly = true;
            else result.balanceAfterOtherOperations = root.getLongOr("balanceAfterOtherOperations", -1);
        }
        return result;
    }
}
