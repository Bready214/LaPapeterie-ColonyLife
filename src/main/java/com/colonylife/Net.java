package com.colonylife;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.function.Supplier;

/** Un seul paquet generique (CompoundTag, champ "a" = action) dans chaque sens. */
public final class Net {
    private static final String VERSION = "1";
    public static final SimpleChannel CH = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(ColonyLife.MODID, "main"), () -> VERSION,
            v -> true, v -> true); // tolerant : le mod reste optionnel cote client

    public record Msg(CompoundTag tag) {
        static void enc(Msg m, FriendlyByteBuf b) { b.writeNbt(m.tag); }
        static Msg dec(FriendlyByteBuf b) { return new Msg(b.readNbt()); }
    }

    public record ToServer(CompoundTag tag) {
        static void enc(ToServer m, FriendlyByteBuf b) { b.writeNbt(m.tag); }
        static ToServer dec(FriendlyByteBuf b) { return new ToServer(b.readNbt()); }
    }

    public static void init() {
        CH.registerMessage(0, ToServer.class, ToServer::enc, ToServer::dec, Net::handleToServer, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CH.registerMessage(1, Msg.class, Msg::enc, Msg::dec, Net::handleToClient, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    private static void handleToServer(ToServer m, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer p = ctx.get().getSender();
        ctx.get().enqueueWork(() -> { if (p != null) Brain.onPacket(p, m.tag); });
        ctx.get().setPacketHandled(true);
    }

    private static void handleToClient(Msg m, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.colonylife.client.ClientNet.onPacket(m.tag)));
        ctx.get().setPacketHandled(true);
    }

    public static void toPlayer(ServerPlayer p, CompoundTag t) {
        CH.send(PacketDistributor.PLAYER.with(() -> p), new Msg(t));
    }

    public static void toServer(CompoundTag t) { CH.sendToServer(new ToServer(t)); }

    /** Joueurs dont le client a dit "bonjour" (ColonyLife installe). */
    public static final java.util.Set<java.util.UUID> MODDED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public static boolean hasMod(ServerPlayer p) {
        return MODDED.contains(p.getUUID()) || CH.isRemotePresent(p.connection.connection);
    }

    private Net() {}
}
