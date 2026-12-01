package com.colonylife.client;

import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import java.util.HashSet;
import java.util.Set;

/** Reception des paquets du serveur (cote client). */
public final class ClientNet {
    /** PNJ en train de "reflechir" (affiche "..." au-dessus / dans la fenetre). */
    public static final Set<Integer> THINKING = new HashSet<>();

    public static void onPacket(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        int e = t.getInt("e");
        switch (t.getString("a")) {
            case "open" -> {
                DialogueScreen s = new DialogueScreen(e);
                s.update(t);
                t.getList("hist", Tag.TAG_STRING).forEach(h -> {
                    String v = h.getAsString();
                    s.add(v.charAt(0) == 'U' ? "§b" + v.substring(1) : "§f" + v.substring(1));
                });
                mc.setScreen(s);
            }
            case "needs" -> {
                if (mc.screen instanceof DialogueScreen s && s.entity == e) {
                    if (t.getString("data").isEmpty()) s.add("§a✔ Aucun besoin en attente.");
                    else s.showNeeds(t.getString("data"));
                }
            }
            case "status" -> { if (mc.screen instanceof DialogueScreen s && s.entity == e) s.update(t); }
            case "think" -> { if (t.getBoolean("on")) THINKING.add(e); else THINKING.remove(e); }
            case "heard" -> {
                String line = "§bToi : §7" + t.getString("t");
                if (mc.screen instanceof DialogueScreen s && s.entity == e) s.add(line);
                else mc.gui.getChat().addMessage(Component.literal(line));
            }
            case "reply" -> {
                THINKING.remove(e);
                String text = t.getString("t");
                String line = (t.getBoolean("phone") ? "§6📞 " : "§6") + t.getString("name") + " §7» §f" + text;
                if (mc.screen instanceof DialogueScreen s && s.entity == e) s.add(line);
                mc.gui.getChat().addMessage(Component.literal(line));
                Tts.say(e, text, t.getString("voice"), t.getString("pitch"), t.getString("rate"), t.getString("pmodel"), t.getInt("pspk"), t.getFloat("plen"));
            }
        }
    }

    public static void toast(String msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.displayClientMessage(Component.literal("§7" + msg), true);
    }

    private ClientNet() {}
}
