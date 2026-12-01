package com.colonylife.client;

import com.colonylife.ColonyLife;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Cote client : bonjour au serveur, commande de test des voix, voix MineColonies coupees.
 *  (On parle aux habitants avec Simple Voice Chat : l'ecoute se fait cote serveur.) */
public final class ClientSetup {

    @Mod.EventBusSubscriber(modid = ColonyLife.MODID, value = Dist.CLIENT)
    public static final class ForgeBus {
        private static boolean voicesMuted;

        /** Signale au serveur que ce client a ColonyLife (pour recevoir la voix des PNJ). */
        @SubscribeEvent
        public static void login(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingIn e) {
            net.minecraft.nbt.CompoundTag t = new net.minecraft.nbt.CompoundTag();
            t.putString("a", "hello");
            com.colonylife.Net.toServer(t);
        }

        /** /colonylifevoix : teste les voix des PNJ sur ce PC. */
        @SubscribeEvent
        public static void clientCommands(net.minecraftforge.client.event.RegisterClientCommandsEvent e) {
            e.getDispatcher().register(net.minecraft.commands.Commands.literal("colonylifevoix").executes(c -> {
                Tts.test();
                return 1;
            }));
        }

        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent e) {
            if (e.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            if (!voicesMuted && mc.player != null) {
                voicesMuted = true;
                try { // coupe les voix "bla-bla" anglaises de MineColonies : seule l'IA parle
                    var v = com.minecolonies.api.IMinecoloniesAPI.getInstance().getConfig().getClient().citizenVoices;
                    if (v.get()) { v.set(false); v.save(); }
                } catch (Throwable t) { ColonyLife.LOG.warn("ColonyLife : impossible de couper les voix MineColonies", t); }
            }
        }
    }

    private ClientSetup() {}
}
