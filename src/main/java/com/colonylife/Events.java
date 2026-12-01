package com.colonylife;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.ModBuildings;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.*;

/**
 * Evenements aleatoires de la vie de la colonie : fetes a la taverne, disputes et bagarres,
 * reunions publiques a la mairie, veillees de contes la nuit, ragots sur la place.
 */
public class Events {
    private static final Random RNG = new Random();

    enum Type { FETE, DISPUTE, REUNION, VEILLEE, RAGOTS }

    static final class Ev {
        Type type;
        IColony colony;
        BlockPos center;
        String place;
        final List<AbstractEntityCitizen> people = new ArrayList<>();
        long start, end, nextLine;
        boolean fight;
        int fightTicks;
        final Deque<String[]> script = new ArrayDeque<>(); // {nom, texte}
    }

    private static final List<Ev> ACTIVE = new ArrayList<>();
    private final List<Object[]> delayed = new ArrayList<>();
    private long tick;

    /** Citoyen pris dans un evenement (ne pas le faire bouger ailleurs). */
    static boolean busy(AbstractEntityCitizen e) {
        for (Ev ev : ACTIVE) if (ev.people.contains(e)) return true;
        return false;
    }

    @SubscribeEvent
    public void onTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        MinecraftServer s = e.getServer();
        tick++;
        if (!delayed.isEmpty()) {
            List<Runnable> run = new ArrayList<>();
            delayed.removeIf(d -> { if ((long) d[0] <= tick) { run.add((Runnable) d[1]); return true; } return false; });
            run.forEach(Runnable::run);
        }
        if (!ACTIVE.isEmpty()) ACTIVE.removeIf(ev -> !update(s, ev));
        int every = Config.EVENT_INTERVAL_MIN.get() * 1200;
        if (tick % every == every / 2 && RNG.nextInt(100) < Config.EVENT_CHANCE.get()) tryStart(s, null);
    }

    // ------------------------------------------------------------ demarrage

    /** Lance un evenement (type null = au hasard) dans une colonie ou un joueur est present. Renvoie un message. */
    static String tryStart(MinecraftServer s, Type forced) {
        List<IColony> cols = new ArrayList<>();
        for (IColony c : IColonyManager.getInstance().getAllColonies()) {
            for (ServerPlayer p : s.getPlayerList().getPlayers())
                if (p.level() == c.getWorld() && p.blockPosition().distSqr(c.getCenter()) < 160 * 160) { cols.add(c); break; }
        }
        if (cols.isEmpty()) return "Aucune colonie avec un joueur a proximite.";
        IColony colony = cols.get(RNG.nextInt(cols.size()));
        for (Ev ev : ACTIVE) if (ev.colony == colony) return "Un evenement est deja en cours dans cette colonie.";
        long time = colony.getWorld().getDayTime() % 24000;
        boolean night = time > 13000 && time < 23000;
        // Seulement des adultes eveilles, libres, et pas a l'autre bout du monde (mine, expedition...).
        BlockPos home = colony.getServerBuildingManager().hasTownHall()
                ? colony.getServerBuildingManager().getTownHall().getPosition() : colony.getCenter();
        List<AbstractEntityCitizen> adults = new ArrayList<>();
        for (ICitizenData d : colony.getCitizenManager().getCitizens())
            d.getEntity().ifPresent(en -> {
                if (!d.isChild() && Moves.free(en) && en.blockPosition().distSqr(home) < 96 * 96) adults.add(en);
            });
        if (adults.size() < 2) return "Pas assez d'habitants disponibles.";
        Collections.shuffle(adults);
        Type type = forced;
        if (type == null) {
            List<Type> pool = new ArrayList<>(List.of(Type.FETE, Type.FETE, Type.DISPUTE, Type.DISPUTE, Type.REUNION, Type.RAGOTS, Type.RAGOTS));
            if (night) { pool.add(Type.VEILLEE); pool.add(Type.VEILLEE); pool.remove(Type.REUNION); }
            type = pool.get(RNG.nextInt(pool.size()));
        }
        Ev ev = new Ev();
        ev.type = type;
        ev.colony = colony;
        ev.start = s.overworld().getGameTime();
        ev.nextLine = ev.start + 100;
        IBuilding tavern = colony.getServerBuildingManager().getFirstBuildingMatching(
                b -> b.getBuildingType() == ModBuildings.tavern.get() && b.getBuildingLevel() > 0);
        BlockPos hall = colony.getServerBuildingManager().hasTownHall()
                ? colony.getServerBuildingManager().getTownHall().getPosition() : colony.getCenter();
        // Les plus proches du lieu viennent : personne ne traverse toute la colonie pour une discussion.
        BlockPos spotRef = type == Type.FETE && tavern != null ? tavern.getPosition() : hall;
        if (type == Type.FETE || type == Type.REUNION || type == Type.VEILLEE)
            adults.sort(Comparator.comparingDouble(a -> a.blockPosition().distSqr(spotRef)));
        if (type == Type.RAGOTS) {
            AbstractEntityCitizen first = adults.get(0);
            adults.sort(Comparator.comparingDouble(a -> a.distanceToSqr(first)));
        }
        switch (type) {
            case FETE -> {
                ev.center = tavern != null ? tavern.getPosition() : hall;
                ev.place = tavern != null ? "a la taverne" : "sur la place de la mairie";
                ev.people.addAll(adults.subList(0, Math.min(adults.size(), 5 + RNG.nextInt(4))));
                ev.end = ev.start + 20 * 180;
            }
            case DISPUTE -> {
                AbstractEntityCitizen[] pair = worstPair(s, adults);
                ev.people.add(pair[0]);
                ev.people.add(pair[1]);
                ev.center = pair[0].blockPosition();
                ev.place = "en pleine rue";
                ev.end = ev.start + 20 * 75;
            }
            case REUNION -> {
                ev.center = hall;
                ev.place = "a la mairie";
                ev.people.addAll(adults.subList(0, Math.min(adults.size(), 4 + RNG.nextInt(5))));
                ev.end = ev.start + 20 * 150;
            }
            case VEILLEE -> {
                ev.center = hall;
                ev.place = "autour du feu, sur la place";
                ev.people.addAll(adults.subList(0, Math.min(adults.size(), 3 + RNG.nextInt(4))));
                ev.end = ev.start + 20 * 150;
            }
            case RAGOTS -> {
                ev.center = adults.get(0).blockPosition();
                ev.place = "au coin de la rue";
                ev.people.addAll(adults.subList(0, Math.min(adults.size(), 3)));
                ev.end = ev.start + 20 * 70;
            }
        }
        ACTIVE.add(ev);
        announce(s, ev, switch (type) {
            case FETE -> "§d🎉 C'est la fete " + ev.place + " de " + colony.getName() + " !";
            case DISPUTE -> "§c💢 " + name(ev.people.get(0)) + " et " + name(ev.people.get(1)) + " se disputent " + ev.place + " !";
            case REUNION -> "§e📢 Les habitants de " + colony.getName() + " se reunissent " + ev.place + ".";
            case VEILLEE -> "§9🔥 Une veillee de contes commence " + ev.place + ".";
            case RAGOTS -> "§7🗣 Quelques habitants papotent " + ev.place + "...";
        });
        writeScript(s, ev);
        return "Evenement lance : " + type + " (" + colony.getName() + ")";
    }

    private static AbstractEntityCitizen[] worstPair(MinecraftServer s, List<AbstractEntityCitizen> list) {
        LifeData ld = LifeData.get(s);
        AbstractEntityCitizen a = list.get(0), b = list.get(1);
        int worst = Integer.MAX_VALUE;
        for (int i = 0; i < Math.min(list.size(), 12); i++)
            for (int j = i + 1; j < Math.min(list.size(), 12); j++) {
                ICitizenData x = list.get(i).getCitizenData(), y = list.get(j).getCitizenData();
                if (x == null || y == null) continue;
                int v = ld.mind(x).npcAffinity.getOrDefault(y.getId(), 0) + RNG.nextInt(30);
                if (v < worst) { worst = v; a = list.get(i); b = list.get(j); }
            }
        return new AbstractEntityCitizen[]{a, b};
    }

    // ------------------------------------------------------------ deroulement

    /** false = evenement termine. */
    private boolean update(MinecraftServer s, Ev ev) {
        long now = s.overworld().getGameTime();
        ev.people.removeIf(p -> !p.isAlive());
        if (now >= ev.end || ev.people.size() < (ev.type == Type.DISPUTE ? 2 : 1)) { finish(s, ev); return false; }
        ServerLevel lvl = (ServerLevel) ev.colony.getWorld();

        // Rassemblement : chacun rejoint sa place autour du centre et reste face au groupe.
        for (int i = 0; i < ev.people.size(); i++) {
            AbstractEntityCitizen p = ev.people.get(i);
            if (Brain.CONVS.containsKey(p.getId()) || Moves.following(p)) continue;
            Vec3 spot;
            if (ev.type == Type.DISPUTE) {
                AbstractEntityCitizen other = ev.people.get(1 - Math.min(i, 1));
                spot = i == 0 ? p.position() : other.position().add(p.position().subtract(other.position()).normalize().scale(1.6));
            } else {
                double ang = 2 * Math.PI * i / ev.people.size();
                double r = ev.type == Type.FETE ? 3.0 : 2.6;
                spot = Vec3.atBottomCenterOf(ev.center).add(Math.cos(ang) * r, 0, Math.sin(ang) * r);
            }
            if (p.position().distanceToSqr(spot) > 2.5) {
                Moves.walk(p, spot, ev.type == Type.DISPUTE ? 0.8 : 0.6);
            } else {
                p.getNavigation().stop();
                p.setDeltaMovement(0, p.getDeltaMovement().y, 0);
                if (ev.type == Type.DISPUTE) p.getLookControl().setLookAt(ev.people.get(1 - Math.min(i, 1)), 30, 30);
                else p.getLookControl().setLookAt(Vec3.atCenterOf(ev.center).add(0, 0.5, 0));
            }
        }

        // Ambiance
        if (now % 30 == 0) {
            for (AbstractEntityCitizen p : ev.people) {
                switch (ev.type) {
                    case FETE -> {
                        lvl.sendParticles(ParticleTypes.NOTE, p.getX(), p.getY() + 2.2, p.getZ(), 1, 0.3, 0.2, 0.3, 1);
                        if (RNG.nextInt(3) == 0) p.getJumpControl().jump();
                        if (RNG.nextInt(4) == 0) p.swing(InteractionHand.MAIN_HAND);
                    }
                    case DISPUTE -> lvl.sendParticles(ParticleTypes.ANGRY_VILLAGER, p.getX(), p.getY() + 2.1, p.getZ(), 1, 0.2, 0.1, 0.2, 0);
                    case VEILLEE -> lvl.sendParticles(ParticleTypes.FLAME, ev.center.getX() + 0.5, ev.center.getY() + 1.2, ev.center.getZ() + 0.5, 3, 0.2, 0.1, 0.2, 0.01);
                    default -> {}
                }
            }
            if (ev.type == Type.FETE && now % 120 == 0)
                lvl.playSound(null, ev.center, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.NEUTRAL, 1.2f, 0.6f + RNG.nextFloat() * 1.2f);
        }

        // Bagarre
        if (ev.fight && ev.people.size() >= 2 && ev.fightTicks-- > 0 && now % 12 == 0) {
            AbstractEntityCitizen a = ev.people.get(RNG.nextInt(2)), b = ev.people.get(ev.people.get(0) == a ? 1 : 0);
            a.getLookControl().setLookAt(b, 30, 30);
            a.swing(InteractionHand.MAIN_HAND);
            if (a.distanceToSqr(b) < 6) {
                b.knockback(0.35, a.getX() - b.getX(), a.getZ() - b.getZ());
                if (b.getHealth() > 6 && RNG.nextInt(3) == 0) b.hurt(lvl.damageSources().mobAttack(a), 1f);
                lvl.sendParticles(ParticleTypes.CRIT, b.getX(), b.getY() + 1.2, b.getZ(), 6, 0.3, 0.3, 0.3, 0.1);
                lvl.playSound(null, b.blockPosition(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.NEUTRAL, 1f, 1f);
            }
            if (ev.fightTicks <= 0) stopFight(s, ev);
        }

        // Repliques (scenario ecrit par l'IA)
        if (now >= ev.nextLine && !ev.script.isEmpty()) {
            String[] line = ev.script.poll();
            AbstractEntityCitizen who = byName(ev, line[0]);
            if (who != null && who.getCitizenData() != null) {
                if (line[1].startsWith("[BAGARRE]")) {
                    ev.fight = true;
                    ev.fightTicks = 20 * 15;
                    announce(s, ev, "§4⚔ " + name(ev.people.get(0)) + " et " + name(ev.people.get(1)) + " en viennent aux mains !");
                    line[1] = line[1].substring(9).trim();
                }
                if (!line[1].isEmpty()) {
                    Brain.speak(who, who.getCitizenData(), LifeData.get(s).mind(who.getCitizenData()), line[1]);
                    if (ev.type == Type.DISPUTE) Brain.particles(who, ParticleTypes.ANGRY_VILLAGER, 3);
                }
            }
            ev.nextLine = now + 60 + (line[1].length() * 2L);
        }
        return true;
    }

    private void stopFight(MinecraftServer s, Ev ev) {
        ev.fight = false;
        // un garde intervient s'il y en a un pas loin
        for (AbstractEntityCitizen g : ev.colony.getWorld().getEntitiesOfClass(AbstractEntityCitizen.class,
                new net.minecraft.world.phys.AABB(ev.center).inflate(40))) {
            ICitizenData d = g.getCitizenData();
            if (d == null || ev.people.contains(g)) continue;
            String job = Brain.jobName(d);
            if (job.equals("garde") || job.equals("chevalier") || job.equals("archer")) {
                g.getNavigation().moveTo(ev.center.getX(), ev.center.getY(), ev.center.getZ(), 1.0);
                delayed.add(new Object[]{tick + 60, (Runnable) () -> {
                    if (g.isAlive()) Brain.speak(g, d, LifeData.get(s).mind(d), "Ca suffit vous deux ! Separez-vous, ou je vous enferme pour la nuit !");
                }});
                break;
            }
        }
    }

    private void finish(MinecraftServer s, Ev ev) {
        LifeData ld = LifeData.get(s);
        String mem = switch (ev.type) {
            case FETE -> "A fait la fete " + ev.place + " avec " + names(ev, 4);
            case DISPUTE -> "S'est dispute" + (ev.fight ? " et battu" : "") + " avec ";
            case REUNION -> "A participe a une reunion publique a la mairie avec " + names(ev, 4);
            case VEILLEE -> "A ecoute des contes lors d'une veillee avec " + names(ev, 4);
            case RAGOTS -> "A echange des ragots avec " + names(ev, 3);
        };
        for (AbstractEntityCitizen p : ev.people) {
            ICitizenData d = p.getCitizenData();
            if (d == null) continue;
            NpcMind m = ld.mind(d);
            if (ev.type == Type.DISPUTE) {
                AbstractEntityCitizen o = ev.people.get(ev.people.get(0) == p ? 1 : 0);
                if (o.getCitizenData() != null) {
                    m.remember(mem + o.getCitizenData().getName(), Config.MAX_MEMORIES.get());
                    m.npcAffinity.merge(o.getCitizenData().getId(), ev.fight ? -25 : -12, Integer::sum);
                }
            } else {
                m.remember(mem, Config.MAX_MEMORIES.get());
                for (AbstractEntityCitizen o : ev.people)
                    if (o != p && o.getCitizenData() != null) m.npcAffinity.merge(o.getCitizenData().getId(), ev.type == Type.FETE ? 6 : 3, Integer::sum);
            }
        }
        ld.setDirty();
        for (AbstractEntityCitizen p : ev.people) if (p.isAlive()) p.getNavigation().stop(); // chacun reprend sa journee
        if (ev.type == Type.FETE) announce(s, ev, "§d🎉 La fete " + ev.place + " se termine.");
    }

    // ------------------------------------------------------------ scenario par l'IA

    private static void writeScript(MinecraftServer s, Ev ev) {
        if (Config.API_KEY.get().isBlank()) return;
        LifeData ld = LifeData.get(s);
        StringBuilder sys = new StringBuilder("Tu ecris une scene vivante entre habitants d'une colonie medievale-fantastique (Minecraft), en francais oral et naturel, sans emojis ni didascalies.\n");
        sys.append("Lieu : ").append(ev.place).append(". Colonie : ").append(ev.colony.getName()).append(".\n");
        sys.append(switch (ev.type) {
            case FETE -> "SITUATION : une fete improvisee ! On trinque, on chante, on rit, on se taquine, on raconte des anecdotes, quelqu'un porte un toast. Ecris 7 a 9 repliques.\n";
            case DISPUTE -> "SITUATION : une dispute eclate entre les deux (vrai motif lie a leur vie : travail, jalousie, dette, bruit, voisinage, amour, ragot...). Le ton monte. "
                    + "Ecris 6 a 8 repliques en alternance. Si la dispute degenere en bagarre, commence la replique ou ca degenere par le marqueur [BAGARRE].\n";
            case REUNION -> "SITUATION : reunion publique a la mairie. Ils discutent des problemes et projets de la colonie (besoins, manque de logements, securite, travaux, fetes a organiser), certains se plaignent, d'autres proposent. Ecris 6 a 8 repliques.\n";
            case VEILLEE -> "SITUATION : veillee nocturne autour du feu. L'un raconte une histoire (legende, fantome, aventure) par morceaux, les autres reagissent (peur, rires, questions). Ecris 7 a 9 repliques.\n";
            case RAGOTS -> "SITUATION : ils echangent des ragots sur d'autres habitants ou sur le fondateur, a voix basse, avec des reactions. Ecris 5 a 6 repliques.\n";
        });
        sys.append("\nPERSONNAGES :\n");
        for (AbstractEntityCitizen p : ev.people) {
            ICitizenData d = p.getCitizenData();
            if (d == null) continue;
            sys.append("--- ").append(d.getName()).append(" ---\n").append(Brain.describeSelf(ld.mind(d), d, p, ld, s));
        }
        sys.append("\nREPONDS UNIQUEMENT en JSON : {\"lignes\": [{\"qui\": \"Prenom Nom exact\", \"texte\": \"replique courte (1-2 phrases)\"}, ...]}");
        AiClient.chat(List.of(new String[]{"system", sys.toString()}, new String[]{"user", "Ecris la scene."}))
                .whenComplete((raw, err) -> s.execute(() -> {
                    if (err != null || raw == null) return;
                    try {
                        JsonObject j = JsonParser.parseString(raw).getAsJsonObject();
                        JsonArray arr = j.getAsJsonArray("lignes");
                        for (JsonElement el : arr) {
                            JsonObject o = el.getAsJsonObject();
                            ev.script.add(new String[]{o.get("qui").getAsString(), o.get("texte").getAsString()});
                        }
                    } catch (Exception ignored) {}
                }));
    }

    // ------------------------------------------------------------ outils

    private static AbstractEntityCitizen byName(Ev ev, String name) {
        String n = name.toLowerCase(Locale.ROOT).trim();
        for (AbstractEntityCitizen p : ev.people) if (p.getCitizenData() != null && p.getCitizenData().getName().toLowerCase(Locale.ROOT).equals(n)) return p;
        for (AbstractEntityCitizen p : ev.people) {
            if (p.getCitizenData() == null) continue;
            String first = p.getCitizenData().getName().split(" ")[0].toLowerCase(Locale.ROOT);
            if (n.contains(first)) return p;
        }
        return ev.people.isEmpty() ? null : ev.people.get(RNG.nextInt(ev.people.size()));
    }

    private static String name(AbstractEntityCitizen e) {
        return e.getCitizenData() != null ? e.getCitizenData().getName() : "Quelqu'un";
    }

    private static String names(Ev ev, int max) {
        List<String> n = new ArrayList<>();
        for (AbstractEntityCitizen p : ev.people) { if (n.size() >= max) break; n.add(name(p)); }
        return String.join(", ", n);
    }

    private static void announce(MinecraftServer s, Ev ev, String msg) {
        UUID owner = ev.colony.getPermissions().getOwner();
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            boolean near = p.level() == ev.colony.getWorld() && p.blockPosition().distSqr(ev.center) < 128 * 128;
            if (near || p.getUUID().equals(owner)) p.sendSystemMessage(Component.literal(msg));
        }
    }
}
