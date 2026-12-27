package com.scp999;

import com.scp999.mixin.RangedAttributeAccessor;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;

public class Scp999Mod implements ModInitializer {
    public static final String MODID = "scp999";
    public static final double MAX_HEALTH = 4000.0D;

    public static EntityType<Scp999Entity> SCP999;
    public static SoundEvent VOICE;

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    @Override
    public void onInitialize() {
        ((RangedAttributeAccessor) Attributes.MAX_HEALTH.value()).scp999$setMaxValue(1000000.0D);

        ResourceKey<EntityType<?>> entityKey = ResourceKey.create(Registries.ENTITY_TYPE, id("scp999"));
        SCP999 = Registry.register(BuiltInRegistries.ENTITY_TYPE, entityKey,
                EntityType.Builder.<Scp999Entity>of(Scp999Entity::new, MobCategory.CREATURE)
                        .sized(0.75F, 0.8F).fireImmune().clientTrackingRange(10).updateInterval(2).build(entityKey));
        FabricDefaultAttributeRegistry.register(SCP999, Scp999Entity.createAttributes());

        VOICE = Registry.register(BuiltInRegistries.SOUND_EVENT, id("voice"),
                SoundEvent.createVariableRangeEvent(id("voice")));

        ResourceKey<Item> eggKey = ResourceKey.create(Registries.ITEM, id("scp999_spawn_egg"));
        Item egg = Registry.register(BuiltInRegistries.ITEM, eggKey,
                new SpawnEggItem(SCP999, new Item.Properties().setId(eggKey)));
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.SPAWN_EGGS).register(entries -> entries.accept(egg));

        ServerTickEvents.END_SERVER_TICK.register(Scp999Spawner::tick);

        PayloadTypeRegistry.playC2S().register(ReleasePacket.TYPE, ReleasePacket.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(ReleasePacket.TYPE, (packet, context) -> {
            Entity entity = context.player().level().getEntity(packet.entityId());
            if (entity instanceof Scp999Entity scp) {
                scp.tryRelease(context.player());
            }
        });
    }
}
