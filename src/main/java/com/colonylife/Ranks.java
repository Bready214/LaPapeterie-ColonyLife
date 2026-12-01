package com.colonylife;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.colony.permissions.Rank;

import java.util.UUID;

/** Grades de la mairie MineColonies (Proprietaire, Officier, Ami, Neutre, Hostile, grades perso) vus par les habitants. */
public final class Ranks {
    public enum Level { CHEF, OFFICIER, AMI, NEUTRE, HOSTILE }

    public static Level level(IColony c, UUID player) {
        IPermissions perm = c.getPermissions();
        if (player.equals(perm.getOwner())) return Level.CHEF;
        Rank r = perm.getRank(player);
        if (r == null) return Level.NEUTRE;
        if (r.getId() == IPermissions.OWNER_RANK_ID) return Level.CHEF;
        if (r.getId() == IPermissions.OFFICER_RANK_ID || r.isColonyManager()) return Level.OFFICIER;
        if (r.isHostile() || r.getId() == IPermissions.HOSTILE_RANK_ID) return Level.HOSTILE;
        if (r.getId() == IPermissions.FRIEND_RANK_ID) return Level.AMI;
        return Level.NEUTRE;
    }

    /** Nom du grade tel qu'affiche dans la mairie (grades personnalises compris). */
    public static String name(IColony c, UUID player) {
        Level l = level(c, player);
        if (l == Level.CHEF) return "Chef (fondateur)";
        Rank r = c.getPermissions().getRank(player);
        String n = r == null ? "" : r.getName();
        return switch (n.toLowerCase(java.util.Locale.ROOT)) {
            case "officer" -> "Officier";
            case "friend" -> "Ami";
            case "neutral" -> "Neutre";
            case "hostile" -> "Hostile";
            case "" -> "Etranger";
            default -> n;
        };
    }

    /** Chef ou officier : a droit a tous les numeros, est toujours repondu, donne des ordres. */
    public static boolean isChief(UUID player, ICitizenData d) {
        Level l = level(d.getColony(), player);
        return l == Level.CHEF || l == Level.OFFICIER;
    }

    /** Consigne pour l'IA : comment traiter ce joueur selon son grade. */
    public static String prompt(IColony c, UUID player, String who) {
        String g = name(c, player);
        return "GRADE de " + who + " dans ta colonie (registre de la mairie) : " + g + ". " + switch (level(c, player)) {
            case CHEF -> "C'est le chef de la colonie : tu le respectes, tu lui obeis pour tout ordre raisonnable (meme si tu ne l'aimes pas, tu peux grogner), tu lui dois des comptes.";
            case OFFICIER -> "C'est un officier, un des responsables de la colonie : tu le respectes et tu suis ses ordres raisonnables.";
            case AMI -> "C'est un ami reconnu de la colonie : tu es accueillant, mais il n'a pas d'autorite sur toi.";
            case HOSTILE -> "Cette personne est declaree HOSTILE par la colonie : tu te mefies, tu es froid, tu refuses ses demandes et tu peux appeler les gardes.";
            default -> "C'est un visiteur sans grade : poli mais prudent, il n'a aucune autorite sur toi.";
        };
    }

    private Ranks() {}
}
