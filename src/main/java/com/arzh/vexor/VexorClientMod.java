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
        // Render-frame timing + budgeted re-issue: real frame intervals
        // only. The 20Hz client tick below is lifecycle-only and must
        // never feed the frame budget (rc5 bug: tick interval ~50ms
        // pinned the budget at its floor).
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RenderFrameEvent.Pre e) -> {
            try {
                var mc = net.minecraft.client.Minecraft.getInstance();
                if (mc.level != null && mc.player != null) {
                    var cam = mc.gameRenderer.getMainCamera().getPosition();
                    com.arzh.vexor.feature.renderer.VexorRenderer.onRenderFrame(cam.x, cam.y, cam.z);
                }
            } catch (RuntimeException | LinkageError ignored) { }
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientTickEvent.Post e) -> {
            try {
                var mc = net.minecraft.client.Minecraft.getInstance();
                com.arzh.vexor.feature.renderer.VexorRenderer.onClientTick(mc.level != null);
            } catch (RuntimeException | LinkageError ignored) { }
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Unload e) -> {
            try {
                if (e.getLevel().isClientSide())
                    com.arzh.vexor.feature.renderer.VexorRenderer.onLevelUnload();
            } catch (RuntimeException | LinkageError ignored) { }
        });
        bus.addListener((FMLClientSetupEvent e) ->
                MixinDiagnosticsLog.logSummary("at client setup"));
    }
}
