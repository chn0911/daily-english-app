package com.chn0911.dailyenglish;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Pure PCM16 silence analysis; 10ms peak windows preserve encoder-inserted silence. */
final class AudioSilence {
    private AudioSilence() {}
    static final class Peaks {
        final ArrayList<Integer> windows = new ArrayList<>();
        private final int windowSamples, sampleRate;
        private int inWindow, max;
        private long samples;
        Peaks(int sampleRate) {
            this.sampleRate = sampleRate;
            windowSamples = Math.max(1, sampleRate / 100);
        }
        void add(int magnitude) {
            samples++;
            max = Math.max(max, magnitude);
            if (++inWindow == windowSamples) {
                windows.add(max);
                inWindow = 0;
                max = 0;
            }
        }
        boolean empty() { return samples == 0; }
        int durationMs() { return (int) (1000L * samples / sampleRate); }
    }
    static final class Alignment {
        final List<int[]> ranges;
        final int durationMs;
        Alignment(List<int[]> ranges, int durationMs) {
            this.ranges = ranges;
            this.durationMs = durationMs;
        }
    }
    static Alignment align(Peaks pcm, List<String> lines, boolean shadow) throws IOException {
        // MP3 encoding normally leaves a core of exact digital silence between independently rendered clips.
        // Strict threshold first: higher levels can turn natural word pauses into misleading split points.
        int minimum = shadow ? 215 : 30;
        int margin = 105;
        int total = pcm.durationMs();
        for (int limit : new int[]{1, 2, 4, 8}) {
            List<int[]> gaps = new ArrayList<>();
            int start = -1;
            for (int i = 0; i <= pcm.windows.size(); i++) {
                boolean quiet = i < pcm.windows.size() && pcm.windows.get(i) <= limit;
                if (quiet && start < 0) start = i;
                if (!quiet && start >= 0) {
                    if (i - start >= minimum && start > 25 && i < pcm.windows.size() - 3)
                        gaps.add(new int[]{start * 10, i * 10});
                    start = -1;
                }
            }
            if (gaps.size() != lines.size() - 1) continue;
            List<int[]> ranges = new ArrayList<>();
            int next = 0;
            boolean valid = true;
            for (int i = 0; i < lines.size(); i++) {
                int end = i < gaps.size() ? Math.min(total, gaps.get(i)[0] + margin) :
                        lastVoice(pcm.windows, total, margin);
                int startMs = next;
                int len = end - startMs;
                // Reject obvious text/media mismatches (tiny fragments or implausibly long on-air time).
                int letters = lines.get(i).replaceAll("[^A-Za-z0-9]", "").length();
                if (len < Math.max(220, letters * 12) || len > Math.max(5500, letters * 240 + 2000)) {
                    valid = false;
                    break;
                }
                ranges.add(new int[]{startMs, end});
                if (i < gaps.size()) next = Math.max(end, gaps.get(i)[1] - margin);
            }
            if (valid) return new Alignment(ranges, total);
        }
        throw new IOException("Could not establish one reliable pause per sentence");
    }
    private static int lastVoice(List<Integer> peaks, int total, int margin) {
        for (int i = peaks.size() - 1; i >= 0; i--)
            if (peaks.get(i) > 2) return Math.min(total, (i + 1) * 10 + margin);
        return total;
    }
}
