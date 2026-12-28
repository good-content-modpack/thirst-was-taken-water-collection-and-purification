package com.goodcontent.watercollection;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.function.Function;

public final class SnowMeltHandler {
    private static final long MELT_DELAY_TICKS = 5L * 20L;
    private static final String DATA_KEY = "water_collection_snow_melts";

    private SnowMeltHandler() {
    }

    @SubscribeEvent
    public static void onBlockPlaced(final BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        final BlockPos pos = event.getPos();
        switch (classify(level, pos)) {
            case LIT_FIRE, UNLIT_FIRE -> scheduleAroundCampfire(level, pos);
            case SNOW -> scheduleCandidate(level, pos);
        }
    }

    @SubscribeEvent
    public static void onCampfireInteraction(final PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Cell cell = classify(level, event.getPos());
        if (cell == Cell.LIT_FIRE || cell == Cell.UNLIT_FIRE) scheduleAroundCampfire(level, event.getPos());
    }

    @SubscribeEvent
    public static void onLevelTick(final TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        SnowMeltData data = level.getDataStorage().get(SnowMeltData::load, DATA_KEY);
        if (data == null) return;
        final long now = level.getGameTime();
        data.due(now).forEach((pos, deadline) -> {
            switch (evaluate(pos, at -> classify(level, at))) {
                case REMOVE -> data.settle(pos, deadline, null);
                case RETRY -> data.settle(pos, deadline, now + MELT_DELAY_TICKS);
                case MELT -> {
                    // Retire/update this attempt before block updates can notify other hooks.
                    data.settle(pos, deadline, now + MELT_DELAY_TICKS);
                    if (level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState())) {
                        data.settle(pos, now + MELT_DELAY_TICKS, null);
                    }
                }
            }
        });
    }

    static void scheduleCandidate(final ServerLevel level, final BlockPos candidate) {
        if (evaluate(candidate, at -> classify(level, at)) == Decision.REMOVE) return;
        level.getDataStorage().computeIfAbsent(SnowMeltData::load, SnowMeltData::new, DATA_KEY)
                .schedule(candidate, level.getGameTime() + MELT_DELAY_TICKS);
    }

    static void scheduleAroundCampfire(final ServerLevel level, final BlockPos campfirePos) {
        for (BlockPos candidate : neighbors(campfirePos)) scheduleCandidate(level, candidate);
    }

    private static Cell classify(ServerLevel level, BlockPos pos) {
        if (level.isOutsideBuildHeight(pos)) return Cell.OTHER;
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return Cell.UNAVAILABLE;
        var state = chunk.getBlockState(pos);
        if (state.is(Blocks.SNOW_BLOCK)) return Cell.SNOW;
        if (!(state.getBlock() instanceof CampfireBlock)) return Cell.OTHER;
        return state.getValue(CampfireBlock.LIT) ? Cell.LIT_FIRE : Cell.UNLIT_FIRE;
    }

    static Decision evaluate(BlockPos snow, Function<BlockPos, Cell> classify) {
        Cell current = classify.apply(snow);
        if (current == Cell.UNAVAILABLE) return Decision.RETRY;
        if (current != Cell.SNOW) return Decision.REMOVE;
        boolean lit = false;
        boolean unlit = false;
        for (BlockPos candidate : neighbors(snow)) {
            if (candidate.equals(snow)) continue; // Already classified above.
            switch (classify.apply(candidate)) {
                case UNAVAILABLE -> { return Decision.RETRY; }
                case LIT_FIRE -> lit = true;
                case UNLIT_FIRE -> unlit = true;
            }
        }
        return lit ? Decision.MELT : unlit ? Decision.RETRY : Decision.REMOVE;
    }

    private static Iterable<BlockPos> neighbors(BlockPos pos) {
        return BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1));
    }

    enum Cell { UNAVAILABLE, OTHER, SNOW, LIT_FIRE, UNLIT_FIRE }
    enum Decision { RETRY, REMOVE, MELT }
}
