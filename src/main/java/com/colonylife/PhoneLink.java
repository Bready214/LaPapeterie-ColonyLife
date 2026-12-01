package com.colonylife;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minephone.api.VirtualLines;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Integration MinePhone : les citoyens ont un numero, repondent aux SMS, decrochent, appellent d'eux-memes. */
public final class PhoneLink implements VirtualLines.Handler {
    private static final Random RNG = new Random();
    private static final Map<String, CallState> CALLS = new HashMap<>(); // numero PNJ -> appel en cours

    private static final class CallState {
        UUID player;
        String playerNum;
        final ByteArrayOutputStream speech = new ByteArrayOutputStream();
        int voiced, silent;
        boolean busy, hangAfter;
    }

    public static void init() { VirtualLines.register(new PhoneLink()); }

    // ------------------------------------------------------------ retrouver un citoyen

    record Npc(ICitizenData data, NpcMind mind, String key) {}

    static Npc byNumber(MinecraftServer s, String num) {
        LifeData ld = LifeData.get(s);
        for (Map.Entry<String, NpcMind> e : ld.all().entrySet()) {
            if (!num.equals(e.getValue().phone)) continue;
            ICitizenData d = citizen(e.getKey());
            return d == null ? null : new Npc(d, e.getValue(), e.getKey());
        }
        return null;
    }

    static ICitizenData citizen(String key) {
        String[] k = key.split(":");
        int col = Integer.parseInt(k[0]), id = Integer.parseInt(k[1]);
        for (IColony c : IColonyManager.getInstance().getAllColonies())
            if (c.getID() == col) return c.getCitizenManager().getCivilian(id);
        return null;
    }

    static ServerPlayer playerWithNumber(MinecraftServer s, String num) {
        for (ServerPlayer p : s.getPlayerList().getPlayers()) if (num.equals(VirtualLines.numberOf(p))) return p;
        return null;
    }

    /** Le joueur est-il un chef de la colonie de ce citoyen (fondateur ou officier de la mairie) ? */
    static boolean isOwner(UUID player, ICitizenData d) { return Ranks.isChief(player, d); }

    /** Fiche entreprise du contact : colonie, metier, lieu de travail, situation. */
    static void card(MinecraftServer s, ICitizenData d, NpcMind m) {
        if (m.phone == null || m.phone.isEmpty()) return;
        java.util.LinkedHashMap<String, String> f = new java.util.LinkedHashMap<>();
        f.put("Colonie", d.getColony().getName());
        f.put("Metier", Brain.jobName(d));
        var work = d.getWorkBuilding();
        if (work != null) {
            var bp = work.getPosition();
            f.put("Lieu", Brain.buildingName(work) + " (" + bp.getX() + ", " + bp.getZ() + ")");
        }
        f.put("Statut", d.isChild() ? "Enfant" : "Habitant");
        VirtualLines.setCard(s, m.phone, f);
    }

    /** Ajoute le numero de tous les citoyens des colonies du joueur a ses contacts. Renvoie le nombre ajoute. */
    static int directory(ServerPlayer p) {
        MinecraftServer s = p.getServer();
        String mine = VirtualLines.numberOf(p);
        if (mine.isEmpty()) return -1;
        LifeData ld = LifeData.get(s);
        int n = 0, changed = 0;
        for (IColony c : IColonyManager.getInstance().getAllColonies()) {
            Ranks.Level lvl = Ranks.level(c, p.getUUID());
            if (lvl != Ranks.Level.CHEF && lvl != Ranks.Level.OFFICIER) continue; // chef et officiers : tout l'annuaire
            for (ICitizenData d : c.getCitizenManager().getCitizens()) {
                NpcMind m = ld.mind(d);
                if (m.phone == null || m.phone.isEmpty()) m.phone = VirtualLines.create(s, d.getName());
                card(s, d, m);
                m.playerNumbers.put(p.getUUID(), mine);
                var contacts = com.minephone.server.PhoneData.get(s).contactsOf(mine);
                if (!contacts.contains(m.phone)) {
                    contacts.putString(m.phone, d.getName().length() > 32 ? d.getName().substring(0, 32) : d.getName());
                    changed++;
                }
                n++;
            }
        }
        if (changed > 0) {
            com.minephone.server.PhoneData.get(s).setDirty();
            ld.setDirty();
            for (ServerPlayer o : com.minephone.server.ServerPhone.owners(s, mine)) com.minephone.server.ServerPhone.sync(o, mine);
        }
        return n;
    }

