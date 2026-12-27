package com.goodcontent.watercollection;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** The native block/state is unchanged; only the actual filled-cup originals persist. */
public final class NativeCupBlockEntity extends BlockEntity {
    public static final String KEY = "water_collection:native_cup_fifo";
    public static final String QUARANTINE_KEY = "water_collection:quarantined_cup_fifo";
    private final String block;
    private NativeCupQueue queue;
    private boolean corrupt;
    private CompoundTag poison;

    public NativeCupBlockEntity(BlockPos pos, BlockState state) {
        super(NativeCupEntities.CUPS.get(), pos, state);
        block = NativePlacedCups.blockId(state);
        queue = NativeCupQueue.unknown(NativePlacedCups.count(state));
    }
    boolean quarantined() { return corrupt; }
    public NativeCupQueue snapshot(BlockState expected) {
        if (corrupt) throw new IllegalStateException("Corrupt claimed native cup BE");
        if (!block.equals(NativePlacedCups.blockId(expected))) throw new IllegalArgumentException("Native cup block identity drift");
        NativeCupQueue preview = NativePlacedCups.preview(this, expected, queue);
        if (preview.size() != NativePlacedCups.count(expected)) throw new IllegalArgumentException("Native cup state/queue count drift");
        return preview;
    }
    public void commit(BlockState state, NativeCupQueue next) {
        if (corrupt || !block.equals(NativePlacedCups.blockId(state)) || next.size() != NativePlacedCups.count(state))
            throw new IllegalArgumentException("Native filled-cup commit/count disagreement");
        next.save(block); queue = next;
        if (level != null) level.getChunkAt(worldPosition).setUnsaved(true);
    }
    @Override public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains(QUARANTINE_KEY)) {
            corrupt = true;
            poison = readQuarantine(tag.get(QUARANTINE_KEY));
            return;
        }
        if (!tag.contains(KEY)) {
            if (tag.getString("id").equals("water_collection:native_drink_cups")) {
                corrupt = true; poison = quarantine("missing claimed native cup FIFO", null);
            } else { queue = NativeCupQueue.unknown(NativePlacedCups.count(getBlockState())); corrupt = false; poison = null; }
            return;
        }
        try {
            if (!tag.contains(KEY, Tag.TAG_COMPOUND)) throw new IllegalArgumentException("Wrong claimed native FIFO type");
            queue = NativeCupQueue.load(tag.getCompound(KEY), block, NativePlacedCups.count(getBlockState()));
            corrupt = false; poison = null;
        } catch (RuntimeException invalid) {
            corrupt = true; poison = quarantine("invalid claimed native cup FIFO", tag.get(KEY));
        }
    }
    /** Wrong saved BE id must not become a fresh UNKNOWN via vanilla lazy factory. */
    public static NativeCupBlockEntity rejectedSavedType(BlockPos pos, BlockState state, CompoundTag rejected) {
        NativeCupBlockEntity body = new NativeCupBlockEntity(pos, state);
        body.corrupt = true;
        body.poison = rejected.contains(QUARANTINE_KEY) ? readQuarantine(rejected.get(QUARANTINE_KEY))
                : quarantine("foreign or missing saved native cup BE id", rejected.get(KEY));
        return body;
    }
    static CompoundTag readQuarantine(Tag stored) {
        if (stored instanceof CompoundTag body) try { return NativeDrinkFacts.bounded(body); }
        catch (IllegalArgumentException ignored) { }
        return quarantine("unreadable native cup quarantine", stored);
    }
    static CompoundTag quarantine(String reason, Tag rejected) {
        var body = new CompoundTag(); body.putString("reason", reason);
        if (rejected == null) return body;
        body.put("claimed", rejected);
        try { return NativeDrinkFacts.bounded(body); }
        catch (IllegalArgumentException oversized) {
            body.remove("claimed"); body.putString("claimed_reason", "outside persistence bounds");
            return body;
        }
    }
    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (corrupt) tag.put(QUARANTINE_KEY, poison.copy());
        else tag.put(KEY, queue.save(block));
    }
}
