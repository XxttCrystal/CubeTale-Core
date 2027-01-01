package com.xxttcrystal.cube_tale_magic_lib.client.armor;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.item.WovenArmor;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class WovenArmorModels {
    private WovenArmorModels() {}

    @SubscribeEvent
    public static void register(RegisterClientExtensionsEvent event) {
        for (var outfit : WovenArmor.OUTFITS) {
            for (var piece : outfit.pieces()) {
                event.registerItem(new PieceModel(piece.getId().getPath()), piece.get());
            }
        }
    }

    // PlayerRenderer has already applied this player's skin options and will do so again for the next draw.
    // Only hide the extra hat layer. The base head and open sections of the outfit stay visible.
    @SubscribeEvent
    public static void fitHeadwear(RenderLivingEvent.Pre<?, ?> event) {
        if (!(event.getEntity() instanceof AbstractClientPlayer player) || player.isSpectator()
                || !(event.getRenderer().getModel() instanceof PlayerModel<?> model) || !model.hat.visible) return;
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        if (head.isEmpty()) return;
        for (var outfit : WovenArmor.OUTFITS) {
            if (head.is(outfit.pieces().getFirst().get())) {
                model.hat.visible = false;
                return;
            }
        }
    }

    private static final class PieceModel implements IClientItemExtensions {
        private final HumanoidModel<LivingEntity> model;

        private PieceModel(String name) {
            var mesh = new MeshDefinition();
            var root = mesh.getRoot();
            for (String bone : new String[]{"head", "hat", "body", "right_arm", "left_arm", "right_leg", "left_leg"}) {
                root.addOrReplaceChild(bone, CubeListBuilder.create(), PartPose.ZERO);
            }
            WovenArmorParts.apply(root, name);
            model = new HumanoidModel<>(LayerDefinition.create(mesh, 128, 128).bakeRoot());
        }

        @Override
        public HumanoidModel<?> getHumanoidArmorModel(LivingEntity wearer, ItemStack stack,
                EquipmentSlot slot, HumanoidModel<?> original) {
            // NeoForge copies the pose and visibility of the original bones before each draw.
            return model;
        }
    }
}
