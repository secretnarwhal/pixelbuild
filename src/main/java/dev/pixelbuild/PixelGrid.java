package dev.pixelbuild;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;

/** A pixel-art file: rows (top to bottom) of block texture names. */
public record PixelGrid(String[][] rows, int width, int height) {
	public static final int MAX_SIZE = 1024;
	private static final Path DIR = FabricLoader.getInstance().getGameDir().resolve("pixelbuild");

	/** The folder JSON files are read from. Created with an example on first use. */
	public static Path dir() throws IOException {
		if (!Files.isDirectory(DIR)) {
			Files.createDirectories(DIR);
			try (InputStream in = PixelGrid.class.getResourceAsStream("/data/pixelbuild/example.json")) {
				Files.copy(in, DIR.resolve("result.json"));
			}
		}
		return DIR;
	}

	public static List<String> list() throws IOException {
		try (Stream<Path> files = Files.list(dir())) {
			return files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".json")).sorted().toList();
		}
	}

	/** Loads a file by name. Only names returned by {@link #list()} work, so clients can't reach other folders. */
	public static PixelGrid load(String name) throws IOException {
		if (!list().contains(name)) throw new IOException("No such file in the pixelbuild folder: " + name);
		String[][] rows;
		try {
			rows = new Gson().fromJson(Files.readString(dir().resolve(name)), String[][].class);
		} catch (JsonParseException e) {
			throw new IOException(name + " is not a grid of texture names", e);
		}
		if (rows == null || rows.length == 0 || rows[0] == null || rows[0].length == 0) throw new IOException(name + " is empty");
		int width = rows[0].length;
		for (String[] row : rows) {
			if (row == null || row.length != width) throw new IOException(name + " has rows of different lengths");
		}
		if (width > MAX_SIZE || rows.length > MAX_SIZE) throw new IOException(name + " is larger than " + MAX_SIZE + "x" + MAX_SIZE);
		return new PixelGrid(rows, width, rows.length);
	}
}
