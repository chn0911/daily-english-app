package com.chn0911.dailyenglish;

/** Run with javac + java, no Android runtime required. */
public final class PdfViewportCheck {
    private static final float A4 = 297f / 210f;

    public static void main(String[] args) {
        check(412, 700, 4, A4, Float.MAX_VALUE, true, 1, 404);
        check(900, 250, 4, A4, Float.MAX_VALUE, true, 1, 242 / A4);
        check(900, 250, 4, A4, Float.MAX_VALUE, false, 1, 892);
        check(1200, 1000, 10, A4, 850, false, 1, 850);
        check(1200, 1000, 4, A4, Float.MAX_VALUE, true, 1, 992 / A4);
        check(320, 480, 4, A4, Float.MAX_VALUE, true, 2, 624);
        check(320, 380, 4, A4, Float.MAX_VALUE, true, 1, 372 / A4);
        check(1, 1, 4, A4, Float.MAX_VALUE, true, 1, 1);
        check(360, 420, 10, A4, 850, true, 1, 400 / A4);
        check(412, 530, 10, A4, 850, true, 1, 510 / A4);
        check(1024, 500, 10, A4, 850, true, 1, 480 / A4);
        System.out.println("11 PDF viewport checks passed: portrait, landscape, tablet, fit width, zoom, minimum size.");
    }

    private static void check(float w, float h, float gutter, float aspect, float maxWidth,
            boolean fullPage, float zoom, float expected) {
        float actual = PdfViewport.pageWidth(w, h, gutter, aspect, maxWidth, fullPage, zoom);
        if (Math.abs(actual - expected) > 0.02f) {
            throw new AssertionError("Expected " + expected + " but got " + actual);
        }
    }
}
