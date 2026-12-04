package com.assamconverter.scanner;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A small PDF writer for A4 pages made of JPEG pictures. The JPEGs go into the file as they are
 * (no re-compression), so the PDF stays small and every page is exactly 210 × 297 mm.
 */
final class Pdf {
    static final double MM = 72.0 / 25.4;
    static final double A4W = 210 * MM, A4H = 297 * MM;

    static final class Img {
        final byte[] jpeg; final int w, h;
        Img(byte[] jpeg, int w, int h) { this.jpeg = jpeg; this.w = w; this.h = h; }
    }

    /** a picture on a page; x, y are from the top-left corner of the page, all in points */
    static final class Place {
        final int img; final double x, y, w, h;
        Place(int img, double x, double y, double w, double h) { this.img = img; this.x = x; this.y = y; this.w = w; this.h = h; }
    }

    private final List<Img> imgs = new ArrayList<>();
    private final List<List<Place>> pages = new ArrayList<>();
    private String title = "Scan";

    void setTitle(String t) { if (t != null) title = t; }

    int addImage(byte[] jpeg, int w, int h) { imgs.add(new Img(jpeg, w, h)); return imgs.size() - 1; }

    void addPage(List<Place> places) { pages.add(places); }

    int pageCount() { return pages.size(); }

    /** Put one picture on its own A4 page, as large as fits, centred. */
    void addFullPage(int img) {
        Img i = imgs.get(img);
        double k = Math.min(A4W / i.w, A4H / i.h);
        double w = i.w * k, h = i.h * k;
        List<Place> p = new ArrayList<>();
        p.add(new Place(img, (A4W - w) / 2, (A4H - h) / 2, w, h));
        addPage(p);
    }

    private static final class Counter extends OutputStream {
        final OutputStream out; long n;
        Counter(OutputStream out) { this.out = out; }
        @Override public void write(int b) throws IOException { out.write(b); n++; }
        @Override public void write(byte[] b, int off, int len) throws IOException { out.write(b, off, len); n += len; }
        @Override public void flush() throws IOException { out.flush(); }
        @Override public void close() throws IOException { out.close(); }
        void s(String x) throws IOException { write(x.getBytes(StandardCharsets.ISO_8859_1)); }
    }

    private static String f(double v) {
        String s = String.format(Locale.US, "%.3f", v);
        s = s.replaceAll("0+$", "");
        return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
    }

    private static String pdfText(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c == '(' || c == ')' || c == '\\') b.append('\\').append(c);
            else if (c >= 32 && c < 127) b.append(c);
        }
        return b.toString();
    }

    void write(File file) throws IOException {
        int ni = imgs.size(), np = pages.size();
        // numbers: 1 catalog, 2 page tree, 3 info, images, then a page + its content for every page
        int firstImg = 4, firstPage = firstImg + ni, total = firstPage + np * 2;
        long[] off = new long[total];
        try (Counter o = new Counter(new BufferedOutputStream(new FileOutputStream(file), 1 << 16))) {
            o.s("%PDF-1.4\n");
            o.write(new byte[]{'%', (byte) 0xE2, (byte) 0xE3, (byte) 0xCF, (byte) 0xD3, '\n'});

            off[1] = o.n;
            o.s("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");

            StringBuilder kids = new StringBuilder();
            for (int p = 0; p < np; p++) kids.append(firstPage + p * 2).append(" 0 R ");
            off[2] = o.n;
            o.s("2 0 obj\n<< /Type /Pages /Kids [" + kids + "] /Count " + np + " >>\nendobj\n");

            off[3] = o.n;
            o.s("3 0 obj\n<< /Title (" + pdfText(title) + ") /Producer (AC Scanner - assamconverter.com) >>\nendobj\n");

            for (int i = 0; i < ni; i++) {
                Img im = imgs.get(i);
                off[firstImg + i] = o.n;
                o.s((firstImg + i) + " 0 obj\n<< /Type /XObject /Subtype /Image /Width " + im.w + " /Height " + im.h
                        + " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length " + im.jpeg.length + " >>\nstream\n");
                o.write(im.jpeg);
                o.s("\nendstream\nendobj\n");
            }

            for (int p = 0; p < np; p++) {
                List<Place> pl = pages.get(p);
                StringBuilder c = new StringBuilder();
                StringBuilder res = new StringBuilder();
                java.util.Set<Integer> used = new java.util.TreeSet<>();
                for (Place q : pl) {
                    double y = A4H - q.y - q.h;
                    c.append("q ").append(f(q.w)).append(" 0 0 ").append(f(q.h)).append(' ')
                     .append(f(q.x)).append(' ').append(f(y)).append(" cm /Im").append(q.img).append(" Do Q\n");
                    used.add(q.img);
                }
                for (int u : used) res.append("/Im").append(u).append(' ').append(firstImg + u).append(" 0 R ");
                byte[] content = c.toString().getBytes(StandardCharsets.ISO_8859_1);
                int pageObj = firstPage + p * 2, contObj = pageObj + 1;
                off[pageObj] = o.n;
                o.s(pageObj + " 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + f(A4W) + " " + f(A4H)
                        + "] /Resources << /XObject << " + res + ">> /ProcSet [/PDF /ImageC] >> /Contents " + contObj + " 0 R >>\nendobj\n");
                off[contObj] = o.n;
                o.s(contObj + " 0 obj\n<< /Length " + content.length + " >>\nstream\n");
                o.write(content);
                o.s("\nendstream\nendobj\n");
            }

            long xref = o.n;
            StringBuilder x = new StringBuilder("xref\n0 " + total + "\n0000000000 65535 f \n");
            for (int i = 1; i < total; i++) x.append(String.format(Locale.US, "%010d 00000 n \n", off[i]));
            o.s(x.toString());
            o.s("trailer\n<< /Size " + total + " /Root 1 0 R /Info 3 0 R >>\nstartxref\n" + xref + "\n%%EOF\n");
        }
    }
}
