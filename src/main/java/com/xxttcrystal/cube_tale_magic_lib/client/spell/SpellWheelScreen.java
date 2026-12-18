package com.xxttcrystal.cube_tale_magic_lib.client.spell;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.item.SpellText;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellSlots;
import com.xxttcrystal.cube_tale_magic_lib.spell.ActiveSpellSlots;
import java.util.List;
import java.util.Optional;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;

/**
 * Radial spell selection, laid out like Iron's Spells: one sector per equipped spell slot around the screen centre,
 * the mouse direction picks the hovered sector, releasing the wheel key selects it. Escape closes without changing the
 * slot. With no hold key the wheel stays open until a click or Escape. Sector fills use the spell_gui wheel effect
 * (blue-purple flow, brighter and faster when hovered); edges use the spell_indicator glow strokes.
 *
 * <p>The wheel does not stop the player (user request 2026-10-24): while it is open, movement, jump, sneak and sprint
 * are read from the physical keys, because vanilla key mappings are inactive and released whenever a screen is open.
 */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public class SpellWheelScreen extends Screen {
    static final float INNER = 34, OUTER = 82, HOVER_GROW = 5;
    @javax.annotation.Nullable
    private final KeyMapping key;
    /** Spell slot index of each sector, in bar order. */
    private final List<Integer> sectors;
    private final int slots;
    /** Sector of the currently selected slot, or -1 when that slot is empty. */
    private final int selected;
    private int hovered = -1;
    /** Development/testing hook: when >= 0, this sector is shown as hovered instead of following the mouse. */
    private int forcedHover = -1;

    public void forceHover(int sector) { forcedHover = sector; }

    /** @param sectors equipped slot indices; {@code selectedSlot} is the currently selected slot index. */
    public SpellWheelScreen(@javax.annotation.Nullable KeyMapping key, List<Integer> sectors, int selectedSlot) {
        super(Component.translatable("spell.cube_tale_magic_lib.wheel"));
        this.key = key;
        this.sectors = List.copyOf(sectors);
        this.slots = this.sectors.size();
        this.selected = this.sectors.indexOf(selectedSlot);
    }

    /** How the wheel reads a held key; physical GLFW state, replaceable by development tests that cannot press keys. */
    public static java.util.function.Predicate<KeyMapping> heldKeys = SpellKeys::isPhysicallyDown;

    /** Movement keeps working under the wheel: rebuilds the input from the physical keys, like KeyboardInput. */
    @SubscribeEvent
    public static void movement(MovementInputUpdateEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!(minecraft.screen instanceof SpellWheelScreen) || event.getEntity() != minecraft.player) return;
        Options options = minecraft.options;
        Input input = event.getInput();
        input.up = heldKeys.test(options.keyUp);
        input.down = heldKeys.test(options.keyDown);
        input.left = heldKeys.test(options.keyLeft);
        input.right = heldKeys.test(options.keyRight);
        input.forwardImpulse = impulse(input.up, input.down);
        input.leftImpulse = impulse(input.left, input.right);
        input.jumping = heldKeys.test(options.keyJump);
        input.shiftKeyDown = heldKeys.test(options.keyShift);
        LocalPlayer player = minecraft.player;
        if (player.isMovingSlowly()) {
            float slow = (float) player.getAttributeValue(Attributes.SNEAKING_SPEED);
            input.forwardImpulse *= slow;
            input.leftImpulse *= slow;
        }
        // Vanilla only starts sprinting through the sprint key mapping, which is inactive under a screen.
        if (heldKeys.test(options.keySprint) && input.forwardImpulse > 0.8f && !player.isSprinting()
                && !player.isMovingSlowly() && !player.isUsingItem() && !player.hasEffect(MobEffects.BLINDNESS)
                && (player.getFoodData().getFoodLevel() > 6 || player.getAbilities().mayfly))
            player.setSprinting(true);
    }

    private static float impulse(boolean positive, boolean negative) {
        return positive == negative ? 0 : positive ? 1 : -1;
    }

    /** Spell slot shown by a sector. */
    public int slotOf(int sector) { return sectors.get(sector); }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0x50000000);
    }

    private java.util.UUID openedRevision;

    @Override
    protected void init() {
        if (openedRevision == null && minecraft.player != null)
            openedRevision = com.xxttcrystal.cube_tale_magic_lib.api.spell.CharacterSkills.inputRevision(minecraft.player);
    }

    private boolean stillCurrent() {
        return minecraft.player != null && com.xxttcrystal.cube_tale_magic_lib.api.spell.CharacterSkills.inputRevision(minecraft.player).equals(openedRevision);
    }

    @Override
    public void tick() {
        if (!stillCurrent()) {
            onClose();
            return;
        }
        // Releasing the wheel key confirms the hovered slot, like Iron's Spells.
        if (key != null && !SpellKeys.isPhysicallyDown(key)) {
            if (hovered >= 0 && hovered != selected) SpellSlots.requestSelect(minecraft.player, slotOf(hovered));
            onClose();
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && hovered >= 0 && stillCurrent()) {
            if (hovered != selected) SpellSlots.requestSelect(minecraft.player, slotOf(hovered));
            onClose();
            return true;
        }
        if (button == 1 && hovered >= 0 && stillCurrent()) {
            var fixed = ActiveSpellSlots.entry(minecraft.player, slotOf(hovered)).filter(ActiveSpellSlots.Entry::characterSkill);
            var holder = fixed.flatMap(slot -> Spells.REGISTRY.getHolder(slot.spell()));
            if (holder.isPresent()) {
                minecraft.setScreen(new com.xxttcrystal.cube_tale_magic_lib.client.codex.SpellCodexScreen(holder.get()));
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** Sector under the mouse, 0 at the top and clockwise; -1 inside the centre disc. */
    static int sectorAt(double dx, double dy, int slots) {
        if (slots <= 0 || dx * dx + dy * dy < INNER * INNER) return -1;
        double angle = Math.atan2(dx, -dy);
        if (angle < 0) angle += Math.PI * 2;
        double step = Math.PI * 2 / slots;
        return (int) Math.floor((angle + step / 2) / step) % slots;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        float cx = width / 2f, cy = height / 2f;
        hovered = forcedHover >= 0 ? forcedHover : sectorAt(mouseX - cx, mouseY - cy, slots);
        if (minecraft.player == null) return;
        double step = Math.PI * 2 / slots;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        Matrix4f pose = graphics.pose().last().pose();
        double gap = slots > 1 ? 0.03 : 0;
        for (int i = 0; i < slots; i++) {
            double a0 = -Math.PI / 2 + (i - 0.5) * step + gap, a1 = a0 + step - 2 * gap;
            boolean hover = i == hovered;
            float outer = OUTER + (hover ? HOVER_GROW : 0);
            if (!SpellGuiRenderer.wheelBand(pose, cx, cy, INNER, outer, a0, a1, hover ? 0xD84A3496 : 0xC4241E4C, hover ? 1 : 0)) {
                RenderSystem.setShader(GameRenderer::getPositionColorShader);
                sector(pose, cx, cy, INNER, outer, a0, a1, hover ? 0xD03C2878 : 0xC01C1838, hover ? 0xD04A3496 : 0xC0221E44);
            }
        }
        // Centre disc: a radial band from the centre with the same effect, kept dark so the text stays readable.
        if (!SpellGuiRenderer.wheelBand(pose, cx, cy, 0, INNER - 3, 0, Math.PI * 2, 0xF0120E2C, 0)) {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            disc(pose, cx, cy, INNER - 3, 0xF00E0C24, 0xF0161230);
        }
        // Edges use the spell_indicator glow program: crisp core with a soft halo, gently pulsing.
        float seconds = (net.minecraft.Util.getMillis() % 1_200_000L) / 1000f;
        for (int i = 0; i < slots; i++) {
            double a0 = -Math.PI / 2 + (i - 0.5) * step + gap, a1 = a0 + step - 2 * gap;
            boolean hover = i == hovered;
            float outer = OUTER + (hover ? HOVER_GROW : 0);
            stroke(pose, cx, cy, outer, hover ? 1.6f : 1f, a0, a1, hover ? 0xFFA690FF : 0xC07A60D6, seconds);
            stroke(pose, cx, cy, INNER, 1f, a0, a1, 0xB05A3EA0, seconds);
            if (i == selected) stroke(pose, cx, cy, outer + 3.5f, 1.4f, a0, a1, 0xFF6FD0FF, seconds);
        }
        stroke(pose, cx, cy, INNER - 2.5f, 1f, 0, Math.PI * 2, 0xFF7A60D6, seconds);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.disableBlend();

        for (int i = 0; i < slots; i++) {
            double mid = -Math.PI / 2 + i * step;
            float r = (INNER + OUTER) / 2f + (i == hovered ? HOVER_GROW / 2f : 0);
            int ix = Math.round(cx + (float) Math.cos(mid) * r), iy = Math.round(cy + (float) Math.sin(mid) * r);
            var slot = ActiveSpellSlots.entry(minecraft.player, slotOf(i));
            Optional<Spell> spell = slot.map(entry -> Spells.REGISTRY.get(entry.spell()));
            if (spell.isPresent()) {
                double sectorArea = step * (OUTER * OUTER - INNER * INNER) * 0.5;
                double edgeLimit = slots <= 2 ? OUTER - INNER : 2 * r * Math.sin(step / 2 - gap);
                int size = Math.max(4, (int) Math.min(Math.min(edgeLimit * 0.65, (OUTER - INNER) * 0.75),
                        Math.sqrt(sectorArea) * (i == hovered ? 0.48 : 0.41)));
                SpellIcons.drawCurrentForm(graphics, spell.get(), ix - size / 2, iy - size / 2, size);
                if (spell.get().id() != null && minecraft.player != null) {
                    ClientSpellState.cooldown(spell.get().id()).ifPresent(cooldown -> {
                        int h = net.minecraft.util.Mth.ceil(size * cooldown.fractionAt(minecraft.player.level().getGameTime()));
                        if (h > 0) graphics.fill(ix - size / 2, iy + size / 2 - 1, ix - size / 2 + h, iy + size / 2 + 1, 0xFFA28AD3);
                    });
                }
                if (slot.orElseThrow().fromForm()) graphics.fill(ix - 2, iy - size / 2 - 3, ix + 2, iy - size / 2 - 2, 0xFFA3E7E3);
                if (!slot.orElseThrow().canCast(minecraft.player, spell.get()))
                    com.xxttcrystal.cube_tale_magic_lib.client.learning.LockedVisuals.drawLock(graphics, ix - size / 2, iy - size / 2, size);
                SpellIcons.drawCharges(graphics, spell.get(), ix, iy + size / 2 + 5, size + 2);
            } else {
                graphics.drawCenteredString(font, Component.literal(String.valueOf(i + 1)), ix, iy - 4, 0xFF6B5A83);
            }
        }
        int shown = hovered >= 0 ? hovered : selected;
        var highlighted = shown >= 0 ? ActiveSpellSlots.entry(minecraft.player, slotOf(shown)) : Optional.<ActiveSpellSlots.Entry>empty();
        highlighted.map(entry -> Spells.REGISTRY.get(entry.spell())).ifPresentOrElse(spell -> {
            graphics.drawCenteredString(font, spell.displayName(), (int) cx, (int) cy - 10, 0xFF000000 | spell.properties().rarity().rgb());
            if (highlighted.orElseThrow().characterSkill())
                graphics.drawCenteredString(font, Component.translatable("spell.cube_tale_magic_lib.wheel.details"),
                        (int) cx, (int) cy + 15, 0xFFD8C8FF);
            graphics.drawCenteredString(font, Component.literal(SpellText.roman(highlighted.orElseThrow().level(minecraft.player, spell)) + " · ")
                    .append(SpellText.mana(spell, SpellText.Scale.of(minecraft.player), highlighted.orElseThrow().level(minecraft.player, spell))), (int) cx, (int) cy + 2, 0xFFB8A8FF);
        }, () -> graphics.drawCenteredString(font, Component.translatable("spell.cube_tale_magic_lib.wheel.empty"),
                (int) cx, (int) cy - 4, 0xFF8A7AA8));
    }

    private static void sector(Matrix4f pose, float cx, float cy, float r0, float r1, double a0, double a1,
                               int innerArgb, int outerArgb) {
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        int steps = Math.max(6, (int) Math.ceil((a1 - a0) * 24));
        for (int s = 0; s <= steps; s++) {
            double a = a0 + (a1 - a0) * s / steps;
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            buffer.addVertex(pose, cx + cos * r1, cy + sin * r1, 0).setColor(outerArgb);
            buffer.addVertex(pose, cx + cos * r0, cy + sin * r0, 0).setColor(innerArgb);
        }
        BufferUploader.drawWithShader(buffer.buildOrThrow());
    }

    private static void ring(Matrix4f pose, float cx, float cy, float r0, float r1, double a0, double a1,
                             int innerArgb, int outerArgb) {
        sector(pose, cx, cy, r0, r1, a0, a1, innerArgb, outerArgb);
    }

    /**
     * Arc stroke of visual width {@code width} centred on radius {@code r}. The quad strip is three times wider; the
     * shader turns the outer two thirds into halo (UV.x = -1..1 across, UV.y = 0 selects the stroke profile).
     * Falls back to a flat ring before the program is loaded.
     */
    private static void stroke(Matrix4f pose, float cx, float cy, float r, float width, double a0, double a1,
                               int argb, float seconds) {
        net.minecraft.client.renderer.ShaderInstance glow = SpellIndicatorRenderer.shader();
        if (glow == null) {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            ring(pose, cx, cy, r - width / 2, r + width / 2, a0, a1, argb, argb);
            return;
        }
        glow.safeGetUniform("IndicatorTime").set(seconds);
        RenderSystem.setShader(() -> glow);
        float half = width * 1.5f;
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_TEX_COLOR);
        int steps = Math.max(8, (int) Math.ceil((a1 - a0) * 32));
        for (int s = 0; s <= steps; s++) {
            double a = a0 + (a1 - a0) * s / steps;
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            buffer.addVertex(pose, cx + cos * (r + half), cy + sin * (r + half), 0).setUv(1, 0).setColor(argb);
            buffer.addVertex(pose, cx + cos * (r - half), cy + sin * (r - half), 0).setUv(-1, 0).setColor(argb);
        }
        BufferUploader.drawWithShader(buffer.buildOrThrow());
    }

    private static void disc(Matrix4f pose, float cx, float cy, float r, int centreArgb, int edgeArgb) {
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);
        buffer.addVertex(pose, cx, cy, 0).setColor(centreArgb);
        for (int s = 0; s <= 64; s++) {
            double a = Math.PI * 2 * s / 64;
            buffer.addVertex(pose, cx + (float) Math.cos(a) * r, cy + (float) Math.sin(a) * r, 0).setColor(edgeArgb);
        }
        BufferUploader.drawWithShader(buffer.buildOrThrow());
    }

    public int hovered() { return hovered; }
}
