package com.xxttcrystal.cube_tale_magic_lib.smoke;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

/** Observation only: this development plugin never changes a collected tooltip. */
@WailaPlugin
public final class JadeTooltipSmokePlugin implements IWailaPlugin {
    static IWailaClientRegistration registration;
    static IPluginConfig config;

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        if (!Boolean.getBoolean("ctml.jadeTooltipSmoke")) return;
        JadeTooltipSmokePlugin.registration = registration;
        registration.registerEntityComponent(new IEntityComponentProvider() {
            @Override
            public void appendTooltip(ITooltip tooltip, EntityAccessor accessor, IPluginConfig config) {
                JadeTooltipSmokePlugin.config = config;
            }

            @Override
            public ResourceLocation getUid() {
                return ResourceLocation.fromNamespaceAndPath("cube_tale_magic_lib_smoke", "jade_observer");
            }

            @Override
            public boolean isRequired() { return true; }
        }, LivingEntity.class);
        registration.addTooltipCollectedCallback(1000, (root, accessor) -> {
            if (JadeTooltipSmokeClient.instance != null && accessor instanceof EntityAccessor entity)
                JadeTooltipSmokeClient.instance.observe(root.getTooltip(), entity);
        });
    }
}
