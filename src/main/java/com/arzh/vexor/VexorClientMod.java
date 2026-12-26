package com.arzh.vexor;
import com.arzh.vexor.feature.ui.VexorSettingsScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
@Mod(value = VexorMod.ID, dist = Dist.CLIENT)
public final class VexorClientMod {
    public VexorClientMod(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class,
                (modContainer, parent) -> new VexorSettingsScreen(parent));
    }
}
