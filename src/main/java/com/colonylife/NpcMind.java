package com.colonylife;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.*;

/** Ce qu'un citoyen sait de lui-meme et des autres : personnalite, souvenirs, affinites, mariage. */
public class NpcMind {
    public String persona = "";
    public long seed;
    public final LinkedList<String> memories = new LinkedList<>();
    /** Historique recent de la conversation (role|texte), court. */
    public final LinkedList<String> recent = new LinkedList<>();
    public final Map<UUID, Integer> affinity = new HashMap<>();
    public final Map<UUID, String> knownNames = new HashMap<>();
    /** Affinite avec les autres citoyens (id citoyen -> valeur). */
    public final Map<Integer, Integer> npcAffinity = new HashMap<>();
    /** Joueur epoux/epouse (null si aucun). */
    public UUID spouse;
    public final Map<UUID, Long> lastGreet = new HashMap<>();
    /** Numero MinePhone du citoyen (null s'il n'en a pas encore donne). */
    public String phone;
    /** Numeros des joueurs que ce citoyen connait. */
    public final Map<UUID, String> playerNumbers = new HashMap<>();
    /** Raison d'un appel que le PNJ est en train de passer (non sauvegarde). */
    public transient String pendingCallReason;

    public int affinity(UUID id) { return affinity.getOrDefault(id, 0); }

    public void addAffinity(UUID id, int delta) {
        affinity.put(id, Math.max(-100, Math.min(100, affinity(id) + delta)));
    }

    public void remember(String s, int max) {
        if (s == null || s.isBlank() || s.equalsIgnoreCase("null")) return;
        memories.add(s.trim());
        while (memories.size() > max) memories.removeFirst();
    }

    public void pushRecent(String role, String text) {
        recent.add(role + "|" + text);
        while (recent.size() > 14) recent.removeFirst();
    }

    public static String relationLabel(int a, boolean married) {
        if (married) return "Marie(e)";
        if (a <= -60) return "Ennemi";
        if (a <= -20) return "Hostile";
        if (a < 15) return "Inconnu";
        if (a < 40) return "Connaissance";
        if (a < 65) return "Ami";
        if (a < 85) return "Proche";
        return "Amoureux";
    }

    public static String relationPrompt(int a, boolean married) {
        if (married) return "c'est ton epoux/epouse, tu l'aimes profondement";
        if (a <= -60) return "ennemi, tu le detestes";
        if (a <= -20) return "tu ne l'aimes pas";
        if (a < 15) return "inconnu ou simple connaissance";
        if (a < 40) return "connaissance sympathique";
        if (a < 65) return "ami";
        if (a < 85) return "tres proche ami, tu as peut-etre un faible pour lui/elle";
        return "tu es amoureux/amoureuse de cette personne";
    }

    /** Voix du pack Piper MLS classees par hauteur mesuree (femmes / hommes). */
    private static final int[] MLS_F = {4, 9, 11, 14, 17, 18, 19, 25, 29, 34, 39, 41, 47, 48, 50, 51, 53, 54, 55, 57, 62, 68, 70, 76, 83, 85, 88, 95, 96, 101};
    private static final int[] MLS_M = {0, 5, 6, 10, 13, 15, 16, 20, 21, 22, 23, 27, 28, 32, 33, 35, 36, 38, 40, 42, 45, 46, 52, 58, 60,
            63, 64, 65, 66, 67, 71, 72, 73, 74, 77, 78, 79, 80, 81, 82, 84, 86, 87, 89, 90, 91, 93, 97, 98, 100, 103, 104, 105, 107, 108, 113, 116, 118, 122, 123};

    /** {voix Windows, hauteur, vitesse, locuteur Piper, vitesse Piper}, stables pour ce citoyen. */
    public String[] voice(boolean female, boolean child) {
        Random r = new Random(seed ^ 0x5DEECE66DL);
        String v = female ? (r.nextBoolean() ? "Microsoft Julie" : "Microsoft Hortense") : "Microsoft Paul";
        int pitch = child ? 30 + r.nextInt(15) : -15 + r.nextInt(26);
        int rate = -8 + r.nextInt(20);
        // Voix studio (propres) : siwis / jessica (femmes), tom / pierre (hommes). Le debit varie selon le PNJ.
        String model;
        int spk;
        boolean alt = r.nextBoolean();
        if (female || child) { model = alt ? "fr_FR-siwis-medium" : "fr_FR-upmc-medium"; spk = alt ? -1 : 0; }
        else { model = alt ? "fr_FR-tom-medium" : "fr_FR-upmc-medium"; spk = alt ? -1 : 1; }
        float len = child ? 0.85f : 0.92f + r.nextFloat() * 0.16f;
        return new String[]{v, (pitch >= 0 ? "+" : "") + pitch + "%", (rate >= 0 ? "+" : "") + rate + "%",
                model, String.valueOf(spk), String.format(Locale.ROOT, "%.2f", len)};
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("persona", persona);
        t.putLong("seed", seed);
        ListTag mem = new ListTag();
        memories.forEach(m -> mem.add(StringTag.valueOf(m)));
        t.put("mem", mem);
        ListTag rec = new ListTag();
        recent.forEach(m -> rec.add(StringTag.valueOf(m)));
        t.put("rec", rec);
        CompoundTag aff = new CompoundTag();
        affinity.forEach((k, v) -> aff.putInt(k.toString(), v));
        t.put("aff", aff);
        CompoundTag names = new CompoundTag();
        knownNames.forEach((k, v) -> names.putString(k.toString(), v));
        t.put("names", names);
        CompoundTag na = new CompoundTag();
        npcAffinity.forEach((k, v) -> na.putInt(String.valueOf(k), v));
        t.put("npc", na);
        if (spouse != null) t.putUUID("spouse", spouse);
        if (phone != null) t.putString("phone", phone);
        CompoundTag pn = new CompoundTag();
        playerNumbers.forEach((k, v) -> pn.putString(k.toString(), v));
        t.put("pnums", pn);
        return t;
    }

    public static NpcMind load(CompoundTag t) {
        NpcMind m = new NpcMind();
        m.persona = t.getString("persona");
        m.seed = t.getLong("seed");
        t.getList("mem", Tag.TAG_STRING).forEach(e -> m.memories.add(e.getAsString()));
        t.getList("rec", Tag.TAG_STRING).forEach(e -> m.recent.add(e.getAsString()));
        CompoundTag aff = t.getCompound("aff");
        for (String k : aff.getAllKeys()) m.affinity.put(UUID.fromString(k), aff.getInt(k));
        CompoundTag names = t.getCompound("names");
        for (String k : names.getAllKeys()) m.knownNames.put(UUID.fromString(k), names.getString(k));
        CompoundTag na = t.getCompound("npc");
        for (String k : na.getAllKeys()) m.npcAffinity.put(Integer.parseInt(k), na.getInt(k));
        if (t.hasUUID("spouse")) m.spouse = t.getUUID("spouse");
        if (t.contains("phone")) m.phone = t.getString("phone");
        CompoundTag pn = t.getCompound("pnums");
        for (String k : pn.getAllKeys()) m.playerNumbers.put(UUID.fromString(k), pn.getString(k));
        return m;
    }
}
