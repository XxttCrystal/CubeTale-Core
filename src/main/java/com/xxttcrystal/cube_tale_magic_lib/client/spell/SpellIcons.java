package com.xxttcrystal.cube_tale_magic_lib.client.spell;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.registry.ElementTypes;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

/**
 * Square spell icons: {@code <namespace>:textures/gui/spell/<path>.png} by convention; a spell without its own icon
 * uses its primary element icon, a spell without a primary element the arcane icon.
 */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class SpellIcons {
    public static final ResourceLocation ARCANE = ResourceLocation.fromNamespaceAndPath(
            CubeTaleMagicLib.MOD_ID, "textures/gui/spell/arcane.png");
    private static final Map<Spell, ResourceLocation> CACHE = new HashMap<>();
    private static final Map<ResourceLocation, Boolean> STAGE_ICONS = new HashMap<>();
    /** Optional per-form icons, indexed like {@link Spell#forms()}; missing entries use the spell icon. */
    private static final Map<ResourceLocation, List<ResourceLocation>> FORM_ICONS = new ConcurrentHashMap<>();

    private static ResourceLocation rejected;
    private static long rejectedAt;

    public static void reject(ResourceLocation spell) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        rejected = spell;
        rejectedAt = net.minecraft.Util.getMillis();
        player.playSound(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASS.value(), 0.65f, 0.55f);
    }

    private SpellIcons() {}

    @SubscribeEvent
    public static void reload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> {
            CACHE.clear();
            STAGE_ICONS.clear();
        });
    }

    /**
     * Registers 16x16 icons for a multi-form spell, in form order. Call from client setup;
     * {@link #currentFormTexture(Spell)} exposes the selected icon to the HUD and wheel.
     */
    public static void registerFormIcons(ResourceLocation spell, List<ResourceLocation> icons) {
        FORM_ICONS.put(Objects.requireNonNull(spell, "spell"), List.copyOf(icons));
    }

    public static ResourceLocation texture(Spell spell) {
        return CACHE.computeIfAbsent(spell, SpellIcons::resolve);
    }

    /** Selected form icon for active casting controls; reference pages retain the stable spell icon. */
    public static ResourceLocation currentFormTexture(Spell spell) {
        ResourceLocation id = spell.id();
        if (id != null) {
            // Optional per-node art (e.g. blade_tempest_2.png). Check the companion window too.
            var pending = ClientSpellState.chainFor(id).orElse(null);
            var level = Minecraft.getInstance().level;
            if (level != null && pending != null && pending.id().equals(id) && !pending.casting()
                    && pending.node() > 0 && level.getGameTime() <= ClientSpellState.chainReceivedAt() + pending.remaining()) {
                var stage = id.withPath(path -> "textures/gui/spell/" + path + "_" + (pending.node() + 1) + ".png");
                if (STAGE_ICONS.computeIfAbsent(stage, key ->
                        Minecraft.getInstance().getResourceManager().getResource(key).isPresent())) return stage;
            }
            List<ResourceLocation> forms = FORM_ICONS.get(id);
            int form = ClientSpellState.currentForm(spell);
            if (forms != null && form < forms.size()) return forms.get(form);
        }
        return texture(spell);
    }

    /** Draws the icon at {@code size} px (16 = 1x, 32 = 2x, ...). */
    public static void draw(GuiGraphics graphics, Spell spell, int x, int y, int size) {
        graphics.blit(texture(spell), x, y, size, size, 0, 0, 16, 16, 16, 16);
    }

    public static void drawCurrentForm(GuiGraphics graphics, Spell spell, int x, int y, int size) {
        var icon = currentFormTexture(spell);
        long elapsed = net.minecraft.Util.getMillis() - rejectedAt;
        float flash = Objects.equals(rejected, spell.id()) && elapsed < 350 ? (float) (0.85 * Math.pow(Math.cos(elapsed * Math.PI / 175), 2) * (1 - elapsed / 350.0)) : 0;
        boolean cooling = spell.id() != null && ClientSpellState.cooldown(spell.id()).isPresent();
        if ((cooling || flash > 0) && SpellGuiRenderer.castIcon(graphics, icon, x, y, size, cooling, flash)) return;
        graphics.blit(icon, x, y, size, size, 0, 0, 16, 16, 16, 16);
    }

    /** Charge count beneath an icon, with a thin recovery bar that leaves the usable icon unobscured. */
    public static void drawCharges(GuiGraphics graphics, Spell spell, int centerX, int y, int width) {
        if (spell.id() == null || !spell.properties().hasCharges()) return;
        ClientSpellState.charges(spell.id()).ifPresent(view -> {
            var minecraft = Minecraft.getInstance();
            long now = minecraft.level == null ? 0 : minecraft.level.getGameTime();
            int current = view.currentAt(now);
            String count = current + "/" + view.max();
            float scale = Math.min(0.65f, (width - 2f) / Math.max(1, minecraft.font.width(count)));
            graphics.fill(centerX - width / 2, y - 1, centerX + (width + 1) / 2, y + 7, 0xC0141028);
            if (current < view.max()) {
                int left = centerX - width / 2;
                graphics.fill(left, y - 3, left + width, y - 2, 0xD0251B40);
                int progress = Math.round(width * view.recoveryProgressAt(now));
                if (progress > 0) graphics.fill(left, y - 3, left + progress, y - 2, 0xFF78D9E8);
            }
            graphics.pose().pushPose();
            graphics.pose().translate(centerX, y, 0);
            graphics.pose().scale(scale, scale, 1);
            graphics.drawString(minecraft.font, count, -minecraft.font.width(count) / 2, 0,
                    current > 0 ? 0xFFB9F1F4 : 0xFFF18EAA, true);
            graphics.pose().popPose();
        });
    }

    private static ResourceLocation resolve(Spell spell) {
        ResourceLocation id = spell.id();
        var resources = Minecraft.getInstance().getResourceManager();
        if (id != null) {
            ResourceLocation own = id.withPath(path -> "textures/gui/spell/" + path + ".png");
            if (resources.getResource(own).isPresent()) return own;
        }
        return spell.properties().primaryElementKey()
                .map(key -> ElementTypes.REGISTRY.get(key))
                .map(element -> element.icon())
                .orElse(ARCANE);
    }
}