    /** Le citoyen donne son numero au joueur (ajoute aux contacts) et retient celui du joueur. */
    static void giveNumber(ServerPlayer p, ICitizenData d) {
        MinecraftServer s = p.getServer();
        LifeData ld = LifeData.get(s);
        NpcMind m = ld.mind(d);
        if (m.phone == null || m.phone.isEmpty()) m.phone = VirtualLines.create(s, d.getName());
        card(s, d, m);
        String mine = VirtualLines.numberOf(p);
        if (mine.isEmpty()) {
            p.sendSystemMessage(Component.literal("§d" + d.getName() + " te note son numero : §f" + m.phone
                    + " §7(tu n'as pas de telephone sur toi)"));
        } else {
            m.playerNumbers.put(p.getUUID(), mine);
            VirtualLines.addContact(s, mine, m.phone, d.getName());
            p.sendSystemMessage(Component.literal("§d📱 " + d.getName() + " a ete ajoute(e) a tes contacts (" + m.phone + ")"));
        }
        ld.setDirty();
    }

    // ------------------------------------------------------------ SMS

    @Override
    public void onMessage(MinecraftServer s, String virt, String fromNum, String text) {
        Npc n = byNumber(s, virt);
        if (n == null) return;
        ServerPlayer p = playerWithNumber(s, fromNum);
        if (p == null) return;
        n.mind.playerNumbers.put(p.getUUID(), fromNum);
        n.mind.knownNames.put(p.getUUID(), p.getGameProfile().getName());
        CompletableFuture.delayedExecutor(1500 + RNG.nextInt(3000), TimeUnit.MILLISECONDS)
                .execute(() -> s.execute(() -> VirtualLines.typing(s, virt, fromNum)));
        ask(s, n, p, p.getGameProfile().getName() + " t'envoie un SMS : " + text, "sms").thenAccept(r -> {
            if (r == null) return;
            long delay = 2500 + RNG.nextInt(2500) + r.text.length() * 45L;
            CompletableFuture.delayedExecutor(delay, TimeUnit.MILLISECONDS)
                    .execute(() -> s.execute(() -> VirtualLines.sendMessage(s, virt, fromNum, r.text)));
        });
    }

    // ------------------------------------------------------------ appels

    @Override
    public void onCall(MinecraftServer s, String virt, String fromNum, ServerPlayer caller) {
        Npc n = byNumber(s, virt);
        if (n == null) { VirtualLines.hangup(s, virt); return; }
        n.mind.playerNumbers.put(caller.getUUID(), fromNum);
        int aff = n.mind.affinity(caller.getUUID());
        long t = s.overworld().getDayTime() % 24000;
        boolean night = t > 13500 && t < 23000;
        boolean picks = isOwner(caller.getUUID(), n.data) || (aff >= -20 && (!night || aff >= 40 || RNG.nextInt(100) < 30));
        long delay = 3000 + RNG.nextInt(5000);
        CompletableFuture.delayedExecutor(delay, TimeUnit.MILLISECONDS).execute(() -> s.execute(() -> {
            if (!VirtualLines.inCall(virt)) return;
            if (picks) VirtualLines.answer(s, virt);
            else if (RNG.nextBoolean()) VirtualLines.hangup(s, virt); // refuse ; sinon laisse sonner
        }));
    }

    @Override
    public void onCallActive(MinecraftServer s, String virt, String playerNum, ServerPlayer player) {
        Npc n = byNumber(s, virt);
        if (n == null) { VirtualLines.hangup(s, virt); return; }
        CallState c = new CallState();
        c.player = player.getUUID();
        c.playerNum = playerNum;
        c.busy = true;
        CALLS.put(virt, c);
        String event = n.mind.pendingCallReason != null
                ? "EVENEMENT : c'est TOI qui appelles " + player.getGameProfile().getName() + " au telephone et il/elle vient de decrocher. Raison de ton appel : " + n.mind.pendingCallReason + ". Commence la conversation."
                : "EVENEMENT : " + player.getGameProfile().getName() + " t'appelle au telephone, tu decroches. Reponds comme on decroche (allo...).";
        n.mind.pendingCallReason = null;
        ask(s, n, player, event, "appel").thenAccept(r -> s.execute(() -> sayInCall(s, virt, c, n, r)));
    }

