package com.colonylife.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/** Liste des besoins avec icones : "Categorie\tid*n|id*n|#texte" par ligne. */
public final class NeedsView {
    public record Entry(ItemStack stack, int count, String text) {}
    public record Group(String title, List<Entry> entries) {}

    public static List<Group> parse(String data) {
        List<Group> out = new ArrayList<>();
        for (String line : data.split("\n")) {
            int t = line.indexOf('\t');
            if (t < 0) continue;
            List<Entry> es = new ArrayList<>();
            for (String part : line.substring(t + 1).split("\\|")) {
                if (part.isEmpty()) continue;
                if (part.startsWith("#")) { es.add(new Entry(ItemStack.EMPTY, 0, part.substring(1))); continue; }
                int star = part.lastIndexOf('*');
                String id = star < 0 ? part : part.substring(0, star);
                int n;
                try { n = star < 0 ? 1 : Integer.parseInt(part.substring(star + 1)); } catch (Exception e) { n = 1; }
                Item it = ResourceLocation.isValidResourceLocation(id) ? ForgeRegistries.ITEMS.getValue(new ResourceLocation(id)) : null;
                es.add(it == null ? new Entry(ItemStack.EMPTY, n, id) : new Entry(new ItemStack(it), n, null));
            }
            out.add(new Group(line.substring(0, t), es));
        }
        return out;
    }

    public static int height(Font font, List<Group> groups, int width) {
        int perRow = Math.max(1, width / 20), h = 0;
        for (Group g : groups) {
            h += 11;
            int icons = 0;
            for (Entry e : g.entries) if (e.text == null) icons++; else h += font.split(Component.literal(e.text), width).size() * 9 + 1;
            h += ((icons + perRow - 1) / perRow) * 20 + 4;
        }
        return h;
    }

    public static Entry render(GuiGraphics g, Font font, List<Group> groups, int x, int y, int width, int mx, int my) {
        int perRow = Math.max(1, width / 20);
        Entry hover = null;
        int cy = y;
        for (Group grp : groups) {
            g.drawString(font, "§6" + grp.title, x, cy, 0xFFFFFF);
            cy += 11;
            int i = 0;
            for (Entry e : grp.entries) {
                if (e.text != null) continue;
                int ix = x + (i % perRow) * 20, iy = cy + (i / perRow) * 20;
                g.fill(ix, iy, ix + 18, iy + 18, 0xFF3A2E1E);
                g.renderItem(e.stack, ix + 1, iy + 1);
                String c = e.count >= 1000 ? (e.count / 1000) + "k" : String.valueOf(e.count);
                g.pose().pushPose();
                g.pose().translate(0, 0, 200);
                g.drawString(font, c, ix + 18 - font.width(c), iy + 10, 0xFFFFFFFF, true);
                g.pose().popPose();
                if (mx >= ix && mx < ix + 18 && my >= iy && my < iy + 18) hover = e;
                i++;
            }
            cy += ((i + perRow - 1) / perRow) * 20;
            for (Entry e : grp.entries) {
                if (e.text == null) continue;
                for (var l : font.split(Component.literal("• " + e.text), width)) { g.drawString(font, l, x, cy, 0xFFFFFFFF); cy += 9; }
                cy += 1;
            }
            cy += 4;
        }
        return hover;
    }

    public static void tooltip(GuiGraphics g, Font font, Entry e, int mx, int my) {
        if (e == null || e.stack.isEmpty()) return;
        g.renderTooltip(font, Component.literal(e.count + " x ").append(e.stack.getHoverName()), mx, my);
    }

    private NeedsView() {}
}
