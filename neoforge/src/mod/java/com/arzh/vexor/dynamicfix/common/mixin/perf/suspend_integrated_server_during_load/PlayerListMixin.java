package com.arzh.vexor.dynamicfix.common.mixin.perf.suspend_integrated_server_during_load;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.neoforge.packet.ClientLoadFinishedPayload;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tell the integrated server, over the in-memory connection, that loading finished. */
@Mixin(PlayerList.class)
@ClientOnlyMixin
public class PlayerListMixin {
    @Inject(method = "placeNewPlayer", at = @At("RETURN"))
    private void dynamicfix$signalLoadFinished(Connection connection, ServerPlayer player,
                                               CommonListenerCookie cookie, CallbackInfo callback) {
        if (connection.isMemoryConnection()) {
            player.connection.send(ClientLoadFinishedPayload.INSTANCE);
        }
    }
}
