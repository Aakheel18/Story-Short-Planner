import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** OFFLINE basic story designer: builds characters, locations, scenes and shots from ANY story text
 *  with simple rules (no AI model). Used when there is no OPENAI_API_KEY.
 *  With a key, gpt-6.2-sol does this job and gives much better results. */
public final class OfflineDesigner {
    private OfflineDesigner() {}

    static final String WOLF = "The Boy Who Cried Wolf";
    private static final String PREFIX = "Here is my story input:";

    private static final Set<String> STOP = new HashSet<>(Arrays.asList(
            "The", "A", "An", "He", "She", "They", "It", "His", "Her", "Their", "Its", "In", "On", "At", "One", "When",
            "But", "And", "As", "Then", "After", "Before", "Every", "Once", "Suddenly", "Soon", "Later", "That", "This",
            "There", "Here", "What", "Who", "Why", "How", "If", "So", "Now", "We", "I", "You", "My", "Our", "Your",
            "With", "From", "For", "Of", "To", "By", "While", "Until", "Because", "Although", "Maybe", "Please", "Yes",
            "No", "Not", "All", "Some", "Many", "Each", "Finally", "Meanwhile", "Also", "Just", "Even", "Still", "Only",
            "Never", "Always", "Nobody", "Everyone", "Someone", "Everything", "Nothing", "Monday", "Tuesday", "Wednesday",
            "Thursday", "Friday", "Saturday", "Sunday", "Days", "Day", "Night", "Morning", "Evening", "Inside", "Outside",
            "Another", "Other", "These", "Those", "Over", "Under", "Into", "Out", "Up", "Down", "Too", "Very", "Let", "Do"));

    private static final Set<String> NOT_PLACES = new HashSet<>(Arrays.asList(
            "morning", "evening", "night", "day", "end", "time", "moment", "way", "middle", "distance", "back", "face",
            "hand", "hands", "world", "air", "mood", "same", "other", "first", "last", "next", "while", "end", "top",
            "side", "edge", "dark", "light", "past", "future", "beginning", "start", "rest", "heart", "mind", "end"));

    private static final Set<String> FUNCTION = new HashSet<>(Arrays.asList(
            "and", "but", "to", "with", "when", "where", "as", "he", "she", "they", "it", "was", "were", "is", "that",
            "which", "for", "of", "in", "on", "at", "by", "from", "near", "while", "then", "so", "or", "his", "her"));

