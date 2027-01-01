package com.chn0911.dailyenglish;

public final class PlaybackRangeCheck {
    private static void check(boolean value) {
        if (!value) throw new AssertionError("Playback range");
    }

    public static void main(String[] args) {
        PlaybackRange clip = PlaybackRange.of(1000, 3000, true, 5000);
        check(clip.active() && clip.repeat && clip.start == 1000 && clip.end == 3000);
        check(clip.clamp(0, 5000) == 1000);
        check(clip.clamp(3500, 5000) == 3000);
        check(clip.clamp(1800, 5000) == 1800);
        check(clip.reached(3000) && !clip.reached(2999));
        check(clip.restart(3000) == 1000 && clip.restart(800) == 1000 && clip.restart(2000) == 2000);
        check(!PlaybackRange.of(3000, 1000, true, 5000).active());
        check(!PlaybackRange.of(3000, 3000, true, 5000).active());
        check(PlaybackRange.of(-1, 6000, false, 5000).end == 5000);
        check(PlaybackRange.of(-1, 6000, false, 5000).start == 0);
        check(PlaybackRange.of(1000, 6000, true, 0).end == 6000);
        check(PlaybackRange.NONE.clamp(6000, 5000) == 5000);
        System.out.println("Playback range checks passed");
    }
}
