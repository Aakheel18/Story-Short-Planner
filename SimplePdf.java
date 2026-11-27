import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Minimal PDF writer: A4 landscape pages, Helvetica / Helvetica-Bold, rectangles, lines, text.
 *  Coordinates are given from the TOP-left of the page (like screen coordinates). */
public final class SimplePdf {
    public static final double W = 841.89, H = 595.28;   // A4 landscape in points

    private static final Charset CP1252 = Charset.forName("windows-1252");
    private final List<StringBuilder> pages = new ArrayList<>();
    private StringBuilder cur;
    public String title = "";

    public void newPage() {
        cur = new StringBuilder();
        pages.add(cur);
    }

    public void rect(double x, double yTop, double w, double h, int rgb) {
        cur.append(color(rgb, "rg")).append(f(x)).append(' ').append(f(H - yTop - h)).append(' ')
                .append(f(w)).append(' ').append(f(h)).append(" re f\n");
    }

    public void hline(double x1, double x2, double yTop, double lw, int rgb) {
        cur.append(color(rgb, "RG")).append(f(lw)).append(" w ")
                .append(f(x1)).append(' ').append(f(H - yTop)).append(" m ")
                .append(f(x2)).append(' ').append(f(H - yTop)).append(" l S\n");
    }

    /** Draw text with its baseline at yBase (measured from the top). */
    public void text(double x, double yBase, boolean bold, double size, int rgb, String s) {
        cur.append("BT /").append(bold ? "F2" : "F1").append(' ').append(f(size)).append(" Tf ")
                .append(color(rgb, "rg")).append(f(x)).append(' ').append(f(H - yBase)).append(" Td ")
                .append(pdfString(s)).append(" Tj ET\n");
    }

    // ---------------------------------------------------------------- font metrics (Helvetica)
    private static final int[] HELV = {
        278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278,      // 32 - 47
        556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556,      // 48 - 63
        1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778,     // 64 - 79
        667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556,      // 80 - 95
        333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556,      // 96 - 111
        556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584            // 112 - 126
    };

    public static double width(String s, boolean bold, double size) {
        double w = 0;
        for (char c : s.toCharArray()) {
            int u;
            if (c >= 32 && c <= 126) u = HELV[c - 32];
            else if (c == '\u2018' || c == '\u2019') u = 222;
            else if (c == '\u201c' || c == '\u201d') u = 333;
            else if (c == '\u2013') u = 556;
            else if (c == '\u2014') u = 1000;
            else u = 556;
            w += u;
        }
        return w / 1000.0 * size * (bold ? 1.07 : 1.0);
    }

    // ---------------------------------------------------------------- output
    public byte[] toBytes() throws IOException {
        int n = pages.size();
        int total = 5 + 2 * n;                  // objects 1..total
        int[] off = new int[total + 1];
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write("%PDF-1.4\n".getBytes(StandardCharsets.ISO_8859_1));

        obj(out, off, 1, "<< /Type /Catalog /Pages 2 0 R >>");
        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < n; i++) kids.append(6 + 2 * i).append(" 0 R ");
        obj(out, off, 2, "<< /Type /Pages /Kids [" + kids + "] /Count " + n + " >>");
        obj(out, off, 3, "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>");
        obj(out, off, 4, "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>");
        obj(out, off, 5, "<< /Title " + pdfString(title) + " /Producer (Story and Shot Planner) >>");

        for (int i = 0; i < n; i++) {
            int pageObj = 6 + 2 * i, contentObj = 7 + 2 * i;
            obj(out, off, pageObj, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + f(W) + " " + f(H) + "] "
                    + "/Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents " + contentObj + " 0 R >>");
            byte[] data = pages.get(i).toString().getBytes(StandardCharsets.ISO_8859_1);
            off[contentObj] = out.size();
            out.write((contentObj + " 0 obj\n<< /Length " + data.length + " >>\nstream\n").getBytes(StandardCharsets.ISO_8859_1));
            out.write(data);
            out.write("\nendstream\nendobj\n".getBytes(StandardCharsets.ISO_8859_1));
        }

        int xref = out.size();
        StringBuilder x = new StringBuilder("xref\n0 " + (total + 1) + "\n0000000000 65535 f \n");
        for (int i = 1; i <= total; i++) x.append(String.format(Locale.ROOT, "%010d 00000 n \n", off[i]));
        x.append("trailer\n<< /Size ").append(total + 1).append(" /Root 1 0 R /Info 5 0 R >>\nstartxref\n")
                .append(xref).append("\n%%EOF\n");
        out.write(x.toString().getBytes(StandardCharsets.ISO_8859_1));
        return out.toByteArray();
    }

    private static void obj(ByteArrayOutputStream out, int[] off, int num, String body) throws IOException {
        off[num] = out.size();
        out.write((num + " 0 obj\n" + body + "\nendobj\n").getBytes(StandardCharsets.ISO_8859_1));
    }

    // ---------------------------------------------------------------- small helpers
    private static String f(double d) { return String.format(Locale.ROOT, "%.2f", d); }

    private static String color(int rgb, String op) {
        return String.format(Locale.ROOT, "%.3f %.3f %.3f %s ", ((rgb >> 16) & 255) / 255.0, ((rgb >> 8) & 255) / 255.0, (rgb & 255) / 255.0, op);
    }

    /** Escape a Java string as a PDF literal string in WinAnsi (cp1252). Unsupported characters become '?'. */
    static String pdfString(String s) {
        CharsetEncoder enc = CP1252.newEncoder();
        StringBuilder b = new StringBuilder("(");
        for (char c : s.toCharArray()) {
            if (c == '\t') c = ' ';
            if (c < 32) continue;
            int u = enc.canEncode(c) ? (String.valueOf(c).getBytes(CP1252)[0] & 0xFF) : '?';
            if (u == '(' || u == ')' || u == '\\') b.append('\\').append((char) u);
            else if (u < 32 || u > 126) b.append(String.format("\\%03o", u));
            else b.append((char) u);
        }
        return b.append(')').toString();
    }
}
