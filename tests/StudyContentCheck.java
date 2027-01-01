package com.chn0911.dailyenglish;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

final class StudyContentCheck {
    private static void check(boolean yes, String what) {
        if (!yes) throw new AssertionError(what);
    }
    static StudyContent.Section section(StudyContent c, StudyContent.Part p) {
        for (StudyContent.Section s : c.sections) if (s.part == p) return s;
        throw new AssertionError("Missing " + p);
    }
    public static void main(String[] args) throws Exception {
        StudyContent legacy = StudyContent.parse("Day 001 2026-12-26 B2–C1 · 30 MIN\n01 · LISTEN / 6분\n대화 이해\n01 고객 Customer Could you help me? □\n15분 전에 도착했어요.\n02 직원 Staff\nOf course.\n물론이죠.\n내가 새롭게 익힌 표현 / 표현 메모\nMOMO ENGLISH · Test 1 / 8\f02 · SHADOWING / 7분\n01 Could you help me? □\n도와주시겠어요?", "");
        List<StudyContent.Block> oldTurns = section(legacy, StudyContent.Part.LISTEN).blocks;
        check(oldTurns.size() == 2, "legacy turn count");
        check(oldTurns.get(0).english.equals("Could you help me?"), "legacy alias removed");
        check(oldTurns.get(0).korean.equals("15분 전에 도착했어요."), "Korean time phrase preserved");
        check(oldTurns.get(1).english.equals("Of course.") && oldTurns.get(1).korean.equals("물론이죠."), "legacy standalone role");
        check(!section(legacy, StudyContent.Part.SHADOW).blocks.get(0).english.contains("□"), "legacy box");
        legacy.withDialogueScript("A: Changed first.\n\nB: Changed second.\n\nC: Wrong count.");
        check(oldTurns.get(0).english.equals("Could you help me?"), "incomplete/wrong count transcript ignored");
        String source = new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8);
        String script = new String(Files.readAllBytes(Paths.get(args[1])), StandardCharsets.UTF_8);
        StudyContent c = StudyContent.parse(source, "");
        check(c.sections.size() == 7, "sections " + c.sections.size());
        List<StudyContent.Block> dialogue = section(c, StudyContent.Part.LISTEN).blocks;
        check(dialogue.size() == 16, "dialogue count " + dialogue.size());
        for (StudyContent.Block b : dialogue) {
            check(!b.korean.isEmpty() && !b.english.isEmpty(), "missing language " + b.number + " " + b.heading);
            check(!b.korean.contains("추가 메모") && !b.korean.contains("표현 메모"), "print note leaked");
            check(!b.korean.matches(".*(?:[가-힣]¼|¼[가-힣]).*"), "legacy broken glyph");
            check(!b.korean.matches("^(?:Agent|Customer|Guest|Neighbor|Parent|Receptionist|Resident|Staff|Teen|Traveler|Alex|Jordan) [가-힣].*"), "legacy alias leakage");
            check(!b.paragraphs.toString().contains("대화 이해"), "print header leaked");
        }
        List<StudyContent.Block> shadow = section(c, StudyContent.Part.SHADOW).blocks;
        check(shadow.size() == 10, "shadow count " + shadow.size());
        for (StudyContent.Block b : shadow) {
            check(!b.english.isEmpty() && !b.korean.isEmpty(), "shadow language " + b.number);
            check(!b.paragraphs.toString().contains("□"), "checkbox leaked");
            check(!b.korean.contains("잘 안 나오는 문장 번호"), "legacy shadow note leaked");
        }
        check(section(c, StudyContent.Part.EXPRESSIONS).blocks.size() == 8, "expressions");
        List<StudyContent.Block> grammar = section(c, StudyContent.Part.GRAMMAR).blocks;
        check(grammar.size() == 8, "grammar count " + grammar.size());
        check(grammar.stream().filter(b -> b.category.equals("문법")).count() == 3, "grammar category");
        check(grammar.stream().filter(b -> b.category.equals("발음·연음")).count() == 5, "pronunciation");
        List<StudyContent.Block> practice = section(c, StudyContent.Part.PRACTICE).blocks;
        check(practice.size() == 7, "practice");
        for (StudyContent.Block b : practice) {
            check(b.prompt && !b.paragraphs.isEmpty(), "practice prompt " + b.number);
            check(c.answerFor(b.number) != null && !c.answerFor(b.number).paragraphs.isEmpty(), "answer " + b.number);
        }
        check(section(c, StudyContent.Part.SPEAKING).blocks.size() == 3, "speaking");
        check(section(c, StudyContent.Part.ANSWERS).blocks.size() == 8, "answers and model");
        c.withDialogueScript(script);
        String[] turns = script.trim().split("\\R\\s*\\R");
        for (int i = 0; i < turns.length; i++) {
            StudyContent.Block b = dialogue.get(i);
            String expected = turns[i].substring(turns[i].indexOf(':') + 1).trim();
            check(b.english.equals(expected), "literal script " + b.number + " " + b.english + " != " + expected);
        }
        System.out.println("Parsed 16 dialogue turns, 10 shadows, 8 expressions, 3 grammar + 5 pronunciation, 7 linked exercises, 3 speaking blocks, model response.");
    }
}
