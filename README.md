# Story & Shot Planner (Track 01) - Java version

Input -> Shape the story -> Capture intent -> Break into shots -> Shot Planner PDF (creator approves)

**Zero dependencies.** Only the JDK is needed (Java 17 or newer). No Maven, no Gradle, no libraries.

## Run
```bash
# Windows (cmd):  set OPENAI_API_KEY=your_key      Linux/Mac:  export OPENAI_API_KEY=your_key
# Optional custom endpoint: OPENAI_BASE_URL=https://...   (default https://api.openai.com/v1)
./build.sh          # Windows: build.bat
```
Open http://localhost:8080

Without OPENAI_API_KEY the app runs in **MOCK mode** with the sample story (The Boy Who Cried Wolf),
a safe fallback for demos.

Models: `gpt-6.2-sol` (all text steps) and `gpt-transcribe` (voice notes).
Override with env vars LLM_MODEL / STT_MODEL. Change port with PORT.

## Files
| File | Purpose |
|---|---|
| `src/Main.java` | HTTP server and API routes |
| `src/Llm.java` | ALL model calls. If the hackathon API differs, edit only `chat()` and `transcribe()` |
| `src/Prompts.java` | Prompts for the 3 steps |
| `src/PlanPdf.java`, `src/SimplePdf.java` | JSON -> Shot Planner PDF (own PDF writer) |
| `src/Json.java` | Small JSON parser/writer |
| `web/index.html` | The whole UI (4 stages) |
| `data/sample_shot_planner.json` | Sample plan, also used by MOCK mode |

## API
POST /api/chat, /api/finalize-story, /api/finalize-intent, /api/shots, /api/transcribe, /api/pdf; GET /api/status

## Notes
- PDF reading happens in the browser with pdf.js (loaded from cdnjs, needs internet). Pasting text always works.
- The PDF uses standard Helvetica (Latin characters only). Other scripts, for example Telugu or Hindi, show as "?" in the PDF.
- Voice recording needs the browser microphone permission (works on localhost).
