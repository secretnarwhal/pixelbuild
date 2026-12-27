package dev.pixelbuild.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pixelbuild.PixelBuild;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import org.lwjgl.glfw.GLFW;

public class PixelBuildClient implements ClientModInitializer {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(PixelBuild.id("main"));
	public static final KeyMapping MENU = key("menu", GLFW.GLFW_KEY_B);
	public static final KeyMapping PLACE = key("place", GLFW.GLFW_KEY_ENTER);
	public static final KeyMapping ROTATE = key("rotate", GLFW.GLFW_KEY_R);
	public static final KeyMapping MODE = key("mode", GLFW.GLFW_KEY_V);
	/** Hold and scroll to move the preview. */
	public static final KeyMapping MOVE = key("move", GLFW.GLFW_KEY_LEFT_ALT);

	private static KeyMapping key(String name, int code) {
		return KeyBindingHelper.registerKeyBinding(new KeyMapping("key.pixelbuild." + name, InputConstants.Type.KEYSYM, code, CATEGORY));
	}

	@Override
	public void onInitializeClient() {
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.player == null) return;
			while (MENU.consumeClick()) mc.setScreen(new PixelBuildScreen());
			while (PLACE.consumeClick()) Ghost.place();
			while (ROTATE.consumeClick()) Ghost.rotate();
			while (MODE.consumeClick()) Ghost.cycleMode();
			Ghost.outline();
		});
		WorldRenderEvents.BEFORE_TRANSLUCENT.register(Ghost::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(Ghost::clear));
	}

	/** Moves the preview away from (or towards) the player. Returns false if the scroll isn't ours. */
	public static boolean onScroll(double amount) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen != null || mc.player == null || amount == 0 || !Ghost.active() || !MOVE.isDown()) return false;
		Direction looking = Direction.orderedByNearest(mc.player)[0];
		Ghost.move(looking, (int) Math.signum(amount) * (mc.player.isShiftKeyDown() ? 10 : 1));
		return true;
	}
}
