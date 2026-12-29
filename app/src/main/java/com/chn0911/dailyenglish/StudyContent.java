package com.chn0911.dailyenglish;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class StudyContent {
    enum Part {
        LISTEN("듣기·대화"), SHADOW("쉐도잉"), EXPRESSIONS("원어민 표현"),
        GRAMMAR("문법·발음"), PRACTICE("실전 문제"), SPEAKING("말하기"),
        ANSWERS("정답·해설"), EXTRA("추가 학습");

        final String label;

        Part(String label) {
            this.label = label;
        }
    }

    static final class Section {
        final Part part;
        final List<Block> blocks = new ArrayList<>();

        Section(Part part) {
            this.part = part;
        }
    }

    static final class Block {
        final String heading;
        final String number;
        final boolean prompt;
        final boolean note;
        boolean bilingualSpeaker;
        boolean speakerAliasSeen;
        final List<String> paragraphs = new ArrayList<>();

        Block(String heading, String number, boolean prompt, boolean note) {
            this.heading = heading;
            this.number = number;
            this.prompt = prompt;
            this.note = note;
        }

        String answerKey() {
            return number.isEmpty() ? heading : number;
        }
    }

    private static final Pattern DAY_HEADER = Pattern.compile("(?i)^Day\\s*0*\\d+\\s.*(?:\\d{4}-\\d{2}-\\d{2}|MIN).*");
    private static final Pattern NUMBERED = Pattern.compile("^([0-9]{2})(?:[ ]*·[ ]*|[ ]+)(.+)$");
    private static final Pattern KOREAN_SPEAKER = Pattern.compile("^([가-힣]+(?:[ ]+[가-힣]+)?)\\s+([A-Za-z].*)$");
    private static final Pattern ENGLISH_SPEAKER = Pattern.compile("^([A-Z][a-z]+)\\s+(.+)$");
    private static final Pattern SPEAKER_ALIAS = Pattern.compile(
            "^(Agent|Customer|Guest|Neighbor|Parent|Receptionist|Resident|Staff|Teen|Traveler)\\b\\s*(.*)$");
    private static final Pattern NUMBERED_LIST = Pattern.compile("^[0-9]+[.)]\\s+.*");
    private static final Pattern SKIP_SCHEDULE = Pattern.compile("^\\d+\\s*분.*\\d+\\s*분.*");
    private static final Pattern QUESTION = Pattern.compile(
            "(?i)^(?:Practice Question|Follow.?up Question|모의 질문|꼬리 질문)(?:\\s*[:·].*)?$");
    private static final Pattern SUBHEADING = Pattern.compile(
            "(?i)^(?:Dialogue\\s+[0-9]+(?:\\s*/\\s*[0-9]+)?|MOMO ENGLISH|핵심 문법|발음과 연음.*|말하기 흐름"
                    + "|답변 구조.*|OPIc 모델 답변|Sample response|Practice Question|Follow.?up Question"
                    + "|Role.?play|오늘의 상황.*|학습 목표)$");
    private static final Pattern NOTE = Pattern.compile(
            "^(?:내가 실제로 써 볼 표현.*|다시 연습할 문장.*|나만의 예문.*|내 답변 키워드.*"
                    + "|오늘의 교정 문장.*|내 답변에 쓸.*|발음 연습 메모.*|복습 메모.*)$");
    private static final Pattern HANGUL = Pattern.compile("[가-힣]");
    private static final Pattern HANGUL_END = Pattern.compile(".*[가-힣]$");
    private static final Pattern HANGUL_SUFFIX = Pattern.compile("^(?:다[.?!]|요[.?!]|며[, ]|니다[.?!]|습니다[.?!]|은 |는 |을 |를 |에 |에서 ).*");

    final List<Section> sections;
    final List<Part> sourcePages;

    private StudyContent(List<Section> sections, List<Part> sourcePages) {
        this.sections = sections;
        this.sourcePages = sourcePages;
    }

    static StudyContent parse(String extracted, String englishTitle) throws IOException {
        Map<Part, Section> sections = new LinkedHashMap<>();
        List<Part> sourcePages = new ArrayList<>();
        for (String page : extracted.split("\\f")) {
            List<String> lines = new ArrayList<>();
            Part part = Part.EXTRA;
            for (String raw : page.split("\\R")) {
                String line = raw.trim();
                if (line.isEmpty() || DAY_HEADER.matcher(line).matches()
                        || line.startsWith("MOMO ENGLISH") || line.equalsIgnoreCase(englishTitle)) continue;
                if (lines.isEmpty()) {
                    Part recognized = sectionMarker(line);
                    if (recognized != null) {
                        part = recognized;
                        continue;
                    }
                }
                if (!SKIP_SCHEDULE.matcher(line).matches()) lines.add(line);
            }
            if (lines.isEmpty()) continue;
            sourcePages.add(part);
            Section section = sections.computeIfAbsent(part, Section::new);
            append(section, lines);
        }
        List<Section> result = new ArrayList<>(sections.values());
        result.removeIf(section -> section.blocks.isEmpty());
        if (result.isEmpty()) throw new IOException("학습지에서 읽을 수 있는 본문을 찾지 못했습니다.");
        return new StudyContent(Collections.unmodifiableList(result), Collections.unmodifiableList(sourcePages));
    }

    private static Part sectionMarker(String line) {
        String compact = line.replaceAll("[\\s\\u00a0]+", "").toUpperCase(Locale.ROOT);
        if (compact.startsWith("ANSWERKEY")) return Part.ANSWERS;
        if (!compact.matches("^0[1-6].*")) return null;
        if (compact.contains("LISTEN")) return Part.LISTEN;
        if (compact.contains("SHADOWING")) return Part.SHADOW;
        if (compact.contains("EXPRESSIONS")) return Part.EXPRESSIONS;
        if (compact.contains("GRAMMAR") || compact.contains("PRONUNCIATION")) return Part.GRAMMAR;
        if (compact.contains("PRACTICE")) return Part.PRACTICE;
        if (compact.contains("SPEAKING")) return Part.SPEAKING;
        return null;
    }

    private static void append(Section section, List<String> lines) {
        boolean first = true;
        Block block = null;
        for (String original : lines) {
            String line = original.replaceAll("(정답(?:은|을)\\s*)\\d+\\s*쪽", "$1‘정답·해설’");
            Matcher numbered = NUMBERED.matcher(line);
            boolean question = QUESTION.matcher(line).matches();
            boolean note = NOTE.matcher(line).matches();
            if (!first && numbered.matches()) {
                String number = numbered.group(1);
                boolean prompt = section.part == Part.PRACTICE;
                String text = numbered.group(2);
                block = section.part == Part.LISTEN ? dialogue(number, text)
                        : new Block(prompt ? text : "", number, prompt, false);
                section.blocks.add(block);
                if (!prompt && section.part != Part.LISTEN) addParagraph(block, text);
            } else if (first || note || question || SUBHEADING.matcher(line).matches()) {
                if (section.part == Part.EXTRA && first) {
                    block = new Block("", "", false, false);
                    addParagraph(block, line);
                } else {
                    block = new Block(line, "", question && section.part == Part.SPEAKING, note);
                }
                section.blocks.add(block);
            } else if (block != null) {
                if (section.part == Part.LISTEN && !block.number.isEmpty()) appendDialogue(block, line);
                else addParagraph(block, line);
            }
            first = false;
        }
    }

    private static Block dialogue(String number, String text) {
        Matcher korean = KOREAN_SPEAKER.matcher(text);
        Matcher english = ENGLISH_SPEAKER.matcher(text);
        boolean bilingual = korean.matches();
        Matcher speaker = bilingual ? korean : english;
        boolean split = bilingual || english.matches();
        Block block = new Block(split ? speaker.group(1) : "", number, false, false);
        block.bilingualSpeaker = bilingual;
        block.paragraphs.add(split ? speaker.group(2) : text);
        return block;
    }

    private static void appendDialogue(Block block, String line) {
        if (block.bilingualSpeaker && !block.speakerAliasSeen) {
            Matcher alias = SPEAKER_ALIAS.matcher(line);
            if (alias.matches()) {
                line = alias.group(2);
                block.speakerAliasSeen = true;
            } else {
                Matcher possibleAlias = ENGLISH_SPEAKER.matcher(line);
                if (possibleAlias.matches() && HANGUL.matcher(possibleAlias.group(2)).find()) {
                    line = possibleAlias.group(2);
                    block.speakerAliasSeen = true;
                }
            }
        }
        if (line.isEmpty()) return;
        int last = block.paragraphs.size() - 1;
        String previous = block.paragraphs.get(last);
        boolean korean = HANGUL.matcher(line).find();
        if (korean != HANGUL.matcher(previous).find()) {
            block.paragraphs.add(line);
        } else {
            block.paragraphs.set(last, joinWrapped(previous, line));
        }
    }

    private static String joinWrapped(String previous, String line) {
        String separator = HANGUL_END.matcher(previous).matches()
                && HANGUL_SUFFIX.matcher(line).matches() ? "" : " ";
        return previous + separator + line;
    }

    private static void addParagraph(Block block, String line) {
        List<String> paragraphs = block.paragraphs;
        int oldIndex = paragraphs.size() - 1;
        if (oldIndex < 0) {
            paragraphs.add(line);
            return;
        }
        String previous = paragraphs.get(oldIndex);
        boolean korean = HANGUL.matcher(line).find();
        boolean previousKorean = HANGUL.matcher(previous).find();
        if (line.startsWith("□") || NUMBERED_LIST.matcher(line).matches()
                || korean != previousKorean || previous.matches(".*[.!?]([”’\\\")\\]]| □)*$")) {
            paragraphs.add(line);
        } else {
            paragraphs.set(oldIndex, joinWrapped(previous, line));
        }
    }
}
