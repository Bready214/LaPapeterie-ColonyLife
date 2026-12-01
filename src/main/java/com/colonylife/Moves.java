package com.colonylife;

import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.*;

/**
 * Deplacements "logiques" : marcher vers un but sans se faire voler la place par l'IA MineColonies
 * (on ne recalcule le chemin que si le but change), s'arreter le temps d'une discussion, suivre un joueur.
 */
public class Moves {
    /** Citoyen (id entite) -> joueur suivi. */
    static final Map<Integer, UUID> FOLLOW = new HashMap<>();
    /** Citoyen -> {fin (tick), entite regardee}. */
    private static final Map<Integer, Object[]> PAUSE = new HashMap<>();
    private static long tick;

    /** Marche vers (x,y,z) ; ne relance le calcul de chemin que si necessaire. */
    static void walk(Mob m, double x, double y, double z, double speed) {
        var nav = m.getNavigation();
        BlockPos goal = BlockPos.containing(x, y, z), cur = nav.getTargetPos();
        if (nav.isDone() || cur == null || cur.distSqr(goal) > 4) nav.moveTo(x, y, z, speed);
    }

    static void walk(Mob m, Vec3 v, double speed) { walk(m, v.x, v.y, v.z, speed); }

    /** Le citoyen s'arrete {@code ticks} ticks pour parler, tourne vers {@code look}. */
    static void pause(AbstractEntityCitizen npc, int ticks, Entity look) {
        if (FOLLOW.containsKey(npc.getId())) return; // il suit deja : il parle en marchant
        PAUSE.put(npc.getId(), new Object[]{tick + ticks, look});
    }

    static boolean following(AbstractEntityCitizen npc) { return FOLLOW.containsKey(npc.getId()); }

    static boolean follow(AbstractEntityCitizen npc, ServerPlayer p) {
        if (FOLLOW.containsKey(npc.getId()) && FOLLOW.get(npc.getId()).equals(p.getUUID())) return false;
        FOLLOW.put(npc.getId(), p.getUUID());
        PAUSE.remove(npc.getId());
        Brain.CONVS.remove(npc.getId());
        return true;
    }

    static boolean unfollow(AbstractEntityCitizen npc) {
        boolean was = FOLLOW.remove(npc.getId()) != null;
        if (was) npc.getNavigation().stop(); // MineColonies reprend la main (travail, maison...)
        return was;
    }

    /** Citoyen libre pour un evenement / une scene (ni endormi, ni en train de suivre, ni en discussion). */
    static boolean free(AbstractEntityCitizen e) {
        var d = e.getCitizenData();
        return e.isAlive() && d != null && !d.isAsleep() && !e.isPassenger() && !e.isSleeping()
                && !FOLLOW.containsKey(e.getId()) && !Brain.CONVS.containsKey(e.getId());
    }

    @SubscribeEvent
    public void onTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        tick++;
        MinecraftServer s = e.getServer();
        if (!PAUSE.isEmpty()) {
            Iterator<Map.Entry<Integer, Object[]>> it = PAUSE.entrySet().iterator();
            while (it.hasNext()) {
                var en = it.next();
                Entity look = (Entity) en.getValue()[1];
                if ((long) en.getValue()[0] < tick || look == null || !look.isAlive()) { it.remove(); continue; }
                if (look.level().getEntity(en.getKey()) instanceof AbstractEntityCitizen npc && npc.isAlive()) {
                    npc.getNavigation().stop();
                    npc.setDeltaMovement(0, npc.getDeltaMovement().y, 0);
                    npc.getLookControl().setLookAt(look, 30f, 30f);
                } else it.remove();
            }
        }
        if (FOLLOW.isEmpty()) return;
        Iterator<Map.Entry<Integer, UUID>> it = FOLLOW.entrySet().iterator();
        while (it.hasNext()) {
            var en = it.next();
            ServerPlayer p = s.getPlayerList().getPlayer(en.getValue());
            if (p == null || !p.isAlive()) { it.remove(); continue; }
            if (!(p.level().getEntity(en.getKey()) instanceof AbstractEntityCitizen npc) || !npc.isAlive()) { it.remove(); continue; }
            double d = npc.distanceTo(p);
            if (d > 64) {
                it.remove();
                if (npc.getCitizenData() != null)
                    p.displayClientMessage(Component.literal("§7" + npc.getCitizenData().getName() + " t'a perdu de vue et retourne a ses occupations."), true);
                continue;
            }
            if (d > 24 && p.onGround() && !p.isFallFlying()) { // trop loin (cheval, sprint...) : il "rattrape"
                Vec3 back = p.position().subtract(p.getLookAngle().multiply(2, 0, 2));
                npc.teleportTo(back.x, p.getY(), back.z);
                npc.getNavigation().stop();
                continue;
            }
            if (d > 3.2) walk(npc, p.getX(), p.getY(), p.getZ(), d > 8 ? 1.0 : 0.7);
            else {
                npc.getNavigation().stop();
                npc.getLookControl().setLookAt(p, 30f, 30f);
            }
        }
    }
}
