package fi.dy.masa.litematica.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.Minecraft;
import fi.dy.masa.litematica.render.ContainerGhostItemRenderer;

@Mixin(net.minecraft.client.entity.EntityPlayerSP.class)
public abstract class MixinEntityPlayerSP
{
    // Before the close packet is sent
    @Inject(method = "closeScreen", at = @At("HEAD"))
    private void putCursorStackAway(CallbackInfo ci)
    {
        ContainerGhostItemRenderer.onContainerClosing(Minecraft.getMinecraft());
    }
}
