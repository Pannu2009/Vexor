package com.arzh.vexor.dynamicfix.neoforge.packet;

import com.arzh.vexor.dynamicfix.duck.suspend_integrated_server_during_load.IDeferrableIntegratedServer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Empty signal from client to integrated server: loading has finished. */
public enum ClientLoadFinishedPayload implements CustomPacketPayload {
    INSTANCE;

    public static final CustomPacketPayload.Type<ClientLoadFinishedPayload> TYPE =
            new CustomPacketPayload.Type<>(IDeferrableIntegratedServer.CLIENT_LOAD_SENTINEL);

    public static final StreamCodec<RegistryFriendlyByteBuf, ClientLoadFinishedPayload> STREAM_CODEC =
            StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
