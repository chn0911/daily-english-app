package com.chn0911.dailyenglish;

/** Conservative dp-budget comparison of the old normal reader against the new chrome. */
public final class CompactPdfViewportCheck {
    private static final float A4 = 297f/210f;
    private static final int OLD_CHROME = 54+58+48+52+57; // title, mode tabs, tools, page nav, collapsed audio (minimum)
    private static final int NEW_CHROME = 48+44; // merged header, one collapsed audio row, tools hidden

    public static void main(String[] args) {
        checkPhone(360,680);
        checkPhone(412,740);
        checkPhone(320,560);
        // Back, previous, next, step-mode, pen and overflow each occupy 44dp.
        // The two-line Day/page chooser receives all remaining width.
        int controls=6*44;
        if(320-controls<56 || 360-controls<96) throw new AssertionError("Compact header lacks page chooser width");
        // Showing the optional 48dp pen toolbar is an intentional size tradeoff.
        float shown=PdfViewport.pageWidth(360,680-NEW_CHROME-48,2,A4,Float.MAX_VALUE,true,1);
        float hidden=PdfViewport.pageWidth(360,680-NEW_CHROME,2,A4,Float.MAX_VALUE,true,1);
        if(shown>hidden) throw new AssertionError("Opening tools must not increase fit width");
        // Narrow landscape may require a smaller full-page fit instead of cropping.
        float landscape=PdfViewport.pageWidth(640,300-NEW_CHROME,2,A4,Float.MAX_VALUE,true,1);
        if(landscape*A4>300-NEW_CHROME-4+0.1f) throw new AssertionError("Landscape page clips");
        System.out.println("Compact reader geometry and fit checks passed");
    }
    private static void checkPhone(int w,int h) {
        final int oldViewport=h-OLD_CHROME, newViewport=h-NEW_CHROME;
        float before=PdfViewport.pageWidth(w,oldViewport,10,A4,850,true,1);
        float after=PdfViewport.pageWidth(w,newViewport,2,A4,Float.MAX_VALUE,true,1);
        if(after<before || after>w-4+0.1f || after*A4>newViewport-4+0.1f)
            throw new AssertionError("Page fit regression at "+w+"x"+h);
        System.out.printf(java.util.Locale.ROOT,
            "%dx%d dp: viewport %d→%d dp, A4 fit width %.1f→%.1f dp (%.1f%% more page width)%n",
            w,h,oldViewport,newViewport,before,after,(after/before-1)*100);
    }
}
