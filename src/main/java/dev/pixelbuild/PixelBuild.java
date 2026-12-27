package dev.pixelbuild;

import java.io.IOException;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

public class PixelBuild implements ModInitializer {
	public static final String ID = "pixelbuild";

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(ID, path);
	}

	public record PlacePayload(String file, BlockPos anchor, int mode, int turns) implements CustomPacketPayload {
		public static final Type<PlacePayload> TYPE = new Type<>(id("place"));
		public static final StreamCodec<RegistryFriendlyByteBuf, PlacePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, PlacePayload::file,
			BlockPos.STREAM_CODEC, PlacePayload::anchor,
			ByteBufCodecs.VAR_INT, PlacePayload::mode,
			ByteBufCodecs.VAR_INT, PlacePayload::turns,
			PlacePayload::new);

		@Override
		public Type<PlacePayload> type() { return TYPE; }
	}

	public record UndoPayload() implements CustomPacketPayload {
		public static final Type<UndoPayload> TYPE = new Type<>(id("undo"));
		public static final StreamCodec<RegistryFriendlyByteBuf, UndoPayload> CODEC = StreamCodec.unit(new UndoPayload());

		@Override
		public Type<UndoPayload> type() { return TYPE; }
	}

	@Override
	public void onInitialize() {
		PayloadTypeRegistry.playC2S().register(PlacePayload.TYPE, PlacePayload.CODEC);
		PayloadTypeRegistry.playC2S().register(UndoPayload.TYPE, UndoPayload.CODEC);

		ServerPlayNetworking.registerGlobalReceiver(PlacePayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!allowed(player)) return;
			Placement.Mode[] modes = Placement.Mode.values();
			if (payload.mode < 0 || payload.mode >= modes.length) return;
			Component result;
			try {
				result = Builder.place(player, PixelGrid.load(payload.file), new Placement(payload.anchor, modes[payload.mode], payload.turns));
			} catch (IOException e) {
				result = Component.literal(e.getMessage());
			}
			player.displayClientMessage(result, false);
		});
		ServerPlayNetworking.registerGlobalReceiver(UndoPayload.TYPE, (payload, context) -> {
			if (allowed(context.player())) context.player().displayClientMessage(Builder.undo(context.player()), false);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> Builder.clearUndo());
	}

	/** Your own singleplayer world, or operators on a server. */
	private static boolean allowed(ServerPlayer player) {
		if (player.level().getServer().isSingleplayerOwner(player.nameAndId())
			|| player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) return true;
		player.displayClientMessage(Component.literal("You need to be an operator to use PixelBuild here"), false);
		return false;
	}
}
