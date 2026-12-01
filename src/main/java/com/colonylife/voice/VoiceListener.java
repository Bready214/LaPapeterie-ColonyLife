package com.colonylife.voice;

import com.colonylife.Brain;
import com.colonylife.ColonyLife;
import de.maxhenkel.voicechat.api.ForgeVoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import net.minecraft.server.level.ServerPlayer;

import java.io.ByteArrayOutputStream;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Ecoute les joueurs via Simple Voice Chat, comme un joueur en face : chaque phrase (fin = ~0,7 s de silence)
 * est decoupee puis transmise a {@link Brain#heard} qui decide quels habitants ont ete interpelles.
 */
@ForgeVoicechatPlugin
public class VoiceListener implements VoicechatPlugin {
    private static final int MAX_SAMPLES = 16000 * 15; // 15 s a 16 kHz
    private static final long END_SILENCE_MS = 700;
    private static VoicechatApi api;
    private static final Map<UUID, Utterance> UTT = new ConcurrentHashMap<>();
    private static final ScheduledExecutorService TIMER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "ColonyLife-Ecoute");
        t.setDaemon(true);
        return t;
    });

    private static final class Utterance {
        final OpusDecoder decoder;
        final ByteArrayOutputStream pcm = new ByteArrayOutputStream();
        ServerPlayer player;
        long last;
        int samples;
        double energy;

        Utterance(OpusDecoder d) { decoder = d; }
    }

    @Override
    public String getPluginId() { return ColonyLife.MODID; }

    @Override
    public void initialize(VoicechatApi a) {
        api = a;
        TIMER.scheduleAtFixedRate(VoiceListener::flushQuiet, 200, 150, TimeUnit.MILLISECONDS);
        ColonyLife.LOG.info("ColonyLife : ecoute Simple Voice Chat active");
    }

    @Override
    public void registerEvents(EventRegistration reg) {
        reg.registerEvent(MicrophonePacketEvent.class, VoiceListener::onMic);
    }

    private static void onMic(MicrophonePacketEvent e) {
        try {
            VoicechatConnection con = e.getSenderConnection();
            if (con == null || !(con.getPlayer().getPlayer() instanceof ServerPlayer p)) return;
            if (con.isInGroup()) return; // en groupe vocal prive : on ne parle pas aux habitants
            byte[] opus = e.getPacket().getOpusEncodedData();
            if (opus == null || opus.length == 0) return; // paquet de fin de phrase
            if (!Brain.wantsToListen(p)) return;
            Utterance u = UTT.computeIfAbsent(p.getUUID(), k -> new Utterance(api.createDecoder()));
            short[] s48;
            synchronized (u) {
                s48 = u.decoder.decode(opus);
                u.player = p;
                u.last = System.currentTimeMillis();
                if (s48 == null) return;
                // 48 kHz -> 16 kHz (moyenne de 3 echantillons)
                for (int i = 0; i + 2 < s48.length && u.samples < MAX_SAMPLES; i += 3) {
                    int v = (s48[i] + s48[i + 1] + s48[i + 2]) / 3;
                    u.pcm.write(v & 0xFF);
                    u.pcm.write((v >> 8) & 0xFF);
                    u.samples++;
                    u.energy += (double) v * v;
                }
                if (u.samples >= MAX_SAMPLES) finish(p.getUUID(), u);
            }
        } catch (Throwable t) {
            ColonyLife.LOG.debug("ColonyLife : paquet voix ignore", t);
        }
    }

    private static void flushQuiet() {
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, Utterance> en : UTT.entrySet()) {
            Utterance u = en.getValue();
            synchronized (u) {
                if (u.samples > 0 && now - u.last > END_SILENCE_MS) finish(en.getKey(), u);
            }
        }
    }

    /** Phrase terminee : on l'envoie au cerveau (sur le fil du serveur). */
    private static void finish(UUID id, Utterance u) {
        int n = u.samples;
        double rms = n == 0 ? 0 : Math.sqrt(u.energy / n);
        byte[] pcm = u.pcm.toByteArray();
        u.pcm.reset();
        u.samples = 0;
        u.energy = 0;
        u.decoder.resetState();
        ServerPlayer p = u.player;
        if (p == null || n < 16000 * 6 / 10 || rms < 250) return; // trop court ou que du souffle
        byte[] wav = wav(pcm);
        p.server.execute(() -> Brain.heard(p, wav));
    }

    static byte[] wav(byte[] pcm) {
        java.nio.ByteBuffer h = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        h.put("RIFF".getBytes()).putInt(36 + pcm.length).put("WAVE".getBytes()).put("fmt ".getBytes())
                .putInt(16).putShort((short) 1).putShort((short) 1).putInt(16000).putInt(32000)
                .putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(pcm.length);
        byte[] out = new byte[44 + pcm.length];
        System.arraycopy(h.array(), 0, out, 0, 44);
        System.arraycopy(pcm, 0, out, 44, pcm.length);
        return out;
    }
}
