package com.chn0911.dailyenglish;

import java.io.IOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Translates the printable lesson format into clean interactive study content. */
final class StudyContent {
    enum Part {
        LISTEN("듣기·대화"), SHADOW("쉐도잉"), EXPRESSIONS("원어민 표현"),
        GRAMMAR("문법·발음"), PRACTICE("실전 문제"), SPEAKING("말하기"),
        ANSWERS("정답·해설"), EXTRA("추가 학습");
        final String label;
        Part(String label) { this.label = label; }
    }

    static final class Section {
        final Part part;
        final List<Block> blocks = new ArrayList<>();
        Section(Part part) { this.part = part; }
    }

    static final class Block {
        String heading;
        final String number;
        final boolean prompt;
        final boolean note;
        String category = "";
        String english = "";
        String korean = "";
        final List<String> paragraphs = new ArrayList<>();

        Block(String heading, String number, boolean prompt, boolean note) {
            this.heading = heading;
            this.number = number;
            this.prompt = prompt;
            this.note = note;
        }

        String answerKey() { return number.isEmpty() ? heading : number; }
    }

    private static final Pattern NUMBERED = Pattern.compile("^([0-9]{2})(?:(?:\\s*·\\s*|\\s+)(.*))?$");
    private static final Pattern HANGUL = Pattern.compile("[가-힣]");
    private static final Pattern KOREAN_SPEAKER = Pattern.compile("^([가-힣]+(?:\\s+[가-힣]+)?)\\s+([A-Za-z].*)$");
    private static final Pattern ENGLISH_SPEAKER = Pattern.compile("^([A-Z][a-z]+):?\\s+(.+)$");
    private static final Pattern ALIAS = Pattern.compile("^(Agent|Customer|Guest|Neighbor|Parent|Receptionist|Resident|Staff|Teen|Traveler)\\b\\s*(.*)$");
    private static final Pattern HANGUL_SUFFIX = Pattern.compile("^(?:다[.?!]|요[.?!]|며[, ]|니다[.?!]|습니다[.?!]|은 |는 |을 |를 |에 |에서 ).*");
    private static final Pattern FOOTER = Pattern.compile("^\\d{1,2}\\s*/\\s*\\d{1,2}$");
    private static final Pattern SCRIPT_LINE = Pattern.compile("^([^:：]{1,60})[:：]\\s*(.+)$");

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
                String line = clean(raw);
                if (line.isEmpty() || header(line, englishTitle)) continue;
                Part recognized = sectionMarker(line);
                if (recognized != null && lines.isEmpty()) {
                    part = recognized;
                    continue;
                }
                lines.add(line);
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

    Block answerFor(String number) {
        for (Section s : sections) if (s.part == Part.ANSWERS)
            for (Block b : s.blocks) if (!b.number.isEmpty() && b.number.equals(number)) return b;
        return null;
    }

    StudyContent withDialogueScript(String script) {
        if (script == null || script.trim().isEmpty()) return this;
        List<String[]> turns = new ArrayList<>();
        for (String raw : script.split("\\R")) {
            String line = clean(raw);
            if (line.isEmpty()) continue;
            Matcher m = SCRIPT_LINE.matcher(line);
            if (m.matches() && !HANGUL.matcher(m.group(1)).find()) turns.add(new String[]{m.group(1).trim(), m.group(2).trim()});
            else if (!turns.isEmpty()) {
                String[] last = turns.get(turns.size() - 1);
                last[1] += " " + line;
            }
        }
        List<Block> dialogue = new ArrayList<>();
        for (Section s : sections) if (s.part == Part.LISTEN)
            for (Block b : s.blocks) if (!b.number.isEmpty()) dialogue.add(b);
        // Don't apply an incomplete or unrelated transcript to the wrong turn.
        if (turns.size() != dialogue.size() || turns.isEmpty()) return this;
        for (int i = 0; i < dialogue.size(); i++) {
            Block b = dialogue.get(i);
            if (!b.number.equals(String.format(Locale.ROOT, "%02d", i + 1))) return this;
        }
        for (int i = 0; i < dialogue.size(); i++) {
            Block b = dialogue.get(i);
            String[] t = turns.get(i);
            b.heading = t[0];
            b.english = t[1];
            b.paragraphs.clear();
            b.paragraphs.add(b.english);
            if (!b.korean.isEmpty()) b.paragraphs.add(b.korean);
        }
        return this;
    }

    private static String clean(String raw) {
        // NFKC would modify IPA and presentation characters; preserve real text.
        return Normalizer.normalize(raw, Normalizer.Form.NFC)
                .replace('\u00a0', ' ').replace('\u202f', ' ').replace('\u2003', ' ')
                // Day 003/004's embedded Korean glyph maps 대 to U+00BC; do not touch genuine fractions.
                .replaceAll("(?<=[가-힣])¼|¼(?=[가-힣])", "대")
                .replaceAll("[\\u200b-\\u200f\\u202a-\\u202e\\u2060\\uFEFF\\u00ad\\uFFFD]", "")
                .replaceAll("[□☐☑☒▢]", "")
                .trim().replaceAll("[ \\t]+", " ");
    }

