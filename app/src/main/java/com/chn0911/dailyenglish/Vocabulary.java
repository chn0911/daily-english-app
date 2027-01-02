package com.chn0911.dailyenglish;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The structured companion wordbook is independent of the conversation PDF parser. */
final class Vocabulary {
    static final int COUNT = 20;
    static final int MAX_BYTES = 512 * 1024;
    static final int MAX_DURATION_MS = 30 * 60 * 1000;
    static final String FAVORITE_PART = "VOCABULARY";

    static final class Entry {
        final String word, ipa, pos, meaning, example, translation, collocation, key;
        final int startMs, wordEndMs, endMs;

        Entry(JSONObject o) throws JSONException {
            word = field(o, "word", 160);
            ipa = field(o, "ipa", 240);
            pos = field(o, "pos", 80);
            meaning = field(o, "meaning", 300);
            example = field(o, "example", 600);
            translation = field(o, "translation", 600);
            collocation = field(o, "collocation", 300);
            key = normalize(word);
            startMs = integer(o, "start_ms");
            wordEndMs = integer(o, "word_end_ms");
            endMs = integer(o, "end_ms");
            if (startMs < 0 || wordEndMs - (long)startMs < 150
                    || endMs - (long)wordEndMs < 150 || endMs > MAX_DURATION_MS)
                throw new JSONException("Invalid vocabulary clip boundaries");
        }

        // The archive renderer pads each word by 210 ms, each example by
        // 1250 ms, and inserts 430 ms before the example. Small seek/stop guards
        // remain inside those silent intervals, preventing frame rounding
        // from clipping consonants or playing the next headword.
        int guardedStart(boolean example) { return example ? wordEndMs : Math.max(0, startMs - 80); }
        int guardedEnd(boolean wordOnly) { return wordOnly ? wordEndMs - 50 : endMs - 100; }
    }

    final int day;
    final List<Entry> entries;
    private Vocabulary(int day, List<Entry> entries) {
        this.day = day;
        this.entries = Collections.unmodifiableList(entries);
    }

    static Vocabulary parse(String source, int expectedDay, String expectedDate) throws JSONException {
        JSONObject o = new JSONObject(source);
        if (integer(o, "schema_version") != 1 || integer(o, "day") != expectedDay
                || expectedDay <= 0 || !expectedDate.equals(field(o, "date", 10)))
            throw new JSONException("Wrong vocabulary lesson");
        field(o, "topic_ko", 400);
        field(o, "topic_en", 400);
        JSONArray items = o.getJSONArray("entries");
        if (items.length() != COUNT) throw new JSONException("Incomplete vocabulary lesson");
        ArrayList<Entry> entries = new ArrayList<>(COUNT);
        Set<String> keys = new HashSet<>();
        int previousEnd = 0;
        for (int i = 0; i < COUNT; i++) {
            Entry entry = new Entry(items.getJSONObject(i));
            if (!keys.add(entry.key) || entry.startMs < previousEnd)
                throw new JSONException("Duplicate vocabulary or overlapping audio clips");
            previousEnd = entry.endMs;
            entries.add(entry);
        }
        return new Vocabulary(expectedDay, entries);
    }

    boolean matchesDuration(int durationMs) {
        // Allow small MP3 framing/metadata differences, never silently pair a different track.
        return durationMs > 0 && entries.get(entries.size()-1).endMs <= durationMs + 250
                && durationMs - entries.get(entries.size()-1).endMs <= 10000;
    }

    Set<String> knownEntries(Set<String> saved) {
        Set<String> result = new HashSet<>();
        for (Entry entry : entries) if (saved.contains(entry.key)) result.add(entry.key);
        return result;
    }

    static String normalize(String word) {
        return Normalizer.normalize(word, Normalizer.Form.NFKC).replace("’", "'")
                .trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static String field(JSONObject o, String name, int limit) throws JSONException {
        Object value = o.get(name);
        if (!(value instanceof String)) throw new JSONException("Invalid " + name);
        String result = ((String)value).trim();
        if (result.isEmpty() || result.length() > limit) throw new JSONException("Invalid " + name);
        return result;
    }
    private static int integer(JSONObject o, String name) throws JSONException {
        Object value = o.get(name);
        if (!(value instanceof Number)) throw new JSONException("Invalid " + name);
        double n = ((Number)value).doubleValue();
        if (!Double.isFinite(n) || n != Math.rint(n) || n < Integer.MIN_VALUE || n > Integer.MAX_VALUE)
            throw new JSONException("Invalid " + name);
        return (int)n;
    }
}
