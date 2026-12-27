package dev.pixelbuild.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.pixelbuild.Mapping;
import dev.pixelbuild.PixelBuild;
import dev.pixelbuild.PixelGrid;
import dev.pixelbuild.Placement;
import java.io.IOException;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The see-through preview of the loaded file. */
public final class Ghost {
	private static final Identifier TEXTURE = PixelBuild.id("ghost");
	private static final int ALPHA = 0xB0;

	private static String file;
	private static PixelGrid grid;
	private static Placement placement;

	private Ghost() {}

	public static boolean active() { return grid != null; }

	public static String file() { return file; }

	public static Placement placement() { return placement; }

	public static void load(String name) {
		Minecraft mc = Minecraft.getInstance();
		PixelGrid loaded;
		try {
			loaded = PixelGrid.load(name);
		} catch (IOException e) {
			say(e.getMessage());
			return;
		}
		NativeImage image = new NativeImage(loaded.width(), loaded.height(), false);
		int unknown = 0;
		for (int y = 0; y < loaded.height(); y++) {
			for (int x = 0; x < loaded.width(); x++) {
				Integer rgb = Mapping.get().color(loaded.rows()[y][x]);
				if (rgb == null) unknown++;
				image.setPixel(x, y, rgb == null ? 0 : ALPHA << 24 | rgb);
			}
		}
		DynamicTexture texture = new DynamicTexture(() -> "PixelBuild ghost", image);
		texture.upload();
		mc.getTextureManager().register(TEXTURE, texture);
		grid = loaded;
		file = name;
		if (placement == null) bringHere();
		say(name + ": " + grid.width() + "x" + grid.height() + (unknown > 0 ? ", " + unknown + " unknown pixels" : ""));
	}

	/** Puts the preview in front of (or under/above) the player, facing them. */
	public static void bringHere() {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || grid == null) return;
		Placement.Mode mode = placement == null ? Placement.Mode.WALL : placement.mode();
		Direction looking = player.getDirection();
		BlockPos feet = player.blockPosition();
		BlockPos anchor = switch (mode) {
			case WALL -> feet.relative(looking, Math.max(8, Math.max(grid.width(), grid.height()) / 2));
			case FLOOR -> feet.below(2);
			case CEILING -> feet.above(Math.max(8, Math.max(grid.width(), grid.height()) / 2));
		};
		placement = new Placement(anchor, mode, Placement.turnsFor(looking));
	}

	public static void move(Direction dir, int amount) {
		if (active()) placement = new Placement(placement.anchor().relative(dir, amount), placement.mode(), placement.turns());
	}

	public static void rotate() {
		if (active()) placement = new Placement(placement.anchor(), placement.mode(), placement.turns() + 1);
	}

	public static void cycleMode() {
		if (active()) placement = new Placement(placement.anchor(), placement.mode().next(), placement.turns());
	}

	public static void clear() {
		if (grid != null) Minecraft.getInstance().getTextureManager().release(TEXTURE);
		grid = null;
		file = null;
		placement = null;
	}

	public static void place() {
		if (!active()) return;
		if (!ClientPlayNetworking.canSend(PixelBuild.PlacePayload.TYPE)) {
			say("This server doesn't have PixelBuild installed");
			return;
		}
		ClientLevel level = Minecraft.getInstance().level;
		BoundingBox box = placement.bounds(grid);
		if (box.minY() < level.getMinY() || box.maxY() > level.getMaxY()) {
			// Keep the preview so it can be nudged back into the world.
			say("Doesn't fit: needs y " + box.minY() + " to " + box.maxY() + ", world is " + level.getMinY() + " to " + level.getMaxY());
			return;
		}
		ClientPlayNetworking.send(new PixelBuild.PlacePayload(file, placement.anchor(), placement.mode().ordinal(), placement.turns()));
		clear();
	}

	public static void undo() {
		if (ClientPlayNetworking.canSend(PixelBuild.UndoPayload.TYPE)) ClientPlayNetworking.send(new PixelBuild.UndoPayload());
	}

	static void say(String message) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null) player.displayClientMessage(Component.literal(message), false);
	}

	/** Bounding box, submitted once per tick. */
	static void outline() {
		if (!active()) return;
		BoundingBox b = placement.bounds(grid);
		Gizmos.cuboid(new AABB(b.minX(), b.minY(), b.minZ(), b.maxX() + 1, b.maxY() + 1, b.maxZ() + 1), GizmoStyle.stroke(0xFF55FFFF));
	}

	static void render(WorldRenderContext context) {
		if (!active()) return;
		Vec3 cam = context.worldState().cameraRenderState.pos;
		// One-pixel steps along the image, measured from the centre of its top-left block.
		Vec3 tl = placement.pos(grid, 0, 0, true).getCenter();
		Vec3 right = placement.pos(grid, 1, 0, true).getCenter().subtract(tl);
		Vec3 down = placement.pos(grid, 0, 1, true).getCenter().subtract(tl);
		// Sit on the face the viewer sees, a hair outside it so terrain doesn't flicker through.
		Vec3 out = tl.subtract(placement.pos(grid, 0, 0, false).getCenter()).scale(0.505);
		Vec3 origin = tl.add(out).subtract(right.scale(0.5)).subtract(down.scale(0.5)).subtract(cam);
		Vec3 u = right.scale(grid.width());
		Vec3 v = down.scale(grid.height());

		PoseStack.Pose pose = context.matrices().last();
		VertexConsumer buffer = context.consumers().getBuffer(RenderTypes.entityTranslucent(TEXTURE));
		vertex(buffer, pose, origin, 0, 0);
		vertex(buffer, pose, origin.add(v), 0, 1);
		vertex(buffer, pose, origin.add(v).add(u), 1, 1);
		vertex(buffer, pose, origin.add(u), 1, 0);
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 p, float u, float v) {
		buffer.addVertex(pose, (float) p.x, (float) p.y, (float) p.z).setColor(-1).setUv(u, v)
			.setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
	}
}
