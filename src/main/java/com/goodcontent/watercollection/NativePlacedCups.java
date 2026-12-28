package com.goodcontent.watercollection;

import com.github.ysbbbbbb.kaleidoscopecookery.block.drink.*;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModItems;
import com.github.ysbbbbbb.kaleidoscopecookery.item.TeapotItem;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;
import java.util.function.Supplier;

/** Only actual native cup state transitions; neither cup pickup nor placement awards intake. */
public final class NativePlacedCups {
    private NativePlacedCups() {}
    public static String blockId(BlockState state) { return String.valueOf(ForgeRegistries.BLOCKS.getKey(state.getBlock())); }
    public static boolean known(BlockState state) {
        return NativeDrinkFacts.isCupId(blockId(state))
                && (state.getBlock() instanceof TeacupBlock || state.getBlock() instanceof ClayPotMilkTeaBlock);
    }
    public static int count(BlockState state) {
        if (!known(state)) return 0;
        if (state.getBlock() instanceof TeacupBlock cups) {
            int filled = state.getValue(cups.getTeaCountProperty());
            int total = state.getValue(cups.getCupCountProperty());
            if (filled < 1 || filled > 4 || total > 4 || filled > total)
                throw new IllegalArgumentException("Invalid actual native filled tea count");
            return filled;
        }
        return 1;
    }
    private static NativeCupBlockEntity owner(ServerLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof NativeCupBlockEntity body))
            throw new IllegalStateException("Missing Water-owned native cup BE");
        return body;
    }
    private static final class Use {
        final ServerLevel level; final BlockPos pos; final BlockState before;
        final Player player; final InteractionHand hand; final NativeCupBlockEntity body;
        final Use parent;
        final NativeCupQueue queue; final Item additional;
        final NativeCupQueue filled; final boolean refused;
        final CompoundTag expectedHand;
        boolean delivered;
        Use(ServerLevel level, BlockPos pos, BlockState before, Player player, InteractionHand hand, Use parent) {
            this.level = level; this.pos = pos.immutable(); this.before = before; this.player = player; this.hand = hand; this.parent = parent;
            body = known(before) ? owner(level, pos) : null;
            queue = body == null ? NativeCupQueue.unknown(0) : body.snapshot(before);
            ItemStack raw = player.getItemInHand(hand);
            boolean teapot = raw.is(ModItems.TEAPOT.get());
            if (teapot) try { NativeDrinkFacts.validateStack(raw); }
            catch (IllegalArgumentException invalid) {
                // An unreadable teapot can contain a claimed original: do not debit it.
                additional = null; expectedHand = null; filled = null; refused = true;
                return;
            }
            ItemStack source = teapot ? TeapotItem.getPourOut(raw) : raw;
            additional = NativeDrinkFacts.isCup(source) ? source.getItem() : null;
            boolean mayFill = additional != null && queue.size() < 4
                    && (body == null || additional == before.getBlock().asItem());
            NativeCupQueue admitted = mayFill ? queue.preflightAppend(source).orElse(null) : null;
            CompoundTag expected = null;
            if (admitted != null && (teapot || source.getCount() > 1)) try {
                NativeDrinkFacts.validateStack(raw);
                ItemStack remaining = raw.copy();
                if (teapot) TeapotItem.pourOut(remaining); else remaining.shrink(1);
                expected = remaining.serializeNBT();
            } catch (RuntimeException invalid) {
                admitted = null; // Cannot prove a nonempty remainder; decline before native payment.
            }
            filled = admitted;
            expectedHand = expected;
            refused = mayFill && filled == null;
        }
        boolean paidOne() {
            ItemStack after = player.getItemInHand(hand);
            if (after.isEmpty()) return matchesPaidHand(expectedHand, null);
            if (expectedHand == null) return false;
            try {
                NativeDrinkFacts.validateStack(after);
                return matchesPaidHand(expectedHand, after.serializeNBT());
            } catch (RuntimeException invalid) { return false; }
        }
    }

    static boolean matchesPaidHand(CompoundTag expected, CompoundTag actual) {
        return Objects.equals(expected, actual);
    }
    private static final ThreadLocal<Use> ACTIVE = new ThreadLocal<>();
    static NativeCupQueue preview(NativeCupBlockEntity body, BlockState expected, NativeCupQueue stored) {
        Use use = ACTIVE.get();
        if (use == null || body.getLevel() != use.level || !body.getBlockPos().equals(use.pos)) return stored;
        int n = count(expected);
        if (n == stored.size() + 1 && use.filled != null
                && use.additional == expected.getBlock().asItem()) return use.filled;
        if (n == stored.size() - 1 && use.delivered) return stored.removeFirst();
        return stored;
    }
    public static void requireUse(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand) {
        if (level.isClientSide || hand != InteractionHand.MAIN_HAND) return;
        ItemStack held = player.getItemInHand(hand);
        boolean relevant = known(state) || state.getBlock() instanceof EmptyCupBlock
                && NativeDrinkFacts.isCup(held.is(ModItems.TEAPOT.get()) ? TeapotItem.getPourOut(held) : held);
        if (!relevant) return;
        Use use = ACTIVE.get();
        if (use == null || use.level != level || !use.pos.equals(pos) || use.player != player || use.hand != hand)
            throw new IllegalStateException("Native cup bypassed exact use scope");
    }
    public static InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                        InteractionHand hand, Supplier<InteractionResult> nativeUse) {
        if (hand != InteractionHand.MAIN_HAND || !(level instanceof ServerLevel server)
                || !known(state) && !(state.getBlock() instanceof EmptyCupBlock)) return nativeUse.get();
        Use parent = ACTIVE.get();
        for (Use active = parent; active != null; active = active.parent)
            if (active.level == server && active.pos.equals(pos)) return InteractionResult.FAIL;
        if (known(state) && owner(server, pos).quarantined()) return InteractionResult.FAIL;
        Use use = new Use(server, pos, state, player, hand, parent);
        if (use.refused) return InteractionResult.FAIL;
        ACTIVE.set(use);
        Throwable thrown = null;
        try { return nativeUse.get(); }
        catch (RuntimeException | Error failure) { thrown = failure; throw failure; }
        finally {
            try { reconcile(use); }
            catch (RuntimeException | Error invalid) { if (thrown == null) throw invalid; thrown.addSuppressed(invalid); }
            finally { if (parent == null) ACTIVE.remove(); else ACTIVE.set(parent); }
        }
    }
    private static void reconcile(Use use) {
        BlockState after = use.level.getBlockState(use.pos);
        int before = use.queue.size(), now = count(after);
        if (now == before) {
            if (use.delivered) throw new IllegalStateException("Native cup delivered without state debit");
            return;
        }
        if (now == before + 1 && !use.delivered) {
            if (use.filled == null || use.additional != after.getBlock().asItem())
                throw new IllegalStateException("Native filled cup placed without an admitted original");
            if (!use.paidOne()) {
                // A count-only hand swap is not payment. Put the prior block/FIFO back, not a free UNKNOWN cup.
                if (!use.level.setBlockAndUpdate(use.pos, use.before) || !use.level.getBlockState(use.pos).equals(use.before))
                    throw new IllegalStateException("Native filled cup placement could not be rolled back after rejected payment");
                if (before > 0) owner(use.level, use.pos).commit(use.before, use.queue);
                return;
            }
            owner(use.level, use.pos).commit(after, use.filled); return;
        }
        if (now == before - 1 && use.delivered) {
            if (now > 0) owner(use.level, use.pos).commit(after, use.queue.removeFirst());
            return;
        }
        throw new IllegalStateException("Native cup count/paid FIFO drift: " + before + " -> " + now);
    }
    public static ItemStack pickup(Level level, BlockPos pos, BlockState state, Player player, ItemStack candidate) {
        if (level.isClientSide || !NativeDrinkFacts.isCup(candidate)) return candidate;
        Use use = ACTIVE.get();
        if (use == null || use.level != level || !use.pos.equals(pos) || use.player != player || use.delivered
                || candidate.getCount() != 1 || !candidate.is(state.getBlock().asItem()))
            throw new IllegalStateException("Native filled cup delivered outside paid FIFO use");
        use.delivered = true;
        return use.queue.first().orElseGet(() -> candidate.copyWithCount(1));
    }
    public static boolean validatePlacement(Level world, ItemStack source, Block block) {
        if (world.isClientSide || !NativeDrinkFacts.isCup(source)) return true;
        if (block instanceof TeacupBlock cups && source.hasTag()
                && !NativeDrinkFacts.singleCupPlacementCounts(source.getTag().getCompound("BlockStateTag"),
                        cups.getCupCountProperty().getName(), cups.getTeaCountProperty().getName())) return false;
        return snapshotPlacement(source).isPresent();
    }
    /** Use the same full FIFO preflight for the admission decision and the placed snapshot. */
    public static Optional<NativeCupQueue> snapshotPlacement(ItemStack source) {
        return NativeDrinkFacts.isCup(source) ? NativeCupQueue.unknown(0).preflightAppend(source) : Optional.empty();
    }
    public static void placed(Level world, BlockPos pos, BlockState state, Item original, NativeCupQueue queue) {
        if (!(world instanceof ServerLevel server) || !known(state)) return;
        if (!world.getBlockState(pos).getBlock().equals(state.getBlock()) || count(state) != 1
                || original != state.getBlock().asItem()) throw new IllegalStateException("Native cup placement identity drift");
        owner(server, pos).commit(state, queue);
    }
    public static List<ItemStack> drops(BlockState state, LootParams.Builder params, List<ItemStack> nativeDrops) {
        if (!known(state)) return nativeDrops;
        var origin = params.getOptionalParameter(LootContextParams.ORIGIN);
        if (origin == null) throw new IllegalStateException("Native cup drop missing origin");
        var old = params.getOptionalParameter(LootContextParams.BLOCK_ENTITY);
        if (!(old instanceof NativeCupBlockEntity body)) {
            if (!params.getLevel().getBlockState(BlockPos.containing(origin)).equals(state))
                throw new IllegalStateException("Detached native cup loot omitted its BE");
            old = params.getLevel().getBlockEntity(BlockPos.containing(origin));
        }
        if (!(old instanceof NativeCupBlockEntity body)) throw new IllegalStateException("Missing native cup loot BE");
        if (body.quarantined()) return nativeDrops; // no recovered entitlement when the player dismantles a corrupt queue
        NativeCupQueue queue = body.snapshot(state);
        int filled = 0;
        for (ItemStack drop : nativeDrops) if (drop.is(state.getBlock().asItem())) filled += drop.getCount();
        List<ItemStack> recovered = queue.drops(filled, new ItemStack(state.getBlock()));
        int index = 0; List<ItemStack> result = new ArrayList<>();
        for (ItemStack drop : nativeDrops) {
            if (!drop.is(state.getBlock().asItem())) result.add(drop);
            else for (int n = 0; n < drop.getCount(); n++) result.add(recovered.get(index++));
        }
        return List.copyOf(result);
    }
}