    @Override
    public void onVoice(MinecraftServer s, String virt, ServerPlayer player, short[] pcm, int len) {
        CallState c = CALLS.get(virt);
        if (c == null || c.busy || len <= 0) return;
        long sum = 0;
        for (int i = 0; i < len; i++) sum += (long) pcm[i] * pcm[i];
        boolean loud = Math.sqrt(sum / (double) len) > 650;
        if (loud) { c.voiced++; c.silent = 0; } else if (c.voiced > 0) c.silent++;
        if (c.voiced == 0) return;
        byte[] b = new byte[len * 2];
        for (int i = 0; i < len; i++) { b[i * 2] = (byte) pcm[i]; b[i * 2 + 1] = (byte) (pcm[i] >> 8); }
        c.speech.writeBytes(b);
        boolean tooLong = c.speech.size() > 16000 * 2 * 15;
        if (c.silent >= 18 || tooLong) {
            byte[] data = c.speech.toByteArray();
            boolean enough = c.voiced >= 8;
            c.speech.reset();
            c.voiced = 0;
            c.silent = 0;
            if (!enough) return;
            c.busy = true;
            Npc n = byNumber(s, virt);
            if (n == null) return;
            AiClient.transcribe(wav(data)).whenComplete((text, err) -> s.execute(() -> {
                if (err != null || text == null || text.isBlank() || !CALLS.containsKey(virt)) { c.busy = false; return; }
                ServerPlayer p = s.getPlayerList().getPlayer(c.player);
                if (p == null) { c.busy = false; return; }
                CompoundTag h = new CompoundTag();
                h.putString("a", "heard");
                h.putInt("e", -1);
                h.putString("t", text);
                if (Net.hasMod(p)) Net.toPlayer(p, h);
                ask(s, n, p, p.getGameProfile().getName() + " te dit au telephone : " + text, "appel")
                        .thenAccept(r -> s.execute(() -> sayInCall(s, virt, c, n, r)));
            }));
        }
    }

    @Override
    public void onCallEnd(MinecraftServer s, String virt, String playerNum, String status) {
        CallState c = CALLS.remove(virt);
        Npc n = byNumber(s, virt);
        if (n != null && c != null) {
            n.mind.remember("A eu un appel telephonique avec " + n.mind.knownNames.getOrDefault(c.player, "quelqu'un"), Config.MAX_MEMORIES.get());
            LifeData.get(s).setDirty();
        }
    }

    private static void sayInCall(MinecraftServer s, String virt, CallState c, Npc n, Reply r) {
        if (!CALLS.containsKey(virt)) return;
        ServerPlayer p = s.getPlayerList().getPlayer(c.player);
        if (r == null || p == null) { c.busy = false; return; }
        String[] v = n.mind.voice(n.data.isFemale(), n.data.isChild());
        CompoundTag t = new CompoundTag();
        t.putString("a", "reply");
        t.putInt("e", -1);
        t.putBoolean("phone", true);
        t.putString("name", n.data.getName());
        t.putString("t", r.text);
        t.putString("voice", v[0]);
        t.putString("pitch", v[1]);
        t.putString("rate", v[2]);
        t.putString("pmodel", v[3]);
        t.putInt("pspk", Integer.parseInt(v[4]));
        t.putFloat("plen", Float.parseFloat(v[5]));
        if (Net.hasMod(p)) Net.toPlayer(p, t);
        else p.sendSystemMessage(Component.literal("§6📞 " + n.data.getName() + " §7» §f" + r.text));
        // le PNJ "parle" pendant ce temps : on n'ecoute pas le joueur
        long speakMs = 800 + r.text.length() * 70L;
        CompletableFuture.delayedExecutor(speakMs, TimeUnit.MILLISECONDS).execute(() -> s.execute(() -> {
            if (r.hangup) VirtualLines.hangup(s, virt);
            else c.busy = false;
        }));
    }

    // ------------------------------------------------------------ IA

    record Reply(String text, boolean hangup) {}

