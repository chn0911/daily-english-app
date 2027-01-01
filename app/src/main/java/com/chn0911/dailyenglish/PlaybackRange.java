package com.chn0911.dailyenglish;

/** Time-domain clip boundaries. End is exclusive while playing. */
final class PlaybackRange {
    static final PlaybackRange NONE = new PlaybackRange(0, 0, false);
    final int start;
    final int end;
    final boolean repeat;
    private PlaybackRange(int start, int end, boolean repeat) {
        this.start = start;
        this.end = end;
        this.repeat = repeat;
    }

    static PlaybackRange of(int start, int end, boolean repeat, int duration) {
        int limit = duration > 0 ? duration : Integer.MAX_VALUE;
        int a = Math.max(0, Math.min(start, limit));
        int b = Math.max(0, Math.min(end, limit));
        return b > a ? new PlaybackRange(a, b, repeat) : NONE;
    }

    boolean active() { return end > start; }
    boolean reached(int position) { return active() && position >= end; }
    int clamp(int position, int duration) {
        int p = Math.max(0, Math.min(position, duration));
        return active() ? Math.max(start, Math.min(p, end)) : p;
    }
    int restart(int position) {
        return active() && (position < start || reached(position)) ? start : position;
    }
}
