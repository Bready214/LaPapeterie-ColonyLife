package com.colonylife.client;

import com.colonylife.ColonyLife;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.fml.loading.FMLPaths;

import javax.sound.sampled.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Voix des PNJ, gratuites et hors ligne :
 *  1) Piper (voix neuronales naturelles) si le dossier .minecraft/colonylife/ contient piper/piper.exe et voices/fr_FR-mls-medium.onnx ;
 *  2) sinon les voix Windows (plus robotiques).
 */
public final class Tts {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ColonyLife-TTS");
        t.setDaemon(true);
        return t;
    });
    private static Process win;
    private static BufferedWriter winIn;
    private static BufferedReader winOut;
    private static final java.util.Map<String, Object[]> PIPERS = new java.util.HashMap<>(); // modele -> {Process, writer, reader}
    private static boolean winFailed, piperFailed;
    private static Path dir;
    private static int counter;

    public static void say(int entityId, String text, String voice, String pitch, String rate, String model, int speaker, float length) {
        String clean = text.replaceAll("\\*[^*]*\\*", "").trim();
        if (clean.isEmpty()) return;
        WORKER.submit(() -> {
            try {
                if (dir == null) dir = Files.createTempDirectory("colonylife");
                Path f = dir.resolve("v" + (counter++ % 8) + ".wav");
                Files.deleteIfExists(f);
                if (piperSay(clean, model, speaker, length, f) || winSay(clean, voice, pitch, rate, f)) play(f, entityId);
                else report("aucune voix disponible (Piper et Windows ont echoue)");
            } catch (Exception e) {
                ColonyLife.LOG.warn("ColonyLife : voix indisponible", e);
                report(e.toString());
            }
        });
    }

    private static final java.util.Set<String> REPORTED = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    public static volatile String lastEngine = "aucune";

    /** Affiche (une seule fois par message) la raison d'un probleme de voix dans le chat du joueur. */
    static void report(String why) {
        ColonyLife.LOG.warn("ColonyLife voix : {}", why);
        if (!REPORTED.add(why)) return;
        Minecraft.getInstance().execute(() -> {
            if (Minecraft.getInstance().player != null)
                Minecraft.getInstance().player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§c[ColonyLife] Voix : " + why));
        });
    }

    /** Test des voix (commande client /colonylifevoix). */
    public static void test() {
        REPORTED.clear();
        piperFailed = false;
        winFailed = false;
        Path base = FMLPaths.GAMEDIR.get().resolve("colonylife");
        report("dossier recherche = " + base + " | piper.exe " + (Files.exists(base.resolve("piper/piper.exe")) ? "trouve" : "INTROUVABLE"));
        say(-1, "Bonjour ! Ceci est un test de ma voix.", "Microsoft Hortense", "+0%", "+0%", "fr_FR-siwis-medium", -1, 1.0f);
        say(-1, "Et moi, je suis une voix d'homme.", "Microsoft Paul", "+0%", "+0%", "fr_FR-tom-medium", -1, 1.0f);
        WORKER.submit(() -> report("moteur utilise : " + lastEngine));
    }

    // ------------------------------------------------------------ Piper

    private static boolean piperSay(String text, String modelName, int speaker, float length, Path out) {
        if (piperFailed || modelName.isEmpty()) return false;
        try {
            Object[] pr = PIPERS.get(modelName);
            if (pr == null || !((Process) pr[0]).isAlive()) {
                Path base = FMLPaths.GAMEDIR.get().resolve("colonylife");
                Path exe = base.resolve("piper").resolve("piper.exe");
                Path model = base.resolve("voices").resolve(modelName + ".onnx");
                if (!Files.exists(exe)) {
                    report("Piper introuvable dans " + base + " (voix Windows utilisees)");
                    piperFailed = true;
                    return false;
                }
                if (!Files.exists(model)) { report("voix manquante : " + model.getFileName()); return false; }
                Process p = new ProcessBuilder(exe.toString(), "-m", model.toString(), "--json-input", "-q",
                        "--noise_scale", "0.4", "--noise_w", "0.5")
                        .directory(exe.getParent().toFile())
                        .redirectError(ProcessBuilder.Redirect.DISCARD).start();
                pr = new Object[]{p, new BufferedWriter(new OutputStreamWriter(p.getOutputStream(), StandardCharsets.UTF_8)),
                        new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))};
                PIPERS.put(modelName, pr);
            }
            JsonObject j = new JsonObject();
            j.addProperty("text", text);
            if (speaker >= 0) j.addProperty("speaker_id", speaker);
            j.addProperty("length_scale", length);
            j.addProperty("output_file", out.toAbsolutePath().toString());
            BufferedWriter w = (BufferedWriter) pr[1];
            w.write(j.toString());
            w.newLine();
            w.flush();
            String res = ((BufferedReader) pr[2]).readLine();
            boolean ok = res != null && Files.exists(out) && Files.size(out) > 44;
            if (ok) lastEngine = "Piper";
            else report("Piper n'a rien produit (" + res + ")");
            return ok;
        } catch (Exception e) {
            report("Piper en echec : " + e.getMessage());
            piperFailed = true;
            return false;
        }
    }

    // ------------------------------------------------------------ Windows (secours)

    private static boolean winSay(String text, String voice, String pitch, String rate, Path out) throws IOException {
        if (winFailed || !System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) return false;
        try {
            if (win == null || !win.isAlive()) {
                Path script = dir.resolve("tts.ps1");
                try (InputStream s = Tts.class.getResourceAsStream("/assets/colonylife/tts.ps1")) {
                    Files.copy(s, script, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
                win = new ProcessBuilder("powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", script.toString())
                        .redirectErrorStream(true).start();
                winIn = new BufferedWriter(new OutputStreamWriter(win.getOutputStream(), StandardCharsets.UTF_8));
                winOut = new BufferedReader(new InputStreamReader(win.getInputStream(), StandardCharsets.UTF_8));
                String ready = winOut.readLine();
                if (ready == null || !ready.startsWith("READY")) throw new IOException("TTS : " + ready);
            }
            String b64 = Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
            winIn.write(voice + "\t" + pitch + "\t" + rate + "\t" + out.toAbsolutePath() + "\t" + b64 + "\n");
            winIn.flush();
            String res = winOut.readLine();
            boolean ok = res != null && res.startsWith("OK");
            if (ok) lastEngine = "Windows";
            else report("voix Windows en echec : " + res);
            return ok;
        } catch (IOException e) {
            report("voix Windows indisponibles : " + e.getMessage());
            winFailed = true;
            throw e;
        }
    }

    // ------------------------------------------------------------ lecture

    /** Joue le WAV avec un volume selon la distance au PNJ (bloque le fil : les phrases s'enchainent). */
    private static void play(Path f, int entityId) throws Exception {
        try (AudioInputStream ais = AudioSystem.getAudioInputStream(new BufferedInputStream(Files.newInputStream(f)))) {
            Clip clip = AudioSystem.getClip();
            clip.open(ais);
            float vol = volumeFor(entityId);
            if (vol <= 0.01f) { clip.close(); return; }
            if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                FloatControl g = (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN);
                g.setValue(Math.max(g.getMinimum(), Math.min(g.getMaximum(), (float) (20 * Math.log10(vol)))));
            }
            clip.start();
            Thread.sleep(clip.getMicrosecondLength() / 1000 + 100);
            clip.close();
        }
    }

    private static float volumeFor(int entityId) {
        Minecraft mc = Minecraft.getInstance();
        float master = mc.options.getSoundSourceVolume(net.minecraft.sounds.SoundSource.NEUTRAL)
                * mc.options.getSoundSourceVolume(net.minecraft.sounds.SoundSource.MASTER);
        if (entityId < 0 || mc.level == null || mc.player == null) return master; // telephone : dans l'oreille
        Entity e = mc.level.getEntity(entityId);
        if (e == null) return master * 0.5f;
        double d = e.distanceTo(mc.player);
        return (float) (master * Math.max(0, Math.min(1, 1.15 - d / 16.0)));
    }

    private Tts() {}
}
