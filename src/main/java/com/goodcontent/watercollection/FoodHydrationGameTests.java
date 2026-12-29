package com.goodcontent.watercollection;

import com.goodcontent.watercollection.api.ServingHydration;
import com.mojang.authlib.GameProfile;
import dev.ghen.thirst.content.thirst.PlayerThirst;
import dev.ghen.thirst.foundation.common.capability.ModCapabilities;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;
import java.util.UUID;

/** Nonshipping native contracts. Native runtime execution is a separate qualification gate. */
@PrefixGameTestTemplate(false)
public final class FoodHydrationGameTests {
    private static boolean registered;
    private static synchronized void register() {
        if (registered) return;
        ServingHydration.register(new ResourceLocation(WaterSurvival.MOD_ID,"food_fixture"), (player, stack) ->
                (stack.is(Items.PAPER) || stack.is(Items.APPLE)) && stack.hasTag() && stack.getTag().getBoolean("HydrationFixture")
                        ? Optional.of(new ServingHydration.Profile(.5,.625)) : Optional.empty());
        registered = true;
    }
    private static ServerPlayer player(GameTestHelper helper) {
        return FakePlayerFactory.get(helper.getLevel(),new GameProfile(UUID.randomUUID(),"food_hydration"));
    }
    private static ItemStack serving() {
        var stack = new ItemStack(Items.PAPER); stack.getOrCreateTag().putBoolean("HydrationFixture",true); return stack;
    }

    @GameTest(templateNamespace = WaterSurvival.MOD_ID, template = "empty")
    public static void managedPreviewPartialCancellationAndNativeCreditNeverAward(GameTestHelper helper) {
        register(); var player = player(helper); var stack = serving();
        var thirst = player.getCapability(ModCapabilities.PLAYER_THIRST).resolve().orElseThrow();
        thirst.setThirst(10); thirst.setQuenched(0);
        dev.ghen.thirst.api.ThirstHelper.addFood(Items.PAPER,4,5);
        for (int i=0;i<20;i++) helper.assertTrue(ServingHydration.resolve(player,stack).isPresent(),"Pure preview resolves");
        // This is the shared native credit entry used by edible/potion and Finish paths.
        PlayerThirst.drink(stack,player);
        helper.assertTrue(thirst.getThirst()==10 && thirst.getQuenched()==0
                        && CompletedFoodHydration.read(player).sequence()==0 && PlayerWaterReserve.read(player)==null,
                "Native/config credits, previews and cancelled/partial use cannot create credit or reserve");
        helper.assertTrue(ServingHydration.completeFood(player,1,stack),"One actual completion accepted");
        helper.assertTrue(thirst.getThirst()==10,"First half point remains fractional");
        helper.assertTrue(!ServingHydration.completeFood(player,1,stack),"Same completion ID is idempotent");
        overlappingNativeFinish(helper);
        helper.succeed();
    }

