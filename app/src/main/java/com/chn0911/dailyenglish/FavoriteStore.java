package com.chn0911.dailyenglish;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Local sentence notebook. Stores only explicitly collected text, with a link to its original lesson. */
final class FavoriteStore {
    static final class Entry {
        final String key, lessonId, part, number, english, korean, topic;
        final int day;
        Entry(String key, String lessonId, String part, String number, String english, String korean, String topic, int day) {
            this.key=key; this.lessonId=lessonId; this.part=part; this.number=number;
            this.english=english; this.korean=korean; this.topic=topic; this.day=day;
        }
        JSONObject json() throws Exception {
            return new JSONObject().put("key",key).put("lesson",lessonId).put("part",part)
                    .put("number",number).put("english",english).put("korean",korean).put("topic",topic).put("day",day);
        }
    }
    private final SharedPreferences prefs;
    FavoriteStore(Context c) { prefs=c.getSharedPreferences("sentence-notebook",Context.MODE_PRIVATE); }
    private static String english(StudyContent.Block b) {
        String value = !b.english.isEmpty() ? b.english : b.heading;
        if (b.english.isEmpty()) {
            java.util.regex.Matcher matcher=java.util.regex.Pattern.compile("[가-힣]").matcher(value);
            if(matcher.find() && matcher.start()>0) value=value.substring(0,matcher.start()).replaceAll("[· :~]+$","");
        }
        return value.replace(" / ", " ").replace("**","").replace("□","").trim();
    }
    static String key(Lesson lesson, StudyContent.Block block) {
        String e=english(block).replace("’","'").replaceAll("\\s+"," ").trim().toLowerCase(Locale.ROOT);
        return lesson.id+"|"+e;
    }
    List<Entry> list() {
        List<Entry> result=new ArrayList<>();
        try {
            JSONArray all=new JSONArray(prefs.getString("entries","[]"));
            for(int i=0;i<all.length();i++) {
                JSONObject o=all.getJSONObject(i);
                result.add(new Entry(o.getString("key"),o.getString("lesson"),o.getString("part"),o.getString("number"),
                    o.getString("english"),o.optString("korean"),o.optString("topic"),o.getInt("day")));
            }
        } catch(Exception ignored) {}
        return result;
    }
    boolean contains(Lesson lesson,StudyContent.Block b) {
        String k=key(lesson,b);
        for(Entry x:list()) if(x.key.equals(k)) return true;
        return false;
    }
    boolean toggle(Lesson lesson,StudyContent.Part part,StudyContent.Block b) {
        String k=key(lesson,b); List<Entry> items=list();
        for(Entry x:items) if(x.key.equals(k)) {remove(k); return false;}
        String en=english(b);
        if(en.trim().isEmpty()) return false;
        String ko=b.korean;
        if(ko.isEmpty()) {
            java.util.regex.Matcher matcher=java.util.regex.Pattern.compile("[가-힣]").matcher(b.heading);
            String meaning=matcher.find()?b.heading.substring(matcher.start()):"";
            ko=meaning+(meaning.isEmpty()?"":"\n")+String.join("\n",b.paragraphs);
        }
        items.add(0,new Entry(k,lesson.id,part.name(),b.number,en,ko,lesson.title,lesson.number));
        return save(items);
    }
    private static String vocabularyKey(Lesson lesson, Vocabulary.Entry entry) {
        return lesson.dayKey() + "|vocabulary|" + entry.key;
    }
    java.util.Set<String> vocabularyKeys(int day) {
        java.util.Set<String> result = new java.util.HashSet<>();
        for (Entry x : list()) if (x.day == day && Vocabulary.FAVORITE_PART.equals(x.part))
            result.add(x.number);
        return result;
    }
    boolean toggleVocabulary(Lesson lesson, Vocabulary.Entry entry) {
        String key = vocabularyKey(lesson, entry);
        List<Entry> items = list();
        if (items.removeIf(x -> x.key.equals(key))) { save(items); return false; }
        items.add(0, new Entry(key, lesson.id, Vocabulary.FAVORITE_PART, entry.key, entry.word,
                entry.meaning + "\n" + entry.example + "\n" + entry.translation,
                lesson.title, lesson.number));
        return save(items);
    }
    void remove(String key) { List<Entry> items=list(); items.removeIf(x->x.key.equals(key)); save(items); }
    private boolean save(List<Entry> entries) {
        try {
            JSONArray result=new JSONArray();
            for(Entry e:entries) result.put(e.json());
            prefs.edit().putString("entries",result.toString()).apply();
            return true;
        } catch(Exception ignored) {return false;}
    }
}
