package com.colonylife;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minephone.api.VirtualLines;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;

/** Les habitants sur MineGram : profils (suggestions), publications, j'aime, commentaires, abonnements. */
final class Gram {
    private static final Random RNG = new Random();
    private static final Set<String> PROFILED = new HashSet<>();

    private static final Map<String, String> ITEM = Map.ofEntries(
            Map.entry("batisseur", "minecraft:bricks"), Map.entry("livreur", "minecraft:chest"), Map.entry("mineur", "minecraft:iron_pickaxe"),
            Map.entry("bucheron", "minecraft:iron_axe"), Map.entry("fermier", "minecraft:wheat"), Map.entry("pecheur", "minecraft:cod"),
            Map.entry("boulanger", "minecraft:bread"), Map.entry("cuisinier", "minecraft:cooked_beef"), Map.entry("garde", "minecraft:iron_sword"),
            Map.entry("chevalier", "minecraft:shield"), Map.entry("archer", "minecraft:bow"), Map.entry("fondeur", "minecraft:iron_ingot"),
            Map.entry("forgeron", "minecraft:anvil"), Map.entry("tailleur de pierre", "minecraft:stone_bricks"), Map.entry("soigneur", "minecraft:golden_apple"),
            Map.entry("enseignant", "minecraft:book"), Map.entry("eleve", "minecraft:writable_book"), Map.entry("etudiant", "minecraft:writable_book"),
            Map.entry("chercheur", "minecraft:enchanted_book"), Map.entry("berger", "minecraft:white_wool"), Map.entry("vacher", "minecraft:milk_bucket"),
            Map.entry("eleveur de poules", "minecraft:egg"), Map.entry("porcher", "minecraft:porkchop"), Map.entry("apiculteur", "minecraft:honey_bottle"),
            Map.entry("fleuriste", "minecraft:poppy"), Map.entry("menuisier", "minecraft:oak_planks"), Map.entry("souffleur de verre", "minecraft:glass"),
            Map.entry("teinturier", "minecraft:red_dye"), Map.entry("fabricant d'arcs", "minecraft:arrow"), Map.entry("mecanicien", "minecraft:redstone"),
            Map.entry("planteur", "minecraft:sugar_cane"), Map.entry("enchanteur", "minecraft:enchanting_table"), Map.entry("fossoyeur", "minecraft:iron_shovel"),
            Map.entry("carrier", "minecraft:cobblestone"), Map.entry("alchimiste", "minecraft:brewing_stand"), Map.entry("druide", "minecraft:oak_sapling"));
    private static final String[] MISC = {"minecraft:sunflower", "minecraft:cake", "minecraft:cookie", "minecraft:apple", "minecraft:lantern",
            "minecraft:campfire", "minecraft:oak_sapling", "minecraft:cornflower", "minecraft:pumpkin_pie", "minecraft:filled_map"};

    /** Appele regulierement (fil serveur). */
    static void tick(MinecraftServer s) {
        if (s.getPlayerList().getPlayerCount() == 0) return;
        LifeData ld = LifeData.get(s);
        List<ICitizenData> adults = new ArrayList<>();
        for (IColony c : IColonyManager.getInstance().getAllColonies())
            for (ICitizenData d : c.getCitizenManager().getCitizens()) if (!d.isChild()) adults.add(d);
        if (adults.isEmpty()) return;

        // 1) chaque adulte a un compte (numero) et un profil visible dans les suggestions
        int created = 0;
        for (ICitizenData d : adults) {
            NpcMind m = ld.mind(d);
            if ((m.phone == null || m.phone.isEmpty()) && created++ < 20) m.phone = VirtualLines.create(s, d.getName());
            if (m.phone == null || m.phone.isEmpty()) continue;
            PhoneLink.card(s, d, m);
            String key = m.phone + "|" + Brain.jobName(d);
            if (PROFILED.add(key))
                VirtualLines.gramProfile(s, m.phone, d.getName(), cap(Brain.jobName(d)) + " a " + d.getColony().getName() + (d.getPartner() != null ? " • en couple" : ""));
        }
        ld.setDirty();

        // numeros des joueurs en ligne
        Map<String, ServerPlayer> players = new HashMap<>();
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            String n = VirtualLines.numberOf(p);
            if (!n.isEmpty()) players.put(n, p);
        }

        // 2) abonnements : ceux qu'on apprecie (joueurs, chefs, amis PNJ)
        for (int i = 0; i < 4; i++) {
            ICitizenData d = adults.get(RNG.nextInt(adults.size()));
            NpcMind m = ld.mind(d);
            if (m.phone == null) continue;
            for (Map.Entry<String, ServerPlayer> e : players.entrySet()) {
                ServerPlayer p = e.getValue();
                if (m.affinity(p.getUUID()) >= 30 || p.getUUID().equals(m.spouse) || Ranks.isChief(p.getUUID(), d))
                    VirtualLines.gramFollow(s, m.phone, d.getName(), e.getKey());
            }
            for (ICitizenData o : adults) {
                NpcMind om = ld.mind(o);
                if (o != d && om.phone != null && m.npcAffinity.getOrDefault(o.getId(), 0) >= 40)
                    VirtualLines.gramFollow(s, m.phone, d.getName(), om.phone);
            }
        }

