package com.xxttcrystal.cube_tale_magic_lib.spell;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellForms;
import com.xxttcrystal.cube_tale_magic_lib.api.form.PlayerForms;
import com.xxttcrystal.cube_tale_magic_lib.api.player.PlayerGameplayPayloadEvent;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellResourceIds;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Server-authoritative form selection for the selected spell-bar entry. */
final class SpellFormService {
    private SpellFormService() {}

    static void handle(SpellNetwork.FormCyclePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player) || !player.isAlive()
                    || player.isRemoved() || player.isSpectator() || !PlayerForms.revision(player).equals(payload.revision())) return;
            if (!PlayerGameplayPayloadEvent.allows(player, payload)) return;
            int direction = Integer.compare(payload.direction(), 0);
            if (direction == 0) return;
            var slot = ActiveSpellSlots.entry(player, ActiveSpellSlots.selected(player)).orElse(null);
            if (slot == null) return;
            ResourceLocation id = slot.spell();
            var holder = Spells.REGISTRY.getHolder(id).orElse(null);
            if (holder == null || !slot.canCast(player, holder.value())
                    || holder.value().forms().size() < 2) return;
            SpellCasterData data = SpellAttachments.data(player);
            long now = player.level().getGameTime();
            if (now < data.nextFormSwitch) return;
            int next = SpellForms.cycle(holder.value(), data.formIndex(id), direction);
            data.setFormIndex(id, next);
            data.nextFormSwitch = now + SpellResourceIds.FORM_SWITCH_INTERVAL_TICKS;
            SpellNetwork.sendState(player);
        });
    }
}
