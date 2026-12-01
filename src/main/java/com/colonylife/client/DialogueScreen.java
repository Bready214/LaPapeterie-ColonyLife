package com.colonylife.client;

import com.colonylife.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** Fenetre de dialogue avec un citoyen : historique, saisie, micro, cadeau, mariage, enfant. */
public class DialogueScreen extends Screen {
    public final int entity;
    private final List<String> lines = new ArrayList<>();
    private String name = "", job = "", rel = "", partner = "";
    private int aff, kids;
    private boolean married;
    private double happy;
    private EditBox input;
    private Button propose, child;
    private int px, py, pw = 414, ph = 250;
    private int micX, micY, micW = 90, micH = 20;

    public DialogueScreen(int entity) {
        super(Component.literal("Discussion"));
        this.entity = entity;
    }

    public void update(CompoundTag t) {
        name = t.getString("name");
        job = t.getString("job");
        rel = t.getString("rel");
        partner = t.getString("partner");
        aff = t.getInt("aff");
        kids = t.getInt("kids");
        married = t.getBoolean("married");
        happy = t.getDouble("happy");
        refreshButtons();
    }

    public void add(String line) { lines.add(line); }

    private List<NeedsView.Group> needs;
    private int needsScroll;

    public void showNeeds(String data) { needs = NeedsView.parse(data); needsScroll = 0; }

    @Override
    protected void init() {
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        input = new EditBox(font, px + 8, py + ph - 50, pw - 76, 18, Component.literal("Message"));
        input.setMaxLength(300);
        input.setHint(Component.literal("Ecris ton message..."));
        addRenderableWidget(input);
        setInitialFocus(input);
        addRenderableWidget(Button.builder(Component.literal("Envoyer"), b -> send())
                .bounds(px + pw - 64, py + ph - 51, 56, 20).build());
        micX = px + 8;
        micY = py + ph - 27;
        addRenderableWidget(Button.builder(Component.literal("Suis-moi / Reste"), b -> action("follow"))
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Lui demander de te suivre, ou de rester / reprendre son travail")))
                .bounds(micX, micY, micW, 20).build());
        int x = micX + micW + 4;
        addRenderableWidget(Button.builder(Component.literal("Offrir"), b -> action("gift"))
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Offrir l'objet que tu tiens en main")))
                .bounds(x, micY, 48, 20).build());
        x += 52;
        propose = addRenderableWidget(Button.builder(Component.literal("Mariage"), b -> action("propose"))
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Demander en mariage (il faut une forte affinite)")))
                .bounds(x, micY, 56, 20).build());
        child = addRenderableWidget(Button.builder(Component.literal("Enfant"), b -> action("child"))
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Proposer d'avoir un enfant")))
                .bounds(x, micY, 56, 20).build());
        x += 60;
        addRenderableWidget(Button.builder(Component.literal("Besoins"), b -> action("needs"))
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Liste complete de ce qu'il lui manque, triee par materiau")))
                .bounds(x, micY, 52, 20).build());
        x += 56;
        addRenderableWidget(Button.builder(Component.literal("Numero"), b -> action("number"))
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Demander son numero de telephone (MinePhone)")))
                .bounds(x, micY, 52, 20).build());
        x += 56;
        addRenderableWidget(Button.builder(Component.literal("Au revoir"), b -> onClose())
                .bounds(x, micY, px + pw - 8 - x, 20).build());
        refreshButtons();
    }

    private void refreshButtons() {
        if (propose == null) return;
        propose.visible = !married;
        propose.active = aff >= 50;
        child.visible = married;
    }

    private void send() {
        String s = input.getValue().trim();
        if (s.isEmpty()) return;
        input.setValue("");
        add("§bToi : §7" + s);
        CompoundTag t = new CompoundTag();
        t.putString("a", "say");
        t.putInt("e", entity);
        t.putString("t", s);
        Net.toServer(t);
    }

