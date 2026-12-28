package com.goodcontent.watercollection;

import com.goodcontent.watercollection.api.event.WaterSafetyEvent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.MinecraftForge;
import java.util.UUID;
import java.util.function.Consumer;

/** Owns correlation for the player's current unsafe-water episode. */
public final class WaterSafetyEpisodes {
    // Keep the legacy NBT name so water-safety episodes already in progress survive the migration.
    private static final String EPISODE_ROOT = "WaterSurvivalThreadEpisode";

    private WaterSafetyEpisodes() {}

    public static void thirstLost(ServerPlayer player) {
        String token = begin(player.getPersistentData(), player.getUUID());
        if (token != null) MinecraftForge.EVENT_BUS.post(new WaterSafetyEvent(player, WaterSafetyEvent.Stage.THIRST_LOST, token));
    }

    static String begin(CompoundTag playerData, UUID player) {
        String token = playerData.getCompound(Player.PERSISTED_NBT_TAG).getString(EPISODE_ROOT);
        if (!shouldStartEpisode(token)) return null;
        String fresh = player + ":thirst:" + UUID.randomUUID();
        remember(playerData, fresh);
        return fresh;
    }

    public static void purifiedDrunk(ServerPlayer player) {
        complete(player.getPersistentData(), token -> MinecraftForge.EVENT_BUS.post(new WaterSafetyEvent(
                player, WaterSafetyEvent.Stage.PURIFIED_WATER_CONSUMED, token)));
    }

    static void complete(CompoundTag playerData, Consumer<String> notify) {
        CompoundTag persisted = playerData.getCompound(Player.PERSISTED_NBT_TAG);
        String token = persisted.getString(EPISODE_ROOT);
        if (!validToken(token)) return;
        // Retire the token first; a listener may complete or start an episode synchronously.
        persisted.remove(EPISODE_ROOT);
        playerData.put(Player.PERSISTED_NBT_TAG, persisted);
        notify.accept(token);
    }

    static void remember(CompoundTag playerData, String token) {
        CompoundTag persisted = playerData.getCompound(Player.PERSISTED_NBT_TAG);
        persisted.putString(EPISODE_ROOT, token);
        playerData.put(Player.PERSISTED_NBT_TAG, persisted);
    }

    static String remembered(ServerPlayer player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getString(EPISODE_ROOT);
    }

    static boolean validToken(String token) {
        if (token.isBlank() || token.length() > 128) return false;
        return token.chars().allMatch(character -> character >= 0x21 && character <= 0x7e);
    }

    static boolean shouldStartEpisode(String token) { return !validToken(token); }
}
