package fi.dy.masa.litematica.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.materials.MaterialListHudRenderer;
import fi.dy.masa.litematica.render.ContainerGhostItemRenderer;

@Mixin(net.minecraft.client.gui.inventory.GuiContainer.class)
public abstract class MixinGuiContainer extends net.minecraft.client.gui.GuiScreen
{
    @Inject(method = "drawScreen", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/gui/inventory/GuiContainer;drawGuiContainerBackgroundLayer(FII)V"))
    private void hilightSlots(int mouseX, int mouseY, float partialTicks, CallbackInfo ci)
    {
        if (Configs.InfoOverlays.MATERIAL_LIST_SLOT_HIGHLIGHT.getBooleanValue())
        {
            MaterialListHudRenderer.renderSlotHighlights((net.minecraft.client.gui.inventory.GuiContainer) (Object) this);
        }

        ContainerGhostItemRenderer.renderFinderHighlights((net.minecraft.client.gui.inventory.GuiContainer) (Object) this);
        ContainerGhostItemRenderer.render((net.minecraft.client.gui.inventory.GuiContainer) (Object) this, mouseX, mouseY);
        ContainerGhostItemRenderer.renderCollectButton((net.minecraft.client.gui.inventory.GuiContainer) (Object) this);
    }

    @Inject(method = "drawScreen", at = @At("RETURN"))
    private void ghostItemTooltip(int mouseX, int mouseY, float partialTicks, CallbackInfo ci)
    {
        ContainerGhostItemRenderer.renderTooltip((net.minecraft.client.gui.inventory.GuiContainer) (Object) this, mouseX, mouseY);
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void toggleGhostItems(int mouseX, int mouseY, int mouseButton, CallbackInfo ci)
    {
        if (ContainerGhostItemRenderer.isBusy() ||
            (mouseButton == 0 && ContainerGhostItemRenderer.onMouseClicked((net.minecraft.client.gui.inventory.GuiContainer) (Object) this, mouseX, mouseY)))
        {
            ci.cancel();
        }
    }

    // The buttons are outside of the container, where releasing the mouse drops the stack on the cursor
    @Inject(method = "mouseReleased", at = @At("HEAD"), cancellable = true)
    private void keepCursorStack(int mouseX, int mouseY, int state, CallbackInfo ci)
    {
        if (ContainerGhostItemRenderer.isBusy())
        {
            ci.cancel();
        }
    }
}
