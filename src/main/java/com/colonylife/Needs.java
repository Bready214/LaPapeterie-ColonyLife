package com.colonylife;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.core.colony.buildings.modules.BuildingResourcesModule;
import com.minecolonies.core.colony.buildings.utils.BuildingBuilderResource;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.*;

/** Besoins des citoyens (demandes MineColonies) : connus de l'IA, et signales au fondateur s'ils trainent. */
public final class Needs {
    private static final Map<String, Long> FIRST_SEEN = new HashMap<>();
    private static final Set<String> ALERTED = new HashSet<>();
    private static final Map<String, Long> LAST_ALERT = new HashMap<>();
    private static final Map<UUID, Long> LAST_OWNER_ALERT = new HashMap<>();

    /** Un besoin : categorie de materiau, nom, quantite manquante. */
    record Need(String key, String cat, String name, int count, String item) {
        String text() { return count > 0 ? count + " " + name : name; }
    }

    static String id(ItemStack s) {
        return net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(s.getItem()).toString();
    }

    /** Format "liste d'objets" de MinePhone : "Categorie\tid*n|id*n|#texte" par ligne. */
    static String encode(List<Need> needs) {
        Map<String, List<String>> byCat = new LinkedHashMap<>();
        for (Need n : needs)
            byCat.computeIfAbsent(n.cat, k -> new ArrayList<>()).add(n.item != null ? n.item + "*" + n.count
                    : "#" + n.text().replace("|", "/").replace("\n", " "));
        StringBuilder s = new StringBuilder();
        byCat.forEach((cat, parts) -> s.append(cat).append('\t').append(String.join("|", parts)).append('\n'));
        return s.toString().trim();
    }

    // ------------------------------------------------------------ categories de materiaux

    private static final String[][] CATS = {
            {"Bois", "log", "plank", "wood", "slab_wood", "fence", "door", "trapdoor", "stick", "oak", "spruce", "birch", "jungle",
                    "acacia", "dark_oak", "mangrove", "cherry", "bamboo", "crimson", "warped", "ladder", "barrel", "chest", "sign"},
            {"Pierre", "stone", "cobble", "brick", "andesite", "granite", "diorite", "deepslate", "tuff", "calcite", "blackstone",
                    "basalt", "sandstone", "prismarine", "quartz", "terracotta", "concrete", "mud", "obsidian", "furnace"},
            {"Verre", "glass", "pane"},
            {"Metal", "iron", "gold", "copper", "chain", "lantern", "anvil", "bars", "cauldron", "rail", "netherite"},
            {"Terre et sable", "dirt", "sand", "gravel", "clay", "grass", "podzol", "farmland", "path", "moss"},
            {"Tissus et deco", "wool", "carpet", "bed", "banner", "painting", "flower", "pot", "candle", "torch", "lamp"},
            {"Nourriture", "bread", "apple", "carrot", "potato", "beef", "pork", "chicken", "mutton", "fish", "cod", "salmon",
                    "stew", "soup", "pie", "cookie", "melon", "berries", "food", "nourriture"},
            {"Outils et armes", "pickaxe", "axe", "shovel", "hoe", "sword", "bow", "shield", "helmet", "chestplate",
                    "leggings", "boots", "rod", "shears", "tool"},
    };
    private static final List<String> ORDER = new ArrayList<>();
    static {
        for (String[] c : CATS) ORDER.add(c[0]);
        ORDER.add("Divers");
        ORDER.add("Vie");
    }

    static String category(ItemStack s) {
        String id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(s.getItem()).getPath();
        String n = id + " " + s.getHoverName().getString().toLowerCase(Locale.ROOT);
        for (String[] c : CATS) for (int i = 1; i < c.length; i++) if (n.contains(c[i])) return c[0];
        return "Divers";
    }

    // ------------------------------------------------------------ lecture des besoins

    /** Tous les besoins d'un citoyen, regroupes par objet (quantites additionnees). */
    static List<Need> of(ICitizenData d) {
        String base = d.getColony().getID() + ":" + d.getId() + ":";
        Map<String, Need> byItem = new LinkedHashMap<>();
        IBuilding b = d.getWorkBuilding();
        if (b != null) {
            // 1) Batisseur : liste complete du chantier (ce qui manque vraiment).
            try {
                BuildingResourcesModule mod = b.getFirstModuleOccurance(BuildingResourcesModule.class);
                if (mod != null) {
                    for (BuildingBuilderResource r : mod.getNeededResources().values()) {
                        int missing = r.getAmount() - r.getAvailable() - r.getAmountInDelivery();
                        if (missing <= 0) continue;
                        ItemStack st = r.getItemStack();
                        add(byItem, base + "mat:" + r.getName(), category(st), st.getHoverName().getString(), missing, id(st));
                    }
                }
            } catch (Throwable ignored) {}
            // 2) Demandes ouvertes (outils, nourriture, matieres du metier...).
            try {
                for (IRequest<?> r : b.getOpenRequests(d.getId())) {
                    List<ItemStack> st = r.getDisplayStacks();
                    if (st.isEmpty()) {
                        String t = r.getShortDisplayString().getString();
                        add(byItem, base + "req:" + t, "Divers", t, 0, null);
                        continue;
                    }
                    ItemStack s = st.get(0);
                    int count = 0;
                    for (ItemStack x : st) if (ItemStack.isSameItem(x, s)) count += x.getCount();
                    String name = s.getHoverName().getString() + (st.size() > 1 && count == s.getCount() ? " (ou equivalent)" : "");
                    add(byItem, base + "req:" + name, category(s), name, count, id(s));
                }
            } catch (Throwable ignored) {}
        }
        if (d.getSaturation() < 3) add(byItem, base + "faim", "Vie", "de la nourriture (il meurt de faim)", 0, null);
        if (d.getHomeBuilding() == null && !d.isChild()) add(byItem, base + "maison", "Vie", "une maison (pas de logement)", 0, null);
        List<Need> out = new ArrayList<>(byItem.values());
        out.sort(Comparator.comparingInt((Need n) -> ORDER.indexOf(n.cat))
                .thenComparing(Comparator.comparingInt(Need::count).reversed())
                .thenComparing(Need::name));
        return out;
    }