    static CompletableFuture<Reply> ask(MinecraftServer s, Npc n, ServerPlayer p, String userLine, String mode) {
        LifeData ld = LifeData.get(s);
        AbstractEntityCitizen e = n.data.getEntity().orElse(null);
        boolean married = p.getUUID().equals(n.mind.spouse);
        int aff = n.mind.affinity(p.getUUID());
        StringBuilder sys = new StringBuilder();
        sys.append("Tu joues un habitant vivant d'une colonie medievale-fantastique (Minecraft) qui possede un telephone portable. ")
                .append("Tu n'es PAS une IA, ne sors jamais du personnage. Francais naturel.\n");
        if (mode.equals("sms")) sys.append("CANAL : SMS. Ecris comme un vrai SMS : court (1-2 phrases), familier selon la relation, abreviations possibles, un emoji parfois.\n");
        else sys.append("CANAL : APPEL TELEPHONIQUE VOCAL. Phrases orales courtes (1-2), sans emojis ni didascalies. Tu peux decider de raccrocher quand la conversation est finie.\n");
        sys.append('\n').append(Brain.describeSelf(n.mind, n.data, e, ld, s));
        sys.append('\n').append(Ranks.prompt(n.data.getColony(), p.getUUID(), p.getGameProfile().getName()));
        if (isOwner(p.getUUID(), n.data)) sys.append(" Tu lui reponds toujours, meme si tu ne l'aimes pas.");
        sys.append("\nINTERLOCUTEUR : ").append(p.getGameProfile().getName()).append(". Relation : ")
                .append(NpcMind.relationPrompt(aff, married)).append(" (affinite ").append(aff).append("/100).\n");
        sys.append("\nREPONDS UNIQUEMENT en JSON : {\"reponse\": \"...\", \"affinite\": -10..10, \"souvenir\": \"... ou null\"")
                .append(mode.equals("appel") ? ", \"raccrocher\": true/false" : "").append("}");
        List<String[]> msgs = new ArrayList<>();
        msgs.add(new String[]{"system", sys.toString()});
        for (String r : n.mind.recent) {
            int i = r.indexOf('|');
            msgs.add(new String[]{r.substring(0, i), r.substring(i + 1)});
        }
        msgs.add(new String[]{"user", userLine});
        return AiClient.chat(msgs).handle((raw, err) -> {
            if (err != null) { ColonyLife.LOG.warn("ColonyLife telephone : erreur IA", err); return null; }
            try {
                JsonObject j = JsonParser.parseString(raw).getAsJsonObject();
                String text = j.get("reponse").getAsString();
                int delta = j.has("affinite") && j.get("affinite").isJsonPrimitive() ? Math.max(-10, Math.min(10, j.get("affinite").getAsInt())) : 0;
                String mem = j.has("souvenir") && !j.get("souvenir").isJsonNull() ? j.get("souvenir").getAsString() : null;
                boolean hang = j.has("raccrocher") && j.get("raccrocher").isJsonPrimitive() && j.get("raccrocher").getAsBoolean();
                s.execute(() -> {
                    n.mind.pushRecent("user", userLine);
                    n.mind.pushRecent("assistant", raw);
                    n.mind.addAffinity(p.getUUID(), delta);
                    n.mind.remember(mem, Config.MAX_MEMORIES.get());
                    ld.setDirty();
                });
                return new Reply(text, hang);
            } catch (Exception ex) {
                return new Reply(raw, false);
            }
        });
    }

    // ------------------------------------------------------------ besoins

