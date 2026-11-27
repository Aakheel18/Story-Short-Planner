# Step-by-step: run Story & Shot Planner (Java)

## Step 1. Install a JDK (one time)
You need the **JDK** (not only the JRE), version 17 or newer.
1. Open https://adoptium.net and download "Temurin 21 (LTS)" for your OS. Install it.
2. Close and reopen your terminal / Command Prompt.
3. Check it:   `java -version`   AND   `javac -version`
   Both must print a version (17 or higher). If `javac` says "not found", the JDK is not installed or not on PATH.

## Step 2. Get the project folder
Unzip `story_shot_planner_java.zip`. You must end up with exactly this structure:

    story_shot_planner_java/
      build.sh   build.bat
      src/    Main.java  Llm.java  Prompts.java  Json.java  SimplePdf.java  PlanPdf.java
      web/    index.html
      data/   sample_shot_planner.json

(If you copied the files one by one, create the folders `src`, `web`, `data` and put each file in the right one.)

## Step 3. Test in MOCK mode first (no API key needed)
Open a terminal INSIDE the `story_shot_planner_java` folder.

Windows:   double-click `build.bat`   (or run it in Command Prompt)
Mac/Linux: `chmod +x build.sh` then `./build.sh`

Or type the commands yourself:

    javac -encoding UTF-8 -d out src/*.java        (Windows: src\*.java)
    java -cp out Main

You should see:  `Story & Shot Planner running at http://localhost:8080`  and  `MOCK mode`.

## Step 4. Open the app
Go to **http://localhost:8080** in Chrome. Click through the 4 stages. Download the PDF at the end.

## Step 5. Switch to the real models (hackathon)
Stop the server (Ctrl+C), set your key, then start again.

Windows (Command Prompt):
    set OPENAI_API_KEY=your_key_here
    set OPENAI_BASE_URL=https://your-hackathon-endpoint/v1      (only if they gave a custom URL)
    build.bat

Mac/Linux:
    export OPENAI_API_KEY=your_key_here
    export OPENAI_BASE_URL=https://your-hackathon-endpoint/v1   (only if they gave a custom URL)
    ./build.sh

The startup line must say `Live mode: LLM=gpt-6.2-sol  STT=gpt-transcribe`.

## Troubleshooting
| Problem | Fix |
|---|---|
| `javac is not recognized / not found` | Install the JDK (Step 1), reopen the terminal |
| `error: invalid source release` / class version error | Your Java is older than 17. Install JDK 21 |
| `Could not find or load main class Main` | You are not in the project folder, or compile failed. Run the `javac` line again and read the errors |
| Page says `Cannot find 'web/index.html'` | Folder structure is wrong (Step 2). Start from the project folder |
| `Address already in use` | Another program uses port 8080. Run with another port: `set PORT=9090` (Windows) or `PORT=9090 ./build.sh`, open http://localhost:9090 |
| Alert: `Model API error 401` | Wrong or missing API key |
| Alert: `Model API error 404` | Wrong model name or wrong OPENAI_BASE_URL. Check the hackathon docs |
| Alert: `Model did not return valid JSON` | Click the button again. If it repeats, tell me the model's raw output |
| PDF upload does nothing | Needs internet for pdf.js. Paste the text instead |
| Microphone does not record | Allow the mic in the browser. Works on localhost only (not on an IP address) |
| Telugu/Hindi shows `?` in the PDF | Standard PDF fonts are Latin only (ask me to add a font) |

## If something still fails
Send me: (1) the output of `java -version` and `javac -version`, (2) your operating system, (3) the EXACT error text from the terminal or the browser alert.
