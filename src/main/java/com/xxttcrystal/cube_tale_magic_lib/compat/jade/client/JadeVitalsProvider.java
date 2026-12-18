package com.xxttcrystal.cube_tale_magic_lib.compat.jade.client;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.compat.jade.JadeVitalsData;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import snownee.jade.api.Accessor;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.JadeIds;
import snownee.jade.api.config.IPluginConfig;
import snownee.jade.api.ui.IBoxElement;
import snownee.jade.api.ui.IElement;
import snownee.jade.api.ui.IElementHelper;

/** Replaces native health after collection, independent of the user's component ordering. */
public enum JadeVitalsProvider implements IEntityComponentProvider {
    INSTANCE;

    public static final ResourceLocation TOUGHNESS = ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "jade_toughness");
    private PendingTooltip pending;

    private record PendingTooltip(ITooltip tooltip, boolean healthEnabled, boolean armorEnabled) {}

    @Override
    public void appendTooltip(ITooltip tooltip, EntityAccessor accessor, IPluginConfig config) {
        // Jade exposes configuration to components, and invokes the collection callback immediately afterwards.
        pending = new PendingTooltip(tooltip, config.get(JadeIds.MC_ENTITY_HEALTH), config.get(JadeIds.MC_ENTITY_ARMOR));
    }

    public void onTooltipCollected(IBoxElement root, Accessor<?> accessor) {
        PendingTooltip current = pending;
        pending = null;
        if (current != null && current.tooltip == root.getTooltip() && accessor instanceof EntityAccessor entityAccessor)
            replaceVitals(current.tooltip, entityAccessor, current.healthEnabled, current.armorEnabled);
    }

    public void replaceVitals(ITooltip tooltip, EntityAccessor accessor, boolean healthEnabled, boolean armorEnabled) {
        if (!accessor.isServerConnected() || !(accessor.getEntity() instanceof LivingEntity living)
                || living instanceof ArmorStand) return;
        JadeVitalsData.read(accessor.getServerData(), living).ifPresent(data -> {
            if (tooltip.get(JadeIds.MC_ENTITY_HEALTH).isEmpty()) {
                // An explicitly disabled health row must not also disable armor toughness.
                // If health was hidden by lite mode or another plugin, leave that decision intact.
                if (!healthEnabled && armorEnabled && data.toughness() > 0) {
                    int row = findLine(tooltip, JadeIds.MC_ENTITY_ARMOR);
                    if (row >= 0) {
                        tooltip.append(row, IElementHelper.get().spacer(4, 0).tag(TOUGHNESS));
                        tooltip.append(row, new JadeVitalsElements.Toughness(data.toughness()).tag(TOUGHNESS));
                    } else {
                        int footer = findLine(tooltip, JadeIds.CORE_MOD_NAME);
                        tooltip.add(footer >= 0 ? footer : tooltip.size(),
                                new JadeVitalsElements.Toughness(data.toughness()).tag(TOUGHNESS));
                    }
                }
                return;
            }
            List<IElement> defense = new ArrayList<>(tooltip.get(JadeIds.MC_ENTITY_ARMOR));
            // Remove only after all preconditions pass; keep native armor's icons, number threshold and tag.
            tooltip.remove(JadeIds.MC_ENTITY_ARMOR);
            if (armorEnabled && data.toughness() > 0) {
                if (!defense.isEmpty()) defense.add(IElementHelper.get().spacer(4, 0).tag(TOUGHNESS));
                defense.add(new JadeVitalsElements.Toughness(data.toughness()).tag(TOUGHNESS));
            }
            List<IElement> health = List.of(new JadeVitalsElements.Health(data).tag(JadeIds.MC_ENTITY_HEALTH));
            tooltip.replace(JadeIds.MC_ENTITY_HEALTH, old -> defense.isEmpty()
                    ? List.of(health) : List.of(health, defense));
        });
    }

    private static int findLine(ITooltip tooltip, ResourceLocation tag) {
        for (int row = 0; row < tooltip.size(); row++) {
            for (IElement.Align alignment : IElement.Align.values()) {
                if (tooltip.get(row, alignment).stream().anyMatch(element -> tag.equals(element.getTag()))) return row;
            }
        }
        return -1;
    }

    @Override
    public ResourceLocation getUid() {
        return JadeVitalsData.UID;
    }

    @Override
    public boolean isRequired() {
        return true; // Uses Jade's existing health and armor toggles instead of a duplicate master switch.
    }
}
