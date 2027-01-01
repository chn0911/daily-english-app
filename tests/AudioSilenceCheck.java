package com.chn0911.dailyenglish;

import java.io.*;
import java.util.*;

/** Run with a PCM16/s16le sample and tab-separated text/expected start/end fixture. */
public final class AudioSilenceCheck {
    public static void main(String[] args) throws Exception {
        AudioSilence.Peaks pcm = new AudioSilence.Peaks(24000);
        try (InputStream in = new BufferedInputStream(new FileInputStream(args[0]))) {
            int lo, hi;
            while ((lo = in.read()) >= 0 && (hi = in.read()) >= 0)
                pcm.add(Math.abs((int)(short)((hi << 8) | lo)));
        }
        List<String> text = new ArrayList<>();
        List<int[]> expected = new ArrayList<>();
        try (BufferedReader file = new BufferedReader(new FileReader(args[1]))) {
            String line;
            while ((line = file.readLine()) != null) {
                String[] p = line.split("\t", 3);
                expected.add(new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1])});
                text.add(p[2]);
            }
        }
        AudioSilence.Alignment cues = AudioSilence.align(pcm, text, Boolean.parseBoolean(args[2]));
        if (cues.ranges.size() != expected.size()) throw new AssertionError("wrong count");
        int maxStart = 0, maxEnd = 0;
        for (int i = 0; i < text.size(); i++) {
            int[] actual = cues.ranges.get(i), want = expected.get(i);
            maxStart = Math.max(maxStart, Math.abs(want[0] - actual[0]));
            maxEnd = Math.max(maxEnd, Math.abs(want[1] - actual[1]));
            if (Math.abs(want[0] - actual[0]) > 250 || Math.abs(want[1] - actual[1]) > 350)
                throw new AssertionError("cue " + i + ": " + Arrays.toString(actual) + " != " + Arrays.toString(want));
        }
        System.out.println("PASS " + text.size() + " cues max start delta " + maxStart + "ms end delta " + maxEnd + "ms");
    }
}
