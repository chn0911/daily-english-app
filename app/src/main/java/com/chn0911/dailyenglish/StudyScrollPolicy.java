package com.chn0911.dailyenglish;

/** Follow only an advancing playback cue, never the first highlight or an explicit tap. */
final class StudyScrollPolicy {
    private StudyScrollPolicy() {}
    static boolean shouldFollow(boolean follow, boolean playing, int previous, int current) {
        return follow && playing && previous >= 0 && current >= 0 && current != previous;
    }
    static boolean cardOutside(int cardTop, int viewportHeight, int topTolerance, int bottomTolerance) {
        return cardTop < -topTolerance || cardTop > viewportHeight - bottomTolerance;
    }
}
