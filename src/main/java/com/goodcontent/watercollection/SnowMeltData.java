package com.goodcontent.watercollection;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;

final class SnowMeltData extends SavedData {
    private final Map<BlockPos, Long> deadlines = new HashMap<>();
    private final NavigableMap<Long, Set<BlockPos>> byDeadline = new TreeMap<>();

    static SnowMeltData load(CompoundTag root) {
        var result = new SnowMeltData();
        ListTag rows = root.getList("pending", Tag.TAG_COMPOUND);
        for (int i = 0; i < rows.size(); ++i) {
            CompoundTag row = rows.getCompound(i);
            if (row.contains("pos", Tag.TAG_LONG) && row.contains("due", Tag.TAG_LONG) && row.getLong("due") >= 0) {
                result.scheduleEarlier(BlockPos.of(row.getLong("pos")), row.getLong("due"));
            }
        }
        return result;
    }

    @Override
    public CompoundTag save(CompoundTag root) {
        var rows = new ListTag();
        deadlines.forEach((pos, deadline) -> {
            var row = new CompoundTag();
            row.putLong("pos", pos.asLong());
            row.putLong("due", deadline);
            rows.add(row);
        });
        root.put("pending", rows);
        return root;
    }

    void schedule(BlockPos pos, long deadline) {
        if (scheduleEarlier(pos.immutable(), deadline)) setDirty();
    }

    private boolean scheduleEarlier(BlockPos pos, long deadline) {
        Long before = deadlines.get(pos);
        if (before != null && deadline >= before) return false;
        update(pos, before, deadline);
        return true;
    }

    Map<BlockPos, Long> due(long now) {
        if (byDeadline.isEmpty() || now < byDeadline.firstKey()) return Map.of();
        Map<BlockPos, Long> due = new HashMap<>();
        byDeadline.headMap(now, true).forEach((deadline, positions) -> positions.forEach(pos -> due.put(pos, deadline)));
        return due;
    }

    void settle(BlockPos pos, long expected, Long retry) {
        Long current = deadlines.get(pos);
        if (current == null || current != expected) return;
        update(pos.immutable(), current, retry);
        setDirty();
    }

    private void update(BlockPos pos, Long before, Long after) {
        if (before != null) {
            var previous = byDeadline.get(before);
            previous.remove(pos);
            if (previous.isEmpty()) byDeadline.remove(before);
        }
        if (after == null) deadlines.remove(pos);
        else {
            deadlines.put(pos, after);
            byDeadline.computeIfAbsent(after, ignored -> new HashSet<>()).add(pos);
        }
    }
}
