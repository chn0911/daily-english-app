package com.chn0911.dailyenglish;
import java.io.*;
import java.util.*;

public final class AudioSilenceCountCheck {
    public static void main(String[] args) throws Exception {
        AudioSilence.Peaks pcm = new AudioSilence.Peaks(24000);
        try (InputStream in = new BufferedInputStream(new FileInputStream(args[0]))) {
            int lo, hi;
            while ((lo = in.read()) >= 0 && (hi = in.read()) >= 0) pcm.add(Math.abs((int)(short)((hi << 8) | lo)));
        }
        int count = Integer.parseInt(args[1]);
        List<String> lines = new ArrayList<>();
        for (int i=0;i<count;i++) lines.add("Reference text unknown; testing audio pause count only."); // Reference text not available for this legacy-count fixture.
        AudioSilence.Alignment alignment = AudioSilence.align(pcm, lines, count == 10);
        if (alignment.ranges.size()!=count) throw new AssertionError("count mismatch");
        System.out.println("PASS " + count + " cue intervals");
    }
}
