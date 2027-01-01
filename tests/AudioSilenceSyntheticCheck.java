package com.chn0911.dailyenglish;

import java.io.IOException;
import java.util.Arrays;

public final class AudioSilenceSyntheticCheck {
    static AudioSilence.Peaks build(int... runs) {
        AudioSilence.Peaks p = new AudioSilence.Peaks(24000);
        for (int i = 0; i < runs.length; i++)
            for (int s = 0; s < runs[i] * 24; s++)
                p.add(i % 2 == 0 ? 1000 : 0);
        return p;
    }
    public static void main(String[] args) throws Exception {
        AudioSilence.Alignment two = AudioSilence.align(build(1000, 320, 1100, 320),
                Arrays.asList("Test one.", "Test two."), false);
        if (two.ranges.size() != 2 || two.ranges.get(0)[1] >= two.ranges.get(1)[0])
            throw new AssertionError("separated two-cue interval");
        try {
            AudioSilence.align(build(1000, 320, 1000, 320, 1000, 320),
                    Arrays.asList("Test one.", "Test two."), false);
            throw new AssertionError("Must not guess a cue when an extra pause exists");
        } catch (IOException expected) {}
        try {
            AudioSilence.align(build(2200, 320),
                    Arrays.asList("Test one.", "Test two."), false);
            throw new AssertionError("Must not fabricate a missing pause");
        } catch (IOException expected) {}
        System.out.println("AudioSilence synthetic checks passed.");
    }
}