        // 3) j'aime sur les publications recentes
        List<CompoundTag> recent = VirtualLines.gramRecent(s, 20);
        for (CompoundTag post : recent) {
            String author = post.getString("f");
            ServerPlayer ap = players.get(author);
            PhoneLink.Npc an = ap == null ? PhoneLink.byNumber(s, author) : null;
            for (int i = 0; i < 3; i++) {
                ICitizenData d = adults.get(RNG.nextInt(adults.size()));
                NpcMind m = ld.mind(d);
                if (m.phone == null || m.phone.equals(author) || liked(post, m.phone)) continue;
                int aff = ap != null ? m.affinity(ap.getUUID()) : an != null ? m.npcAffinity.getOrDefault(an.data().getId(), 0) : -1;
                if (aff >= 5 && RNG.nextInt(100) < 25 + aff / 2) VirtualLines.gramLike(s, m.phone, d.getName(), post.getLong("id"));
            }
        }

        if (Config.API_KEY.get().isBlank() && Config.API_URL.get().contains("groq")) return;

        // 4) un commentaire (priorite aux publications des joueurs)
        List<CompoundTag> playerPosts = new ArrayList<>();
        for (CompoundTag post : recent) if (players.containsKey(post.getString("f")) && post.getList("com", Tag.TAG_COMPOUND).size() < 6) playerPosts.add(post);
        if (!playerPosts.isEmpty() && RNG.nextInt(100) < 60) {
            CompoundTag post = playerPosts.get(RNG.nextInt(playerPosts.size()));
            ServerPlayer ap = players.get(post.getString("f"));
            ICitizenData d = bestFriend(ld, adults, ap);
            NpcMind m = d == null ? null : ld.mind(d);
            if (m != null && m.phone != null && !commented(post, m.phone)) {
                String sys = "Tu joues un habitant d'une colonie medievale (Minecraft) sur le reseau social MineGram. Francais naturel et familier.\n"
                        + Brain.describeSelf(m, d, d.getEntity().orElse(null), ld, s)
                        + "\n" + Ranks.prompt(d.getColony(), ap.getUUID(), ap.getGameProfile().getName())
                        + "\nRelation avec " + ap.getGameProfile().getName() + " : " + NpcMind.relationPrompt(m.affinity(ap.getUUID()), ap.getUUID().equals(m.spouse))
                        + "\nREPONDS UNIQUEMENT en JSON : {\"commentaire\": \"un commentaire court (max 15 mots), un emoji possible\"}";
                String user = ap.getGameProfile().getName() + " a publie une photo avec la legende : \"" + post.getString("cap") + "\". Commente-la.";
                long id = post.getLong("id");
                AiClient.chat(List.of(new String[]{"system", sys}, new String[]{"user", user})).whenComplete((raw, err) -> s.execute(() -> {
                    String c = field(raw, err, "commentaire");
                    if (c != null) VirtualLines.gramComment(s, m.phone, d.getName(), id, c);
                }));
                return; // un appel IA par passage
            }
        }

        // 5) une publication
        if (RNG.nextInt(100) >= Config.GRAM_CHANCE.get()) return;
        ICitizenData d = adults.get(RNG.nextInt(adults.size()));
        NpcMind m = ld.mind(d);
        if (m.phone == null || d.isAsleep()) return;
        String job = Brain.jobName(d);
        String item = RNG.nextInt(3) == 0 ? MISC[RNG.nextInt(MISC.length)] : ITEM.getOrDefault(job, MISC[RNG.nextInt(MISC.length)]);
        String sys = "Tu joues un habitant d'une colonie medievale (Minecraft) qui publie sur MineGram (reseau social facon Instagram). Francais naturel.\n"
                + Brain.describeSelf(m, d, d.getEntity().orElse(null), ld, s)
                + "\nLa photo montre : " + item.substring(item.indexOf(':') + 1).replace('_', ' ') + "."
                + "\nREPONDS UNIQUEMENT en JSON : {\"legende\": \"legende de ta publication (1-2 phrases, ta journee, ton travail, ton humeur, un ragot ou un evenement recent ; 1 ou 2 hashtags et emojis possibles)\"}";
        AiClient.chat(List.of(new String[]{"system", sys}, new String[]{"user", "Ecris ta publication."})).whenComplete((raw, err) -> s.execute(() -> {
            String cap = field(raw, err, "legende");
            if (cap != null) VirtualLines.gramPost(s, m.phone, d.getName(), item, cap);
        }));
    }

    private static ICitizenData bestFriend(LifeData ld, List<ICitizenData> adults, ServerPlayer p) {
        ICitizenData best = null;
        int bestAff = 4;
        for (ICitizenData d : adults) {
            NpcMind m = ld.mind(d);
            int a = m.affinity(p.getUUID()) + RNG.nextInt(15) + (p.getUUID().equals(m.spouse) ? 50 : 0);
            if (m.phone != null && a > bestAff) { bestAff = a; best = d; }
        }
        return best;
    }

    private static boolean liked(CompoundTag post, String num) {
        for (Tag t : post.getList("likes", Tag.TAG_STRING)) if (t.getAsString().equals(num)) return true;
        return false;
    }

    private static boolean commented(CompoundTag post, String num) {
        for (Tag t : post.getList("com", Tag.TAG_COMPOUND)) if (((CompoundTag) t).getString("f").equals(num)) return true;
        return false;
    }

    private static String field(String raw, Throwable err, String key) {
        if (err != null || raw == null) return null;
        try {
            JsonObject j = JsonParser.parseString(raw).getAsJsonObject();
            String v = j.get(key).getAsString().trim();
            return v.isEmpty() ? null : v;
        } catch (Exception e) { return null; }
    }

    private static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    private Gram() {}
}
