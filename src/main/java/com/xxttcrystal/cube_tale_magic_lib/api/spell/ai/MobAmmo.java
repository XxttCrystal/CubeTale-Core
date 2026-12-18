package com.xxttcrystal.cube_tale_magic_lib.api.spell.ai;

import com.mojang.serialization.Codec;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Server-side ammunition and equipment reserve. Public inventory methods return detached stacks. */
public final class MobAmmo {
    public enum Mode { INFINITE_ARROWS, CONSUME }
    private static final int DEFAULT_SIZE = 9;
    private static final int MAX_SIZE = 54;
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, CubeTaleMagicLib.MOD_ID);
    private static final Codec<List<ItemStack>> CODEC = ItemStack.OPTIONAL_CODEC.listOf(1, MAX_SIZE).xmap(ArrayList::new, List::copyOf);
    private static final java.util.function.Supplier<AttachmentType<List<ItemStack>>> STOCK = ATTACHMENTS.register("mob_ammo",
            () -> AttachmentType.builder(() -> empty(DEFAULT_SIZE)).serialize(CODEC).build());
    private static final java.util.function.Supplier<AttachmentType<Supply>> SUPPLY = ATTACHMENTS.register("mob_ammo_supply",
            () -> AttachmentType.<Supply>builder(() -> filter -> Optional.empty()).build());
    private MobAmmo() {}

    @FunctionalInterface
    public interface Supply {
        Optional<Source> find(Predicate<ItemStack> filter);
    }

    public interface Source {
        ItemStack peek();
        /** Atomically extract the requested count or return empty. */
        ItemStack extract(ItemStack expected, int count);
        /** Restore a previous extraction and return anything that could not be restored. */
        ItemStack restore(ItemStack stack);
        default String description() { return "custom"; }
    }

    public static void register(IEventBus bus) {
        ATTACHMENTS.register(bus);
        NeoForge.EVENT_BUS.addListener(MobAmmo::drops);
    }
    public static void setSupply(Mob mob, @Nullable Supply supply) {
        requireServer(mob);
        if (supply == null) mob.removeData(SUPPLY.get()); else mob.setData(SUPPLY.get(), supply);
    }
    public static List<ItemStack> contents(Mob mob) {
        requireServer(mob);
        var stock = mob.getExistingDataOrNull(STOCK.get());
        return (stock == null ? empty(DEFAULT_SIZE) : stock).stream().map(ItemStack::copy).toList();
    }
    public static boolean resize(Mob mob, int slots) {
        requireServer(mob);
        if (slots < 1 || slots > MAX_SIZE) throw new IllegalArgumentException("slots must be 1..54");
        var stock = mob.getData(STOCK.get());
        for (int slot = slots; slot < stock.size(); slot++) if (!stock.get(slot).isEmpty()) return false;
        var replacement = empty(slots);
        for (int slot = 0; slot < Math.min(slots, stock.size()); slot++) replacement.set(slot, stock.get(slot));
        mob.setData(STOCK.get(), replacement);
        return true;
    }
    public static ItemStack insert(Mob mob, ItemStack stack) {
        requireServer(mob);
        if (stack.isEmpty()) return ItemStack.EMPTY;
        ItemStack rest = stack.copy();
        var stock = mob.getData(STOCK.get());
        for (ItemStack entry : stock) {
            if (!entry.isEmpty() && ItemStack.isSameItemSameComponents(entry, rest)) {
                int count = Math.min(rest.getCount(), entry.getMaxStackSize() - entry.getCount());
                entry.grow(count);
                rest.shrink(count);
                if (rest.isEmpty()) return ItemStack.EMPTY;
            }
        }
        for (int slot = 0; slot < stock.size(); slot++) {
            if (stock.get(slot).isEmpty()) stock.set(slot, rest.split(Math.min(rest.getCount(), rest.getMaxStackSize())));
            if (rest.isEmpty()) return ItemStack.EMPTY;
        }
        return rest;
    }
    public static ItemStack extract(Mob mob, int slot, int count) {
        requireServer(mob);
        if (count < 0) throw new IllegalArgumentException("count must be nonnegative");
        return mob.getData(STOCK.get()).get(slot).split(count);
    }
    public static Optional<Source> find(Mob mob, Predicate<ItemStack> held, Predicate<ItemStack> stored, @Nullable InteractionHand excluded) {
        requireServer(mob);
        for (var hand : List.of(InteractionHand.OFF_HAND, InteractionHand.MAIN_HAND)) {
            if (hand != excluded && held.test(mob.getItemInHand(hand))) return Optional.of(inHand(mob, hand));
        }
        var stock = mob.getExistingDataOrNull(STOCK.get());
        if (stock != null) for (int slot = 0; slot < stock.size(); slot++) {
            if (stored.test(stock.get(slot))) return Optional.of(inStock(mob, slot));
        }
        var custom = mob.getExistingDataOrNull(SUPPLY.get());
        return custom == null ? Optional.empty() : custom.find(stored).filter(source -> stored.test(source.peek()));
    }
    public static Source inHand(Mob mob, InteractionHand hand) {
        return new Source() {
            public ItemStack peek() { return mob.getItemInHand(hand).copy(); }
            public ItemStack extract(ItemStack expected, int count) {
                ItemStack actual = mob.getItemInHand(hand);
                if (!matches(actual, expected, count)) return ItemStack.EMPTY;
                ItemStack result = actual.split(count);
                if (actual.isEmpty()) mob.setItemInHand(hand, ItemStack.EMPTY);
                return result;
            }
            public ItemStack restore(ItemStack stack) {
                ItemStack actual = mob.getItemInHand(hand);
                if (actual.isEmpty()) { mob.setItemInHand(hand, stack); return ItemStack.EMPTY; }
                return insert(mob, stack);
            }
            public String description() { return hand.name().toLowerCase(java.util.Locale.ROOT); }
        };
    }
    private static Source inStock(Mob mob, int slot) {
        return new Source() {
            public ItemStack peek() {
                var stock = mob.getExistingDataOrNull(STOCK.get());
                return stock == null || slot >= stock.size() ? ItemStack.EMPTY : stock.get(slot).copy();
            }
            public ItemStack extract(ItemStack expected, int count) {
                var stock = mob.getData(STOCK.get());
                if (slot >= stock.size()) return ItemStack.EMPTY;
                var actual = stock.get(slot);
                return matches(actual, expected, count) ? actual.split(count) : ItemStack.EMPTY;
            }
            public ItemStack restore(ItemStack stack) { return insert(mob, stack); }
            public String description() { return "stock:" + slot; }
        };
    }
    private static boolean matches(ItemStack actual, ItemStack expected, int count) {
        return count > 0 && actual.getCount() >= count && ItemStack.isSameItemSameComponents(actual, expected);
    }
    private static List<ItemStack> empty(int slots) { return new ArrayList<>(Collections.nCopies(slots, ItemStack.EMPTY)); }
    private static void requireServer(Mob mob) {
        if (mob.level().isClientSide()) throw new IllegalStateException("Mob ammunition is server-side only");
    }
    private static void drops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide() || !mob.level().getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DOMOBLOOT)) return;
        var stock = mob.getExistingDataOrNull(STOCK.get());
        if (stock == null) return;
        for (var stack : stock) if (!stack.isEmpty()) {
            var drop = new ItemEntity(mob.level(), mob.getX(), mob.getY(), mob.getZ(), stack);
            drop.setDefaultPickUpDelay();
            event.getDrops().add(drop);
        }
        mob.removeData(STOCK.get());
    }
}
