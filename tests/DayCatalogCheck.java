package com.chn0911.dailyenglish;

import org.json.JSONArray;
import org.json.JSONObject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

final class DayCatalogCheck {
    private static void check(boolean yes, String why) {
        if (!yes) throw new AssertionError(why);
    }
    private static JSONObject asset(String date, String day, String title) throws Exception {
        return new JSONObject().put("type", "blob").put("mode", "100644")
                .put("path", date.substring(0,4) + "/" + date.substring(5,7) + "/" + date
                        + "/Day" + day + "_" + title + "/Day" + day + "_" + date + ".pdf")
                .put("size", 123).put("sha", "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa");
    }
    public static void main(String[] args) throws Exception {
        JSONArray tree = new JSONArray();
        tree.put(asset("2027-01-03", "1000", "A_bigger_day"));
        tree.put(asset("2027-01-02", "053", "Explaining_metrics"));
        tree.put(asset("2026-12-28", "003", "Discussing_family_screen_time"));
        tree.put(asset("2026-12-26", "001", "Exchanging_faulty_earbuds"));
        JSONObject metadata = Lesson.readmeTopics("2027-01-02",
                "| **053** | **지표의 의미 설명하기**<br><sub>Explaining metrics</sub> | [PDF](ignored) |\n"
                + "| **054** | **Not Korean**<br><sub>Ignore</sub> |");
        List<Lesson> list = Lesson.parse(tree, metadata);
        check(list.size() == 4 && list.get(0).number == 1 && list.get(1).number == 3
                && list.get(2).number == 53 && list.get(3).number == 1000, "numeric Day order");
        check(list.get(1).label().equals("Day 003") && list.get(3).label().equals("Day 1000"), "display label");
        check(list.get(1).dayKey().equals("day/3") && list.get(1).id.equals("2026-12-28-Day003"), "stable storage ids");
        for (String query : new String[]{"3", "003", "Day 003", "day003", "DAY 3", "family screen", "스마트폰"})
            check(list.get(1).matchesQuery(query), "query " + query);
        check(!list.get(2).matchesQuery("3"), "exact numeric match");
        check(list.get(2).matchesQuery("지표") && list.get(2).matchesQuery("metrics"), "bilingual metadata search");
        check(Lesson.parse(tree).get(0).matchesQuery("이어폰"), "old cache Korean fallback");
        check(!list.get(0).matchesQuery("2026-12-26"), "dates are not indexed as learning fields");
        if (args.length > 0) {
            int count = 0;
            try (java.util.stream.Stream<Path> files = Files.list(Paths.get(args[0]))) {
                for (Path p : (Iterable<Path>) files::iterator) {
                    String date = p.getFileName().toString().replace(".md", "");
                    JSONObject actual = Lesson.readmeTopics(date, Files.readString(p));
                    check(actual.length() > 0, "actual README: " + date);
                    count += actual.length();
                }
            }
            check(count == 52, "actual topic total " + count);
        }
        System.out.println("Day catalog sorting, display, bilingual/Day search, stable keys, archive metadata passed.");
    }
}