    private static boolean header(String line, String title) {
        return line.matches("(?i)^Day\\s*0*\\d+\\b.*")
                || line.matches("(?i)^B2.*30\\s*MIN.*")
                || line.startsWith("MOMO ENGLISH")
                || FOOTER.matcher(line).matches()
                || (title != null && line.equalsIgnoreCase(title));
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

    private static boolean furniture(String line) {
        return line.matches("(?i)^Dialogue\\s+\\d+(?:\\s*/\\s*\\d+)?$")
                || line.matches("^(?:대화\\s*이해|쉐도잉\\s*핵심\\s*문장.*|원어민\\s*표현|문법\\s*·\\s*발음.*|실전\\s*문제|OPIc\\s*말하기\\s*연습|정답\\s*및\\s*예시\\s*답변)$")
                || line.matches("^(?:내가 (?:실제로 써 볼 표현|새롭게 익힌 표현).*|표현 메모.*|다시 연습할 문장.*|잘 안 나오는 문장 번호.*|오늘 꼭 기억할 문장.*|나만의 예문.*|내 답변 키워드.*|오늘의 교정 문장.*|내 답변에 쓸.*|발음 연습 메모.*|복습 메모.*)$")
                || line.matches("^\\d+\\s*분\\s+(?:듣기·대화 이해|쉐도잉|원어민 표현|문법·발음|실전 문제|OPIc 말하기)(?:\\s+.*)?$")
                || line.startsWith("먼저 오디오를 들은 후") || line.startsWith("연습법")
                || line.startsWith("표현을 한 덩어리로") || line.startsWith("IPA는 발음기호") || line.startsWith("IPA와 [ ]는 발음 예시")
                || line.startsWith("교재를 덮고") || line.startsWith("예시 응답은")
                || line.startsWith("과거 상황을 설명했다") || line.startsWith("구체적 예를 넣었다")
                || line.startsWith("관사·복수형·전치사를 점검했다");
    }

    private static void append(Section section, List<String> lines) {
        // Day 001–007 used unnumbered grammar/pronunciation entries.
        // Read each complete title + explanation + example group, not an empty section.
        if (section.part == Part.GRAMMAR && lines.stream().noneMatch(line -> NUMBERED.matcher(line).matches())) {
            appendLegacyGrammar(section, lines);
            return;
        }
        Block block = null;
        List<String> body = new ArrayList<>();
        String category = section.part == Part.GRAMMAR ? "문법" : "";
        for (String line : lines) {
            if (line.equals("핵심 문법") || line.startsWith("발음과 연음")) {
                finish(section, block, body);
                block = null;
                body.clear();
                category = line.equals("핵심 문법") ? "문법" : "발음·연음";
                continue;
            }
            if (furniture(line)) {
                // End a numbered item at printed note/footer, rather than merging the note into it.
                if (block != null) finish(section, block, body);
                block = null; body.clear();
                continue;
            }
            Matcher numbered = NUMBERED.matcher(line);
            boolean isNumber = numbered.matches();
            String special = "";
            if (section.part == Part.SPEAKING) {
                if (line.equalsIgnoreCase("Practice Question") || line.startsWith("모의 질문")) special = "Practice Question";
                else if (line.equalsIgnoreCase("Follow-up Question") || line.startsWith("꼬리 질문")) special = "Follow-up Question";
                else if (line.equals("말하기 흐름") || line.startsWith("답변 구조")) special = "말하기 흐름";
                else if (line.matches("^\\d+초.*")) { finish(section, block, body); block=null; body.clear(); continue; }
            }
            if (section.part == Part.ANSWERS && (line.equals("OPIc 모델 답변") || line.equalsIgnoreCase("Sample response"))) {
                if (block != null && block.heading.equals("OPIc 모델 답변")) continue;
                special = "OPIc 모델 답변";
            }
            if (!special.isEmpty() || isNumber) {
                finish(section, block, body); body.clear();
                if (!special.isEmpty()) block = new Block(special, "", section.part == Part.SPEAKING && !special.equals("말하기 흐름"), false);
                else {
                    block = new Block("", numbered.group(1), section.part == Part.PRACTICE, false);
                    if (numbered.group(2) != null && !numbered.group(2).isEmpty()) body.add(numbered.group(2));
                }
                block.category = category;
            } else if (block != null) {
                body.add(line);
            } else if (section.part == Part.EXTRA) {
                block = new Block("", "", false, false);
                body.add(line);
            }
        }
        finish(section, block, body);
    }

    private static void appendLegacyGrammar(Section section, List<String> lines) {
        String category = "";
        Block block = null;
        List<String> body = new ArrayList<>();
        int number = 0;
        for (String line : lines) {
            if (line.equals("핵심 문법") || line.startsWith("발음과 연음")) {
                finish(section, block, body);
                body.clear(); block = null; number = 0;
                category = line.equals("핵심 문법") ? "문법" : "발음·연음";
                continue;
            }
            if (category.isEmpty() || furniture(line)) continue;
            boolean title = block == null;
            if (block != null) {
                if (category.equals("발음·연음")) {
                    title = !HANGUL.matcher(line).find() && line.matches("^.+/.*(?:/|\\])$");
                } else {
                    // Legacy grammar patterns contain +, and end before a separate Korean translation.
                    title = body.size() >= 4 && line.contains("+") && HANGUL.matcher(body.get(body.size()-1)).find();
                }
            }
            if (title) {
                finish(section, block, body);
                body.clear();
                block = new Block("", String.format(Locale.ROOT, "%02d", ++number), false, false);
                block.category = category;
            }
            body.add(line);
        }
        finish(section, block, body);
    }

    private static void finish(Section section, Block block, List<String> body) {
        if (block == null || body.isEmpty()) return;
        int offset = 0;
        if (section.part == Part.LISTEN) {
            String first = body.get(0);
            Matcher kr = KOREAN_SPEAKER.matcher(first);
            Matcher en = ENGLISH_SPEAKER.matcher(first);
            if (kr.matches() || en.matches()) {
                Matcher speaker = kr.matches() ? kr : en;
                block.heading = speaker.group(1);
                body.set(0, speaker.group(2));
            } else { block.heading = first; offset = 1; }
            if (offset < body.size()) {
                Matcher alias = ALIAS.matcher(body.get(offset));
                if (HANGUL.matcher(block.heading).find() && alias.matches()) {
                    if (alias.group(2).isEmpty()) offset++;
                    else body.set(offset, alias.group(2));
                }
            }
            separateLanguages(block, body.subList(offset, body.size()));
        } else if (section.part == Part.SHADOW) {
            separateLanguages(block, body);
        } else if (section.part == Part.GRAMMAR || section.part == Part.PRACTICE || section.part == Part.EXPRESSIONS) {
            block.heading = body.get(0);
            offset = 1;
            addParagraphs(block, body.subList(offset, body.size()));
        } else {
            addParagraphs(block, body);
            if (section.part == Part.ANSWERS && !block.number.isEmpty()) {
                separateLanguages(block, body);
            }
        }
        if (!block.paragraphs.isEmpty() || !block.heading.isEmpty()) section.blocks.add(block);
    }

    private static void separateLanguages(Block block, List<String> body) {
        StringBuilder english = new StringBuilder(), korean = new StringBuilder();
        for (String rawLine : body) {
            String line = rawLine;
            if (HANGUL.matcher(block.heading).find()) {
                Matcher alias = ALIAS.matcher(line);
                Matcher named = ENGLISH_SPEAKER.matcher(line);
                if (alias.matches()) line = alias.group(2);
                else if (named.matches() && HANGUL.matcher(named.group(2)).find()) line = named.group(2);
                if (line.isEmpty()) continue;
            }
            StringBuilder dest = HANGUL.matcher(line).find() ? korean : english;
            String previous = dest.toString();
            if (!previous.isEmpty()) {
                // PDF text layers occasionally repeat a wrapped line. Never append the same tail twice.
                if (previous.equals(line) || previous.endsWith(" " + line)) continue;
                dest.setLength(0);
                dest.append(joinWrapped(previous, line));
            } else dest.append(line);
        }
        block.english = english.toString();
        block.korean = korean.toString();
        block.paragraphs.clear();
        if (!block.english.isEmpty()) block.paragraphs.add(block.english);
        if (!block.korean.isEmpty()) block.paragraphs.add(block.korean);
    }

    private static String joinWrapped(String previous, String line) {
        String separator = previous.matches(".*[가-힣]$") && HANGUL_SUFFIX.matcher(line).matches() ? "" : " ";
        return previous + separator + line;
    }

    private static void addParagraphs(Block block, List<String> body) {
        for (String line : body) {
            int last = block.paragraphs.size() - 1;
            if (last < 0) { block.paragraphs.add(line); continue; }
            String previous = block.paragraphs.get(last);
            if (previous.equals(line) || previous.endsWith(" " + line)) continue;
            if (line.matches("^\\d+[.)]\\s+.*")
                    || HANGUL.matcher(line).find() != HANGUL.matcher(previous).find()
                    || previous.matches(".*[.!?]([”’\\\"])*$")) block.paragraphs.add(line);
            else block.paragraphs.set(last, joinWrapped(previous, line));
        }
    }
}
