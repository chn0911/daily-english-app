package com.chn0911.dailyenglish;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Independent, stable Day/headword namespace. Existing Day completion/notes are untouched. */
final class VocabularyProgress {
    private final SharedPreferences prefs;
    VocabularyProgress(Context c) {
        prefs = c.getSharedPreferences("vocabulary-progress", Context.MODE_PRIVATE);
    }
    private String dayKey(int day) { return "learned/" + day; }
    Set<String> learned(int day) {
        return new HashSet<>(prefs.getStringSet(dayKey(day), Collections.emptySet()));
    }
    boolean toggle(int day, String key) {
        Set<String> learned = learned(day);
        boolean marked;
        if (learned.contains(key)) { learned.remove(key); marked = false; }
        else { learned.add(key); marked = true; }
        prefs.edit().putStringSet(dayKey(day), learned).apply();
        return marked;
    }
    void reset(int day) { prefs.edit().remove(dayKey(day)).apply(); }
    void rememberManifest(Vocabulary vocabulary, String sha) {
        // Count only current manifest headwords. Keep previous marks in case a word is reintroduced.
        prefs.edit().putString("manifest/" + vocabulary.day, sha)
                .putInt("count/" + vocabulary.day, vocabulary.knownEntries(learned(vocabulary.day)).size())
                .apply();
    }
    int availableCount(Lesson lesson) {
        Lesson.Asset asset = lesson.asset(Lesson.Kind.VOCABULARY_JSON);
        if (asset == null || !asset.sha.equals(prefs.getString("manifest/" + lesson.number, ""))) return 0;
        return Math.max(0, Math.min(Vocabulary.COUNT, prefs.getInt("count/" + lesson.number, 0)));
    }
}
