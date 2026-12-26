package com.arzh.vexor;
import com.arzh.vexor.diagnostics.MixinDiagnosticsLog;
import com.arzh.vexor.feature.ui.VexorClientCommands;
import com.arzh.vexor.feature.ui.VexorSettingsScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
@Mod(value = VexorMod.ID, dist = Dist.CLIENT)
public final class VexorClientMod {
    public VexorClientMod(IEventBus bus, ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class,
                (modContainer, parent) -> new VexorSettingsScreen(parent));
        NeoForge.EVENT_BUS.addListener(VexorClientCommands::register);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientTickEvent.Post e) -> {
            try {
                var mc = net.minecraft.client.Minecraft.getInstance();
                if (mc.player != null) com.arzh.vexor.feature.renderer.VexorRenderer.onFrame(
                        mc.player.getX(), mc.player.getY(), mc.player.getZ());
                else com.arzh.vexor.feature.renderer.VexorRenderer.clear();
            } catch (RuntimeException | LinkageError ignored) { }
        });
        bus.addListener((FMLClientSetupEvent e) ->
                MixinDiagnosticsLog.logSummary("at client setup"));
    }
}