    private static void overlappingNativeFinish(GameTestHelper helper) {
        var player = new FinishPlayer(helper);
        var wire = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        var channel = new io.netty.channel.embedded.EmbeddedChannel(wire);
        try (Restore release = channel::finishAndReleaseAll; Restore discard = player::discard) {
            player.connection = new net.minecraft.server.network.ServerGamePacketListenerImpl(player.server, wire, player);
            var thirst = player.getCapability(ModCapabilities.PLAYER_THIRST).resolve().orElseThrow();
            var prior = dev.ghen.thirst.api.ThirstHelper.VALID_FOODS.get(Items.APPLE);
            try (Restore food = () -> {
                if (prior == null) dev.ghen.thirst.api.ThirstHelper.VALID_FOODS.remove(Items.APPLE);
                else dev.ghen.thirst.api.ThirstHelper.VALID_FOODS.put(Items.APPLE, prior);
            }) {
                dev.ghen.thirst.api.ThirstHelper.addFood(Items.APPLE, 4, 5);
                var probe = new CompletionProbe(player);
                try (Restore listener = () -> net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(probe)) {
                    net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(probe);
                    thirst.setThirst(0); thirst.setQuenched(0);
                    for (boolean before : new boolean[]{true, false}) {
                        probe.before = before;
                        var apple = new ItemStack(Items.APPLE);
                        apple.getOrCreateTag().putBoolean("HydrationFixture", true);
                        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, apple);
                        player.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
                        player.finishNow();
                        helper.assertTrue(player.getMainHandItem().isEmpty(), "Fixture must finish and debit the native edible");
                    }
                    var paid = CompletedFoodHydration.read(player);
                    helper.assertTrue(paid.sequence() == 2 && thirst.getThirst() == 1 && thirst.getQuenched() == 1,
                            "Two overlapping native edibles must credit exactly two managed half-portions, regardless of callback order");
                }
            }
            helper.assertTrue(dev.ghen.thirst.api.ThirstHelper.VALID_FOODS.get(Items.APPLE) == prior,
                    "Finish fixture must restore the original apple entry");
        }
        helper.assertTrue(player.isRemoved() && !channel.isOpen(), "Finish fixture must release player and channel");
    }

    @FunctionalInterface
    private interface Restore extends AutoCloseable {
        @Override void close();
    }

    private static final class FinishPlayer extends ServerPlayer {
        FinishPlayer(GameTestHelper helper) {
            super(helper.getLevel().getServer(), helper.getLevel(), new GameProfile(UUID.randomUUID(), "food_finish"));
        }
        void finishNow() { completeUsingItem(); }
    }

    public static final class CompletionProbe {
        final ServerPlayer player;
        boolean before;
        CompletionProbe(ServerPlayer player) { this.player = player; }
        @net.minecraftforge.eventbus.api.SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.HIGHEST)
        public void first(net.minecraftforge.event.entity.living.LivingEntityUseItemEvent.Finish event) { if (before) credit(event); }
        @net.minecraftforge.eventbus.api.SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
        public void last(net.minecraftforge.event.entity.living.LivingEntityUseItemEvent.Finish event) { if (!before) credit(event); }
        private void credit(net.minecraftforge.event.entity.living.LivingEntityUseItemEvent.Finish event) {
            if (event.getEntity() != player) return;
            long sequence = ServingHydration.nextFoodSequence(player).orElseThrow();
            ServingHydration.completeFood(player, sequence, event.getItem());
        }
    }

    @GameTest(templateNamespace = WaterSurvival.MOD_ID, template = "empty")
    public static void persistedRemainderSurvivesReconnectAndNeverBecomesDrinkReserve(GameTestHelper helper) {
        register(); var original = player(helper); var stack=serving();
        var a=original.getCapability(ModCapabilities.PLAYER_THIRST).resolve().orElseThrow();
        a.setThirst(0); a.setQuenched(0); ServingHydration.completeFood(original,1,stack);
        // Rehydrate only the actual persisted compound into a distinct player/capability instance.
        var reconnect=player(helper);
        reconnect.getPersistentData().put(Player.PERSISTED_NBT_TAG,
                original.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).copy());
        var b=reconnect.getCapability(ModCapabilities.PLAYER_THIRST).resolve().orElseThrow();
        b.setThirst(0); b.setQuenched(0);
        helper.assertTrue(!ServingHydration.completeFood(reconnect,1,stack),"Reconnect retry cannot replay prior completion");
        helper.assertTrue(ServingHydration.completeFood(reconnect,2,stack),"Fresh completion adds to restored fractions");
        helper.assertTrue(b.getThirst()==1 && b.getQuenched()==1 && PlayerWaterReserve.read(reconnect)==null,
                "Two halves credit1/1 with no paid hydration reserve");
        helper.assertTrue(Math.abs(CompletedFoodHydration.read(reconnect).quenchingRemainder()-.25)<1e-9,
                "Native NBT retains exact fractional quenching residue");
        helper.succeed();
    }

    @GameTest(templateNamespace = WaterSurvival.MOD_ID, template = "empty")
    public static void unmanagedFoodKeepsNativeDefaultsAndFullFoodIsLost(GameTestHelper helper) {
        register(); var player=player(helper); var thirst=player.getCapability(ModCapabilities.PLAYER_THIRST).resolve().orElseThrow();
        var melon=new ItemStack(Items.MELON_SLICE);
        helper.assertTrue(ServingHydration.resolve(player,melon).isEmpty(),"No registered provider means no ownership");
        thirst.setThirst(10); thirst.setQuenched(0); PlayerThirst.drink(melon,player);
        helper.assertTrue(thirst.getThirst()>10,"Unmanaged food keeps Thirst native defaults");
        thirst.setThirst(20); thirst.setQuenched(20);
        ServingHydration.completeFood(player,1,new ServingHydration.Profile(4,5));
        helper.assertTrue(thirst.getThirst()==20 && thirst.getQuenched()==20 && PlayerWaterReserve.read(player)==null,
                "Full meters discard food hydration rather than creating drink reserve");
        thirst.setThirst(10); thirst.setQuenched(0);
        ServingHydration.completeFood(player,2,new ServingHydration.Profile(.5,.625));
        helper.assertTrue(thirst.getThirst()==10 && thirst.getQuenched()==0,"No whole credit banked from full meter food");
        helper.succeed();
    }
}
