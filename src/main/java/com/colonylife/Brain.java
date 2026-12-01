package com.colonylife;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.io.ByteArrayOutputStream;
import java.util.*;

/** Coeur de ColonyLife : conversations joueur <-> citoyen, voix, cadeaux, mariage, enfants. */
public class Brain {
    /** Citoyen (id entite) -> conversation en cours (le citoyen reste sur place). */
    static final Map<Integer, Conv> CONVS = new HashMap<>();
    private static final Map<UUID, Long> LAST_TALK = new HashMap<>();
    private static final Set<String> BUSY = Collections.synchronizedSet(new HashSet<>());
    private static final Map<UUID, ByteArrayOutputStream> VOICE = new HashMap<>();
    private static final Random RNG = new Random();

    record Conv(UUID player, long[] lastActive) {}

    private static final Map<String, String> JOBS = Map.ofEntries(
            Map.entry("builder", "batisseur"), Map.entry("deliveryman", "livreur"), Map.entry("miner", "mineur"),
            Map.entry("lumberjack", "bucheron"), Map.entry("farmer", "fermier"), Map.entry("fisherman", "pecheur"),
            Map.entry("baker", "boulanger"), Map.entry("cook", "cuisinier"), Map.entry("guard", "garde"),
            Map.entry("knight", "chevalier"), Map.entry("ranger", "archer"), Map.entry("smelter", "fondeur"),
            Map.entry("blacksmith", "forgeron"), Map.entry("stonemason", "tailleur de pierre"),
            Map.entry("healer", "soigneur"), Map.entry("teacher", "enseignant"), Map.entry("pupil", "eleve"),
            Map.entry("student", "etudiant"), Map.entry("researcher", "chercheur"), Map.entry("shepherd", "berger"),
            Map.entry("cowboy", "vacher"), Map.entry("chickenherder", "eleveur de poules"),
            Map.entry("swineherder", "porcher"), Map.entry("beekeeper", "apiculteur"), Map.entry("florist", "fleuriste"),
            Map.entry("sawmill", "menuisier"), Map.entry("glassblower", "souffleur de verre"),
            Map.entry("dyer", "teinturier"), Map.entry("fletcher", "fabricant d'arcs"), Map.entry("mechanic", "mecanicien"),
            Map.entry("planter", "planteur"), Map.entry("enchanter", "enchanteur"), Map.entry("undertaker", "fossoyeur"),
            Map.entry("netherworker", "explorateur du Nether"), Map.entry("quarrier", "carrier"),
            Map.entry("concretemixer", "betonnier"), Map.entry("composter", "composteur"),
            Map.entry("alchemist", "alchimiste"), Map.entry("druid", "druide"));

    private static final Map<String, String> BUILDINGS = Map.ofEntries(
            Map.entry("builder", "Cabane du batisseur"), Map.entry("warehouse", "Entrepot"), Map.entry("deliveryman", "Relais de livraison"),
            Map.entry("miner", "Mine"), Map.entry("lumberjack", "Cabane du bucheron"), Map.entry("farmer", "Ferme"),
            Map.entry("fisherman", "Cabane du pecheur"), Map.entry("bakery", "Boulangerie"), Map.entry("cook", "Restaurant"),
            Map.entry("guardtower", "Tour de garde"), Map.entry("barrackstower", "Caserne"), Map.entry("smeltery", "Fonderie"),
            Map.entry("blacksmith", "Forge"), Map.entry("stonemason", "Atelier du tailleur"), Map.entry("hospital", "Hopital"),
            Map.entry("school", "Ecole"), Map.entry("library", "Bibliotheque"), Map.entry("university", "Universite"),
            Map.entry("shepherd", "Bergerie"), Map.entry("cowboy", "Etable"), Map.entry("chickenherder", "Poulailler"),
            Map.entry("swineherder", "Porcherie"), Map.entry("beekeeper", "Rucher"), Map.entry("florist", "Fleuriste"),
            Map.entry("sawmill", "Scierie"), Map.entry("glassblower", "Verrerie"), Map.entry("dyer", "Teinturerie"),
            Map.entry("fletcher", "Atelier d'archerie"), Map.entry("mechanic", "Atelier mecanique"), Map.entry("plantation", "Plantation"),
            Map.entry("enchanter", "Tour de l'enchanteur"), Map.entry("graveyard", "Cimetiere"), Map.entry("netherworker", "Portail du Nether"),
            Map.entry("quarrier", "Carriere"), Map.entry("concretemixer", "Betonniere"), Map.entry("composter", "Composteur"),
            Map.entry("alchemist", "Laboratoire"), Map.entry("tavern", "Taverne"), Map.entry("townhall", "Mairie"));

    static String buildingName(com.minecolonies.api.colony.buildings.IBuilding b) {
        try {
            String custom = b.getCustomName();
            if (custom != null && !custom.isBlank()) return custom;
            String path = b.getBuildingType().getRegistryName().getPath();
            return BUILDINGS.getOrDefault(path, path);
        } catch (Exception e) { return "Batiment"; }
    }

    public static String jobName(ICitizenData d) {
        if (d.isChild()) return "enfant";
        if (d.getJob() == null) return "sans emploi";
        String path = d.getJob().getJobRegistryEntry().getKey().getPath();
        return JOBS.getOrDefault(path, path);
    }

