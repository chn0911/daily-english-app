package com.chn0911.dailyenglish;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

/** Desktop JVM regression for manifest schema, exact archive routing and actual audio timing. */
public final class VocabularyArchiveCheck {
    private static int checks;
    private static void yes(boolean value,String label) {
        if (!value) throw new AssertionError(label);
        checks++;
    }
    private static JSONObject asset(String path) {
        return new JSONObject().put("path",path).put("type","blob").put("mode","100644")
                .put("sha","0123456789012345678901234567890123456789").put("size",100);
    }
    private static JSONObject create(int day,String date) {
        JSONArray entries=new JSONArray();
        for(int i=0;i<20;i++)entries.put(new JSONObject()
                .put("word","Word "+i).put("ipa","/wɝd/").put("pos","명사")
                .put("meaning","표현").put("example","Word "+i+" is useful.")
                .put("translation","유용한 표현입니다.").put("collocation","a useful word")
                .put("start_ms",180+i*4000).put("word_end_ms",1180+i*4000).put("end_ms",4180+i*4000));
        return new JSONObject().put("schema_version",1).put("day",day).put("date",date)
                .put("topic_en","Test topic").put("topic_ko","테스트 주제").put("entries",entries);
    }
    private static void reject(JSONObject value,String label) throws Exception {
        try { Vocabulary.parse(value.toString(),1,"2026-12-26"); }
        catch (JSONException expected) { checks++; return; }
        throw new AssertionError("Accepted broken manifest: "+label);
    }
    public static void main(String[] args) throws Exception {
        String base="2026/12/2026-12-26/Day001_Topic/Day001_2026-12-26";
        JSONArray tree=new JSONArray().put(asset(base+"_Vocabulary.pdf"))
                .put(asset(base+"_Vocabulary.mp3")).put(asset(base+"_Vocabulary.json"));
        yes(Lesson.parse(tree).isEmpty(),"wordbook alone is not a conversation lesson");
        tree.put(asset(base+".pdf")).put(asset(base+"_Dialogue.mp3"))
                .put(asset(base+"_Slow_Shadowing.mp3")).put(asset(base+"_Dialogue_Script.txt"));
        tree.put(asset("2026/12/2026-12-26/Day002_Other/Day002_2026-12-26.pdf"));
        tree.put(asset("2026/12/2026-12-26/Day002_Other/Day002_2026-12-26_Vocabulary.pdf"));
        tree.put(asset(base+"_SomethingElse.json"));
        List<Lesson> lessons=Lesson.parse(tree);
        yes(lessons.size()==2,"Day count unaffected by extra assets");
        Lesson first=lessons.get(0);
        yes(first.number==1 && first.hasVocabulary(),"20-word companion catalog");
        for(Lesson.Kind k:Lesson.Kind.values())yes(first.asset(k)!=null,"exact asset "+k);
        yes(!lessons.get(1).hasVocabulary(),"partial upload not presented as ready");
        yes(first.matchesQuery("Day001")&&!first.matchesQuery("Day002"),"numeric Day search");

        JSONObject sample=create(1,"2026-12-26");
        Vocabulary v=Vocabulary.parse(sample.toString(),1,"2026-12-26");
        yes(v.entries.size()==20,"20 entries");
        yes(v.matchesDuration(80236),"track bounds");
        yes(!v.matchesDuration(1000) && !v.matchesDuration(100000),"unpaired track rejected");
        yes("a word".equals(Vocabulary.normalize("  A  Word ")), "normalized word identity");
        Set<String> known=new HashSet<>(Arrays.asList("word 0","word 15","no-longer-present"));
        yes(v.knownEntries(known).equals(new HashSet<>(Arrays.asList("word 0","word 15"))),"stale mark not counted");
        for(Vocabulary.Entry entry:v.entries){
            int a=entry.guardedStart(false), b=entry.guardedEnd(true),
                c=entry.guardedStart(true), d=entry.guardedEnd(false);
            yes(a>=0&&a<=entry.startMs&&b<entry.wordEndMs&&a<b&&c==entry.wordEndMs&&c<d&&d<entry.endMs,
                    "guarded word/example boundaries");
        }
        reject(new JSONObject(sample.toString()).put("day",2),"Day mismatch");
        reject(new JSONObject(sample.toString()).put("date","2026-12-27"),"date mismatch");
        reject(new JSONObject(sample.toString()).put("schema_version",2),"unknown schema");
        JSONObject duplicate=new JSONObject(sample.toString());
        duplicate.getJSONArray("entries").getJSONObject(1).put("word","  WORD 0  ");
        reject(duplicate,"duplicate normalized word");
        JSONObject timing=new JSONObject(sample.toString());
        timing.getJSONArray("entries").getJSONObject(1).put("start_ms",4000);
        reject(timing,"overlap");
        JSONObject shortList=new JSONObject(sample.toString());shortList.getJSONArray("entries").remove(19);
        reject(shortList,"missing word");
        JSONObject fractional=new JSONObject(sample.toString());
        fractional.getJSONArray("entries").getJSONObject(0).put("start_ms",180.5);
        reject(fractional,"fractional timestamp");
        JSONObject blank=new JSONObject(sample.toString());blank.getJSONArray("entries").getJSONObject(0).put("meaning","  ");
        reject(blank,"blank translation");

        List<Path> actual=new ArrayList<>();
        if(args.length>0)try(Stream<Path> stream=Files.walk(Paths.get(args[0]))){
            stream.filter(p->p.getFileName().toString().endsWith("_Vocabulary.json")).sorted().forEach(actual::add);
        }
        for(Path manifest:actual){
            JSONObject obj=new JSONObject(new String(Files.readAllBytes(manifest),StandardCharsets.UTF_8));
            Vocabulary words=Vocabulary.parse(obj.toString(),obj.getInt("day"),obj.getString("date"));
            String filename=manifest.getFileName().toString();
            Path mp3=manifest.resolveSibling(filename.replace(".json",".mp3"));
            Path pdf=manifest.resolveSibling(filename.replace(".json",".pdf"));
            yes(Files.isRegularFile(mp3)&&Files.isRegularFile(pdf),"matching files "+filename);
            Process proc=new ProcessBuilder("ffprobe","-v","error","-show_entries","format=duration",
                    "-of","default=noprint_wrappers=1:nokey=1",mp3.toString()).start();
            String result=new String(proc.getInputStream().readAllBytes(),StandardCharsets.UTF_8).trim();
            yes(proc.waitFor()==0, "ffprobe "+filename);
            int ms=(int)Math.round(Double.parseDouble(result)*1000);
            yes(words.matchesDuration(ms),"actual MP3 duration "+filename);
        }
        if(args.length>1) {
            // Combine the real archive naming/path layout with the rendered wordbook manifests.
            // Verify that no new asset can replace the conversation PDF/MP3/TXT selection.
            JSONArray original=new JSONObject(Files.readString(Paths.get(args[1]))).getJSONArray("tree");
            List<Lesson> old=Lesson.parse(original);
            JSONArray merged=new JSONArray(original.toString());
            Set<Integer> populated=new HashSet<>();
            for(Path manifest:actual) {
                JSONObject obj=new JSONObject(Files.readString(manifest));
                String stem=manifest.getFileName().toString().replace("_Vocabulary.json","");
                String originalPdf=null;
                for(int i=0;i<original.length();i++) {
                    JSONObject candidate=original.getJSONObject(i);
                    String path=candidate.optString("path");
                    if(path.endsWith("/"+stem+".pdf")) {
                        yes(originalPdf==null,"unique conversation PDF "+stem);
                        originalPdf=path;
                    }
                }
                if(originalPdf==null)continue; // future batch not yet in this tree snapshot
                String prefix=originalPdf.substring(0,originalPdf.length()-4);
                merged.put(asset(prefix+"_Vocabulary.json"));
                merged.put(asset(prefix+"_Vocabulary.pdf"));
                merged.put(asset(prefix+"_Vocabulary.mp3"));
                populated.add(obj.getInt("day"));
            }
            List<Lesson> updated=Lesson.parse(merged);
            yes(old.size()==updated.size(),"real archive Day count preserved");
            for(int i=0;i<old.size();i++) {
                Lesson before=old.get(i),after=updated.get(i);
                yes(before.id.equals(after.id),"real archive Day identity preserved");
                for(Lesson.Kind kind:new Lesson.Kind[]{Lesson.Kind.PDF,Lesson.Kind.DIALOGUE,Lesson.Kind.SHADOW,Lesson.Kind.SCRIPT}){
                    Lesson.Asset a=before.asset(kind),b=after.asset(kind);
                    yes(a==null?b==null:b!=null&&a.sha.equals(b.sha)&&a.size==b.size,
                            before.label()+" original asset "+kind+" preserved");
                }
                yes(after.hasVocabulary()==(before.hasVocabulary()||populated.contains(before.number)),
                        after.label()+" vocabulary availability");
            }
            System.out.println("Real archive: "+old.size()+" unchanged conversation Days; "+populated.size()+" wordbooks mapped.");
        }
        System.out.printf(Locale.ROOT,"VocabularyArchiveCheck: %d checks passed, %d actual Day manifests%n",checks,actual.size());
    }
}