    private static void add(Map<String, Need> map, String key, String cat, String name, int count, String item) {
        Need old = map.get(name);
        map.put(name, old == null ? new Need(key, cat, name, count, item) : new Need(old.key, cat, name, old.count + count, item));
    }

    /** Liste complete, une ligne par categorie : "Bois : 64 Oak Planks, 12 Oak Log". */
    static List<String> lines(List<Need> needs) {
        Map<String, List<String>> byCat = new LinkedHashMap<>();
        for (Need n : needs) byCat.computeIfAbsent(n.cat, k -> new ArrayList<>()).add(n.text());
        List<String> out = new ArrayList<>();
        byCat.forEach((cat, items) -> out.add(cat + " : " + String.join(", ", items)));
        return out;
    }

    /** Texte ajoute au "prompt" du personnage. */
    static String forPrompt(ICitizenData d) {
        List<Need> n = of(d);
        if (n.isEmpty()) return "";
        StringBuilder s = new StringBuilder("TES BESOINS EN ATTENTE (liste COMPLETE, triee par materiau) :\n");
        for (String l : lines(n)) s.append("- ").append(l).append('\n');
        s.append("Si c'est le fondateur ou si on te demande ce qu'il te faut, donne la liste complete par materiau avec les quantites exactes, sans rien oublier. Sinon evoque-les seulement si c'est naturel.\n");
        return s.toString();
    }

    // ------------------------------------------------------------ alertes

    /** Toutes les minutes : besoins bloques depuis trop longtemps -> SMS ou appel au fondateur s'il est loin. */
    static void check(MinecraftServer s, long tick) {
        if (!Config.NEED_ALERTS.get()) return;
        long delay = Config.NEED_DELAY_MIN.get() * 1200L;
        Set<String> alive = new HashSet<>();
        for (IColony colony : IColonyManager.getInstance().getAllColonies()) {
            UUID ownerId = colony.getPermissions().getOwner();
            ServerPlayer owner = ownerId == null ? null : s.getPlayerList().getPlayer(ownerId);
            for (ICitizenData d : colony.getCitizenManager().getCitizens()) {
                List<Need> needs = of(d);
                boolean stale = false, urgent = false;
                for (Need n : needs) {
                    alive.add(n.key);
                    long first = FIRST_SEEN.computeIfAbsent(n.key, k -> tick);
                    if (tick - first >= delay && !ALERTED.contains(n.key)) stale = true;
                    if (tick - first >= delay * 3 || n.key.endsWith(":faim")) urgent = true;
                }
                if (!stale || owner == null) continue;
                String ck = LifeData.key(d);
                if (tick - LAST_ALERT.getOrDefault(ck, -999999L) < 12000) continue;
                if (tick - LAST_OWNER_ALERT.getOrDefault(ownerId, -999999L) < 2400) continue;
                AbstractEntityCitizen e = d.getEntity().orElse(null);
                if (e != null && e.level() == owner.level() && e.distanceToSqr(owner) < 48 * 48) continue;
                LAST_ALERT.put(ck, tick);
                LAST_OWNER_ALERT.put(ownerId, tick);
                needs.forEach(n -> ALERTED.add(n.key));
                alert(s, owner, d, needs, urgent);
            }
        }
        FIRST_SEEN.keySet().retainAll(alive);
        ALERTED.retainAll(alive);
    }

    private static void alert(MinecraftServer s, ServerPlayer owner, ICitizenData d, List<Need> needs, boolean urgent) {
        List<String> lines = lines(needs);
        if (ColonyLife.PHONE && PhoneLink.notifyNeed(s, owner, d, lines, encode(needs), urgent)) return;
        owner.sendSystemMessage(Component.literal("§e[" + d.getColony().getName() + "] §6" + d.getName()
                + " §7(" + Brain.jobName(d) + ") a besoin de :"));
        for (String l : lines) owner.sendSystemMessage(Component.literal(" §7- §f" + l));
    }

    /** Decoupe la liste en SMS de moins de 480 caracteres (sans couper une ligne si possible). */
    static List<String> smsChunks(String title, List<String> lines) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder(title);
        for (String l : lines) {
            String add = "\n• " + l;
            if (cur.length() + add.length() > 480 && cur.length() > 0) {
                out.add(cur.toString().trim());
                cur = new StringBuilder();
            }
            while (add.length() > 480) { out.add(add.substring(0, 480).trim()); add = add.substring(480); }
            cur.append(add);
        }
        if (cur.length() > 0) out.add(cur.toString().trim());
        return out;
    }

    private Needs() {}
}