    // ---------------------------------------------------------------- ouverture du dialogue

    /** Shift + clic droit sur un citoyen : ouvre la fenetre de dialogue (au lieu du menu MineColonies). */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent.EntityInteract e) {
        if (!(e.getTarget() instanceof AbstractEntityCitizen npc) || !e.getEntity().isShiftKeyDown()) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        if (e.getHand() != InteractionHand.MAIN_HAND || e.getLevel().isClientSide) return;
        ServerPlayer p = (ServerPlayer) e.getEntity();
        ICitizenData d = npc.getCitizenData();
        if (d == null) return;
        if (!Net.hasMod(p)) {
            p.sendSystemMessage(Component.literal("§7Installe ColonyLife cote client pour la fenetre de dialogue."));
            return;
        }
        openDialog(p, npc, d);
    }

    static void openDialog(ServerPlayer p, AbstractEntityCitizen npc, ICitizenData d) {
        LifeData ld = LifeData.get(p.getServer());
        NpcMind mind = ld.mind(d);
        mind.knownNames.put(p.getUUID(), p.getGameProfile().getName());
        CONVS.put(npc.getId(), new Conv(p.getUUID(), new long[]{p.serverLevel().getGameTime()}));
        CompoundTag t = status("open", npc, d, mind, p);
        ListTag hist = new ListTag();
        for (String r : mind.recent) {
            int i = r.indexOf('|');
            String role = r.substring(0, i), txt = r.substring(i + 1);
            if (role.equals("assistant")) txt = d.getName() + " : " + extractReply(txt);
            hist.add(StringTag.valueOf((role.equals("user") ? "U" : "A") + txt));
        }
        t.put("hist", hist);
        Net.toPlayer(p, t);
    }

    private static CompoundTag status(String action, AbstractEntityCitizen npc, ICitizenData d, NpcMind mind, ServerPlayer p) {
        CompoundTag t = new CompoundTag();
        t.putString("a", action);
        t.putInt("e", npc.getId());
        t.putString("name", d.getName());
        t.putString("job", jobName(d));
        boolean married = p.getUUID().equals(mind.spouse);
        int aff = mind.affinity(p.getUUID());
        t.putInt("aff", aff);
        t.putString("rel", NpcMind.relationLabel(aff, married));
        t.putBoolean("married", married);
        ICitizenData partner = d.getPartner();
        t.putString("partner", partner != null ? partner.getName() : "");
        t.putInt("kids", d.getChildren().size());
        t.putDouble("happy", d.getCitizenHappinessHandler().getHappiness(d.getColony(), d));
        return t;
    }

    // ---------------------------------------------------------------- paquets du client

    public static void onPacket(ServerPlayer p, CompoundTag t) {
        String a = t.getString("a");
        Entity ent = p.level().getEntity(t.getInt("e"));
        AbstractEntityCitizen npc = ent instanceof AbstractEntityCitizen c ? c : null;
        switch (a) {
            case "hello" -> Net.MODDED.add(p.getUUID());
            case "close" -> CONVS.remove(t.getInt("e"));
            case "say" -> { if (valid(p, npc)) talk(p, npc, t.getString("t"), null); }
            case "voice" -> {
                ByteArrayOutputStream buf = VOICE.computeIfAbsent(p.getUUID(), k -> new ByteArrayOutputStream());
                if (t.getBoolean("first")) buf.reset();
                byte[] chunk = t.getByteArray("d");
                if (buf.size() + chunk.length < 2_000_000) buf.writeBytes(chunk);
                if (t.getBoolean("last")) {
                    byte[] wav = buf.toByteArray();
                    VOICE.remove(p.getUUID());
                    if (npc == null) npc = findTarget(p, "");
                    if (valid(p, npc)) onVoice(p, npc, wav);
                    else p.displayClientMessage(Component.literal("§7Personne a qui parler ici."), true);
                }
            }
            case "gift" -> { if (valid(p, npc)) gift(p, npc); }
            case "propose" -> { if (valid(p, npc)) talk(p, npc, null,
                    "EVENEMENT : " + p.getGameProfile().getName() + " te demande en mariage, a genoux ! "
                            + "Accepte (action \"mariage_oui\") seulement si tu l'aimes vraiment (affinite >= 70) et n'es pas deja en couple ; sinon refuse gentiment ou froidement (action \"mariage_non\")."); }
            case "needs" -> { if (valid(p, npc)) {
                ICitizenData d = npc.getCitizenData();
                List<String> lines = Needs.lines(Needs.of(d));
                CompoundTag r = new CompoundTag();
                r.putString("a", "needs");
                r.putInt("e", npc.getId());
                ListTag l = new ListTag();
                for (String x : lines) l.add(StringTag.valueOf(x));
                r.put("lines", l);
                r.putString("data", Needs.encode(Needs.of(d)));
                Net.toPlayer(p, r);
                talk(p, npc, null, lines.isEmpty()
                        ? "EVENEMENT : " + p.getGameProfile().getName() + " te demande s'il te manque quelque chose. Tu n'as besoin de rien en ce moment."
                        : "EVENEMENT : " + p.getGameProfile().getName() + " te demande ce qu'il te manque. Il a deja la liste detaillee sous les yeux : "
                        + "reagis en une ou deux phrases (soulagement, impatience...), sans recopier la liste.");
            } }
            case "number" -> { if (valid(p, npc)) {
                NpcMind m = LifeData.get(p.getServer()).mind(npc.getCitizenData());
                if (!ColonyLife.PHONE) p.displayClientMessage(Component.literal("§7MinePhone n'est pas installe."), true);
                else if ((m.phone != null && m.playerNumbers.containsKey(p.getUUID())) || PhoneLink.isOwner(p.getUUID(), npc.getCitizenData()))
                    PhoneLink.giveNumber(p, npc.getCitizenData());
                else talk(p, npc, null, "EVENEMENT : " + p.getGameProfile().getName() + " te demande ton numero de telephone. "
                        + "Donne-le (action \"numero_oui\") si tu l'apprecies ou le trouves sympathique (affinite >= 15), sinon refuse (action \"numero_non\").");
            } }
            case "follow" -> { if (valid(p, npc)) {
                if (Moves.following(npc)) talk(p, npc, null, "EVENEMENT : " + p.getGameProfile().getName()
                        + " te dit que tu peux arreter de le suivre et retourner a tes occupations. Reponds brievement (action \"ne_plus_suivre\").");
                else talk(p, npc, null, "EVENEMENT : " + p.getGameProfile().getName() + " te demande de le suivre. "
                        + "Accepte (action \"suivre\") ou refuse selon son grade, votre relation et ce que tu fais.");
            } }
            case "child" -> { if (valid(p, npc)) talk(p, npc, null,
                    "EVENEMENT : ton epoux/epouse " + p.getGameProfile().getName() + " te propose d'avoir un enfant ensemble. "
                            + "Reponds selon ton envie (action \"enfant_oui\" ou \"enfant_non\")."); }
        }
    }

    private static boolean valid(ServerPlayer p, AbstractEntityCitizen npc) {
        double r = Config.TALK_RADIUS.get() + 4;
        return npc != null && npc.isAlive() && npc.getCitizenData() != null && npc.distanceToSqr(p) < r * r;
    }

    private static void onVoice(ServerPlayer p, AbstractEntityCitizen npc, byte[] wav) {
        if (!checkKey(p)) return;
        MinecraftServer server = p.getServer();
        thinking(npc, true);
        AiClient.transcribe(wav).whenComplete((text, err) -> server.execute(() -> {
            if (err != null || text == null || text.isBlank()) {
                thinking(npc, false);
                if (err != null) ColonyLife.LOG.warn("ColonyLife : erreur reconnaissance vocale", err);
                p.displayClientMessage(Component.literal("§7Je n'ai pas compris ce que tu as dit."), true);
                return;
            }
            CompoundTag h = new CompoundTag();
            h.putString("a", "heard");
            h.putInt("e", npc.getId());
            h.putString("t", text);
            Net.toPlayer(p, h);
            talk(p, npc, text, null);
        }));
    }

    private static void gift(ServerPlayer p, AbstractEntityCitizen npc) {
        ItemStack held = p.getMainHandItem();
        if (held.isEmpty()) {
            p.displayClientMessage(Component.literal("§7Prends un objet en main pour l'offrir."), true);
            return;
        }
        String item = held.getCount() > 1 ? held.getHoverName().getString() + " (x1)" : held.getHoverName().getString();
        ItemStack given = held.split(1);
        ICitizenData d = npc.getCitizenData();
        if (d != null) net.minecraftforge.items.ItemHandlerHelper.insertItemStacked(d.getInventory(), given, false);
        talk(p, npc, null, "EVENEMENT : " + p.getGameProfile().getName() + " t'offre un cadeau : " + item
                + ". Reagis selon ce que tu aimes (affinite positive si ca te plait, plus si c'est precieux ou lie a ta passion).");
    }

    // ---------------------------------------------------------------- chat (ancien mode, toujours possible)

    @SubscribeEvent
    public void onChat(ServerChatEvent e) {
        ServerPlayer p = e.getPlayer();
        String msg = e.getRawText();
        AbstractEntityCitizen target = null;
        for (Map.Entry<Integer, Conv> c : CONVS.entrySet())
            if (c.getValue().player.equals(p.getUUID()) && p.level().getEntity(c.getKey()) instanceof AbstractEntityCitizen n) target = n;
        if (target == null) target = findTarget(p, msg);
        if (target != null) talk(p, target, msg, null);
    }

    static AbstractEntityCitizen findTarget(ServerPlayer p, String msg) {
        double r = Config.TALK_RADIUS.get();
        List<AbstractEntityCitizen> list = p.level().getEntitiesOfClass(AbstractEntityCitizen.class,
                new AABB(p.blockPosition()).inflate(r), c -> c.isAlive() && c.getCitizenData() != null);
        if (list.isEmpty()) return null;
        String low = msg.toLowerCase(Locale.ROOT);
        for (AbstractEntityCitizen c : list) {
            String first = c.getCitizenData().getName().split(" ")[0].toLowerCase(Locale.ROOT);
            if (first.length() > 2 && low.contains(first)) return c;
        }
        Vec3 eye = p.getEyePosition(), look = p.getViewVector(1f);
        AbstractEntityCitizen best = null;
        double bestDot = 0.85;
        for (AbstractEntityCitizen c : list) {
            double d = c.getEyePosition().subtract(eye).normalize().dot(look);
            if (d > bestDot) { bestDot = d; best = c; }
        }
        return best;
    }

    // ---------------------------------------------------------------- ecoute vocale (Simple Voice Chat)

    /** Joueurs qui ont un habitant a portee d'oreille (mis a jour sur le fil serveur, lu par le fil voix). */
    private static final Set<UUID> NEAR = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Long> LAST_HEARD = new HashMap<>();
    private static final java.util.regex.Pattern GROUP = java.util.regex.Pattern.compile(
            "(tout le monde|a tous|à tous|vous tous|vous deux|vous trois|les gars|les amis|les filles|mes amis|messieurs|mesdames|"
                    + "habitants|citoyens|villageois|ecoutez|écoutez|salut la compagnie|bonjour a tous|bonjour à tous)");
    private static final java.util.regex.Pattern FOLLOW_ME = java.util.regex.Pattern.compile(
            "(suis[- ]moi|suivez[- ]moi|suis moi|viens avec moi|venez avec moi|accompagne[- ]moi|accompagnez[- ]moi|viens par ici|venez par ici)");
    private static final java.util.regex.Pattern STOP_FOLLOW = java.util.regex.Pattern.compile(
            "(arr[eê]te de me suivre|arr[eê]tez de me suivre|reste ici|restez ici|attends[- ]moi ici|ne me suis plus|retourne (au|à|a) (ton|ta|tes)|"
                    + "tu peux (y )?(aller|disposer|partir)|vous pouvez (y )?(aller|disposer|partir)|rentre chez toi|au travail)");
    /** Phrases fantomes que Whisper invente sur du bruit. */
    private static final java.util.regex.Pattern NOISE = java.util.regex.Pattern.compile(
            "(?i)^(sous-titr|merci d'avoir regard|abonnez-vous|amara\\.org|\\.+$|merci\\.?$|musique|\\[)");

    /** Appele depuis le fil de Simple Voice Chat : faut-il decoder ce que dit ce joueur ? */
    public static boolean wantsToListen(ServerPlayer p) { return NEAR.contains(p.getUUID()); }

    private static void updateNear(MinecraftServer server) {
        double r = Math.max(16, Config.TALK_RADIUS.get());
        boolean keyOk = !(Config.API_KEY.get().isBlank() && Config.API_URL.get().contains("groq"));
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            boolean near = keyOk && !p.isSpectator() && !inPhoneCall(p)
                    && !p.level().getEntitiesOfClass(AbstractEntityCitizen.class, p.getBoundingBox().inflate(r), c -> c.isAlive()).isEmpty();
            if (near) NEAR.add(p.getUUID());
            else NEAR.remove(p.getUUID());
        }
        NEAR.removeIf(u -> server.getPlayerList().getPlayer(u) == null);
    }

    private static boolean inPhoneCall(ServerPlayer p) {
        if (!ColonyLife.PHONE) return false;
        try {
            String n = com.minephone.api.VirtualLines.numberOf(p);
            return !n.isEmpty() && com.minephone.api.VirtualLines.inCall(n);
        } catch (Throwable t) { return false; }
    }

    private static String norm(String s) {
        return java.text.Normalizer.normalize(s.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    /** Une phrase captee par Simple Voice Chat (WAV 16 kHz). */
    public static void heard(ServerPlayer p, byte[] wav) {
        long now = p.serverLevel().getGameTime();
        if (now - LAST_HEARD.getOrDefault(p.getUUID(), -999L) < 10) return;
        LAST_HEARD.put(p.getUUID(), now);
        List<AbstractEntityCitizen> around = p.level().getEntitiesOfClass(AbstractEntityCitizen.class,
                p.getBoundingBox().inflate(24), c -> c.isAlive() && c.getCitizenData() != null);
        if (around.isEmpty()) return;
        StringBuilder hint = new StringBuilder("Minecraft, colonie. ");
        for (AbstractEntityCitizen c : around) hint.append(c.getCitizenData().getName()).append(", ");
        MinecraftServer server = p.getServer();
        AiClient.transcribe(wav, hint.toString()).whenComplete((text, err) -> server.execute(() -> {
            if (err != null) { ColonyLife.LOG.warn("ColonyLife : reconnaissance vocale", err); return; }
            if (text == null || text.isBlank() || text.length() < 2 || NOISE.matcher(text.trim()).find()) return;
            dispatch(p, text.trim());
        }));
    }

    /** Qui a ete interpelle ? prenom(s) cite(s), groupe, conversation ouverte, ou habitant regarde a moins de 6 blocs. */
    static void dispatch(ServerPlayer p, String text) {
        if (!p.isAlive()) return;
        String low = norm(text);
        double r = Config.TALK_RADIUS.get();
        List<AbstractEntityCitizen> near = p.level().getEntitiesOfClass(AbstractEntityCitizen.class,
                p.getBoundingBox().inflate(24), c -> c.isAlive() && c.getCitizenData() != null);
        near.sort(Comparator.comparingDouble(c -> c.distanceToSqr(p)));
        LinkedHashSet<AbstractEntityCitizen> targets = new LinkedHashSet<>();
        // 1) prenoms cites (jusqu'a 24 blocs : on peut appeler quelqu'un de loin)
        for (AbstractEntityCitizen c : near) {
            String first = norm(c.getCitizenData().getName().split(" ")[0]);
            if (first.length() > 2 && java.util.regex.Pattern.compile("\\b" + java.util.regex.Pattern.quote(first) + "\\b").matcher(low).find())
                targets.add(c);
        }
        // 2) on s'adresse a la foule : tous ceux qui sont proches reagissent
        boolean group = GROUP.matcher(low).find();
        if (group) for (AbstractEntityCitizen c : near) if (c.distanceTo(p) <= r + 4 && targets.size() < 6) targets.add(c);
        // 3) conversation deja ouverte avec ce joueur
        if (targets.isEmpty())
            for (Map.Entry<Integer, Conv> c : CONVS.entrySet())
                if (c.getValue().player.equals(p.getUUID()) && p.level().getEntity(c.getKey()) instanceof AbstractEntityCitizen n && n.distanceTo(p) <= r + 4) targets.add(n);
        // 4) l'habitant que l'on regarde, a portee de voix (6 blocs)
        if (targets.isEmpty()) {
            AbstractEntityCitizen look = lookedAt(p, r);
            if (look != null) targets.add(look);
        }
        if (targets.isEmpty()) return;
        p.displayClientMessage(Component.literal("§7Tu dis : §f" + text), true);
        for (AbstractEntityCitizen npc : targets) {
            if (CONVS.containsKey(npc.getId()) && Net.hasMod(p)) {
                CompoundTag h = new CompoundTag();
                h.putString("a", "heard");
                h.putInt("e", npc.getId());
                h.putString("t", text);
                Net.toPlayer(p, h);
            }
        }
        int n = targets.size();
        int i = 0;
        for (AbstractEntityCitizen npc : targets) {
            String ctx = n > 1 ? " (" + p.getGameProfile().getName() + " s'adresse a un groupe de " + n
                    + " personnes dont toi ; reponds en une phrase courte, a ta facon, sans repeter les autres)" : "";
            final int delay = i++ * 30;
            if (delay == 0) talkVoice(p, npc, text, ctx, n > 1);
            else Social.later(delay, () -> { if (npc.isAlive()) talkVoice(p, npc, text, ctx, true); });
        }
    }

    private static void talkVoice(ServerPlayer p, AbstractEntityCitizen npc, String text, String ctx, boolean group) {
        talk(p, npc, text + ctx, null, CONVS.containsKey(npc.getId()), group);
    }

    static AbstractEntityCitizen lookedAt(ServerPlayer p, double r) {
        List<AbstractEntityCitizen> list = p.level().getEntitiesOfClass(AbstractEntityCitizen.class,
                p.getBoundingBox().inflate(r), c -> c.isAlive() && c.getCitizenData() != null && c.distanceTo(p) <= r);
        Vec3 eye = p.getEyePosition(), look = p.getViewVector(1f);
        AbstractEntityCitizen best = null;
        double bestDot = 0.9;
        for (AbstractEntityCitizen c : list) {
            Vec3 to = c.getEyePosition().subtract(eye);
            double d = to.normalize().dot(look) + Math.min(0.06, 0.3 / Math.max(1, to.length())); // plus tolerant de pres
            if (d > bestDot && p.hasLineOfSight(c)) { bestDot = d; best = c; }
        }
        return best;
    }

    // ---------------------------------------------------------------- le citoyen reste sur place

    private static long tickCount;

    @SubscribeEvent
    public void onTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        if (++tickCount % 10 == 0) updateNear(e.getServer());
        if (CONVS.isEmpty()) return;
        MinecraftServer server = e.getServer();
        Iterator<Map.Entry<Integer, Conv>> it = CONVS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, Conv> c = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(c.getValue().player);
            if (p == null) { it.remove(); continue; }
            Entity ent = p.level().getEntity(c.getKey());
            if (!(ent instanceof AbstractEntityCitizen npc) || !npc.isAlive() || npc.distanceToSqr(p) > 144
                    || p.serverLevel().getGameTime() - c.getValue().lastActive[0] > 20 * 90) {
                it.remove();
                continue;
            }
            if (Moves.following(npc)) continue; // il suit le joueur : il parle en marchant
            npc.getNavigation().stop();
            npc.setDeltaMovement(0, npc.getDeltaMovement().y, 0);
            npc.getLookControl().setLookAt(p, 30f, 30f);
        }
    }

    // ---------------------------------------------------------------- appel a l'IA

    private static boolean checkKey(ServerPlayer p) {
        if (Config.API_KEY.get().isBlank() && Config.API_URL.get().contains("groq")) {
            p.sendSystemMessage(Component.literal("§7[ColonyLife] Aucune cle IA configuree. Un admin doit faire /colonylife cle <cle>"));
            return false;
        }
        return true;
    }

    /** Le joueur dit {@code text} (ou provoque {@code event}) au citoyen ; l'IA repond, agit et se souvient. */
    static void talk(ServerPlayer p, AbstractEntityCitizen npc, String text, String event) { talk(p, npc, text, event, true); }

    static boolean isBusy(ICitizenData d) { return BUSY.contains(LifeData.key(d)); }

    static void talk(ServerPlayer p, AbstractEntityCitizen npc, String text, String event, boolean freeze) { talk(p, npc, text, event, freeze, false); }

    static void talk(ServerPlayer p, AbstractEntityCitizen npc, String text, String event, boolean freeze, boolean group) {
        ICitizenData data = npc.getCitizenData();
        if (data == null || !checkKey(p)) return;
        long now = p.serverLevel().getGameTime();
        if (!group && now - LAST_TALK.getOrDefault(p.getUUID(), -9999L) < Config.COOLDOWN_TICKS.get()) return;
        LAST_TALK.put(p.getUUID(), now);
        if (text != null) { // ordres de deplacement reconnus dans la phrase : l'IA decide d'obeir ou non
            String low = norm(text);
            if (FOLLOW_ME.matcher(low).find())
                text += "  [il te demande de le suivre : action \"suivre\" si tu acceptes]";
            else if (Moves.following(npc) && STOP_FOLLOW.matcher(low).find())
                text += "  [il te libere : action \"ne_plus_suivre\"]";
        }

        String key = LifeData.key(data);
        if (!BUSY.add(key)) return;

        Conv conv = CONVS.get(npc.getId());
        if (conv != null) conv.lastActive[0] = now;
        else if (freeze) CONVS.put(npc.getId(), new Conv(p.getUUID(), new long[]{now}));

        MinecraftServer server = p.getServer();
        LifeData ld = LifeData.get(server);
        NpcMind mind = ld.mind(data);
        mind.knownNames.put(p.getUUID(), p.getGameProfile().getName());

        List<String[]> messages = new ArrayList<>();
        messages.add(new String[]{"system", buildSystem(mind, data, npc, p, ld)});
        for (String r : mind.recent) {
            int i = r.indexOf('|');
            messages.add(new String[]{r.substring(0, i), r.substring(i + 1)});
        }
        String userLine = text != null ? p.getGameProfile().getName() + " te dit : " + text : event;
        messages.add(new String[]{"user", userLine});

        thinking(npc, true);
        AiClient.chat(messages).whenComplete((raw, err) -> server.execute(() -> {
            BUSY.remove(key);
            if (err != null) {
                Throwable c = err.getCause() != null ? err.getCause() : err;
                thinking(npc, false);
                if ("quota".equals(c.getMessage())) speak(npc, data, mind, "*semble trop fatigue pour parler, reessaie plus tard*");
                else {
                    ColonyLife.LOG.warn("ColonyLife : erreur IA", c);
                    p.displayClientMessage(Component.literal("§c[ColonyLife] L'IA ne repond pas : " + c.getMessage()), false);
                }
                return;
            }
            String reply;
            int delta = 0;
            String memory = null, action = "", emotion = "";
            try {
                JsonObject j = JsonParser.parseString(raw).getAsJsonObject();
                reply = j.get("reponse").getAsString();
                if (j.has("affinite") && j.get("affinite").isJsonPrimitive())
                    delta = Math.max(-10, Math.min(10, j.get("affinite").getAsInt()));
                if (j.has("souvenir") && !j.get("souvenir").isJsonNull()) memory = j.get("souvenir").getAsString();
                if (j.has("action") && !j.get("action").isJsonNull()) action = j.get("action").getAsString();
                if (j.has("emotion") && !j.get("emotion").isJsonNull()) emotion = j.get("emotion").getAsString();
            } catch (Exception ex) {
                reply = raw;
            }
            mind.pushRecent("user", userLine);
            mind.pushRecent("assistant", raw);
            mind.addAffinity(p.getUUID(), delta);
            mind.remember(memory, Config.MAX_MEMORIES.get());
            ld.setDirty();
            if (!npc.isAlive()) return;
            npc.getLookControl().setLookAt(p, 30f, 30f);
            if (!CONVS.containsKey(npc.getId())) Moves.pause(npc, 20 * 4 + reply.length() * 2, p); // s'arrete le temps de repondre
            speak(npc, data, mind, reply);
            emote(npc, emotion);
            doAction(p, npc, data, mind, ld, action);
            if (Net.hasMod(p)) Net.toPlayer(p, status("status", npc, data, mind, p));
        }));
    }

    private static void doAction(ServerPlayer p, AbstractEntityCitizen npc, ICitizenData d, NpcMind mind, LifeData ld, String action) {
        switch (action) {
            case "cadeau" -> {
                ItemStack[] gifts = {new ItemStack(Items.POPPY), new ItemStack(Items.BREAD, 2), new ItemStack(Items.COOKIE, 3),
                        new ItemStack(Items.APPLE, 2), new ItemStack(Items.CORNFLOWER), new ItemStack(Items.EMERALD)};
                ItemStack g = gifts[RNG.nextInt(gifts.length)];
                if (!p.getInventory().add(g)) p.drop(g, false);
                p.displayClientMessage(Component.literal("§d" + d.getName() + " t'a offert : " + g.getHoverName().getString()), false);
            }
            case "mariage_oui" -> {
                if (mind.affinity(p.getUUID()) < 55 || d.getPartner() != null || d.isChild()) return;
                String old = ld.playerSpouse.get(p.getUUID());
                if (old != null && !old.equals(LifeData.key(d))) {
                    p.displayClientMessage(Component.literal("§cTu es deja marie(e) a quelqu'un d'autre !"), false);
                    return;
                }
                mind.spouse = p.getUUID();
                ld.playerSpouse.put(p.getUUID(), LifeData.key(d));
                mind.remember("S'est marie(e) avec " + p.getGameProfile().getName() + " (jour " + p.level().getDayTime() / 24000 + ")", Config.MAX_MEMORIES.get());
                ld.setDirty();
                particles(npc, ParticleTypes.HEART, 25);
                p.server.getPlayerList().broadcastSystemMessage(Component.literal("§d❤ " + p.getGameProfile().getName()
                        + " et " + d.getName() + " sont maintenant maries ! ❤"), false);
            }
            case "numero_oui" -> { if (ColonyLife.PHONE) PhoneLink.giveNumber(p, d); }
            case "suivre" -> {
                if (Moves.follow(npc, p)) p.displayClientMessage(Component.literal("§a" + d.getName() + " te suit. §7(dis-lui « tu peux y aller » pour le liberer)"), true);
            }
            case "ne_plus_suivre" -> {
                if (Moves.unfollow(npc)) p.displayClientMessage(Component.literal("§7" + d.getName() + " retourne a ses occupations."), true);
            }
            case "enfant_oui" -> {
                if (!p.getUUID().equals(mind.spouse)) return;
                ICitizenData child = spawnChild(d.getColony(), d, p.getGameProfile().getName(), npc.blockPosition());
                if (child == null) {
                    speak(npc, d, mind, "Mais... on n'a pas de place pour un enfant, il faudrait une maison de plus dans la colonie.");
                    return;
                }
                LifeData.get(p.server).mind(child).affinity.put(p.getUUID(), 90);
                mind.remember("A eu un enfant, " + child.getName() + ", avec " + p.getGameProfile().getName(), Config.MAX_MEMORIES.get());
                particles(npc, ParticleTypes.HEART, 20);
                p.server.getPlayerList().broadcastSystemMessage(Component.literal("§d👶 " + d.getName() + " et "
                        + p.getGameProfile().getName() + " accueillent leur enfant : " + child.getName() + " !"), false);
            }
            default -> {}
        }
    }

    /** Cree un enfant dans la colonie (si la place le permet). */
    static ICitizenData spawnChild(IColony colony, ICitizenData parentA, String parentB, BlockPos pos) {
        var cm = colony.getCitizenManager();
        if (cm.getCurrentCitizenCount() >= cm.getMaxCitizens()) return null;
        ICitizenData child = cm.createAndRegisterCivilianData();
        child.setIsChild(true);
        child.setGenderAndGenerateName(RNG.nextBoolean());
        try {
            child.generateName(RNG, parentA.getName(), parentB, colony.getCitizenNameFile());
        } catch (Exception ignored) {}
        child.setParents(parentA.getName(), parentB);
        parentA.addChildren(child.getId());
        ICitizenData partner = parentA.getPartner();
        if (partner != null && partner.getName().equals(parentB)) partner.addChildren(child.getId());
        cm.spawnOrCreateCitizen(child, colony.getWorld(), pos);
        return child;
    }

    // ---------------------------------------------------------------- sortie : texte, voix, effets

    static void thinking(AbstractEntityCitizen npc, boolean on) {
        CompoundTag t = new CompoundTag();
        t.putString("a", "think");
        t.putInt("e", npc.getId());
        t.putBoolean("on", on);
        double r = Config.HEAR_RADIUS.get();
        for (ServerPlayer pl : ((ServerLevel) npc.level()).players())
            if (pl.distanceToSqr(npc) <= r * r && Net.hasMod(pl)) Net.toPlayer(pl, t);
    }

    /** Le citoyen dit {@code text} a voix haute : sous-titre + voix pour les joueurs proches. */
    static void speak(AbstractEntityCitizen npc, ICitizenData d, NpcMind mind, String text) {
        String[] v = mind.voice(d.isFemale(), d.isChild());
        CompoundTag t = new CompoundTag();
        t.putString("a", "reply");
        t.putInt("e", npc.getId());
        t.putString("name", d.getName());
        t.putString("t", text);
        t.putString("voice", v[0]);
        t.putString("pitch", v[1]);
        t.putString("rate", v[2]);
        t.putString("pmodel", v[3]);
        t.putInt("pspk", Integer.parseInt(v[4]));
        t.putFloat("plen", Float.parseFloat(v[5]));
        Component line = Component.literal("§6" + d.getName() + " §7» §f" + text);
        double r = Config.HEAR_RADIUS.get();
        for (ServerPlayer pl : ((ServerLevel) npc.level()).players()) {
            if (pl.distanceToSqr(npc) > r * r) continue;
            if (Net.hasMod(pl)) Net.toPlayer(pl, t);
            else pl.sendSystemMessage(line);
        }
    }

    private static void emote(AbstractEntityCitizen npc, String emotion) {
        switch (emotion.toLowerCase(Locale.ROOT)) {
            case "amour" -> particles(npc, ParticleTypes.HEART, 6);
            case "joie" -> particles(npc, ParticleTypes.HAPPY_VILLAGER, 8);
            case "colere" -> particles(npc, ParticleTypes.ANGRY_VILLAGER, 5);
            case "triste" -> particles(npc, ParticleTypes.FALLING_WATER, 10);
            default -> {}
        }
    }

    static void particles(Entity e, ParticleOptions type, int n) {
        ((ServerLevel) e.level()).sendParticles(type, e.getX(), e.getY() + e.getBbHeight() + 0.3, e.getZ(), n, 0.4, 0.3, 0.4, 0.02);
    }

    static String extractReply(String raw) {
        try {
            return JsonParser.parseString(raw).getAsJsonObject().get("reponse").getAsString();
        } catch (Exception e) {
            return raw;
        }
    }

    // ---------------------------------------------------------------- le "prompt" du personnage

    static String describeSelf(NpcMind mind, ICitizenData d, AbstractEntityCitizen e, LifeData ld, MinecraftServer server) {
        IColony colony = d.getColony();
        StringBuilder s = new StringBuilder();
        s.append("QUI TU ES : ").append(mind.persona).append('\n');
        s.append("Colonie : ").append(colony.getName()).append(". Metier : ").append(jobName(d)).append(". ");
        double happy = d.getCitizenHappinessHandler().getHappiness(colony, d);
        s.append("Bonheur : ").append(String.format(Locale.ROOT, "%.1f", happy)).append("/10. ");
        s.append(d.getSaturation() < 5 ? "Tu as faim. " : "");
        if (e != null && e.getHealth() < e.getMaxHealth() * 0.5f) s.append("Tu es blesse. ");
        ICitizenData partner = d.getPartner();
        if (mind.spouse != null) {
            ServerPlayer sp = server.getPlayerList().getPlayer(mind.spouse);
            s.append("Tu es marie(e) a ").append(mind.knownNames.getOrDefault(mind.spouse, "un aventurier"))
                    .append(sp == null ? " (absent en ce moment). " : ". ");
        } else if (partner != null) s.append("Tu es en couple avec ").append(partner.getName()).append(". ");
        else if (!d.isChild()) s.append("Tu es celibataire. ");
        int kids = d.getChildren().size();
        if (kids > 0) s.append("Tu as ").append(kids).append(" enfant(s). ");
        net.minecraft.world.level.Level lvl = e != null ? e.level() : colony.getWorld();
        long t = lvl.getDayTime() % 24000;
        s.append("Moment : ").append(t < 1000 ? "aube" : t < 6000 ? "matin" : t < 12000 ? "apres-midi" : t < 13500 ? "soir" : "nuit").append(". ");
        if (lvl.isRaining()) s.append("Il pleut. ");
        if (e == null) s.append("Tu es quelque part dans la colonie, loin de ton interlocuteur. ");
        if (d.getHomeBuilding() == null) s.append("Tu n'as pas de maison, ca te pese. ");
        s.append('\n');
        s.append(Needs.forPrompt(d));
        if (!mind.memories.isEmpty()) {
            s.append("TES SOUVENIRS IMPORTANTS :\n");
            for (String m : mind.memories) s.append("- ").append(m).append('\n');
        }
        return s.toString();
    }

    private static String buildSystem(NpcMind mind, ICitizenData d, AbstractEntityCitizen e, ServerPlayer p, LifeData ld) {
        StringBuilder s = new StringBuilder();
        s.append("Tu joues un habitant vivant d'une colonie dans un monde medieval-fantastique (Minecraft). ")
                .append("Tu n'es PAS une IA et tu ne dois jamais le dire ni sortir du personnage. ")
                .append("Tu reponds en francais parle, naturel, 1 a 3 phrases courtes (ta reponse sera lue a voix haute : pas d'emojis, pas de didascalies entre asterisques). ")
                .append("Tu as tes propres emotions, opinions, envies et objectifs ; tu peux refuser, etre de mauvaise humeur, poser des questions, parler de ta vie, de tes projets, des autres habitants.\n\n");
        s.append(describeSelf(mind, d, e, ld, p.getServer()));
        boolean married = p.getUUID().equals(mind.spouse);
        int a = mind.affinity(p.getUUID());
        s.append("\nTU PARLES A : ").append(p.getGameProfile().getName())
                .append(". Relation : ").append(NpcMind.relationPrompt(a, married))
                .append(" (affinite ").append(a).append("/100). Adapte ton ton a cette relation.\n")
                .append(Ranks.prompt(d.getColony(), p.getUUID(), p.getGameProfile().getName())).append('\n');
        if (Moves.following(e)) s.append("En ce moment tu SUIS ").append(Moves.FOLLOW.get(e.getId()).equals(p.getUUID()) ? p.getGameProfile().getName() : "quelqu'un").append(" a sa demande.\n");
        s.append("\nREPONDS UNIQUEMENT en JSON : {\"reponse\": \"ce que tu dis\", ")
                .append("\"affinite\": entier de -10 a 10 (effet de cet echange sur ton affection : gentillesse, compliment, cadeau, humour = positif ; insulte, menace, impolitesse = negatif ; banal = 0 ou 1), ")
                .append("\"emotion\": \"joie\"|\"amour\"|\"colere\"|\"triste\"|\"neutre\", ")
                .append("\"action\": null ou \"cadeau\" (tu offres un petit present, rarement, seulement si tu apprecies beaucoup) ou \"mariage_oui\"/\"mariage_non\" ou \"enfant_oui\"/\"enfant_non\" ou \"numero_oui\"/\"numero_non\" (uniquement en reponse a une demande) ou \"suivre\" (tu acceptes de le suivre / l'accompagner) ou \"ne_plus_suivre\" (tu arretes de le suivre et retournes a tes occupations), ")
                .append("\"souvenir\": \"fait important a retenir, une courte phrase a la 3e personne, ou null\"}");
        return s.toString();
    }
}