    private void action(String a) {
        CompoundTag t = new CompoundTag();
        t.putString("a", a);
        t.putInt("e", entity);
        Net.toServer(t);
        if (a.equals("gift")) add("§d* Tu offres l'objet que tu tiens *");
        if (a.equals("propose")) add("§d* Tu poses un genou a terre et fais ta demande... *");
        if (a.equals("child")) add("§d* Tu proposes d'agrandir la famille *");
        if (a.equals("number")) add("§d* Tu demandes son numero *");
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { send(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int btn) {
        if (btn == 0 && needs != null && mx >= closeX && mx < closeX + 70 && my >= closeY - 2 && my < closeY + 10) {
            needs = null;
            return true;
        }
        return super.mouseClicked(mx, my, btn);
    }

    private int closeX = -999, closeY = -999;

    @Override
    public boolean mouseScrolled(double mx, double my, double d) {
        if (needs != null) { needsScroll = Math.max(0, needsScroll - (int) (d * 15)); return true; }
        return super.mouseScrolled(mx, my, d);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        g.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, 0xFF8B6B3D);
        g.fill(px, py, px + pw, py + ph, 0xF0201810);
        // en-tete
        g.drawString(font, "§6§l" + name, px + 8, py + 7, 0xFFFFFF);
        g.drawString(font, "§7" + job + (partner.isEmpty() ? "" : " §8| §7en couple avec " + partner)
                + (kids > 0 ? " §8| §7" + kids + " enfant(s)" : ""), px + 8, py + 19, 0xFFFFFF);
        String relTxt = (married ? "§d" : aff >= 50 ? "§a" : aff < 0 ? "§c" : "§e") + rel;
        g.drawString(font, relTxt, px + pw - 8 - font.width(relTxt), py + 7, 0xFFFFFF);
        // jauge d'affinite (-100..100)
        int bx = px + pw - 108, by = py + 19, bw = 100;
        g.fill(bx, by, bx + bw, by + 6, 0xFF3A3A3A);
        int mid = bx + bw / 2, fillTo = mid + aff * bw / 200;
        g.fill(Math.min(mid, fillTo), by, Math.max(mid, fillTo), by + 6, aff >= 0 ? 0xFFE0559A : 0xFFC03030);
        g.fill(mid, by - 1, mid + 1, by + 7, 0xFFFFFFFF);
        String hp = String.format("Humeur %.1f/10", happy);
        g.drawString(font, "§8" + hp, px + pw - 8 - font.width(hp), py + 28, 0xFFFFFF);
        g.fill(px + 6, py + 38, px + pw - 6, py + 39, 0xFF8B6B3D);

        // historique (les dernieres lignes qui tiennent)
        int top = py + 43, bottom = py + ph - 56;
        NeedsView.Entry hovered = null;
        if (needs != null) {
            g.drawString(font, "§e§lCe qu'il lui manque", px + 10, top, 0xFFFFFF);
            String close = "§c[x] fermer";
            int cx = px + pw - 10 - font.width(close);
            g.drawString(font, close, cx, top, 0xFFFFFF);
            closeX = cx;
            closeY = top;
            int listTop = top + 12;
            int total = NeedsView.height(font, needs, pw - 20);
            needsScroll = Math.max(0, Math.min(needsScroll, total - (bottom - listTop)));
            g.enableScissor(px + 4, listTop, px + pw - 4, bottom);
            hovered = NeedsView.render(g, font, needs, px + 10, listTop - needsScroll, pw - 20, mx, my);
            g.disableScissor();
            if (my < listTop || my >= bottom) hovered = null;
        } else {
        List<FormattedCharSequence> wrapped = new ArrayList<>();
        for (String l : lines) wrapped.addAll(font.split(Component.literal(l), pw - 20));
        if (ClientNet.THINKING.contains(entity)) {
            String dots = ".".repeat((int) (System.currentTimeMillis() / 400 % 3) + 1);
            wrapped.add(Component.literal("§7§o" + name + " reflechit" + dots).getVisualOrderText());
        }
        int max = (bottom - top) / 10;
        int start = Math.max(0, wrapped.size() - max);
        int y = top;
        for (int i = start; i < wrapped.size(); i++) { g.drawString(font, wrapped.get(i), px + 10, y, 0xFFFFFF); y += 10; }
        }

        super.render(g, mx, my, pt);
        NeedsView.tooltip(g, font, hovered, mx, my);
        String hint = "Ou parle-lui a voix haute avec Simple Voice Chat (dis son prenom ou regarde-le)";
        g.drawCenteredString(font, "§8" + hint, px + pw / 2, py + ph + 4, 0xFFFFFF);
    }

    @Override
    public void onClose() {
        CompoundTag t = new CompoundTag();
        t.putString("a", "close");
        t.putInt("e", entity);
        Net.toServer(t);
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() { return false; }

    static Minecraft mc() { return Minecraft.getInstance(); }
}
