package com.xxttcrystal.cube_tale_magic_lib.item;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.weapon.SpearItem;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;

public final class SpearSounds {
    private static final DeferredRegister<SoundEvent> REGISTRY=DeferredRegister.create(Registries.SOUND_EVENT,CubeTaleMagicLib.MOD_ID);
    private static final Map<String,DeferredHolder<SoundEvent,SoundEvent>> SOUNDS=new HashMap<>();
    static {
        for(String kind:new String[]{"attack","hit","use","lunge_1","lunge_2","lunge_3"}) {
            entry("item.spear."+kind);
            if(!kind.startsWith("lunge")) entry("item.spear_wood."+kind);
        }
    }
    private static void entry(String name){SOUNDS.put(name,REGISTRY.register(name,()->SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID,name))));}
    static void register(IEventBus bus){REGISTRY.register(bus);}
    public static void play(LivingEntity owner,SpearItem item,String kind){
        String family=item.material()==SpearItem.Material.WOOD && !kind.startsWith("lunge")?"item.spear_wood.":"item.spear.";
        owner.level().playSound(null,owner.getX(),owner.getY(),owner.getZ(),SOUNDS.get(family+kind).get(),owner.getSoundSource(),1,1);
    }
    private SpearSounds() {}
}
