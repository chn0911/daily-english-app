package com.chn0911.dailyenglish;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Lesson {
    private static final Pattern PATH = Pattern.compile(
            "((\\d{4})/(\\d{2})/(\\d{4}-\\d{2}-\\d{2})/(Day(\\d+)_([^/]+)))/([^/]+)");
    private static final Pattern SHA = Pattern.compile("[a-f0-9]{40}");

    enum Kind {
        PDF(".pdf"), DIALOGUE("_Dialogue.mp3"), SHADOW("_Slow_Shadowing.mp3"),
        SCRIPT("_Dialogue_Script.txt");

        final String suffix;

        Kind(String suffix) {
            this.suffix = suffix;
        }
    }

    static final class Asset {
        final String sha;
        final long size;

        Asset(String sha, long size) {
            this.sha = sha;
            this.size = size;
        }
    }

    final String id;
    final LocalDate date;
    final String number;
    final String title;
    private final Map<Kind, Asset> assets = new EnumMap<>(Kind.class);

    private Lesson(String id, LocalDate date, String number, String title) {
        this.id = id;
        this.date = date;
        this.number = number;
        this.title = title;
    }

    Asset asset(Kind kind) {
        return assets.get(kind);
    }

    static List<Lesson> parse(JSONArray tree) throws JSONException {
        Map<String, Lesson> found = new LinkedHashMap<>();
        for (int i = 0; i < tree.length(); i++) {
            JSONObject entry = tree.getJSONObject(i);
            if (!"blob".equals(entry.optString("type")) ||
                    !"100644".equals(entry.optString("mode", "100644"))) continue;
            String path = entry.getString("path");
            Matcher match = PATH.matcher(path);
            if (!match.matches()) continue;
            LocalDate date;
            try {
                date = LocalDate.parse(match.group(4));
            } catch (DateTimeParseException ignored) {
                continue;
            }
            if (!match.group(4).startsWith(match.group(2) + "-" + match.group(3) + "-")) continue;
            String stem = "Day" + match.group(6) + "_" + date;
            String sha = entry.getString("sha");
            long size = entry.optLong("size", -1);
            if (!SHA.matcher(sha).matches() || size <= 0) continue;
            for (Kind kind : Kind.values()) {
                if (!(stem + kind.suffix).equals(match.group(8))) continue;
                String id = match.group(4) + "-Day" + match.group(6);
                Lesson lesson = found.computeIfAbsent(id, key -> new Lesson(key, date,
                        match.group(6), displayTitle(match.group(7))));
                lesson.assets.put(kind, new Asset(sha, size));
            }
        }
        List<Lesson> lessons = new ArrayList<>(found.values());
        lessons.removeIf(lesson -> lesson.asset(Kind.PDF) == null);
        lessons.sort((a, b) -> {
            int byDate = b.date.compareTo(a.date);
            if (byDate != 0) return byDate;
            int byDigits = Integer.compare(a.number.length(), b.number.length());
            return byDigits != 0 ? byDigits : a.number.compareTo(b.number);
        });
        return Collections.unmodifiableList(lessons);
    }

    private static String displayTitle(String folderTitle) {
        return folderTitle.replace("_s_", "'s_").replace('_', ' ').replace("Opic", "OPIc");
    }
}
