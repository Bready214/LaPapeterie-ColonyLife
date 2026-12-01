package com.colonylife;

import net.minecraftforge.common.ForgeConfigSpec;

public final class Config {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.ConfigValue<String> API_URL;
    public static final ForgeConfigSpec.ConfigValue<String> API_KEY;
    public static final ForgeConfigSpec.ConfigValue<String> MODEL;
    public static final ForgeConfigSpec.ConfigValue<String> STT_URL;
    public static final ForgeConfigSpec.ConfigValue<String> STT_MODEL;
    public static final ForgeConfigSpec.DoubleValue TALK_RADIUS;
    public static final ForgeConfigSpec.DoubleValue HEAR_RADIUS;
    public static final ForgeConfigSpec.IntValue MAX_MEMORIES;
    public static final ForgeConfigSpec.IntValue COOLDOWN_TICKS;
    public static final ForgeConfigSpec.BooleanValue GREETINGS;
    public static final ForgeConfigSpec.IntValue AMBIENT_CHANCE;
    public static final ForgeConfigSpec.IntValue GRAM_INTERVAL_MIN;
    public static final ForgeConfigSpec.IntValue GRAM_CHANCE;
    public static final ForgeConfigSpec.IntValue BIRTH_CHANCE;
    public static final ForgeConfigSpec.BooleanValue NEED_ALERTS;
    public static final ForgeConfigSpec.IntValue EVENT_INTERVAL_MIN;
    public static final ForgeConfigSpec.IntValue EVENT_CHANCE;
    public static final ForgeConfigSpec.IntValue NEED_DELAY_MIN;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("ia");
        API_URL = b.comment("Adresse compatible OpenAI (chat/completions). Groq par defaut, gratuit avec une cle.",
                        "Ollama local : http://IP:11434/v1/chat/completions")
                .define("apiUrl", "https://api.groq.com/openai/v1/chat/completions");
        API_KEY = b.comment("Cle API (Groq : https://console.groq.com/keys). Aussi reglable en jeu : /colonylife cle <cle>")
                .define("apiKey", "");
        MODEL = b.comment("Modele de discussion").define("modele", "qwen/qwen3.8-27b");
        STT_URL = b.comment("Reconnaissance vocale (Whisper compatible OpenAI)")
                .define("sttUrl", "https://api.groq.com/openai/v1/audio/transcriptions");
        STT_MODEL = b.define("sttModele", "whisper-large-v3-turbo");
        b.pop();
        b.push("discussion");
        TALK_RADIUS = b.comment("Distance max pour parler a un citoyen (blocs)").defineInRange("talkRadius", 6.0, 1.0, 32.0);
        HEAR_RADIUS = b.comment("Distance a laquelle on entend les PNJ (blocs)").defineInRange("hearRadius", 16.0, 1.0, 64.0);
        MAX_MEMORIES = b.comment("Nombre de souvenirs gardes par citoyen").defineInRange("maxMemories", 30, 5, 200);
        COOLDOWN_TICKS = b.comment("Delai minimum entre deux messages d'un joueur a l'IA (ticks)").defineInRange("cooldownTicks", 20, 0, 1200);
        b.pop();
        b.push("vie");
        GREETINGS = b.comment("Les PNJ qui t'apprecient te saluent spontanement").define("salutations", true);
        AMBIENT_CHANCE = b.comment("Chance (%) toutes les 2 min qu'un couple de PNJ proches d'un joueur discute a voix haute (utilise l'IA)")
                .defineInRange("discussionsEntrePnj", 25, 0, 100);
        BIRTH_CHANCE = b.comment("Chance (%) par jour Minecraft qu'un couple de PNJ ait un enfant (si place dans la colonie)")
                .defineInRange("naissances", 20, 0, 100);
        b.pop();
        b.push("minegram");
        GRAM_INTERVAL_MIN = b.comment("Minutes entre deux passages des habitants sur MineGram (abonnements, j aime, commentaire)").defineInRange("intervalleMin", 4, 1, 120);
        GRAM_CHANCE = b.comment("Chance (%) a chaque passage qu un habitant publie (utilise l IA)").defineInRange("chancePublication", 35, 0, 100);
        b.pop();
        b.push("evenements");
        EVENT_INTERVAL_MIN = b.comment("Toutes les combien de minutes un evenement aleatoire peut se produire (fete, dispute, reunion, veillee, ragots)")
                .defineInRange("intervalleMinutes", 8, 1, 240);
        EVENT_CHANCE = b.comment("Chance (%) qu'un evenement se produise a chaque intervalle (seulement si un joueur est pres d'une colonie)")
                .defineInRange("chance", 50, 0, 100);
        b.pop();
        b.push("besoins");
        NEED_ALERTS = b.comment("Les habitants previennent le fondateur (SMS / appel / chat) quand une demande reste bloquee")
                .define("alertes", true);
        NEED_DELAY_MIN = b.comment("Minutes avant qu'une demande non satisfaite soit signalee (appel si 3x plus long ou s'il a faim)")
                .defineInRange("delaiMinutes", 5, 1, 120);
        b.pop();
        SPEC = b.build();
    }

    private Config() {}
}
