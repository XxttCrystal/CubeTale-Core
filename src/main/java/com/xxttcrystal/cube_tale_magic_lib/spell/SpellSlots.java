package com.xxttcrystal.cube_tale_magic_lib.spell;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import com.xxttcrystal.cube_tale_magic_lib.api.form.PlayerForms;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CharacterSkills;
import com.xxttcrystal.cube_tale_magic_lib.api.player.PlayerGameplayPayloadEvent;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * The player's spell bar: which spell sits in each slot and which slot is selected. Slot count comes from the
 * {@code spell_slots} attribute; entries beyond the current count are kept (not deleted) but hidden. How spells are
 * put into slots is not designed yet, so only the API, commands and debug tools fill them.
 *
 * @param spells one entry per slot, {@code empty} for an empty slot
 * @param selected selected slot index
 */
public record SpellSlots(List<Optional<ResourceLocation>> spells, int selected) {
    public static final SpellSlots EMPTY = new SpellSlots(List.of(), 0);
    /** Upper bound of stored entries, so a huge attribute value cannot grow the attachment without limit. */
    public static final int MAX_STORED = 256;

    public static final Codec<SpellSlots> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.optionalFieldOf("spell").codec().listOf().fieldOf("spells").forGetter(SpellSlots::spells),
            Codec.INT.optionalFieldOf("selected", 0).forGetter(SpellSlots::selected)
    ).apply(instance, SpellSlots::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, SpellSlots> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC).apply(ByteBufCodecs.list(MAX_STORED)), SpellSlots::spells,
            ByteBufCodecs.VAR_INT, SpellSlots::selected, SpellSlots::new);

    private static final DeferredRegister<AttachmentType<?>> REGISTER = DeferredRegister.create(
            NeoForgeRegistries.Keys.ATTACHMENT_TYPES, CubeTaleMagicLib.MOD_ID);
    /** Persisted, kept on death, synced only to the owning player. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<SpellSlots>> ATTACHMENT = REGISTER.register(
            "spell_slots", () -> AttachmentType.builder(() -> EMPTY).serialize(CODEC).copyOnDeath()
                    .sync((holder, to) -> holder == to, STREAM_CODEC).build());

    public SpellSlots {
        spells = List.copyOf(spells.size() > MAX_STORED ? spells.subList(0, MAX_STORED) : spells);
        selected = Math.max(0, selected);
    }

    public static void register(IEventBus modBus) {
        REGISTER.register(modBus);
        modBus.addListener(SpellSlots::registerPayloads);
    }

    /** Current slot count from {@code spell_slots}, floored and bounded by {@link #MAX_STORED}. */
    public static int count(Player player) {
        double value = ModAttributes.value(player, "spell_slots");
        return Double.isFinite(value) ? (int) Math.max(0, Math.min(MAX_STORED, Math.floor(value))) : 0;
    }

    public static SpellSlots get(Player player) { return player.getData(ATTACHMENT); }

    public Optional<ResourceLocation> spell(int slot) {
        return slot >= 0 && slot < spells.size() ? spells.get(slot) : Optional.empty();
    }

    /** Selected index clamped to the current slot count; 0 when there are no slots. */
    public int selected(int count) { return count <= 0 ? 0 : Math.min(selected, count - 1); }

    /** Puts a spell (or nothing) into a slot. Server side; slots beyond the current count are allowed and kept. */
    public static void set(Player player, int slot, Optional<ResourceLocation> spell) {
        if (slot < 0 || slot >= MAX_STORED) throw new IllegalArgumentException("slot " + slot);
        SpellSlots current = get(player);
        List<Optional<ResourceLocation>> list = new ArrayList<>(current.spells);
        while (list.size() <= slot) list.add(Optional.empty());
        list.set(slot, spell.filter(id -> {
            var value = Spells.REGISTRY.get(id);
            return value == null || !value.characterSkill();
        }));
        player.setData(ATTACHMENT, new SpellSlots(list, current.selected));
    }

    /** Selects a slot within the current count. Server side. */
    public static void select(Player player, int slot) {
        int count = count(player);
        if (count <= 0) return;
        PlayerForms.selectSkill(player, -1);
        SpellSlots current = get(player);
        int clamped = Math.floorMod(slot, count);
        if (clamped != current.selected) player.setData(ATTACHMENT, new SpellSlots(current.spells, clamped));
    }

    /** Client request to select a slot (wheel or Shift + scroll). The server clamps it to the current count. */
    public record SelectPayload(int slot, UUID revision) implements CustomPacketPayload {
        public SelectPayload(int slot) { this(slot, CharacterSkills.localInputRevision()); }

        public static final Type<SelectPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "select_spell_slot"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SelectPayload> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, SelectPayload::slot, UUIDUtil.STREAM_CODEC,
                        SelectPayload::revision, SelectPayload::new);

        public Type<SelectPayload> type() { return TYPE; }
    }

    public static void requestSelect(int slot) { PacketDistributor.sendToServer(new SelectPayload(slot)); }

    public static void requestSelect(Player player, int slot) {
        PacketDistributor.sendToServer(new SelectPayload(slot, CharacterSkills.inputRevision(player)));
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("3").playToServer(SelectPayload.TYPE, SelectPayload.CODEC, SpellSlots::handleSelect);
    }

    private static void handleSelect(SelectPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()
                || !CharacterSkills.inputRevision(player).equals(payload.revision())) return;
        if (!PlayerGameplayPayloadEvent.allows(player, payload)) return;
        int slot = payload.slot();
        if (slot >= ActiveSpellSlots.CHARACTER_START) {
            if (ActiveSpellSlots.entry(player, slot).isEmpty()) return;
            PlayerForms.selectSkill(player, -1);
            player.setData(ATTACHMENT, new SpellSlots(get(player).spells(), slot));
        } else if (slot >= MAX_STORED) {
            if (ActiveSpellSlots.entry(player, slot).isEmpty()) return;
            if (get(player).selected() >= ActiveSpellSlots.CHARACTER_START)
                player.setData(ATTACHMENT, new SpellSlots(get(player).spells(), 0));
            PlayerForms.selectSkill(player, slot - MAX_STORED);
        }
        else if (slot >= 0 && slot < count(player)) select(player, slot);
    }
}
