package com.xxttcrystal.cube_tale_magic_lib.item;

import com.mojang.serialization.Codec;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModItems;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotResult;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

/**
 * Mana bracelet (魔力凝聚手环): worn in the Curios {@code bracelet} slot, it lets the player cast the selected spell with
 * the cast key, or with an empty-hand right click in {@link Mode#HAND}. The mode lives on the stack. No physical band
 * is rendered; the worn look is rings of enchanting script around the right wrist (client renderer).
 */
public class ManaBraceletItem extends Item implements ICurioItem {
    public static final String SLOT = "bracelet";

    public enum Mode implements StringRepresentable {
        /** Cast key casts; right click stays vanilla. Default. */
        KEY,
        /** Empty-hand right click casts; the cast key interacts while aiming at something interactable. */
        HAND;

        public static final Codec<Mode> CODEC = StringRepresentable.fromEnum(Mode::values);
        public static final StreamCodec<ByteBuf, Mode> STREAM_CODEC = ByteBufCodecs.idMapper(i -> values()[i], Mode::ordinal);

        public Mode toggled() { return this == KEY ? HAND : KEY; }

        public Component label() { return Component.translatable("item.cube_tale_magic_lib.mana_bracelet.mode." + getSerializedName()); }

        @Override
        public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    public ManaBraceletItem(Properties properties) { super(properties); }

    public static Mode mode(ItemStack stack) { return stack.getOrDefault(ModItems.BRACELET_MODE.get(), Mode.KEY); }

    public static void setMode(ItemStack stack, Mode mode) { stack.set(ModItems.BRACELET_MODE.get(), mode); }

    public static boolean isBracelet(ItemStack stack) { return stack.getItem() instanceof ManaBraceletItem; }

    /** The first worn bracelet (Curios), or empty. Works on both sides; the client sees its own synced curios. */
    public static Optional<SlotResult> worn(Player player) {
        return CuriosApi.getCuriosInventory(player).flatMap(inv -> inv.findFirstCurio(ManaBraceletItem::isBracelet));
    }

    public static boolean wearing(Player player) { return worn(player).isPresent(); }

    /** Mode of the worn bracelet; {@code null} when none is worn. */
    public static Mode wornMode(Player player) { return worn(player).map(r -> mode(r.stack())).orElse(null); }

    @Override
    public boolean canEquipFromUse(top.theillusivec4.curios.api.SlotContext context, ItemStack stack) { return true; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.cube_tale_magic_lib.mana_bracelet.current", mode(stack).label())
                .withStyle(ChatFormatting.LIGHT_PURPLE));
        tooltip.add(Component.translatable("item.cube_tale_magic_lib.mana_bracelet.usage." + mode(stack).getSerializedName(),
                        SpellItemClientHooks.castKeyName())
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.cube_tale_magic_lib.mana_bracelet.switch", SpellItemClientHooks.modeKeyName())
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
