import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** ALL model calls live here. If the hackathon API differs from the OpenAI-style format,
 *  change ONLY chat() and transcribe() in this file. */
public final class Llm {
    private Llm() {}

    /** Values from an optional .env file (KEY=VALUE per line) in the backend folder. */
    private static final Map<String, String> DOTENV = loadDotenv();

    static final String LLM_MODEL = env("LLM_MODEL", "gpt-6.2-sol");
    static final String STT_MODEL = env("STT_MODEL", "gpt-transcribe");
    static final String API_KEY = env("OPENAI_API_KEY", "");
    static final String BASE = env("OPENAI_BASE_URL", "https://api.openai.com/v1").replaceAll("/+$", "");
    /** No API key -> MOCK mode: the whole app works with the sample story (safe demo fallback). */
    static final boolean MOCK = API_KEY == null || API_KEY.isBlank();

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();

    /** The built-in wolf sample (used by the offline designer for that one story). */
    static Map<String, Object> sample() {
        try {
            return Json.obj(Json.parse(Files.readString(locate("data/sample_shot_planner.json"), StandardCharsets.UTF_8)));
        } catch (java.io.IOException e) {
            throw new RuntimeException("Cannot read sample_shot_planner.json: " + e.getMessage());
        }
    }

    /** Finds a project file even if the server was started from another folder. */
    static Path locate(String rel) {
        List<Path> bases = new ArrayList<>();
        Path cwd = Path.of("").toAbsolutePath();
        bases.add(cwd);
        if (cwd.getParent() != null) bases.add(cwd.getParent());
        try {
            Path code = Path.of(Llm.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            bases.add(code);
            if (code.getParent() != null) bases.add(code.getParent());
            if (code.getParent() != null && code.getParent().getParent() != null) bases.add(code.getParent().getParent());
        } catch (Exception ignored) { }
        for (Path b : bases) { Path p = b.resolve(rel); if (Files.exists(p)) return p; }
        String name = Path.of(rel).getFileName().toString();      // flat layout fallback
        for (Path b : bases) { Path p = b.resolve(name); if (Files.exists(p)) return p; }
        throw new RuntimeException("Cannot find '" + rel + "'. Start the server from the project folder "
                + "(the folder that contains the 'web' and 'data' folders). Current folder: " + cwd);
    }

    static String env(String k, String d) {
        String v = System.getenv(k);
        if (v == null || v.isBlank()) v = DOTENV.get(k);
        return (v == null || v.isBlank()) ? d : v;
    }

    private static Map<String, String> loadDotenv() {
        Map<String, String> m = new HashMap<>();
        try {
            for (String line : Files.readAllLines(locate(".env"), StandardCharsets.UTF_8)) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#") || !line.contains("=")) continue;
                int i = line.indexOf('=');
                String val = line.substring(i + 1).trim();
                if (val.length() >= 2 && ((val.startsWith("\"") && val.endsWith("\"")) || (val.startsWith("'") && val.endsWith("'"))))
                    val = val.substring(1, val.length() - 1);
                m.put(line.substring(0, i).trim(), val);
            }
        } catch (Exception ignored) { /* no .env file: fine */ }
        return m;
    }

    // ---------------------------------------------------------------- chat
    /** Call gpt-6.2-sol. messages = list of {"role": "user"|"assistant", "content": "..."} maps. */
    public static String chat(String system, List<Object> messages, boolean json, double temperature) throws Exception {
        List<Object> msgs = new ArrayList<>();
        msgs.add(Json.map("role", "system", "content", system));
        msgs.addAll(messages);

        Map<String, Object> body = Json.map("model", LLM_MODEL, "messages", msgs, "temperature", temperature);
        if (json) body.put("response_format", Json.map("type", "json_object"));

        HttpResponse<String> r = postJson(BASE + "/chat/completions", Json.write(body));
        if (r.statusCode() >= 400) {
            // Some models reject response_format or temperature: retry once without them.
            body.remove("response_format");
            body.remove("temperature");
            r = postJson(BASE + "/chat/completions", Json.write(body));
        }
        if (r.statusCode() >= 400) throw new RuntimeException("Model API error " + r.statusCode() + ": " + shorten(r.body()));

        Object choices = Json.obj(Json.parse(r.body())).get("choices");
        Map<String, Object> first = Json.obj(Json.arr(choices).get(0));
        return Json.str(Json.obj(first.get("message")).get("content"));
    }

    /** Get a JSON object from the model, retrying once if it is malformed.
     *  `kind` ("story" | "intent" | "shots") is only used by mock mode. */
    public static Map<String, Object> chatJson(String system, List<Object> messages, String kind) throws Exception {
        if (MOCK) {
            Map<String, Object> s = Json.obj(Json.parse(Files.readString(locate("data/sample_shot_planner.json"))));
            return switch (kind) {
                case "story" -> Json.obj(s.get("story"));
                case "intent" -> Json.obj(s.get("intent"));
                default -> Json.map("scenes", s.get("scenes"));
            };
        }
        List<Object> msgs = new ArrayList<>(messages);
        Exception last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            String raw = chat(system, msgs, true, 0.4);
            try {
                return Json.obj(Json.parseLoose(raw));
            } catch (Exception e) {
                last = e;
                msgs.add(Json.map("role", "assistant", "content", raw));
                msgs.add(Json.map("role", "user", "content", "That was not valid JSON. Return ONLY the JSON object, nothing else."));
            }
        }
        throw new RuntimeException("Model did not return valid JSON: " + (last == null ? "" : last.getMessage()));
    }

    // ---------------------------------------------------------------- voice
    /** Voice note -> text with gpt-transcribe (multipart upload). */
    public static String transcribe(byte[] audio, String filename) throws Exception {
        if (MOCK) return "(mock transcript) A bored shepherd boy lies about a wolf, until a real one comes.";

        String boundary = "----ShotPlanner" + System.nanoTime();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        String head = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"model\"\r\n\r\n" + STT_MODEL + "\r\n"
                + "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + filename.replace("\"", "") + "\"\r\n"
                + "Content-Type: application/octet-stream\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.UTF_8));
        out.write(audio);
        out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        HttpRequest req = HttpRequest.newBuilder(URI.create(BASE + "/audio/transcriptions"))
                .timeout(Duration.ofSeconds(120))
                .header("Authorization", "Bearer " + API_KEY)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray())).build();
        HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (r.statusCode() >= 400) throw new RuntimeException("Transcribe API error " + r.statusCode() + ": " + shorten(r.body()));
        return Json.str(Json.obj(Json.parse(r.body())).get("text"));
    }

    // ---------------------------------------------------------------- http
    private static HttpResponse<String> postJson(String url, String body) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(120))
                .header("Authorization", "Bearer " + API_KEY)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build();
        return HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static String shorten(String s) {
        return s.length() > 300 ? s.substring(0, 300) + "..." : s;
    }
}
