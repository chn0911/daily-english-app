package com.chn0911.dailyenglish;

public final class StudyScrollPolicyCheck {
    public static void main(String[] args) {
        expect(!StudyScrollPolicy.shouldFollow(true, true, -1, 0), "initial playback must not jump");
        expect(!StudyScrollPolicy.shouldFollow(true, true, 3, 3), "resume same cue must not jump");
        expect(!StudyScrollPolicy.shouldFollow(false, true, 0, 1), "manual selection/follow off");
        expect(!StudyScrollPolicy.shouldFollow(true, false, 0, 1), "paused");
        expect(StudyScrollPolicy.shouldFollow(true, true, 0, 1), "advancing cue");
        expect(!StudyScrollPolicy.cardOutside(12, 340, 8, 48), "visible card");
        expect(StudyScrollPolicy.cardOutside(-9, 340, 8, 48), "above viewport");
        expect(StudyScrollPolicy.cardOutside(300, 340, 8, 48), "below viewport");
        System.out.println("8 playback-scroll regression checks passed.");
    }
    private static void expect(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
