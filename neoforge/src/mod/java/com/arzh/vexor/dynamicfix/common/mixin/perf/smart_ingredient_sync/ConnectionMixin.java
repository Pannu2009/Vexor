package com.arzh.vexor.dynamicfix.common.mixin.perf.smart_ingredient_sync;

import com.arzh.vexor.dynamicfix.neoforge.packet.SmartIngredientSyncPayload;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Flag recipe-sync packets headed to clients that negotiated the smart
 * ingredient channel, so serialisation can use the compact form for them.
 */
@Mixin(Connection.class)
public class ConnectionMixin {
    @WrapMethod(method = "doSendPacket")
    private void dynamicfix$markSmartSyncClient(Packet<?> packet, PacketSendListener listener,
                                                boolean flush, Operation<Void> original) {
        boolean smartSync = packet instanceof ClientboundUpdateRecipesPacket
                && NetworkRegistry.hasChannel((Connection) (Object) this,
                        ConnectionProtocol.PLAY, SmartIngredientSyncPayload.TYPE.id());
        if (!smartSync) {
            original.call(packet, listener, flush);
            return;
        }
        SmartIngredientSyncPayload.CLIENT_HAS_SMART_INGREDIENT_SYNC.set(true);
        try {
            original.call(packet, listener, flush);
        } finally {
            SmartIngredientSyncPayload.CLIENT_HAS_SMART_INGREDIENT_SYNC.set(false);
        }
    }
}
