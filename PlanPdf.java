import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Renders the plan JSON as the final "Shot Planner" PDF document. */
public final class PlanPdf {
    static final int ACCENT = 0xC8502D, INK = 0x1F2A30, MUTED = 0x6B6F72, SOFT = 0xFBEDE8,
            LINE = 0xE3D8D2, ZEBRA = 0xFDF8F6, WHITE = 0xFFFFFF;
    static final double M = 45;                                  // page margin (pt)
    static final double CW = SimplePdf.W - 2 * M;                // content width
    static final double BOTTOM = SimplePdf.H - 48;               // lowest y for content
    static final double SIZE = 8.5, LEAD = 11, PAD = 5;          // table cell text

    private final SimplePdf pdf = new SimplePdf();
    private final String title;
    private final boolean approved;
    private double y;
    private int pageNo = 0;

    private PlanPdf(String title, boolean approved) {
        this.title = title;
        this.approved = approved;
    }

    public static byte[] build(Map<String, Object> plan) throws IOException {
        Map<String, Object> story = Json.obj(plan.get("story"));
        Map<String, Object> intent = Json.obj(plan.get("intent"));
        List<Object> scenes = Json.arr(plan.get("scenes"));
        boolean approved = Boolean.TRUE.equals(plan.get("approved"));

        PlanPdf p = new PlanPdf(Json.str(story.get("title")), approved);
        p.pdf.title = "Shot Planner - " + p.title;
        p.cover(story, intent, scenes);
        for (Object sc : scenes) p.scene(Json.obj(sc));
        return p.pdf.toBytes();
    }

    // ---------------------------------------------------------------- pages
    private void newPage() {
        pdf.newPage();
        pageNo++;
        y = M;
        double fy = SimplePdf.H - 26;
        pdf.text(M, fy, false, 7.5, MUTED, "Shot Planner  |  " + title);
        String status = approved ? "APPROVED BY CREATOR" : "DRAFT - NOT YET APPROVED";
        pdf.text((SimplePdf.W - SimplePdf.width(status, false, 7.5)) / 2, fy, false, 7.5, approved ? ACCENT : MUTED, status);
        String pg = "Page " + pageNo;
        pdf.text(SimplePdf.W - M - SimplePdf.width(pg, false, 7.5), fy, false, 7.5, MUTED, pg);
    }

    private void cover(Map<String, Object> story, Map<String, Object> intent, List<Object> scenes) {
        newPage();
        pdf.text(M, y + 9, true, 9, ACCENT, "SHOT PLANNER");
        y += 22;
        para(Json.str(story.get("title")).isEmpty() ? "Untitled" : Json.str(story.get("title")), M, CW, true, 30, INK, 34);
        y += 4;
        para(Json.str(story.get("logline")), M, CW, false, 12, MUTED, 17);
        y += 8;
        para(Json.str(story.get("summary")), M, CW, false, 9.5, INK, 13.5);
        y += 12;

        // ---- intent box (5 columns)
        String[] labels = {"EMOTION", "LOOK", "AUDIENCE", "TONE", "LENGTH / FORMAT"};
        String[] vals = {Json.str(intent.get("emotion")), Json.str(intent.get("look")), Json.str(intent.get("audience")),
                Json.str(intent.get("tone")), Json.str(intent.get("duration_sec")) + " sec - " + Json.str(intent.get("format"))};
        double[] fr = {0.26, 0.24, 0.18, 0.16, 0.16};
        List<List<String>> lines = new ArrayList<>();
        int maxLines = 1;
        for (int i = 0; i < 5; i++) {
            List<String> l = wrap(vals[i], false, SIZE, CW * fr[i] - 2 * 7);
            lines.add(l);
            maxLines = Math.max(maxLines, l.size());
        }
        double boxH = 7 + 12 + maxLines * LEAD + 7;
        pdf.rect(M, y, CW, boxH, SOFT);
        double cx = M;
        for (int i = 0; i < 5; i++) {
            pdf.text(cx + 7, y + 7 + 8, true, 7.5, ACCENT, labels[i]);
            double ty = y + 7 + 12 + SIZE;
            for (String ln : lines.get(i)) { pdf.text(cx + 7, ty, false, SIZE, INK, ln); ty += LEAD; }
            cx += CW * fr[i];
        }
        y += boxH + 14;

        // ---- characters
        List<Object> chars = Json.arr(story.get("characters"));
        if (!chars.isEmpty()) {
            pdf.text(M, y + 7.5, true, 7.5, ACCENT, "CHARACTERS");
            y += 14;
            List<String[]> rows = new ArrayList<>();
            for (Object c : chars) {
                Map<String, Object> m = Json.obj(c);
                rows.add(new String[]{Json.str(m.get("name")), Json.str(m.get("role")), Json.str(m.get("description"))});
            }
            table(new double[]{0.12, 0.2, 0.68}, null, rows, false);
            y += 8;
        }
        List<Object> locs = Json.arr(story.get("locations"));
        if (!locs.isEmpty()) {
            pdf.text(M, y + 7.5, true, 7.5, ACCENT, "LOCATIONS");
            y += 14;
            List<String> names = new ArrayList<>();
            for (Object l : locs) names.add(Json.str(l));
            para(String.join("  |  ", names), M, CW, false, 9.5, INK, 13.5);
        }

        double total = 0;
        int shots = 0;
        for (Object sc : scenes)
            for (Object sh : Json.arr(Json.obj(sc).get("shots"))) { total += Json.num(Json.obj(sh).get("duration_sec")); shots++; }
        y += 8;
        para(scenes.size() + " scenes  |  " + shots + " shots  |  about " + (long) total + " seconds", M, CW, false, SIZE, INK, LEAD);
    }

