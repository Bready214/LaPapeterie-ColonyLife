package com.colonylife;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Client HTTP pour toute API compatible OpenAI (Groq, Ollama, OpenRouter...). */
public final class AiClient {
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    /** messages : liste de {role, content}. Renvoie le texte (JSON) produit par le modele. */
    public static CompletableFuture<String> chat(List<String[]> messages) {
        return chatOnce(messages).handle((r, err) -> {
            if (err == null) return CompletableFuture.completedFuture(r);
            Throwable c = err.getCause() != null ? err.getCause() : err;
            String msg = String.valueOf(c.getMessage());
            if (!msg.contains("json_validate_failed")) return CompletableFuture.<String>failedFuture(c);
            // Le modele a produit un JSON abime : on recupere ce qu'il a voulu dire, sinon on reessaie une fois.
            String fixed = salvage(msg);
            return fixed != null ? CompletableFuture.completedFuture(fixed) : chatOnce(messages);
        }).thenCompose(f -> f);
    }

    /** Extrait "reponse" (et "affinite", "souvenir", "action", "emotion" si presents) d'un JSON casse. */
    static String salvage(String errorBody) {
        try {
            int i = errorBody.indexOf('{');
            JsonObject err = JsonParser.parseString(errorBody.substring(i)).getAsJsonObject().getAsJsonObject("error");
            String gen = err.get("failed_generation").getAsString();
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"reponse\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(gen);
            if (!m.find()) return null;
            JsonObject out = new JsonObject();
            out.addProperty("reponse", JsonParser.parseString("\"" + m.group(1) + "\"").getAsString());
            java.util.regex.Matcher a = java.util.regex.Pattern.compile("\"affinite\"\\s*:\\s*(-?\\d+)").matcher(gen);
            if (a.find()) out.addProperty("affinite", Integer.parseInt(a.group(1)));
            for (String k : new String[]{"souvenir", "action", "emotion"}) {
                java.util.regex.Matcher s = java.util.regex.Pattern.compile("\"" + k + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(gen);
                if (s.find()) out.addProperty(k, JsonParser.parseString("\"" + s.group(1) + "\"").getAsString());
            }
            return out.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private static CompletableFuture<String> chatOnce(List<String[]> messages) {
        JsonObject body = new JsonObject();
        body.addProperty("model", Config.MODEL.get());
        body.addProperty("temperature", 0.9);
        body.addProperty("max_tokens", 400);
        JsonObject fmt = new JsonObject();
        fmt.addProperty("type", "json_object");
        body.add("response_format", fmt);
        JsonArray arr = new JsonArray();
        for (String[] m : messages) {
            JsonObject o = new JsonObject();
            o.addProperty("role", m[0]);
            o.addProperty("content", m[1]);
            arr.add(o);
        }
        body.add("messages", arr);

        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(Config.API_URL.get()))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()));
        auth(req);
        return HTTP.sendAsync(req.build(), HttpResponse.BodyHandlers.ofString()).thenApply(resp -> {
            check(resp);
            JsonObject json = JsonParser.parseString(resp.body()).getAsJsonObject();
            String c = json.getAsJsonArray("choices").get(0).getAsJsonObject()
                    .getAsJsonObject("message").get("content").getAsString();
            int t = c.indexOf("</think>");
            return t >= 0 ? c.substring(t + 8).trim() : c;
        });
    }

    /** Transcrit un fichier WAV (voix du joueur) en texte francais. */
    public static CompletableFuture<String> transcribe(byte[] wav) { return transcribe(wav, null); }

    /** {@code hint} : mots attendus (prenoms des habitants proches) pour aider la reconnaissance. */
    public static CompletableFuture<String> transcribe(byte[] wav, String hint) {
        String boundary = "----cl" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        field(out, boundary, "model", Config.STT_MODEL.get());
        field(out, boundary, "language", "fr");
        field(out, boundary, "response_format", "json");
        if (hint != null && !hint.isBlank()) field(out, boundary, "prompt", hint);
        write(out, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"voix.wav\"\r\nContent-Type: audio/wav\r\n\r\n");
        out.writeBytes(wav);
        write(out, "\r\n--" + boundary + "--\r\n");

        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(Config.STT_URL.get()))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray()));
        auth(req);
        return HTTP.sendAsync(req.build(), HttpResponse.BodyHandlers.ofString()).thenApply(resp -> {
            check(resp);
            return JsonParser.parseString(resp.body()).getAsJsonObject().get("text").getAsString().trim();
        });
    }

    private static void field(ByteArrayOutputStream out, String b, String name, String value) {
        write(out, "--" + b + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n");
    }

    private static void write(ByteArrayOutputStream out, String s) { out.writeBytes(s.getBytes(StandardCharsets.UTF_8)); }

    private static void auth(HttpRequest.Builder req) {
        String key = Config.API_KEY.get();
        if (!key.isBlank()) req.header("Authorization", "Bearer " + key);
    }

    private static void check(HttpResponse<String> resp) {
        if (resp.statusCode() == 429) throw new IllegalStateException("quota");
        if (resp.statusCode() / 100 != 2)
            throw new IllegalStateException("HTTP " + resp.statusCode() + " : " + resp.body());
    }

    private AiClient() {}
}
