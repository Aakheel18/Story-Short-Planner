# Story & Shot Planner - Backend (Java) + Frontend, for VS Code

## What you have
    story_shot_planner_backend/
      src/        Main.java Llm.java Prompts.java OfflineDesigner.java Json.java SimplePdf.java PlanPdf.java   <- BACKEND
      data/       sample_shot_planner.json                                                <- sample (mock mode)
      frontend/   index.html                                                              <- FRONTEND
      .vscode/    launch.json                                                             <- Run button settings
      .env.example                                                                        <- API key template

The backend runs on  http://localhost:8080  and the frontend (Live Server) on  http://127.0.0.1:5500.
They talk to each other (CORS is already enabled).

## One-time setup
1. Install the **JDK 21**: https://adoptium.net  (then check `javac -version` in a terminal).
2. In VS Code install two extensions (it will also suggest them):
   - **Extension Pack for Java** (Microsoft)
   - **Live Server** (Ritwick Dey)

## Run it (every time)
**A. Start the backend**
1. VS Code -> File -> Open Folder -> choose `story_shot_planner_backend`.
2. Wait until the bottom bar finishes "Java: Ready" (first time can take a minute).
3. Open `src/Main.java` and click **Run** (small link above `public static void main`),
   or press F5 and choose "Run Backend (Main)".
4. The terminal must show:
       Story & Shot Planner BACKEND running on http://localhost:8080
       MODE: MOCK ...      (that is correct until you add your API key)
   Keep it running.

**B. Start the frontend**
5. Right-click `frontend/index.html` -> **Open with Live Server**. The browser opens.
6. Click through the 4 stages. In MOCK mode you will see the sample wolf story.
   If you see a red banner "Backend not reachable", do step A again.

## Works for ANY story (two modes)
| Mode | When | What you get |
|---|---|---|
| **LIVE (AI)** | `.env` has `OPENAI_API_KEY` | `gpt-6.2-sol` edits your story, asks about intent, and designs scenes and shots for ANY story. Best quality. This is the real project. |
| **OFFLINE (basic)** | no key | A rule-based designer in `OfflineDesigner.java` builds characters, places, scenes and shots from ANY text you paste. Simple, but never stuck on one story. The Boy Who Cried Wolf gets the polished sample. |

Offline mode cannot apply typed change requests ("make scene 3 darker"); edit the table by hand or use LIVE mode.

**Import a plan:** on the first screen open "Already have a shot plan (JSON)? Import it", paste a plan JSON
(for example one designed by Claude in chat), then edit, approve and download the PDF.

## Use the real models (gpt-6.2-sol and gpt-transcribe)
1. Copy `.env.example` to a new file named exactly `.env` (in the same folder).
2. Put your key:  `OPENAI_API_KEY=your_real_key`
   (and `OPENAI_BASE_URL=...` only if the hackathon gave you a custom address)
3. Stop the backend (red square in VS Code) and Run it again.
4. The terminal must now say  `MODE: LIVE  LLM=gpt-6.2-sol  STT=gpt-transcribe`.
   (If it still says OFFLINE: the `.env` file is missing, misnamed (`.env.txt`?), or the old backend is still running.)

## Without the VS Code Run button (terminal)
    javac -encoding UTF-8 -d out src/*.java        (Windows: src\*.java)
    java -cp out Main

## Backend API (what the frontend calls)
| Method and path | Purpose |
|---|---|
| GET  /api/status | Is it running, mock or live |
| POST /api/chat | Story chat (mode "story") and intent chat (mode "intent") |
| POST /api/finalize-story | Locks the story, returns story JSON |
| POST /api/finalize-intent | Returns intent JSON |
| POST /api/shots | Generates the shots, or revises them when "change" is sent |
| POST /api/transcribe | Voice note (raw audio bytes) -> text with gpt-transcribe |
| POST /api/pdf | Approved plan JSON -> Shot Planner PDF |

All model calls are in `Llm.java`. If the hackathon API differs from the OpenAI format, change only `chat()` and `transcribe()` there.

## Troubleshooting
| Problem | Fix |
|---|---|
| Red banner "Backend not reachable" | Backend is not running. Run `Main.java` (step A). Check the port is 8080 |
| Backend uses another port | Change `PORT` in `.env` AND `const API_BASE` at the top of the script in `frontend/index.html` |
| `Address already in use` | An old backend is still running. Stop it (red square in the VS Code terminal / trash icon), or change PORT. Then Run again so your NEW code and `.env` are used |
| VS Code says "JDK not found" / no Run link | Install JDK 21, then Ctrl+Shift+P -> "Java: Clean Java Language Server Workspace" -> Restart |
| `Could not find or load main class Main` | Open the folder `story_shot_planner_backend` itself (not its parent folder) |
| Alert `Model API error 401` | Wrong or missing key in `.env` |
| Alert `Model API error 404` | Wrong model name or wrong OPENAI_BASE_URL |
| Alert `Model did not return valid JSON` | Press the button again; if it repeats, send me the model's raw output |
| PDF upload does nothing | Needs internet (pdf.js). Paste the text instead |
| Microphone not recording | Allow the mic in the browser; use Live Server (localhost), not a file:// page |
| Telugu/Hindi shows `?` in the PDF | PDF uses standard Latin fonts (ask me to add a font) |

If something still fails, send me the EXACT error from the VS Code terminal or the browser popup.
