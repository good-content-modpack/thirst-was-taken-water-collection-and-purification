package com.goodcontent.watercollection;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Registers only an additional BE factory on KC's existing native block IDs. */
public final class NativeCupEntities {
    private NativeCupEntities() {}
    private static final DeferredRegister<BlockEntityType<?>> TYPES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, WaterSurvival.MOD_ID);
    public static final RegistryObject<BlockEntityType<NativeCupBlockEntity>> CUPS = TYPES.register("native_drink_cups", () -> {
        Block[] blocks = java.util.stream.Stream.of("barley_tea", "tieguanyin", "biluochun", "oolong",
                "sakura_fubuki", "butter_tea", "flower_tea", "mystery_tea", "clay_pot_milk_tea")
                .map(NativeCupEntities::requireCupBlock).toArray(Block[]::new);
        return BlockEntityType.Builder.of(NativeCupBlockEntity::new, blocks).build(null);
    });
    private static Block requireCupBlock(String id) {
        ResourceLocation key = new ResourceLocation("kaleidoscope_cookery", id);
        if (!ForgeRegistries.BLOCKS.containsKey(key)) throw new IllegalStateException("Missing pinned native cup block " + key);
        Block block = ForgeRegistries.BLOCKS.getValue(key);
        if (!(block instanceof EntityBlock) || !NativePlacedCups.known(block.defaultBlockState())) {
            throw new IllegalStateException("Incompatible Kaleidoscope Cookery cups or inactive Water block-entity hooks: " + key);
        }
        return block;
    }
    public static void register(IEventBus bus) { TYPES.register(bus); }
}
