package dev.pixelbuild.client.mixin;

import dev.pixelbuild.client.PixelBuildClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
	@Shadow @Final private Minecraft minecraft;

	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void pixelbuild$movePreview(long window, double x, double y, CallbackInfo ci) {
		if (window == minecraft.getWindow().handle() && PixelBuildClient.onScroll(y)) ci.cancel();
	}
}
