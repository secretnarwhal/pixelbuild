package dev.pixelbuild.client;

import dev.pixelbuild.PixelGrid;
import dev.pixelbuild.Placement;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

/** Pick a file on the left, position it on the right. The world stays visible behind it. */
public class PixelBuildScreen extends Screen {
	private static final int ROW = 22;
	private static final int TOP = 28;
	private int page;

	public PixelBuildScreen() {
		super(Component.translatable("screen.pixelbuild.title"));
	}

	@Override
	protected void init() {
		List<String> files;
		try {
			files = PixelGrid.list();
		} catch (IOException e) {
			files = List.of();
			Ghost.say("Can't read the pixelbuild folder: " + e.getMessage());
		}
		int perPage = Math.max(1, (height - TOP - 2 * ROW - 8) / ROW);
		int pages = Math.max(1, (files.size() + perPage - 1) / perPage);
		page = Math.min(page, pages - 1);
		for (int i = 0; i < perPage && page * perPage + i < files.size(); i++) {
			String name = files.get(page * perPage + i);
			add(8, TOP + i * ROW, 130, Component.literal(name), () -> Ghost.load(name)).active = !name.equals(Ghost.file());
		}
		int bottom = height - ROW - 6;
		if (pages > 1) add(8, bottom - ROW, 130, Component.translatable("screen.pixelbuild.page", page + 1, pages), () -> page = (page + 1) % pages);
		add(8, bottom, 130, Component.translatable("screen.pixelbuild.folder"), () -> {
			try {
				Util.getPlatform().openPath(PixelGrid.dir());
			} catch (IOException e) {
				Ghost.say(e.getMessage());
			}
		});

		int x = width - 138;
		int y = TOP;
		if (Ghost.active()) {
			Placement p = Ghost.placement();
			add(x, y, 130, Component.translatable("screen.pixelbuild.mode." + p.mode().key), Ghost::cycleMode);
			add(x, y += ROW, 130, Component.translatable("screen.pixelbuild.rotate"), Ghost::rotate);
			add(x, y += ROW, 130, Component.translatable("screen.pixelbuild.here"), Ghost::bringHere);
			Direction looking = minecraft.player.getDirection();
			y = nudge(x, y + ROW, "left", looking.getCounterClockWise(), "right", looking.getClockWise());
			y = nudge(x, y, "down", Direction.DOWN, "up", Direction.UP);
			y = nudge(x, y, "closer", looking.getOpposite(), "further", looking);
			add(x, y, 130, Component.translatable("screen.pixelbuild.place"), () -> {
				Ghost.place();
				onClose();
			});
			add(x, y += ROW, 130, Component.translatable("screen.pixelbuild.clear"), Ghost::clear);
		}
		add(x, bottom, 130, Component.translatable("screen.pixelbuild.undo"), Ghost::undo);
	}

	private int nudge(int x, int y, String a, Direction da, String b, Direction db) {
		add(x, y, 64, Component.translatable("screen.pixelbuild." + a), () -> Ghost.move(da, step()));
		add(x + 66, y, 64, Component.translatable("screen.pixelbuild." + b), () -> Ghost.move(db, step()));
		return y + ROW;
	}

	private int step() {
		return minecraft.hasShiftDown() ? 10 : 1;
	}

	private Button add(int x, int y, int w, Component label, Runnable action) {
		return addRenderableWidget(Button.builder(label, b -> {
			action.run();
			if (minecraft.screen == this) rebuildWidgets();
		}).bounds(x, y, w, 20).build());
	}

	/** Drag JSON files onto the window to add them. */
	@Override
	public void onFilesDrop(List<Path> paths) {
		for (Path path : paths) {
			String name = path.getFileName().toString();
			if (!name.endsWith(".json")) continue;
			try {
				Path target = PixelGrid.dir().resolve(name);
				if (Files.exists(target)) Ghost.say(name + " is already in the pixelbuild folder; rename it first");
				else Files.copy(path, target);
			} catch (IOException e) {
				Ghost.say("Couldn't add " + name + ": " + e.getMessage());
			}
		}
		rebuildWidgets();
	}

	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
		// No blur or dimming, so the preview can be judged while nudging it.
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
		super.render(graphics, mouseX, mouseY, delta);
		graphics.drawCenteredString(font, title, width / 2, 8, -1);
		graphics.drawCenteredString(font, Component.translatable("screen.pixelbuild.hint"), width / 2, height - 12, 0xFFCCCCCC);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