    /** Previent le fondateur d'un besoin par SMS (ou appel si urgent). false si pas de telephone. */
    static boolean notifyNeed(MinecraftServer s, ServerPlayer owner, ICitizenData d, List<String> lines, String itemsData, boolean urgent) {
        String pnum = VirtualLines.numberOf(owner);
        if (pnum.isEmpty()) return false;
        directory(owner); // s'assure que le citoyen a un numero et figure dans les contacts
        LifeData ld = LifeData.get(s);
        NpcMind m = ld.mind(d);
        if (m.phone == null || VirtualLines.inCall(m.phone)) return false;
        Npc n = new Npc(d, m, LifeData.key(d));
        String virt = m.phone;
        String what = String.join(" ; ", lines);
        // La liste complete part toujours telle quelle (pas resumee par l'IA), triee par materiau, avec les icones.
        Runnable sendList = () -> CompletableFuture.delayedExecutor(1500, TimeUnit.MILLISECONDS)
                .execute(() -> s.execute(() -> VirtualLines.sendItems(s, virt, pnum, itemsData)));
        if (urgent) {
            m.pendingCallReason = "tu as un besoin URGENT pour ton travail ou ta survie et le fondateur doit s'en occuper. "
                    + "Ce qui manque : " + what + ". Resume l'essentiel a l'oral et dis-lui que tu lui envoies la liste complete par SMS.";
            if (VirtualLines.call(s, virt, pnum)) { sendList.run(); return true; }
            m.pendingCallReason = null;
        }
        ask(s, n, owner, "EVENEMENT : tu envoies un SMS au fondateur de la colonie car il te manque des choses depuis un moment : "
                + what + ". Ecris un court message d'introduction a ta facon (la liste detaillee part dans le SMS suivant, ne la recopie pas).", "sms")
                .thenAccept(r -> s.execute(() -> {
                    if (r != null) VirtualLines.sendMessage(s, virt, pnum, r.text);
                    sendList.run();
                }));
        return true;
    }

    // ------------------------------------------------------------ initiatives des PNJ

    /** Appele regulierement : un PNJ attache a un joueur peut lui ecrire ou l'appeler de lui-meme. */
    static void spontaneous(MinecraftServer s) {
        if (Config.API_KEY.get().isBlank()) return;
        LifeData ld = LifeData.get(s);
        List<ServerPlayer> players = new ArrayList<>(s.getPlayerList().getPlayers());
        Collections.shuffle(players);
        for (ServerPlayer p : players) {
            String pnum = VirtualLines.numberOf(p);
            if (pnum.isEmpty()) continue;
            List<Map.Entry<String, NpcMind>> cands = new ArrayList<>();
            for (Map.Entry<String, NpcMind> e : ld.all().entrySet()) {
                NpcMind m = e.getValue();
                if (m.phone == null || m.phone.isEmpty() || !pnum.equals(m.playerNumbers.get(p.getUUID()))) continue;
                if (m.affinity(p.getUUID()) < 40 && !p.getUUID().equals(m.spouse)) continue;
                cands.add(e);
            }
            if (cands.isEmpty()) continue;
            Map.Entry<String, NpcMind> pick = cands.get(RNG.nextInt(cands.size()));
            ICitizenData d = citizen(pick.getKey());
            if (d == null || VirtualLines.inCall(pick.getValue().phone)) continue;
            AbstractEntityCitizen ent = d.getEntity().orElse(null);
            if (ent != null && ent.level() == p.level() && ent.distanceToSqr(p) < 40 * 40) continue; // il est a cote : pas besoin du telephone
            Npc n = new Npc(d, pick.getValue(), pick.getKey());
            int roll = RNG.nextInt(100);
            if (roll < 4) {
                n.mind.pendingCallReason = "tu as envie de prendre des nouvelles, de raconter un evenement de ta journee ou de proposer quelque chose";
                if (!VirtualLines.call(s, n.mind.phone, pnum)) n.mind.pendingCallReason = null;
                return;
            }
            if (roll < 14) {
                String virt = n.mind.phone;
                ask(s, n, p, "EVENEMENT : tu decides d'envoyer spontanement un SMS a " + p.getGameProfile().getName()
                        + " (nouvelles, ragot, demande, mot doux selon la relation, quelque chose de ta journee).", "sms")
                        .thenAccept(r -> { if (r != null) s.execute(() -> VirtualLines.sendMessage(s, virt, pnum, r.text)); });
                return;
            }
        }
    }

    static byte[] wav(byte[] pcm) {
        ByteBuffer h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        h.put("RIFF".getBytes()).putInt(36 + pcm.length).put("WAVE".getBytes()).put("fmt ".getBytes())
                .putInt(16).putShort((short) 1).putShort((short) 1).putInt(16000).putInt(32000)
                .putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(pcm.length);
        byte[] out = new byte[44 + pcm.length];
        System.arraycopy(h.array(), 0, out, 0, 44);
        System.arraycopy(pcm, 0, out, 44, pcm.length);
        return out;
    }

    private PhoneLink() {}
}
