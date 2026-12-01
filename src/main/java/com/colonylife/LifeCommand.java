package com.colonylife;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;

public final class LifeCommand {
    public static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("colonylife")
                .then(Commands.literal("cle").requires(s -> s.hasPermission(3))
                        .then(Commands.argument("cle", StringArgumentType.greedyString()).executes(c -> {
                            Config.API_KEY.set(StringArgumentType.getString(c, "cle").trim());
                            Config.API_KEY.save();
                            c.getSource().sendSuccess(() -> Component.literal("§aCle API enregistree."), true);
                            return 1;
                        })))
                .then(Commands.literal("modele").requires(s -> s.hasPermission(3))
                        .then(Commands.argument("modele", StringArgumentType.greedyString()).executes(c -> {
                            Config.MODEL.set(StringArgumentType.getString(c, "modele").trim());
                            Config.MODEL.save();
                            c.getSource().sendSuccess(() -> Component.literal("§aModele : " + Config.MODEL.get()), true);
                            return 1;
                        })))
                .then(Commands.literal("evenement").requires(s -> s.hasPermission(2))
                        .executes(c -> {
                            String r = Events.tryStart(c.getSource().getServer(), null);
                            c.getSource().sendSuccess(() -> Component.literal("§e" + r), false);
                            return 1;
                        })
                        .then(Commands.argument("type", StringArgumentType.word())
                                .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                                        java.util.Arrays.stream(Events.Type.values()).map(t -> t.name().toLowerCase()), b))
                                .executes(c -> {
                                    Events.Type t;
                                    try { t = Events.Type.valueOf(StringArgumentType.getString(c, "type").toUpperCase()); }
                                    catch (Exception ex) { c.getSource().sendFailure(Component.literal("Types : fete, dispute, reunion, veillee, ragots")); return 0; }
                                    String r = Events.tryStart(c.getSource().getServer(), t);
                                    c.getSource().sendSuccess(() -> Component.literal("§e" + r), false);
                                    return 1;
                                })))
                .then(Commands.literal("annuaire").executes(c -> {
                    if (!ColonyLife.PHONE) {
                        c.getSource().sendFailure(Component.literal("MinePhone n'est pas installe."));
                        return 0;
                    }
                    int n = PhoneLink.directory(c.getSource().getPlayerOrException());
                    if (n < 0) c.getSource().sendFailure(Component.literal("Prends ton telephone (avec une SIM) sur toi."));
                    else c.getSource().sendSuccess(() -> Component.literal("§a📱 " + n + " habitant(s) de tes colonies ajoute(s) a tes contacts."), false);
                    return Math.max(n, 0);
                }))
                .then(Commands.literal("etat").executes(c -> {
                    boolean ok = !Config.API_KEY.get().isBlank();
                    c.getSource().sendSuccess(() -> Component.literal("§eColonyLife §7- IA : " + Config.API_URL.get()
                            + " | modele " + Config.MODEL.get() + " | cle " + (ok ? "§aOK" : "§cmanquante")), false);
                    return 1;
                })));
    }

    private LifeCommand() {}
}
