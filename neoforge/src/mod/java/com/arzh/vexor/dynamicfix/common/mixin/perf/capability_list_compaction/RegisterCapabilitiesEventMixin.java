package com.arzh.vexor.dynamicfix.common.mixin.perf.capability_list_compaction;

import com.arzh.vexor.dynamicfix.neoforge.caps.ITrackingCapEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.capabilities.BaseCapability;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.EntityCapability;
import net.neoforged.neoforge.capabilities.IBlockCapabilityProvider;
import net.neoforged.neoforge.capabilities.ICapabilityProvider;
import net.neoforged.neoforge.capabilities.ItemCapability;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashSet;
import java.util.Set;

/**
 * Remembers every capability that receives at least one provider during this
 * registration event, so only those lists need compacting afterwards.
 */
@Mixin(value = RegisterCapabilitiesEvent.class, remap = false)
public class RegisterCapabilitiesEventMixin implements ITrackingCapEvent {

    @Unique
    private final Set<BaseCapability<?, ?>> dynamicfix$seenCapabilities = new HashSet<>();

    @Unique
    private void dynamicfix$remember(BaseCapability<?, ?> capability) {
        this.dynamicfix$seenCapabilities.add(capability);
    }

    @Inject(method = "registerBlock", at = @At("HEAD"))
    private void dynamicfix$onBlock(BlockCapability<?, ?> capability,
                                     IBlockCapabilityProvider<?, ?> provider,
                                     Block[] blocks, CallbackInfo ci) {
        dynamicfix$remember(capability);
    }

    @Inject(method = "registerBlockEntity", at = @At("HEAD"))
    private void dynamicfix$onBlockEntity(BlockCapability<?, ?> capability,
                                           BlockEntityType<?> type,
                                           ICapabilityProvider<?, ?, ?> provider,
                                           CallbackInfo ci) {
        dynamicfix$remember(capability);
    }

    @Inject(method = "registerItem", at = @At("HEAD"))
    private void dynamicfix$onItem(ItemCapability<?, ?> capability,
                                    ICapabilityProvider<?, ?, ?> provider,
                                    ItemLike[] items, CallbackInfo ci) {
        dynamicfix$remember(capability);
    }

    @Inject(method = "registerEntity", at = @At("HEAD"))
    private void dynamicfix$onEntity(EntityCapability<?, ?> capability,
                                      EntityType<?> type,
                                      ICapabilityProvider<?, ?, ?> provider,
                                      CallbackInfo ci) {
        dynamicfix$remember(capability);
    }

    @Override
    public Set<BaseCapability<?, ?>> dynamicfix$getTrackedCaps() {
        return this.dynamicfix$seenCapabilities;
    }
}
