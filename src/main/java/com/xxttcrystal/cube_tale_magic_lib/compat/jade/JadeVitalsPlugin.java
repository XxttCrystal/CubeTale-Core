package com.xxttcrystal.cube_tale_magic_lib.compat.jade;

import com.xxttcrystal.cube_tale_magic_lib.compat.jade.client.JadeVitalsProvider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

/** Discovered only by Jade; the ordinary mod entry point never loads optional Jade classes. */
@WailaPlugin
public final class JadeVitalsPlugin implements IWailaPlugin {
    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerEntityDataProvider(VitalsServerProvider.INSTANCE, LivingEntity.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerEntityComponent(JadeVitalsProvider.INSTANCE, LivingEntity.class);
        registration.addTooltipCollectedCallback(JadeVitalsProvider.INSTANCE::onTooltipCollected);
    }

    private enum VitalsServerProvider implements IServerDataProvider<EntityAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag data, EntityAccessor accessor) {
            if (accessor.getEntity() instanceof LivingEntity living && !(living instanceof ArmorStand))
                JadeVitalsData.capture(living).write(data, living);
        }

        @Override
        public ResourceLocation getUid() {
            return JadeVitalsData.UID;
        }
    }
}
