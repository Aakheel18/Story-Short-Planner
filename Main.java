import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

/** Story & Shot Planner (Track 01) - BACKEND ONLY.
 *  Run this file in VS Code (Run button above main) and keep it running.
 *  The frontend (index.html, e.g. via Live Server) calls this server at http://localhost:8080 */
public class Main {
    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(Llm.env("PORT", "8080"));
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/", Main::route);
        server.setExecutor(Executors.newFixedThreadPool(8));   // model calls are slow, so use several threads
        server.start();
        System.out.println("=====================================================");
        System.out.println(" Story & Shot Planner BACKEND running on http://localhost:" + port);
        System.out.println(Llm.MOCK
                ? " MODE: OFFLINE (no OPENAI_API_KEY) -> basic rule-based designer works for any story; add a key for AI quality"
                : " MODE: LIVE   LLM=" + Llm.LLM_MODEL + "   STT=" + Llm.STT_MODEL + "   base=" + Llm.BASE);
        System.out.println(" Now open the frontend (index.html) with Live Server.");
        System.out.println("=====================================================");
    }

    // ---------------------------------------------------------------- routing
    private static void route(HttpExchange ex) throws IOException {
        cors(ex.getResponseHeaders());
        try {
            String method = ex.getRequestMethod();
            String path = ex.getRequestURI().getPath();

            if (method.equals("OPTIONS")) {                       // browser preflight (needed for cross-origin calls)
                ex.sendResponseHeaders(204, -1);
                ex.close();
                return;
            }
            if (method.equals("GET")) {
                if (path.equals("/api/status") || path.equals("/"))
                    sendJson(ex, 200, Json.map("ok", true, "mock", Llm.MOCK, "llm", Llm.LLM_MODEL, "stt", Llm.STT_MODEL));
                else sendJson(ex, 404, Json.map("error", "Not found"));
                return;
            }
            if (method.equals("POST") && path.startsWith("/api/")) {
                api(ex, path, ex.getRequestBody().readAllBytes());
                return;
            }
            sendJson(ex, 404, Json.map("error", "Not found"));
        } catch (Exception e) {
            e.printStackTrace();
            sendJson(ex, 500, Json.map("error", String.valueOf(e.getMessage())));
        }
    }

    private static void cors(Headers h) {
        h.set("Access-Control-Allow-Origin", "*");
        h.set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        h.set("Access-Control-Allow-Headers", "Content-Type, X-Filename");
    }

    private static void api(HttpExchange ex, String path, byte[] raw) throws Exception {
        // Voice upload is raw audio bytes, everything else is JSON.
        if (path.equals("/api/transcribe")) {
            String name = ex.getRequestHeaders().getFirst("X-Filename");
            sendJson(ex, 200, Json.map("text", Llm.transcribe(raw, name == null ? "voice.webm" : name)));
            return;
        }

        Map<String, Object> in = Json.obj(Json.parse(new String(raw, StandardCharsets.UTF_8)));
        List<Object> messages = Json.arr(in.get("messages"));

        switch (path) {
            // ---- Step 1 + Step 2 chats
            case "/api/chat" -> {
                boolean story = "story".equals(Json.str(in.get("mode")));
                if (Llm.MOCK) {
                    sendJson(ex, 200, Json.map("reply", OfflineDesigner.chatReply(story ? "story" : "intent", messages, Json.obj(in.get("story")))));
                    return;
                }
                String system = story ? Prompts.STORY_EDITOR
                        : Prompts.INTENT_SYSTEM.replace("{story_json}", Json.write(in.get("story")));
                sendJson(ex, 200, Json.map("reply", Llm.chat(system, messages, false, 0.7)));
            }
            case "/api/finalize-story" -> sendJson(ex, 200, Llm.MOCK
                    ? OfflineDesigner.story(OfflineDesigner.sourceFrom(messages))
                    : Llm.chatJson(Prompts.STORY_FINALIZE, messages, "story"));
            case "/api/finalize-intent" -> sendJson(ex, 200, Llm.MOCK
                    ? OfflineDesigner.intent(Json.obj(in.get("story")))
                    : Llm.chatJson(Prompts.INTENT_FINALIZE, messages, "intent"));

            // ---- Step 3: generate or revise the shot plan
            case "/api/shots" -> {
                String change = Json.str(in.get("change"));
                if (Llm.MOCK) {   // offline designer: builds shots from the story text, cannot apply free-text changes
                    Map<String, Object> res = !change.isEmpty() && in.get("scenes") != null
                            ? Json.map("scenes", in.get("scenes"), "note", "Offline mode cannot apply typed changes. Edit the table by hand, or add your API key to use the AI.")
                            : OfflineDesigner.shots(Json.obj(in.get("story")));
                    sendJson(ex, 200, res);
                    return;
                }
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
