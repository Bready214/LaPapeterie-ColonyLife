package com.colonylife;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.*;

/** Vie autonome : amities et couples entre PNJ, naissances, discussions spontanees, salutations. */
public class Social {
    private static final Random RNG = new Random();
    private static final List<Object[]> delayed = new ArrayList<>(); // {tick, Runnable}
    private static long now;

    /** Execute {@code r} dans {@code ticks} ticks (fil serveur). */
    static void later(int ticks, Runnable r) { delayed.add(new Object[]{now + ticks, r}); }
    private long lastDay = -1;
    private long lastGreet = 0;
    private long tick = 0;

    @SubscribeEvent
    public void onTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        MinecraftServer server = e.getServer();
        tick++;
        now = tick;
        if (!delayed.isEmpty()) {
            Iterator<Object[]> it = delayed.iterator();
            List<Runnable> run = new ArrayList<>();
            while (it.hasNext()) {
                Object[] d = it.next();
                if ((long) d[0] <= tick) { run.add((Runnable) d[1]); it.remove(); }
            }
            run.forEach(Runnable::run);
        }
        if (tick % 40 == 0 && Config.GREETINGS.get()) greetings(server);
        if (tick % 2400 == 0) socialize(server);
        if (tick % 6000 == 3000 && ColonyLife.PHONE) PhoneLink.spontaneous(server);
        if (tick % 1200 == 300) Needs.check(server, tick);
        if (ColonyLife.PHONE && tick % (Config.GRAM_INTERVAL_MIN.get() * 1200L) == 900) Gram.tick(server);
        if (tick % 1200 == 600 && ColonyLife.PHONE) // annuaire du fondateur tenu a jour (nouveaux habitants, nouvelle SIM)
            for (ServerPlayer p : server.getPlayerList().getPlayers()) PhoneLink.directory(p);
        long day = server.overworld().getDayTime() / 24000;
        if (lastDay < 0) lastDay = day;
        if (day != lastDay) { lastDay = day; births(server); }
    }

    private static List<AbstractEntityCitizen> living(IColony colony) {
        List<AbstractEntityCitizen> list = new ArrayList<>();
        for (ICitizenData d : colony.getCitizenManager().getCitizens())
            d.getEntity().ifPresent(en -> { if (en.isAlive()) list.add(en); });
        return list;
    }

    // ------------------------------------------------------------ amities, couples, discussions entre PNJ

    private void socialize(MinecraftServer server) {
        LifeData ld = LifeData.get(server);
        for (IColony colony : IColonyManager.getInstance().getAllColonies()) {
            List<AbstractEntityCitizen> list = living(colony);
            boolean chatted = false;
            for (int i = 0; i < list.size(); i++) {
                for (int j = i + 1; j < list.size(); j++) {
                    AbstractEntityCitizen ea = list.get(i), eb = list.get(j);
                    if (ea.distanceToSqr(eb) > 64) continue;
                    ICitizenData a = ea.getCitizenData(), b = eb.getCitizenData();
                    if (a == null || b == null) continue;
                    NpcMind ma = ld.mind(a), mb = ld.mind(b);
                    int compat = (int) (new Random(Math.min(ma.seed, mb.seed) * 31 + Math.max(ma.seed, mb.seed)).nextInt(7)) - 2;
                    int delta = compat + RNG.nextInt(2);
                    bump(ma, b.getId(), delta);
                    bump(mb, a.getId(), delta);
                    ld.setDirty();

                    int aff = Math.min(ma.npcAffinity.get(b.getId()), mb.npcAffinity.get(a.getId()));
                    if (aff >= 80 && !a.isChild() && !b.isChild() && a.getPartner() == null && b.getPartner() == null
                            && ma.spouse == null && mb.spouse == null && a.isFemale() != b.isFemale() && !a.isRelatedTo(b)) {
                        a.setPartner(b.getId());
                        b.setPartner(a.getId());
                        ma.remember("S'est mis(e) en couple avec " + b.getName(), Config.MAX_MEMORIES.get());
                        mb.remember("S'est mis(e) en couple avec " + a.getName(), Config.MAX_MEMORIES.get());
                        Brain.particles(ea, ParticleTypes.HEART, 15);
                        Brain.particles(eb, ParticleTypes.HEART, 15);
                        announce(ea, "§d❤ " + a.getName() + " et " + b.getName() + " sont maintenant en couple !");
                    }

                    if (!chatted && Moves.free(ea) && Moves.free(eb) && !Events.busy(ea) && !Events.busy(eb) && playerNear(ea, 14) && RNG.nextInt(100) < Config.AMBIENT_CHANCE.get()
                            && !Brain.isBusy(a) && !Brain.isBusy(b) && !Config.API_KEY.get().isBlank()) {
                        chatted = true;
                        ambientChat(server, ea, a, ma, eb, b, mb, aff);
                    }
                }
            }
        }
    }

    private static void bump(NpcMind m, int other, int delta) {
        m.npcAffinity.put(other, Math.max(-100, Math.min(100, m.npcAffinity.getOrDefault(other, 0) + delta)));
    }

    private void ambientChat(MinecraftServer server, AbstractEntityCitizen ea, ICitizenData a, NpcMind ma,
                             AbstractEntityCitizen eb, ICitizenData b, NpcMind mb, int aff) {
        LifeData ld = LifeData.get(server);
        String sys = "Tu ecris une tres courte scene de vie entre deux habitants d'une colonie medievale (Minecraft), en francais parle et naturel. "
                + "Ils se croisent et echangent quelques mots (ragots, travail, sentiments, projets, meteo, la colonie...). "
                + "Pas d'emojis, pas de didascalies.\n\nPERSONNAGE A :\n" + Brain.describeSelf(ma, a, ea, ld, server)
                + "\nPERSONNAGE B :\n" + Brain.describeSelf(mb, b, eb, ld, server)
                + "\nLeur relation : affinite " + aff + "/100" + (a.getPartner() != null && a.getPartner().getId() == b.getId() ? " (ils sont en couple)" : "") + ".\n"
                + "REPONDS UNIQUEMENT en JSON : {\"a\": \"phrase de A\", \"b\": \"reponse de B\", \"souvenir\": \"fait marquant ou null\"}";
        List<String[]> msgs = List.of(new String[]{"system", sys}, new String[]{"user", "Ecris l'echange."});
        AiClient.chat(msgs).whenComplete((raw, err) -> server.execute(() -> {
            if (err != null || !ea.isAlive() || !eb.isAlive()) return;
            try {
                JsonObject j = JsonParser.parseString(raw).getAsJsonObject();
                String la = j.get("a").getAsString(), lb = j.get("b").getAsString();
                int dur = 20 * 4 + (la.length() + lb.length()) * 2;
                Moves.pause(ea, dur, eb); // ils s'arretent le temps de discuter, face a face
                Moves.pause(eb, dur, ea);
                Brain.speak(ea, a, ma, la);
                delayed.add(new Object[]{tick + 40 + la.length() * 2L, (Runnable) () -> { if (eb.isAlive()) Brain.speak(eb, b, mb, lb); }});
                if (j.has("souvenir") && !j.get("souvenir").isJsonNull()) {
                    String s = j.get("souvenir").getAsString();
                    ma.remember(s, Config.MAX_MEMORIES.get());
                    mb.remember(s, Config.MAX_MEMORIES.get());
                }
            } catch (Exception ignored) {}
        }));
    }

    // ------------------------------------------------------------ naissances

    private void births(MinecraftServer server) {
        for (IColony colony : IColonyManager.getInstance().getAllColonies()) {
            for (ICitizenData a : new ArrayList<>(colony.getCitizenManager().getCitizens())) {
                ICitizenData b = a.getPartner();
                if (b == null || a.getId() > b.getId() || a.isChild() || b.isChild()) continue;
                if (a.getChildren().size() >= 4 || RNG.nextInt(100) >= Config.BIRTH_CHANCE.get()) continue;
                Optional<AbstractEntityCitizen> ea = a.getEntity();
                if (ea.isEmpty()) continue;
                ICitizenData child = Brain.spawnChild(colony, a, b.getName(), ea.get().blockPosition());
                if (child == null) continue;
                announce(ea.get(), "§d👶 " + a.getName() + " et " + b.getName() + " ont eu un enfant : " + child.getName() + " !");
                LifeData ld = LifeData.get(server);
                ld.mind(a).remember("A eu un enfant, " + child.getName() + ", avec " + b.getName(), Config.MAX_MEMORIES.get());
                ld.mind(b).remember("A eu un enfant, " + child.getName() + ", avec " + a.getName(), Config.MAX_MEMORIES.get());
                ld.setDirty();
            }
        }
    }

    // ------------------------------------------------------------ salutations spontanees

    private void greetings(MinecraftServer server) {
        if (tick - lastGreet < 20 * 30 || Config.API_KEY.get().isBlank()) return;
        LifeData ld = LifeData.get(server);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            for (AbstractEntityCitizen npc : p.level().getEntitiesOfClass(AbstractEntityCitizen.class, p.getBoundingBox().inflate(5))) {
                ICitizenData d = npc.getCitizenData();
                if (d == null || Brain.CONVS.containsKey(npc.getId()) || Brain.isBusy(d)) continue;
                NpcMind m = ld.mind(d);
                int aff = m.affinity(p.getUUID());
                boolean spouse = p.getUUID().equals(m.spouse);
                if (aff < 20 && !spouse) continue;
                long now = p.level().getGameTime();
                if (now - m.lastGreet.getOrDefault(p.getUUID(), -99999L) < 12000) continue;
                m.lastGreet.put(p.getUUID(), now);
                lastGreet = tick;
                Brain.talk(p, npc, null, "EVENEMENT : " + p.getGameProfile().getName()
                        + " passe pres de toi. Salue-le/la spontanement a ta facon (une phrase), selon votre relation et ce que tu fais.", false);
                return;
            }
        }
    }

    // ------------------------------------------------------------ outils

    private static boolean playerNear(AbstractEntityCitizen e, double r) {
        for (ServerPlayer p : ((ServerLevel) e.level()).players()) if (p.distanceToSqr(e) < r * r) return true;
        return false;
    }

    private static void announce(AbstractEntityCitizen near, String msg) {
        for (ServerPlayer p : ((ServerLevel) near.level()).players())
            if (p.distanceToSqr(near) < 96 * 96) p.sendSystemMessage(Component.literal(msg));
    }
}
