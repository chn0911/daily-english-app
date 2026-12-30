package com.chn0911.dailyenglish;

/** Pure viewport calculation shared by normal and immersive readers. */
final class PdfViewport {
    private PdfViewport() {}

    static float pageWidth(float viewportWidth, float viewportHeight, float gutter,
            float aspect, float maxWidth, boolean fitPage, float zoom) {
        float availableWidth = Math.max(1f, viewportWidth - 2 * gutter);
        float availableHeight = Math.max(1f, viewportHeight - 2 * gutter);
        float width = Math.min(availableWidth, maxWidth);
        if (fitPage) width = Math.min(width, availableHeight / Math.max(0.001f, aspect));
        return Math.max(1f, width * zoom);
    }
}
