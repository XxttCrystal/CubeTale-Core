package com.xxttcrystal.cube_tale_magic_lib.client.armor;

import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;

// Supplied Zhifa 1.2.0 geometry. Keep original 128x128 UVs and pivots. Allow clearance for the 0.25 px skin overlay.
final class WovenArmorParts {
    static void apply(PartDefinition root,String key) {
        switch (key) {
            case "astral_helmet" -> {
                root.getChild("head").addOrReplaceChild("brim", CubeListBuilder.create().texOffs(0,0).addBox(-7.0f,-0.5f,-6.5f,14f,1f,13f, new CubeDeformation(0f,0f,0f)), PartPose.offsetAndRotation(0f,-7.28f,0f,0.0f,0.0f,0.0f));
                root.getChild("head").addOrReplaceChild("band", CubeListBuilder.create().texOffs(55,0).addBox(-4.0f,-1.5f,-4.0f,8f,3f,8f, new CubeDeformation(0.18f,0.05f,0.18f)), PartPose.offsetAndRotation(0f,-9.07f,0f,0.0f,0.0f,0.0f));
                root.getChild("head").addOrReplaceChild("cone", CubeListBuilder.create().texOffs(88,0).addBox(-2.5f,-2.0f,-2.5f,5f,4f,5f, new CubeDeformation(0f,0f,0f)), PartPose.offsetAndRotation(0.42f,-11.85f,0.05f,-0.10472f,0.0f,0.244346f));
                root.getChild("head").addOrReplaceChild("tip", CubeListBuilder.create().texOffs(109,0).addBox(-1.5f,-1.0f,-1.5f,3f,2f,3f, new CubeDeformation(0f,0f,0f)), PartPose.offsetAndRotation(2.07f,-14.18f,0.34f,-0.10472f,0.0f,0.488692f));
            }
            case "astral_chestplate" -> {
                root.getChild("body").addOrReplaceChild("tunic", CubeListBuilder.create().texOffs(0,15).addBox(-4.0f,-6.0f,-2.0f,8f,12f,4f, new CubeDeformation(0.47f,0.32f,0.53f)), PartPose.offsetAndRotation(0f,6f,0f,0.0f,0.0f,0.0f));
                root.getChild("right_arm").addOrReplaceChild("sleeve", CubeListBuilder.create().texOffs(25,15).addBox(-2.0f,-3.0f,-2.0f,4f,6f,4f, new CubeDeformation(0.46f,0.37f,0.5f)), PartPose.offsetAndRotation(-1.03f,1.05f,0f,0.0f,0.0f,0.0f));
                root.getChild("right_arm").addOrReplaceChild("cuff", CubeListBuilder.create().texOffs(42,15).addBox(-2.0f,-1.5f,-2.0f,4f,3f,4f, new CubeDeformation(0.31f,0.08f,0.35f)), PartPose.offsetAndRotation(-1f,6.97f,0f,0.0f,0.0f,0.0f));
                root.getChild("left_arm").addOrReplaceChild("sleeve", CubeListBuilder.create().texOffs(59,15).addBox(-2.0f,-3.0f,-2.0f,4f,6f,4f, new CubeDeformation(0.46f,0.37f,0.5f)), PartPose.offsetAndRotation(1.03f,1.05f,0f,0.0f,0.0f,0.0f));
                root.getChild("left_arm").addOrReplaceChild("cuff", CubeListBuilder.create().texOffs(76,15).addBox(-2.0f,-1.5f,-2.0f,4f,3f,4f, new CubeDeformation(0.31f,0.08f,0.35f)), PartPose.offsetAndRotation(1f,6.97f,0f,0.0f,0.0f,0.0f));
            }
            case "astral_leggings" -> {
                root.getChild("right_leg").addOrReplaceChild("robe", CubeListBuilder.create().texOffs(0,0).addBox(-2.0f,-4.5f,-2.0f,4f,9f,4f, new CubeDeformation(0.52f,0.33f,0.66f)), PartPose.offsetAndRotation(-0.08f,4.488f,-0.012f,0.0f,0.0f,0.0f));
                root.getChild("left_leg").addOrReplaceChild("robe", CubeListBuilder.create().texOffs(17,0).addBox(-2.0f,-4.5f,-2.0f,4f,9f,4f, new CubeDeformation(0.52f,0.33f,0.66f)), PartPose.offsetAndRotation(0.08f,4.512f,0.012f,0.0f,0.0f,0.0f));
            }
            case "astral_boots" -> {
                root.getChild("right_leg").addOrReplaceChild("boot", CubeListBuilder.create().texOffs(93,15).addBox(-2.0f,-2.5f,-2.0f,4f,5f,4f, new CubeDeformation(0.43f,0.22f,0.47f)), PartPose.offsetAndRotation(-0.11f,9.598f,-0.012f,0.0f,0.0f,0.0f));
                root.getChild("left_leg").addOrReplaceChild("boot", CubeListBuilder.create().texOffs(110,15).addBox(-2.0f,-2.5f,-2.0f,4f,5f,4f, new CubeDeformation(0.43f,0.22f,0.47f)), PartPose.offsetAndRotation(0.11f,9.622f,0.012f,0.0f,0.0f,0.0f));
            }
            case "aegis_helmet" -> {
                root.getChild("head").addOrReplaceChild("cowl", CubeListBuilder.create().texOffs(0,0).addBox(-4.0f,-4.0f,-4.0f,8f,8f,8f, new CubeDeformation(0.64f,0.53f,0.64f)), PartPose.offsetAndRotation(0f,-4f,0f,0.0f,0.0f,0.0f));
                root.getChild("head").addOrReplaceChild("clasp", CubeListBuilder.create().texOffs(33,0).addBox(-1.0f,-1.0f,-0.5f,2f,2f,1f, new CubeDeformation(0.04f,0f,-0.18f)), PartPose.offsetAndRotation(0f,-6.72f,-4.83f,0.0f,0.0f,0.0f));
                root.getChild("head").addOrReplaceChild("ear-1", CubeListBuilder.create().texOffs(40,0).addBox(-0.5f,-2.0f,-1.0f,1f,4f,2f, new CubeDeformation(-0.09f,0.02f,0.07f)), PartPose.offsetAndRotation(-4.66f,-4.28f,-2.82f,0.0f,0.0f,0.0f));
                root.getChild("head").addOrReplaceChild("ear1", CubeListBuilder.create().texOffs(47,0).addBox(-0.5f,-2.0f,-1.0f,1f,4f,2f, new CubeDeformation(-0.09f,0.02f,0.07f)), PartPose.offsetAndRotation(4.66f,-4.28f,-2.82f,0.0f,0.0f,0.0f));
            }
            case "aegis_chestplate" -> {
                root.getChild("body").addOrReplaceChild("surcoat", CubeListBuilder.create().texOffs(54,0).addBox(-4.0f,-6.0f,-2.0f,8f,12f,4f, new CubeDeformation(0.52f,0.32f,0.58f)), PartPose.offsetAndRotation(0f,6f,0f,0.0f,0.0f,0.0f));
                root.getChild("body").addOrReplaceChild("gorget", CubeListBuilder.create().texOffs(79,0).addBox(-4.5f,-1.0f,-2.5f,9f,2f,5f, new CubeDeformation(0.16f,0.1f,0.23f)), PartPose.offsetAndRotation(0f,0.78f,0.05f,0.0f,0.0f,0.0f));
                root.getChild("right_arm").addOrReplaceChild("spauldron", CubeListBuilder.create().texOffs(108,0).addBox(-2.0f,-2.0f,-2.0f,4f,4f,4f, new CubeDeformation(0.67f,0.27f,0.71f)), PartPose.offsetAndRotation(-1.16f,-0.15f,0f,0.0f,0.0f,0.0f));
                root.getChild("right_arm").addOrReplaceChild("sleeve", CubeListBuilder.create().texOffs(0,17).addBox(-2.0f,-1.0f,-2.0f,4f,2f,4f, new CubeDeformation(0.37f,0.02f,0.38f)), PartPose.offsetAndRotation(-1f,2.81f,0f,0.0f,0.0f,0.0f));
                root.getChild("right_arm").addOrReplaceChild("vambrace", CubeListBuilder.create().texOffs(17,17).addBox(-2.0f,-2.0f,-2.0f,4f,4f,4f, new CubeDeformation(0.42f,0.03f,0.47f)), PartPose.offsetAndRotation(-1.04f,6.8f,0f,0.0f,0.0f,0.0f));
                root.getChild("left_arm").addOrReplaceChild("spauldron", CubeListBuilder.create().texOffs(51,17).addBox(-2.0f,-2.0f,-2.0f,4f,4f,4f, new CubeDeformation(0.67f,0.27f,0.71f)), PartPose.offsetAndRotation(1.16f,-0.15f,0f,0.0f,0.0f,0.0f));
                root.getChild("left_arm").addOrReplaceChild("sleeve", CubeListBuilder.create().texOffs(68,17).addBox(-2.0f,-1.0f,-2.0f,4f,2f,4f, new CubeDeformation(0.37f,0.02f,0.38f)), PartPose.offsetAndRotation(1f,2.81f,0f,0.0f,0.0f,0.0f));
                root.getChild("left_arm").addOrReplaceChild("vambrace", CubeListBuilder.create().texOffs(85,17).addBox(-2.0f,-2.0f,-2.0f,4f,4f,4f, new CubeDeformation(0.42f,0.03f,0.47f)), PartPose.offsetAndRotation(1.04f,6.8f,0f,0.0f,0.0f,0.0f));
            }
            case "aegis_leggings" -> {
                root.getChild("right_leg").addOrReplaceChild("split_coat", CubeListBuilder.create().texOffs(0,0).addBox(-2.0f,-4.0f,-2.0f,4f,8f,4f, new CubeDeformation(0.45f,0.32f,0.53f)), PartPose.offsetAndRotation(-0.13f,3.999f,-0.021f,0.0f,0.0f,0.0f));
                root.getChild("left_leg").addOrReplaceChild("split_coat", CubeListBuilder.create().texOffs(17,0).addBox(-2.0f,-4.0f,-2.0f,4f,8f,4f, new CubeDeformation(0.45f,0.32f,0.53f)), PartPose.offsetAndRotation(0.13f,4.041f,0.021f,0.0f,0.0f,0.0f));
            }
            case "aegis_boots" -> {
                root.getChild("right_leg").addOrReplaceChild("sabatons", CubeListBuilder.create().texOffs(34,17).addBox(-2.0f,-2.5f,-2.0f,4f,5f,4f, new CubeDeformation(0.48f,0.23f,0.6f)), PartPose.offsetAndRotation(-0.13f,9.589f,-0.021f,0.0f,0.0f,0.0f));
                root.getChild("left_leg").addOrReplaceChild("sabatons", CubeListBuilder.create().texOffs(102,17).addBox(-2.0f,-2.5f,-2.0f,4f,5f,4f, new CubeDeformation(0.48f,0.23f,0.6f)), PartPose.offsetAndRotation(0.13f,9.631f,0.021f,0.0f,0.0f,0.0f));
            }
            case "vermilion_helmet" -> {
                root.getChild("head").addOrReplaceChild("hood", CubeListBuilder.create().texOffs(0,0).addBox(-4.0f,-4.0f,-4.0f,8f,8f,8f, new CubeDeformation(0.6f,0.52f,0.63f)), PartPose.offsetAndRotation(0f,-4f,0f,0.0f,0.0f,0.0f));
                root.getChild("head").addOrReplaceChild("knot", CubeListBuilder.create().texOffs(33,0).addBox(-0.5f,-1.5f,-1.0f,1f,3f,2f, new CubeDeformation(0f,0f,0f)), PartPose.offsetAndRotation(4.47f,-2.13f,-2.64f,0.0f,0.0f,0.0f));
            }
            case "vermilion_chestplate" -> {
                root.getChild("body").addOrReplaceChild("tunic", CubeListBuilder.create().texOffs(40,0).addBox(-4.0f,-6.0f,-2.0f,8f,12f,4f, new CubeDeformation(0.47f,0.32f,0.53f)), PartPose.offsetAndRotation(0f,6f,0f,0.0f,0.0f,0.0f));
                root.getChild("right_arm").addOrReplaceChild("sleeve", CubeListBuilder.create().texOffs(65,0).addBox(-2.0f,-3.0f,-2.0f,4f,6f,4f, new CubeDeformation(0.46f,0.37f,0.5f)), PartPose.offsetAndRotation(-1.03f,1.05f,0f,0.0f,0.0f,0.0f));
                root.getChild("right_arm").addOrReplaceChild("cuff", CubeListBuilder.create().texOffs(82,0).addBox(-2.0f,-1.5f,-2.0f,4f,3f,4f, new CubeDeformation(0.31f,0.08f,0.35f)), PartPose.offsetAndRotation(-1f,6.97f,0f,0.0f,0.0f,0.0f));
                root.getChild("left_arm").addOrReplaceChild("sleeve", CubeListBuilder.create().texOffs(99,0).addBox(-2.0f,-3.0f,-2.0f,4f,6f,4f, new CubeDeformation(0.46f,0.37f,0.5f)), PartPose.offsetAndRotation(1.03f,1.05f,0f,0.0f,0.0f,0.0f));
                root.getChild("left_arm").addOrReplaceChild("cuff", CubeListBuilder.create().texOffs(0,17).addBox(-2.0f,-1.5f,-2.0f,4f,3f,4f, new CubeDeformation(0.31f,0.08f,0.35f)), PartPose.offsetAndRotation(1f,6.97f,0f,0.0f,0.0f,0.0f));
            }
            case "vermilion_leggings" -> {
                root.getChild("right_leg").addOrReplaceChild("robe", CubeListBuilder.create().texOffs(0,0).addBox(-2.0f,-4.5f,-2.0f,4f,9f,4f, new CubeDeformation(0.52f,0.33f,0.66f)), PartPose.offsetAndRotation(-0.08f,4.488f,-0.012f,0.0f,0.0f,0.0f));
                root.getChild("left_leg").addOrReplaceChild("robe", CubeListBuilder.create().texOffs(17,0).addBox(-2.0f,-4.5f,-2.0f,4f,9f,4f, new CubeDeformation(0.52f,0.33f,0.66f)), PartPose.offsetAndRotation(0.08f,4.512f,0.012f,0.0f,0.0f,0.0f));
            }
            case "vermilion_boots" -> {
                root.getChild("right_leg").addOrReplaceChild("boot", CubeListBuilder.create().texOffs(17,17).addBox(-2.0f,-2.5f,-2.0f,4f,5f,4f, new CubeDeformation(0.43f,0.22f,0.47f)), PartPose.offsetAndRotation(-0.11f,9.598f,-0.012f,0.0f,0.0f,0.0f));
                root.getChild("left_leg").addOrReplaceChild("boot", CubeListBuilder.create().texOffs(34,17).addBox(-2.0f,-2.5f,-2.0f,4f,5f,4f, new CubeDeformation(0.43f,0.22f,0.47f)), PartPose.offsetAndRotation(0.11f,9.622f,0.012f,0.0f,0.0f,0.0f));
            }
            case "brand_helmet" -> {
                root.getChild("head").addOrReplaceChild("headwrap", CubeListBuilder.create().texOffs(0,0).addBox(-4.0f,-1.0f,-4.0f,8f,2f,8f, new CubeDeformation(0.56f,0.02f,0.56f)), PartPose.offsetAndRotation(0f,-5.83f,0f,0.0f,0.0f,0.0f));
                root.getChild("head").addOrReplaceChild("seal", CubeListBuilder.create().texOffs(33,0).addBox(-1.0f,-1.0f,-0.5f,2f,2f,1f, new CubeDeformation(0f,0f,-0.18f)), PartPose.offsetAndRotation(3.45f,-5.66f,-4.74f,0.0f,0.0f,0.0f));
                root.getChild("head").addOrReplaceChild("knot", CubeListBuilder.create().texOffs(40,0).addBox(-0.5f,-1.0f,-1.0f,1f,2f,2f, new CubeDeformation(0f,0f,0f)), PartPose.offsetAndRotation(4.51f,-5.32f,2.82f,0.0f,0.0f,0.0f));
                root.getChild("head").addOrReplaceChild("ribbon", CubeListBuilder.create().texOffs(47,0).addBox(-0.5f,-2.0f,-1.0f,1f,4f,2f, new CubeDeformation(0f,0f,0f)), PartPose.offsetAndRotation(4.78f,-3.05f,3.36f,0.174533f,0.0f,-0.10472f));
            }
            case "brand_chestplate" -> {
                root.getChild("body").addOrReplaceChild("brigandine", CubeListBuilder.create().texOffs(54,0).addBox(-4.0f,-6.0f,-2.0f,8f,12f,4f, new CubeDeformation(0.56f,0.32f,0.62f)), PartPose.offsetAndRotation(0f,6f,0f,0.0f,0.0f,0.0f));
                root.getChild("body").addOrReplaceChild("scarf", CubeListBuilder.create().texOffs(79,0).addBox(-4.5f,-1.5f,-2.5f,9f,3f,5f, new CubeDeformation(0.16f,0.01f,0.4f)), PartPose.offsetAndRotation(0f,0.47f,0.12f,0.0f,0.0f,0.0f));
                root.getChild("body").addOrReplaceChild("sash", CubeListBuilder.create().texOffs(108,0).addBox(-2.0f,-5.5f,-0.5f,4f,11f,1f, new CubeDeformation(0f,0.06f,-0.11f)), PartPose.offsetAndRotation(-1.83f,5.91f,3.54f,0.087266f,0.0f,0.15708f));
                root.getChild("right_arm").addOrReplaceChild("quilt", CubeListBuilder.create().texOffs(0,17).addBox(-2.0f,-2.5f,-2.0f,4f,5f,4f, new CubeDeformation(0.41f,0.44f,0.43f)), PartPose.offsetAndRotation(-1.04f,0.62f,0f,0.0f,0.0f,0.0f));
                root.getChild("left_arm").addOrReplaceChild("blacksteel", CubeListBuilder.create().texOffs(17,17).addBox(-2.5f,-2.5f,-2.5f,5f,5f,5f, new CubeDeformation(0.2f,0.19f,0.28f)), PartPose.offsetAndRotation(1.33f,0.04f,0f,0.0f,0.0f,0.0f));
                root.getChild("left_arm").addOrReplaceChild("undersleeve", CubeListBuilder.create().texOffs(38,17).addBox(-2.0f,-1.0f,-2.0f,4f,2f,4f, new CubeDeformation(0.36f,0.04f,0.34f)), PartPose.offsetAndRotation(1.04f,2.99f,0f,0.0f,0.0f,0.0f));
                root.getChild("right_arm").addOrReplaceChild("guard", CubeListBuilder.create().texOffs(55,17).addBox(-2.0f,-2.5f,-2.0f,4f,5f,4f, new CubeDeformation(0.49f,0.05f,0.53f)), PartPose.offsetAndRotation(-1f,6.51f,0f,0.0f,0.0f,0.0f));
                root.getChild("left_arm").addOrReplaceChild("wrap", CubeListBuilder.create().texOffs(72,17).addBox(-2.0f,-1.5f,-2.0f,4f,3f,4f, new CubeDeformation(0.38f,0.05f,0.39f)), PartPose.offsetAndRotation(1f,6.95f,0f,0.0f,0.0f,0.0f));
            }
            case "brand_leggings" -> {
                root.getChild("right_leg").addOrReplaceChild("hose", CubeListBuilder.create().texOffs(0,0).addBox(-2.0f,-3.5f,-2.0f,4f,7f,4f, new CubeDeformation(0.40f,0.16f,0.46f)), PartPose.offsetAndRotation(-0.08f,3.3f,-0.02f,0.0f,0.0f,0.0f));
                root.getChild("left_leg").addOrReplaceChild("hose", CubeListBuilder.create().texOffs(17,0).addBox(-2.0f,-3.5f,-2.0f,4f,7f,4f, new CubeDeformation(0.40f,0.16f,0.46f)), PartPose.offsetAndRotation(0.08f,3.34f,0.02f,0.0f,0.0f,0.0f));
            }
            case "brand_boots" -> {
                root.getChild("right_leg").addOrReplaceChild("greave", CubeListBuilder.create().texOffs(89,17).addBox(-2.0f,-3.0f,-2.0f,4f,6f,4f, new CubeDeformation(0.51f,0.15f,0.62f)), PartPose.offsetAndRotation(-0.17f,9.17f,-0.02f,0.0f,0.0f,0.0f));
                root.getChild("left_leg").addOrReplaceChild("greave", CubeListBuilder.create().texOffs(106,17).addBox(-2.0f,-3.0f,-2.0f,4f,6f,4f, new CubeDeformation(0.51f,0.15f,0.62f)), PartPose.offsetAndRotation(0.17f,9.21f,0.02f,0.0f,0.0f,0.0f));
            }
            default -> throw new IllegalArgumentException(key);
        }
    }
}
