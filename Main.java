import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

/** Story & Shot Planner (Track 01) - zero-dependency Java server.
 *  Run from the project root:  java -cp out Main   then open http://localhost:8080 */
public class Main {
    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(Llm.env("PORT", "8080"));
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/", Main::route);
        server.setExecutor(Executors.newFixedThreadPool(8));   // LLM calls are slow, so use several threads
        server.start();
        try {
            System.out.println("Frontend file : " + Llm.locate("web/index.html"));
            if (Llm.MOCK) System.out.println("Sample data   : " + Llm.locate("data/sample_shot_planner.json"));
        } catch (RuntimeException e) {
            System.out.println("WARNING: " + e.getMessage());
        }
        System.out.println("Story & Shot Planner running at http://localhost:" + port);
        System.out.println(Llm.MOCK ? "MOCK mode (no OPENAI_API_KEY): using the sample story The Boy Who Cried Wolf"
                : "Live mode: LLM=" + Llm.LLM_MODEL + "  STT=" + Llm.STT_MODEL + "  base=" + Llm.BASE);
    }

    // ---------------------------------------------------------------- routing
    private static void route(HttpExchange ex) throws IOException {
        try {
            String path = ex.getRequestURI().getPath();
            if (ex.getRequestMethod().equals("GET")) {
                if (path.equals("/") || path.equals("/index.html"))
                    send(ex, 200, "text/html; charset=utf-8", Files.readAllBytes(Llm.locate("web/index.html")));
                else if (path.equals("/api/status"))
                    sendJson(ex, 200, Json.map("mock", Llm.MOCK, "llm", Llm.LLM_MODEL, "stt", Llm.STT_MODEL));
                else sendJson(ex, 404, Json.map("error", "Not found"));
                return;
            }
            if (ex.getRequestMethod().equals("POST") && path.startsWith("/api/")) {
                byte[] body = ex.getRequestBody().readAllBytes();
                api(ex, path, body);
                return;
            }
            sendJson(ex, 404, Json.map("error", "Not found"));
        } catch (Exception e) {
            e.printStackTrace();
            sendJson(ex, 500, Json.map("error", String.valueOf(e.getMessage())));
        }
    }

    private static void api(HttpExchange ex, String path, byte[] raw) throws Exception {
        // Voice upload is raw audio bytes, everything else is JSON.
        if (path.equals("/api/transcribe")) {
            String name = ex.getRequestHeaders().getFirst("X-Filename");
            String text = Llm.transcribe(raw, name == null ? "voice.webm" : name);
            sendJson(ex, 200, Json.map("text", text));
            return;
        }

        Map<String, Object> in = Json.obj(Json.parse(new String(raw, StandardCharsets.UTF_8)));
        List<Object> messages = Json.arr(in.get("messages"));

        switch (path) {
            // ---- Step 1 + Step 2 chats
            case "/api/chat" -> {
                boolean story = "story".equals(Json.str(in.get("mode")));
                if (Llm.MOCK) {
                    sendJson(ex, 200, Json.map("reply", story
                            ? "(mock) A fun fable! Who is the main character, and how does it end? Press 'Lock the story' when you are happy."
                            : "(mock) What should the audience feel by the end, and do you prefer a warm storybook look or something darker? Press 'Save intent' when ready."));
                    return;
                }
                String system = story ? Prompts.STORY_EDITOR
                        : Prompts.INTENT_SYSTEM.replace("{story_json}", Json.write(in.get("story")));
                sendJson(ex, 200, Json.map("reply", Llm.chat(system, messages, false, 0.7)));
            }
            case "/api/finalize-story" ->
                    sendJson(ex, 200, Llm.chatJson(Prompts.STORY_FINALIZE, messages, "story"));
            case "/api/finalize-intent" ->
                    sendJson(ex, 200, Llm.chatJson(Prompts.INTENT_FINALIZE, messages, "intent"));

            // ---- Step 3: generate or revise the shot plan
            case "/api/shots" -> {
                String change = Json.str(in.get("change"));
                List<Object> msgs = new ArrayList<>();
                String system = Prompts.SHOT_SYSTEM;
                if (!change.isEmpty() && in.get("scenes") != null) {
                    system = Prompts.SHOT_SYSTEM + "\n" + Prompts.SHOT_REVISE;
                    msgs.add(Json.map("role", "user", "content", Json.write(Json.map(
                            "story", in.get("story"), "intent", in.get("intent"),
                            "current_plan", Json.map("scenes", in.get("scenes")), "change_request", change))));
                } else {
                    msgs.add(Json.map("role", "user", "content",
                            Json.write(Json.map("story", in.get("story"), "intent", in.get("intent")))));
                }
                sendJson(ex, 200, Llm.chatJson(system, msgs, "shots"));
            }

            // ---- Step 4: approved plan -> PDF
            case "/api/pdf" -> {
                byte[] pdf = PlanPdf.build(in);
                ex.getResponseHeaders().add("Content-Disposition", "attachment; filename=\"Shot_Planner.pdf\"");
                send(ex, 200, "application/pdf", pdf);
            }
            default -> sendJson(ex, 404, Json.map("error", "Unknown endpoint " + path));
        }
    }

    // ---------------------------------------------------------------- responses
    private static void sendJson(HttpExchange ex, int code, Object body) throws IOException {
        send(ex, code, "application/json; charset=utf-8", Json.write(body).getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange ex, int code, String type, byte[] data) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        ex.sendResponseHeaders(code, data.length);
        try (var os = ex.getResponseBody()) { os.write(data); }
    }
}