    private static final Pattern SENT_SPLIT = Pattern.compile("(?<=[.!?][\"\u201d]?)\\s+(?=[\\p{Lu}\"\u201c]|[^\\p{ASCII}])");
    private static final Pattern PLACE = Pattern.compile(
            "\\b(?:in|at|on|near|inside|outside|by|into|from|across|beside|behind|through|toward|towards)\\s+(?:the|a|an|his|her|their)\\s+(\\p{L}+(?:\\s\\p{L}+){0,2})",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern QUOTE = Pattern.compile("[\"\u201c]([^\"\u201d]{1,160})[\"\u201d]");
    private static final Pattern PREV_WORD = Pattern.compile("(\\p{L}+)[\\s\"\u201c(]*$");
    private static final Pattern NEXT_CAP = Pattern.compile("^\\s+\\p{Lu}\\p{Ll}");
    private static final Pattern CUE = Pattern.compile(
            "(?i)(named|called|friend|brother|sister|mother|father|uncle|aunt|grandmother|grandfather|teacher|boy|girl|man|woman|captain|king|queen|Dr\\.|Mr\\.|Mrs\\.|Ms\\.|Prof\\.)\\s+$");
    private static final Set<String> PLACE_PREV = new HashSet<>(Arrays.asList(
            "the", "a", "an", "of", "in", "at", "near", "from", "to", "into", "on", "by", "across", "over", "under"));
    private static final Pattern CAP = Pattern.compile("\\b\\p{Lu}\\p{Ll}+\\b");

    // ================================================================ source text
    /** Rebuild the creator's story from the chat: first message + everything the creator typed later. */
    public static String sourceFrom(List<Object> messages) {
        StringBuilder b = new StringBuilder();
        for (Object o : messages) {
            Map<String, Object> m = Json.obj(o);
            if (!"user".equals(Json.str(m.get("role")))) continue;
            String c = Json.str(m.get("content"));
            if (c.startsWith("I am ready")) continue;
            if (c.startsWith(PREFIX)) c = c.substring(PREFIX.length()).trim();
            if (b.length() > 0) b.append('\n');
            b.append(c);
        }
        String s = b.toString().trim();
        return s.isEmpty() ? WOLF : s;
    }

    private static boolean isWolf(String text) {
        String t = text.toLowerCase(Locale.ROOT);
        return t.contains("cried wolf") || t.contains("cry wolf") || t.contains("boy who cried");
    }

    // ================================================================ chat replies
    public static String chatReply(String mode, List<Object> messages, Map<String, Object> story) {
        if (mode.equals("story")) {
            String src = sourceFrom(messages);
            Map<String, Object> st = story(src);
            List<String> names = new ArrayList<>();
            for (Object c : Json.arr(st.get("characters"))) names.add(Json.str(Json.obj(c).get("name")));
            List<String> locs = new ArrayList<>();
            for (Object l : Json.arr(st.get("locations"))) locs.add(Json.str(l));
            return "(Offline basic mode: no AI key, so I use simple rules.)\nI read your story \"" + Json.str(st.get("title")) + "\".\n"
                    + "Characters I found: " + (names.isEmpty() ? "none" : String.join(", ", names)) + "\n"
                    + "Places I found: " + (locs.isEmpty() ? "none" : String.join(", ", locs)) + "\n"
                    + "Anything you type here is added to the end of your story. When you are happy, press 'Lock the story'.";
        }
        return "(Offline basic mode) I will choose a default emotion, look, audience and tone from your story. "
                + "Press 'Save intent', then you can edit every field before generating the shots.";
    }

    // ================================================================ story
    public static Map<String, Object> story(String text) {
        if (isWolf(text)) return Json.obj(Llm.sample().get("story"));

        List<String> sents = sentences(text);
        String title = titleOf(text, sents);

        // characters (rule-based: skip words after "the/in/at...", skip surnames and multi-word place names)
        Map<String, int[]> caps = new LinkedHashMap<>();   // name -> {total, mid-sentence, cue}
        for (String s : sents) {
            Matcher m = CAP.matcher(s);
            while (m.find()) {
                String w = m.group();
                if (STOP.contains(w)) continue;
                String before = s.substring(0, m.start()), after = s.substring(m.end());
                Matcher pw = PREV_WORD.matcher(before);
                String prev = pw.find() ? pw.group(1) : "";
                boolean prevCap = !prev.isEmpty() && Character.isUpperCase(prev.charAt(0)) && !STOP.contains(prev);
                if (prevCap || PLACE_PREV.contains(prev.toLowerCase(Locale.ROOT))) continue;
                boolean cue = CUE.matcher(before).find();
                boolean nextCap = NEXT_CAP.matcher(after).find();
                if (nextCap && m.start() > 0 && !cue) continue;                // e.g. "Station Nine"
                int[] c = caps.computeIfAbsent(w, k -> new int[3]);
                c[0]++;
                if (m.start() > 0) c[1]++;
                if (cue) c[2]++;
            }
        }
        List<String> names = new ArrayList<>();
        for (Map.Entry<String, int[]> e : caps.entrySet()) {
            int[] c = e.getValue();
            if (c[0] >= 2 || c[1] >= 1 || c[2] >= 1) names.add(e.getKey());
        }
        names.sort((a, b) -> (caps.get(b)[0] + 3 * caps.get(b)[2]) - (caps.get(a)[0] + 3 * caps.get(a)[2]));
        if (names.size() > 4) names = new ArrayList<>(names.subList(0, 4));

        List<Object> chars = new ArrayList<>();
        for (String n : names) {
            String desc = "";
            for (String s : sents) if (s.contains(n)) { desc = clip(s, 140); break; }
            chars.add(Json.map("name", n, "role", "Character", "description", desc));
        }
        if (chars.isEmpty()) chars.add(Json.map("name", "The protagonist", "role", "Main character", "description", clip(sents.isEmpty() ? "" : sents.get(0), 140)));

        // locations
        Map<String, Integer> locCount = new LinkedHashMap<>();
        Matcher pm = PLACE.matcher(text);
        while (pm.find()) {
            String[] w = pm.group(1).trim().split("\\s+");
            List<String> keep = new ArrayList<>();
            for (int i = 0; i < w.length; i++) {
                String lw = w[i].toLowerCase(Locale.ROOT);
                if (i > 0 && (FUNCTION.contains(lw) || lw.endsWith("ed"))) break;   // stop at a verb or small word
                keep.add(w[i]);
            }
            String place = String.join(" ", keep);
            String key = place.toLowerCase(Locale.ROOT);
            if (NOT_PLACES.contains(keep.get(keep.size() - 1).toLowerCase(Locale.ROOT)) || key.length() < 3) continue;
            locCount.merge(key, 1, Integer::sum);
        }
        List<String> locKeys = new ArrayList<>(locCount.keySet());
        locKeys.sort((a, b) -> locCount.get(b) - locCount.get(a));
        List<Object> locs = new ArrayList<>();
        for (String k : locKeys) { if (locs.size() == 3) break; locs.add(titleCase(k)); }
        if (locs.isEmpty()) locs.add("Main location");

        StringBuilder sum = new StringBuilder();
        for (int i = 0; i < Math.min(4, sents.size()); i++) sum.append(sents.get(i)).append(' ');

        return Json.map("title", title, "logline", clip(sents.isEmpty() ? title : sents.get(0), 160),
                "summary", clip(sum.toString().trim(), 520), "characters", chars, "locations", locs,
                "source_text", text);
    }

    // ================================================================ intent
    public static Map<String, Object> intent(Map<String, Object> story) {
        if (WOLF.equals(Json.str(story.get("title")))) return Json.obj(Llm.sample().get("intent"));
        String src = Json.str(story.get("source_text"));
        int words = src.isBlank() ? 150 : src.trim().split("\\s+").length;
        long dur = Math.max(20, Math.min(180, Math.round(words / 2.5 / 5.0) * 5));
        return Json.map("emotion", "Draw the audience in, build curiosity or tension in the middle, and end with a clear emotional payoff.",
                "look", "Natural cinematic look with soft, motivated lighting and a consistent colour palette.",
                "audience", "General audience", "tone", moodOf(src.isBlank() ? Json.str(story.get("summary")) : src).split(",")[0],
                "duration_sec", dur, "format", "16:9 short film");
    }

    // ================================================================ shots
    public static Map<String, Object> shots(Map<String, Object> story) {
        if (WOLF.equals(Json.str(story.get("title")))) return Json.map("scenes", Llm.sample().get("scenes"));

        String src = Json.str(story.get("source_text"));
        if (src.isBlank()) src = Json.str(story.get("summary"));
        List<String> all = sentences(src);
        all = evenlyPick(all, 30);
        int n = all.size();
        int nScenes = n <= 2 ? 1 : n <= 5 ? 2 : n <= 11 ? 3 : n <= 17 ? 4 : 5;
        String[][] titles = {{"The story"}, {"Beginning", "Ending"}, {"Beginning", "Turning point", "Ending"},
                {"Beginning", "Rising action", "Climax", "Ending"}, {"Opening", "Rising action", "Turning point", "Climax", "Resolution"}};

        List<String> names = new ArrayList<>();
        for (Object c : Json.arr(story.get("characters"))) names.add(Json.str(Json.obj(c).get("name")));
        List<String> locs = new ArrayList<>();
        for (Object l : Json.arr(story.get("locations"))) locs.add(Json.str(l));

        List<Object> scenes = new ArrayList<>();
        String lastLoc = locs.isEmpty() ? "Main location" : locs.get(0);
        for (int s = 0; s < nScenes; s++) {
            int from = s * n / nScenes, to = (s + 1) * n / nScenes;
            List<String> group = evenlyPick(new ArrayList<>(all.subList(from, to)), 6);
            String joined = String.join(" ", group).toLowerCase(Locale.ROOT);
            for (String l : locs) if (joined.contains(l.toLowerCase(Locale.ROOT))) { lastLoc = l; break; }

            List<Object> shots = new ArrayList<>();
            String sid = String.format("S%02d", s + 1);
            for (int j = 0; j < group.size(); j++) {
                String sent = group.get(j);
                String dialogue = "", speaker = "";
                Matcher q = QUOTE.matcher(sent);
                if (q.find()) {
                    dialogue = q.group(1).trim();
                    for (String nm : names) if (sent.contains(nm)) { speaker = nm; break; }
                    // "she said" / "he whispered": use the character mentioned most recently before this sentence
                    if (speaker.isEmpty() && PRONOUN.matcher(sent).find()) speaker = lastNameBefore(all, all.indexOf(sent), names);
                }
                String desc = clip(sent.replaceAll(QUOTE.pattern(), "").replaceAll("\\s+", " ").replaceAll("[,:;\\s]+$", "").trim(), 230);
                if (!speaker.isEmpty()) desc = desc.replaceFirst("^(?i)(she|he|they)\\b", speaker);
                if (desc.isBlank() || desc.length() < 4) desc = (speaker.isEmpty() ? "A character" : speaker) + " speaks, the emotion clear on their face.";
                String camera = !dialogue.isEmpty() ? "Close-up, eye level, slow push-in"
                        : j == 0 ? "Wide, eye level, static (establishing)"
                        : (j == group.size() - 1 && group.size() > 1) ? "Wide, high angle, slow pull-out"
                        : (j % 2 == 1) ? "Medium, eye level, static" : "Medium close-up, eye level, handheld";
                int words = sent.trim().split("\\s+").length;
                shots.add(Json.map("id", sid + String.format("_SH%02d", j + 1), "description", desc, "camera", camera,
                        "speaker", speaker, "dialogue", dialogue, "mood", moodOf(sent), "duration_sec", Math.max(3, Math.min(8, Math.round(words / 3.0)))));
            }
            scenes.add(Json.map("id", sid, "title", titles[nScenes - 1][s], "location", lastLoc,
                    "summary", clip(group.isEmpty() ? "" : group.get(0), 120), "shots", shots));
        }
        return Json.map("scenes", scenes);
    }

    // ================================================================ helpers
    private static final Pattern PRONOUN = Pattern.compile("(?i)\\b(she|he|they)\\s+\\p{L}+");

    private static String lastNameBefore(List<String> all, int idx, List<String> names) {
        for (int k = Math.min(idx, all.size()) - 1; k >= 0; k--) {
            String best = "";
            int pos = Integer.MAX_VALUE;
            for (String nm : names) {
                int p = all.get(k).indexOf(nm);
                if (p >= 0 && p < pos) { pos = p; best = nm; }
            }
            if (!best.isEmpty()) return best;
        }
        return "";
    }

    static List<String> sentences(String text) {
        List<String> out = new ArrayList<>();
        String[] lines = text.trim().split("\\R+");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) continue;
            if (i == 0 && lines.length > 1 && isTitleLine(line)) continue;      // first short line = title
            line = line.replaceAll("\\b(Dr|Mr|Mrs|Ms|Prof|St|Sr|Jr|Mt)\\.", "$1\u0001");     // protect "Dr." etc.
            for (String s : SENT_SPLIT.split(line)) if (!s.isBlank()) out.add(s.replace('\u0001', '.').trim());
        }
        return out;
    }

    private static boolean isTitleLine(String l) {
        return l.length() <= 60 && !l.matches(".*[.!?\"\u201d]$");
    }

    private static String titleOf(String text, List<String> sents) {
        String[] lines = text.trim().split("\\R+");
        if (lines.length > 1 && isTitleLine(lines[0].trim())) return lines[0].trim();
        if (sents.isEmpty()) return "Untitled Story";
        String[] w = sents.get(0).replaceAll("[\"\u201c\u201d.!?,]", "").split("\\s+");
        return titleCase(String.join(" ", Arrays.copyOf(w, Math.min(6, w.length))));
    }

    private static String moodOf(String s) {
        String t = s.toLowerCase(Locale.ROOT);
        String time = t.contains("night") ? "night" : t.contains("dusk") || t.contains("evening") || t.contains("sunset") ? "dusk"
                : t.contains("morning") || t.contains("dawn") ? "morning" : "";
        String mood;
        if (has(t, "fear", "scared", "danger", "storm", "dark", "attack", "scream", "terror", "monster", "blood", "chase"))
            mood = "Tense, low-key lighting";
        else if (has(t, "cry", "cried", "tears", "alone", "lost", "sad", "died", "lonely", "regret", "sorry"))
            mood = "Sad, soft cold light";
        else if (has(t, "laugh", "smile", "happy", "joy", "celebrate", "dance", "fun", "friend", "love"))
            mood = "Warm, bright, playful light";
        else mood = "Calm, natural light";
        return time.isEmpty() ? mood : mood + ", " + time;
    }

    private static boolean has(String t, String... keys) {
        for (String k : keys) if (t.contains(k)) return true;
        return false;
    }

    private static <T> List<T> evenlyPick(List<T> list, int max) {
        if (list.size() <= max) return list;
        List<T> out = new ArrayList<>();
        for (int i = 0; i < max; i++) out.add(list.get(i * list.size() / max));
        return out;
    }

    private static String clip(String s, int max) {
        s = s == null ? "" : s.trim();
        if (s.length() <= max) return s;
        int cut = s.lastIndexOf(' ', max);
        return s.substring(0, cut > max / 2 ? cut : max).trim() + "...";
    }

    private static String titleCase(String s) {
        StringBuilder b = new StringBuilder();
        for (String w : s.split("\\s+")) {
            if (w.isEmpty()) continue;
            if (b.length() > 0) b.append(' ');
            b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return b.toString();
    }
}
