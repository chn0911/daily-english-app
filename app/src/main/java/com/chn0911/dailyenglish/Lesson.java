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
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Lesson {
    private static final Pattern PATH = Pattern.compile(
            "((\\d{4})/(\\d{2})/(\\d{4}-\\d{2}-\\d{2})/(Day(\\d+)_([^/]+)))/([^/]+)");
    private static final Pattern SHA = Pattern.compile("[a-f0-9]{40}");

    enum Kind {
        PDF(".pdf"), DIALOGUE("_Dialogue.mp3"), SHADOW("_Slow_Shadowing.mp3"),
        SCRIPT("_Dialogue_Script.txt"), VOCABULARY_JSON("_Vocabulary.json"),
        VOCABULARY_PDF("_Vocabulary.pdf"), VOCABULARY_AUDIO("_Vocabulary.mp3");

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
    final int number;
    final String title;
    String koreanTitle = "";
    private final Map<Kind, Asset> assets = new EnumMap<>(Kind.class);

    private Lesson(String id, LocalDate date, int number, String title) {
        this.id = id;
        this.date = date;
        this.number = number;
        this.title = title;
        this.koreanTitle = defaultKoreanTitle(number);
    }

    String dayKey() {
        return "day/" + number;
    }

    String label() {
        return String.format(Locale.ROOT, "Day %03d", number);
    }

    Asset asset(Kind kind) {
        return assets.get(kind);
    }

    boolean hasVocabulary() {
        return asset(Kind.VOCABULARY_JSON) != null && asset(Kind.VOCABULARY_PDF) != null
                && asset(Kind.VOCABULARY_AUDIO) != null;
    }

    static List<Lesson> parse(JSONArray tree) throws JSONException {
        return parse(tree, null);
    }

    static List<Lesson> parse(JSONArray tree, JSONObject topics) throws JSONException {
        Map<String, Lesson> found = new LinkedHashMap<>();
        for (int i = 0; i < tree.length(); i++) {
            JSONObject entry = tree.getJSONObject(i);
            if (!"blob".equals(entry.optString("type")) ||
                    !"100644".equals(entry.optString("mode", "100644"))) continue;
            String path = entry.getString("path");
            Matcher match = PATH.matcher(path);
            if (!match.matches()) continue;
            LocalDate date;
            int number;
            try {
                date = LocalDate.parse(match.group(4));
                number = Integer.parseInt(match.group(6));
            } catch (DateTimeParseException | NumberFormatException ignored) {
                continue;
            }
            if (number <= 0 || !match.group(4).startsWith(match.group(2) + "-" + match.group(3) + "-")) continue;
            String stem = "Day" + match.group(6) + "_" + date;
            String sha = entry.getString("sha");
            long size = entry.optLong("size", -1);
            if (!SHA.matcher(sha).matches() || size <= 0) continue;
            for (Kind kind : Kind.values()) {
                if (!(stem + kind.suffix).equals(match.group(8))) continue;
                String id = match.group(4) + "-Day" + match.group(6);
                Lesson lesson = found.computeIfAbsent(match.group(1), key ->
                        new Lesson(id, date, number, displayTitle(match.group(7))));
                if (topics != null) {
                    String korean = topics.optString(id, "");
                    if (!korean.isEmpty()) lesson.koreanTitle = korean;
                }
                lesson.assets.put(kind, new Asset(sha, size));
            }
        }
        Map<Integer, Lesson> ordered = new TreeMap<>();
        for (Lesson candidate : found.values()) {
            if (candidate.asset(Kind.PDF) == null) continue;
            Lesson existing = ordered.get(candidate.number);
            if (existing == null || candidate.date.isAfter(existing.date)) {
                ordered.put(candidate.number, candidate);
            }
        }
        return Collections.unmodifiableList(new ArrayList<>(ordered.values()));
    }

    boolean matchesQuery(String query) {
        String needle = normalizeSearch(query);
        if (needle.isEmpty()) return true;
        // Exact Day number, including "3", "003", "Day 003" or "Day003".
        Matcher numeric = Pattern.compile("^(?:day\\s*)?#?\\s*([0-9]+)$").matcher(needle);
        if (numeric.matches()) {
            try { return Integer.parseInt(numeric.group(1)) == number; }
            catch (NumberFormatException tooLarge) { return false; }
        }
        String haystack = normalizeSearch(title + " " + koreanTitle + " " + label());
        // All terms may be entered, in either language, independent of whitespace.
        for (String part : needle.split("\\s+")) {
            if (!haystack.contains(part) && !haystack.replace(" ", "").contains(part)) return false;
        }
        return true;
    }

    private static String normalizeSearch(String value) {
        if (value == null) return "";
        return java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).trim().replaceAll("\\s+", " ");
    }

    /** Parse the archive's actual Markdown table, excluding untrusted HTML and prose. */
    static JSONObject readmeTopics(String date, String markdown) throws JSONException {
        JSONObject topics = new JSONObject();
        Pattern row = Pattern.compile("^\\s*\\|\\s*\\*\\*([0-9]+)\\*\\*\\s*\\|\\s*\\*\\*(.+?)\\*\\*\\s*<br\\s*/?>", Pattern.CASE_INSENSITIVE);
        for (String line : markdown.split("\\R")) {
            Matcher match = row.matcher(line);
            if (!match.find()) continue;
            String korean = match.group(2).replaceAll("<[^>]*>", "").trim();
            if (korean.isEmpty() || korean.length() > 200 || !korean.matches(".*[가-힣].*")) continue;
            topics.put(date + "-Day" + match.group(1), korean);
        }
        return topics;
    }

    // Verified existing 52 archived topics, used immediately with old/offline catalog caches.
    private static String defaultKoreanTitle(int number) {
        return number > 0 && number <= INITIAL_KOREAN.length ? INITIAL_KOREAN[number - 1] : "";
    }
    private static final String[] INITIAL_KOREAN = {
        "불량 무선 이어폰 교환하기",
        "열차 지연으로 환승 놓쳤을 때",
        "가족 스마트폰 사용 규칙 정하기",
        "동료의 제안에 건설적인 피드백 하기",
        "식이 요구에 맞는 식당 선택하기",
        "이웃에게 소음을 줄여 달라고 하기",
        "구독 서비스 유지 여부 상의하기",
        "오해하기 쉬운 그래프를 동료에게 설명하기",
        "호텔 예약 이름 정정하기",
        "중요한 화상통화를 위한 조용한 공간 마련",
        "친구에게 택배 수령 부탁하기",
        "장보기 편의성과 음식물 쓰레기 줄이기",
        "지켜지지 않은 집 수리 방문 일정 해결하기",
        "출장 경비 환급 규정 확인하기",
        "오랜 휴식 후 운동 루틴 다시 시작하기",
        "가족과 합리적인 스마트폰 교체 시기를 논의하기",
        "소프트웨어 배포를 되돌린 이유 설명하기",
        "지역사회 봉사 행사 역할과 일정 조율하기",
        "비행기에서 정중하게 좌석 교환 제안하기",
        "친구의 초대를 거절한 뒤 오해 풀기",
        "절판된 책을 구하기 위해 도서관에 문의하기",
        "주 4일 근무제의 장단점에 관해 이야기하기",
        "정비소에서 예상보다 많은 수리 견적의 이유 묻기",
        "여러 팀이 관련된 데이터 품질 문제의 담당자 정하기",
        "학부모 상담에서 아이에게 필요한 학습 지원 설명하기",
        "공항에서 지연된 위탁 수하물 찾기",
        "업무가 많을 때 추가 책임을 정중하게 거절하기",
        "동네 공원의 자동차 통행 제한에 대해 토론하기",
        "예산에 맞춰 센스 있는 선물용 꽃다발 주문하기",
        "상대방 이름이 기억나지 않을 때 자연스럽게 대화 이어가기",
        "회의적인 동료에게 회사 정책 변경 설명하기",
        "서로 점검하는 친구와 현실적인 새해 목표 세우기",
        "약국에서 낯선 일반의약품 표기 확인하기",
        "프로젝트 기획 회의에서 상충하는 우선순위 조율하기",
        "박물관 접근성 및 가이드 투어 문의하기",
        "집안일을 공평하게 나누는 방법 의논하기",
        "AI 비서 사용 시 개인정보 보호에 대해 이야기하기",
        "미용실 상담 중 원하는 스타일 조정 요청하기",
        "카페에서 중복 결제 해결하기",
        "직무 관련 자격증 과정 수강 여부 결정하기",
        "수리점에서 고장 난 여행 가방 수리 의뢰하기",
        "고령 주민을 위한 대중교통 접근성 개선 논의하기",
        "임대 아파트를 둘러보며 생활에 필요한 조건 확인하기",
        "데이터 분석 결과를 보고하며 추정과 확인된 사실 구분하기",
        "해외의 낯선 동네에서 길을 잃었을 때 방향 묻기",
        "아이의 첫 혼자 심부름과 자립 범위 상의하기",
        "결말을 밝히지 않고 소설 추천하기",
        "갑작스러운 날씨 변화에 주말 당일치기 여행 계획 바꾸기",
        "세탁소에서 옷의 얼룩과 관리 방법 문의하기",
        "떠나는 동료에게 업무 인수인계 내용 확인하기",
        "자주 늦는 친구에게 정중하게 시간 약속 지키기 요청하기",
        "역사적 건물을 보존할지 현대식 건물로 대체할지 논의하기",
    };

    private static String displayTitle(String folderTitle) {
        return folderTitle.replace("_s_", "'s_").replace('_', ' ').replace("Opic", "OPIc");
    }
}
