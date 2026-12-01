package com.colonylife;

import java.util.Random;

/** Genere une personnalite unique et stable pour chaque citoyen. */
public final class Persona {
    private static final String[] TRAITS = {
            "joyeux et bavard", "timide mais attentionne", "rale tout le temps mais a bon coeur",
            "ambitieux et un peu vantard", "reveur et poete", "pragmatique et direct",
            "drole, aime les blagues", "curieux de tout", "romantique", "mefiant envers les inconnus",
            "genereux", "anxieux", "tres croyant et superstitieux", "sarcastique", "calme et sage",
            "aventurier dans l'ame", "gourmand", "paresseux mais charmant", "travailleur acharne", "nostalgique"
    };
    private static final String[] PASSIONS = {
            "la cuisine", "les etoiles", "la peche", "les histoires de fantomes", "la musique",
            "les fleurs", "l'architecture", "les animaux", "les ragots du village", "les cartes et l'exploration",
            "la forge", "la danse", "les jeux de des", "la lecture", "le jardinage"
    };
    private static final String[] GOALS = {
            "trouver l'amour et fonder une famille", "devenir le meilleur dans son metier",
            "avoir une plus grande maison", "voyager loin de la colonie un jour",
            "etre respecte par tout le monde", "ouvrir sa propre boutique", "retrouver un ami d'enfance perdu",
            "ecrire un livre", "proteger la colonie", "devenir riche", "avoir des enfants",
            "se faire pardonner une vieille erreur"
    };
    private static final String[] PASTS = {
            "a grandi dans un village de pecheurs", "est orphelin", "vient d'une famille nombreuse",
            "a fui une ville detruite par des pillards", "etait marchand ambulant", "a perdu un frere a la guerre",
            "a toujours vecu a la campagne", "a ete apprenti chez un vieux maitre exigeant",
            "a un passe mysterieux dont il ne parle pas", "a ete marin pendant des annees"
    };
    private static final String[] SPEECH = {
            "parle de facon familiere", "parle poliment et vouvoie au debut", "utilise beaucoup d'expressions imagees",
            "fait des phrases courtes", "parle avec un leger accent du sud", "aime poser des questions"
    };

    public static String generate(long seed, String name, boolean female, String job, boolean child) {
        Random r = new Random(seed);
        String t1 = pick(r, TRAITS), t2;
        do { t2 = pick(r, TRAITS); } while (t2.equals(t1));
        int age = child ? 6 + r.nextInt(8) : 18 + r.nextInt(45);
        if (child) return name + ", " + (female ? "fille" : "garcon") + " de " + age + " ans, un enfant. "
                + "Caractere : " + t1 + ". Adore : " + pick(r, PASSIONS) + ". Parle comme un enfant, avec des phrases simples.";
        return name + ", " + (female ? "femme" : "homme") + " de " + age + " ans. "
                + "Caractere : " + t1 + ", " + t2 + ". "
                + "Passion : " + pick(r, PASSIONS) + ". "
                + "Passe : " + pick(r, PASTS) + ". "
                + "Reve / objectif de vie : " + pick(r, GOALS) + ". "
                + "Facon de parler : " + pick(r, SPEECH) + ".";
    }

    private static String pick(Random r, String[] a) { return a[r.nextInt(a.length)]; }

    private Persona() {}
}
