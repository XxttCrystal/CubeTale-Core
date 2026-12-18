package com.xxttcrystal.cube_tale_magic_lib.api.form;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.attribute.PlayerAttributeModifiers;
import com.xxttcrystal.cube_tale_magic_lib.api.attribute.PlayerAttributesLoadedEvent;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastEndReason;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellPipeline;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

public final class PlayerForms {
    public static final ResourceKey<Registry<FormDefinition>> KEY = ResourceKey.createRegistryKey(id("form"));
    private static final DeferredRegister<FormDefinition> FORMS = DeferredRegister.create(KEY, CubeTaleMagicLib.MOD_ID);
    public static final Registry<FormDefinition> REGISTRY = FORMS.makeRegistry(builder -> builder.sync(true));
    private static final ResourceLocation MODIFIERS = id("player_form");
    private static final UUID NO_REVISION = new UUID(0, 0);
    private static final State EMPTY = new State(Optional.empty(), NO_REVISION, -1);
    private static final Codec<State> SAVE_CODEC = ResourceLocation.CODEC.xmap(
            form -> new State(Optional.of(form), UUID.randomUUID(), -1), state -> state.form().orElseThrow());
    private static final StreamCodec<RegistryFriendlyByteBuf, State> SYNC_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), State::form,
            UUIDUtil.STREAM_CODEC, State::revision, ByteBufCodecs.VAR_INT, State::selectedSkill, State::new);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(
            NeoForgeRegistries.Keys.ATTACHMENT_TYPES, CubeTaleMagicLib.MOD_ID);
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<State>> STATE = ATTACHMENTS.register("player_form", () ->
            AttachmentType.builder(() -> EMPTY).serialize(SAVE_CODEC, state -> state.form().isPresent())
                    .sync((holder, recipient) -> holder == recipient, SYNC_CODEC).build());
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<Runtime>> RUNTIME = ATTACHMENTS.register("player_form_runtime", () ->
            AttachmentType.builder(Runtime::new).build());

    private PlayerForms() {}

    public static Optional<ResourceLocation> currentId(Player player) { return state(player).form(); }

    public static Optional<FormDefinition> current(Player player) {
        return currentId(player).map(REGISTRY::get);
    }

    public static boolean set(ServerPlayer player, ResourceLocation form) {
        if (!player.server.isSameThread()) throw new IllegalStateException("Form changes require the server thread");
        FormDefinition next = REGISTRY.get(form);
        if (next == null || !player.isAlive() || !PlayerAttributeModifiers.supports(player, next.modifiers())) return false;
        if (currentId(player).filter(form::equals).isPresent()) return true;
        return switchTo(player, Optional.of(form), FormPassive.Removal.CHANGE);
    }

    public static void clear(ServerPlayer player) {
        if (!player.server.isSameThread()) throw new IllegalStateException("Form changes require the server thread");
        if (currentId(player).isPresent()) switchTo(player, Optional.empty(), FormPassive.Removal.CLEAR);
    }

    public static UUID revision(Player player) { return state(player).revision(); }

    public static UUID localRevision() { return FMLEnvironment.dist.isClient() ? Client.revision() : NO_REVISION; }

    public static int selectedSkill(Player player) { return state(player).selectedSkill(); }

    public static void selectSkill(Player player, int index) {
        State state = state(player);
        if (player.level().isClientSide || index < -1 || index >= current(player).map(form -> form.skills().size()).orElse(0)) return;
        if (state.selectedSkill() != index) player.setData(STATE, new State(state.form(), state.revision(), index));
    }

    public static Optional<FormDefinition.Skill> skill(Player player, ResourceLocation id) {
        return current(player).flatMap(form -> form.skills().stream().filter(skill -> skill.spell().equals(id)).findFirst());
    }

    public static void register(IEventBus bus) {
        FORMS.register(bus);
        ATTACHMENTS.register(bus);
        bus.addListener(PlayerForms::validate);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, PlayerForms::login);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PlayerForms::logout);
        NeoForge.EVENT_BUS.addListener(PlayerForms::restoreAttributes);
        NeoForge.EVENT_BUS.addListener(PlayerForms::respawn);
        NeoForge.EVENT_BUS.addListener(PlayerForms::dimension);
        NeoForge.EVENT_BUS.addListener(PlayerForms::tick);
    }

    private static void validate(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> REGISTRY.entrySet().forEach(entry -> {
            for (FormDefinition.Skill skill : entry.getValue().skills()) {
                var spell = Spells.REGISTRY.get(skill.spell());
                var chain = Spells.CHAIN_REGISTRY.get(skill.spell());
                if (spell == null || !validLevel(spell.properties(), skill.level())
                        || (chain != null && !validLevel(chain.head().spell().value().properties(), skill.level()))) {
                    throw new IllegalStateException("Invalid spell or level in form " + entry.getKey().location() + ": " + skill);
                }
            }
        }));
    }

    private static boolean validLevel(com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellProperties props, int level) {
        return level >= props.level() && level <= props.maxLevel();
    }

    private static State state(Player player) {
        return Optional.ofNullable(player.getExistingDataOrNull(STATE)).orElse(EMPTY);
    }

    private static boolean switchTo(ServerPlayer player, Optional<ResourceLocation> next, FormPassive.Removal reason) {
        Runtime runtime = player.getData(RUNTIME);
        if (runtime.changing) return false;
        runtime.changing = true;
        try {
            var previous = current(player);
            double mana = Mana.get(player);
            SpellPipeline.cancelForm(player, reason == FormPassive.Removal.DEATH ? CastEndReason.DEATH : CastEndReason.REPLACED);
            detach(player, reason);
            player.setData(STATE, new State(next, UUID.randomUUID(), -1));
            if (reason != FormPassive.Removal.DEATH) {
                attach(player, FormPassive.Activation.ENTER);
                if (player.getHealth() > player.getMaxHealth()) player.setHealth(player.getMaxHealth());
                Mana.set(player, mana);
                current(player).ifPresentOrElse(
                        form -> player.displayClientMessage(Component.translatable("message.cube_tale_magic_lib.form.enter", form.name()), true),
                        () -> previous.ifPresent(form -> player.displayClientMessage(
                                Component.translatable("message.cube_tale_magic_lib.form.clear", form.name()), true)));
            }
            return true;
        } finally {
            runtime.changing = false;
        }
    }

    private static void attach(ServerPlayer player, FormPassive.Activation reason) {
        FormDefinition form = current(player).orElse(null);
        if (form == null) return;
        Runtime runtime = player.getData(RUNTIME);
        if (runtime.active != null) return;
        runtime.active = form;
        PlayerAttributeModifiers.apply(player, MODIFIERS, form.modifiers());
        invoke(player, form, passive -> passive.onActivate(player, reason));
    }

    private static void detach(ServerPlayer player, FormPassive.Removal reason) {
        Runtime runtime = player.getExistingDataOrNull(RUNTIME);
        if (runtime == null || runtime.active == null) return;
        FormDefinition form = runtime.active;
        runtime.active = null;
        invoke(player, form, passive -> passive.onRemove(player, reason));
        PlayerAttributeModifiers.remove(player, MODIFIERS, form.modifiers());
    }

    private static void restore(ServerPlayer player) {
        if (currentId(player).isPresent() && current(player).isEmpty()) {
            LogUtils.getLogger().warn("Missing saved form {} for {}", currentId(player).orElseThrow(), player.getUUID());
            clear(player);
        } else {
            Runtime runtime = player.getData(RUNTIME);
            runtime.changing = true;
            try {
                attach(player, FormPassive.Activation.RESTORE);
            } finally {
                runtime.changing = false;
            }
        }
    }

    private static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) restore(player);
    }

    private static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) restore(player);
    }

    private static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Runtime runtime = player.getExistingDataOrNull(RUNTIME);
            if (runtime == null) return;
            runtime.changing = true;
            try {
                detach(player, FormPassive.Removal.LOGOUT);
            } finally {
                runtime.changing = false;
            }
        }
    }

    public static void clearForDeath(ServerPlayer player) {
        if (currentId(player).isPresent()) switchTo(player, Optional.empty(), FormPassive.Removal.DEATH);
    }

    private static void restoreAttributes(PlayerAttributesLoadedEvent event) {
        if (!event.isDeath()) current(event.source()).ifPresent(form ->
                PlayerAttributeModifiers.apply(event.player(), MODIFIERS, form.modifiers()));
    }

    private static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) restore(player);
    }

    private static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.isAlive()) return;
        Runtime runtime = player.getExistingDataOrNull(RUNTIME);
        if (runtime == null || runtime.active == null) return;
        FormDefinition form = runtime.active;
        invoke(player, form, passive -> {
            if (runtime.active == form) passive.onTick(player);
        });
    }

    private static void invoke(ServerPlayer player, FormDefinition form, Consumer<FormPassive> callback) {
        for (FormPassive passive : form.passives()) {
            try {
                callback.accept(passive);
            } catch (RuntimeException exception) {
                LogUtils.getLogger().error("Form passive failed for {} ({})", player.getUUID(), passive.getClass().getName(), exception);
            }
        }
    }

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, path); }
    private record State(Optional<ResourceLocation> form, UUID revision, int selectedSkill) {}
    private static final class Runtime { private FormDefinition active; private boolean changing; }

    private static final class Client {
        private static UUID revision() {
            var player = net.minecraft.client.Minecraft.getInstance().player;
            return player == null ? NO_REVISION : PlayerForms.revision(player);
        }
    }
}