    private void scene(Map<String, Object> sc) {
        newPage();
        para(Json.str(sc.get("id")) + "  -  " + Json.str(sc.get("title")), M, CW, true, 15, INK, 19);
        para(Json.str(sc.get("location")) + "  |  " + Json.str(sc.get("summary")), M, CW, false, 9, MUTED, 12);
        y += 6;
        List<String[]> rows = new ArrayList<>();
        for (Object o : Json.arr(sc.get("shots"))) {
            Map<String, Object> sh = Json.obj(o);
            String dlg = "";
            if (!Json.str(sh.get("dialogue")).isEmpty()) {
                String q = "\u201c" + Json.str(sh.get("dialogue")) + "\u201d";
                dlg = Json.str(sh.get("speaker")).isEmpty() ? q : Json.str(sh.get("speaker")) + ": " + q;
            }
            rows.add(new String[]{Json.str(sh.get("id")), Json.str(sh.get("description")), Json.str(sh.get("camera")),
                    dlg, Json.str(sh.get("mood")), Json.str(sh.get("duration_sec"))});
        }
        table(new double[]{0.09, 0.30, 0.16, 0.20, 0.19, 0.06},
                new String[]{"SHOT", "DESCRIPTION", "CAMERA", "DIALOGUE", "MOOD / LIGHT", "SEC"}, rows, true);
    }

    // ---------------------------------------------------------------- layout helpers
    /** Draw wrapped text at the current y, then advance y. */
    private void para(String text, double x, double w, boolean bold, double size, int color, double leading) {
        for (String ln : wrap(text, bold, size, w)) {
            pdf.text(x, y + size, bold, size, color, ln);
            y += leading;
        }
    }

    /** Table with optional header row. First column is bold. Breaks across pages and repeats the header. */
    private void table(double[] fr, String[] head, List<String[]> rows, boolean zebra) {
        if (head != null) headerRow(fr, head);
        int idx = 0;
        for (String[] row : rows) {
            List<List<String>> cells = new ArrayList<>();
            int maxLines = 1;
            for (int c = 0; c < fr.length; c++) {
                List<String> l = wrap(c < row.length ? row[c] : "", c == 0, SIZE, CW * fr[c] - 2 * PAD);
                cells.add(l);
                maxLines = Math.max(maxLines, l.size());
            }
            double h = maxLines * LEAD + 2 * PAD - (LEAD - SIZE);
            if (y + h > BOTTOM) {
                newPage();
                if (head != null) headerRow(fr, head);
            }
            if (zebra && idx % 2 == 1) pdf.rect(M, y, CW, h, ZEBRA);
            double cx = M;
            for (int c = 0; c < fr.length; c++) {
                double ty = y + PAD + SIZE;
                for (String ln : cells.get(c)) {
                    pdf.text(cx + PAD, ty, c == 0, SIZE, (!zebra && c == 1) ? ACCENT : INK, ln);
                    ty += LEAD;
                }
                cx += CW * fr[c];
            }
            y += h;
            pdf.hline(M, M + CW, y, 0.4, LINE);
            idx++;
        }
    }

    private void headerRow(double[] fr, String[] head) {
        double h = 8 + 2 * PAD;
        pdf.rect(M, y, CW, h, ACCENT);
        double cx = M;
        for (int c = 0; c < fr.length; c++) {
            pdf.text(cx + PAD, y + PAD + 7, true, 8, WHITE, head[c]);
            cx += CW * fr[c];
        }
        y += h;
    }

    /** Word-wrap using Helvetica metrics; honours \n and hard-breaks over-long words. */
    static List<String> wrap(String text, boolean bold, double size, double maxW) {
        List<String> out = new ArrayList<>();
        for (String para : (text == null ? "" : text).split("\n", -1)) {
            StringBuilder cur = new StringBuilder();
            for (String word : para.trim().split("\\s+")) {
                if (word.isEmpty()) continue;
                String trial = cur.length() == 0 ? word : cur + " " + word;
                if (SimplePdf.width(trial, bold, size) <= maxW) { cur = new StringBuilder(trial); continue; }
                if (cur.length() > 0) { out.add(cur.toString()); cur = new StringBuilder(); }
                while (SimplePdf.width(word, bold, size) > maxW && word.length() > 1) {   // hard break
                    int k = 1;
                    while (k < word.length() && SimplePdf.width(word.substring(0, k + 1), bold, size) <= maxW) k++;
                    out.add(word.substring(0, k));
                    word = word.substring(k);
                }
                cur.append(word);
            }
            out.add(cur.toString());
        }
        return out;
    }
}
