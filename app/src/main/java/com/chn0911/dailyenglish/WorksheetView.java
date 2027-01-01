package com.chn0911.dailyenglish;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import java.util.ArrayList;
import java.util.List;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.Locale;

@SuppressLint("ViewConstructor") // Created with the current lesson, local progress and action handlers.
final class WorksheetView extends ScrollView {
    interface Actions {
        void play(StudyContent.Part part, int zeroBasedIndex, boolean repeat);
        boolean saved(StudyContent.Part part, StudyContent.Block block);
        boolean toggleSaved(StudyContent.Part part, StudyContent.Block block);
        StudyContent.Block answerFor(String number);
    }

    private static final class CueCard {
        final LinearLayout card;
        final View play;
        final TextView status;
        CueCard(LinearLayout card, View play, TextView status) {
            this.card = card; this.play = play; this.status = status;
        }
    }

    private Actions actions;
    private StudyContent.Part currentPart;
    private final List<CueCard> cueCards = new ArrayList<>();
    private int activeIndex = -1;
    private boolean activePlaying;
    private String grammarCategory = "";
    private final LinearLayout article;
    private final Lesson lesson;
    private final SharedPreferences progress;
    private final Runnable saveError;

    WorksheetView(Context context, Lesson lesson, SharedPreferences progress, Runnable saveError) {
        super(context);
        this.lesson = lesson;
        this.progress = progress;
        this.saveError = saveError;
        setFillViewport(true);
        setClipToPadding(false);
        setBackgroundColor(Ui.PAPER);
        FrameLayout column = new FrameLayout(context);
        addView(column, new ScrollView.LayoutParams(-1, -2));
        article = Ui.column(context);
        column.addView(article, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        if (width == oldWidth) return;
        int gutter = Ui.dp(this, width >= Ui.dp(this, 600) ? 22 : 10);
        FrameLayout.LayoutParams layout = (FrameLayout.LayoutParams) article.getLayoutParams();
        layout.width = Math.max(1, Math.min(width - gutter * 2, Ui.dp(this, 880)));
        article.setLayoutParams(layout);
    }

    void setActions(Actions actions) { this.actions = actions; }

    void show(StudyContent.Section section, int index, int total, int restoreScroll) {
        article.removeAllViews();
        currentPart = section.part;
        cueCards.clear();
        activeIndex = -1;
        activePlaying = false;
        grammarCategory = "";
        Ui.pad(article, 0, 8, 0, 14);
        Context context = getContext();
        LinearLayout intro = Ui.column(context);
        intro.setBackground(Ui.rounded(context, Ui.NAVY, 15, 0));
        Ui.pad(intro, 15, 10, 15, 12);
        LinearLayout top = Ui.row(context);
        TextView step = Ui.text(context, String.format(Locale.ROOT, "STEP %02d  /  %02d", index + 1, total),
                12, 0xffcbdcff, true);
        step.setLetterSpacing(.08f);
        top.addView(step, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(Ui.text(context, "30 MIN STUDY", 11, 0xffcbdcff, true));
        intro.addView(top);
        Ui.gap(intro, 3);
        TextView title = Ui.heading(context, section.part.label, 23, Ui.WHITE);
        if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        intro.addView(title);
        Ui.gap(intro, 4);
        TextView help = Ui.text(context, subtitle(section.part), 14, 0xffd5e1f5, false);
        help.setLineSpacing(Ui.dp(this, 2), 1f);
        intro.addView(help);
        Ui.gap(intro, 7);
        LinearLayout track = Ui.row(context);
        for (int i = 0; i < total; i++) {
            View segment = new View(context);
            segment.setBackground(Ui.rounded(context, i <= index ? 0xffa8c6ff : 0xff3e557d, 3, 0));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 4), 1);
            if (i > 0) lp.leftMargin = Ui.dp(this, 4);
            track.addView(segment, lp);
        }
        intro.addView(track);
        article.addView(intro);
        Ui.gap(article, 9);
        for (StudyContent.Block block : section.blocks) showBlock(section, block);
        // Preserve the actual writable note area, not the printed PDF margin/placeholder.
        addInkExpander(article, section.part.name() + "/notes", "학습 메모  ·  필기 열기");
        post(() -> scrollTo(0, restoreScroll));
    }

    private String subtitle(StudyContent.Part part) {
        switch (part) {
            case LISTEN: return "한 대사씩 듣고, 다시 재생하거나 반복해 보세요.";
            case SHADOW: return "끊어 읽기와 억양을 따라 말하고 필요한 문장을 반복하세요.";
            case EXPRESSIONS: return "실생활 예문으로 익히고 나만의 표현집에 저장하세요.";
            case GRAMMAR: return "핵심 규칙을 이해하고 예문과 발음을 함께 연습하세요.";
            case PRACTICE: return "먼저 직접 답하고, 바로 아래에서 정답과 해설을 확인하세요.";
            case SPEAKING: return "키워드로 답변을 구성하고 소리 내어 말해 보세요.";
            case ANSWERS: return "예시 답안과 해설을 읽고 다시 도전하세요.";
            default: return "새로운 표현을 익혀 보세요.";
        }
    }

    void highlight(StudyContent.Part part, int index, boolean playing, boolean follow) {
        // Main's audio ticker can update frequently; don't mutate or scroll unchanged rows.
        if (part != currentPart || index < 0 || index >= cueCards.size()) index = -1;
        if (index == activeIndex && playing == activePlaying) return;
        int previous = activeIndex;
        if (previous >= 0 && previous < cueCards.size()) setCueActive(cueCards.get(previous), false, false);
        activeIndex = index;
        activePlaying = playing;
        if (index < 0) return;
        CueCard cue = cueCards.get(index);
        setCueActive(cue, true, playing);
        if (StudyScrollPolicy.shouldFollow(follow, playing, previous, index)) {
            post(() -> {
                if (activeIndex < 0 || activeIndex >= cueCards.size() || cueCards.get(activeIndex) != cue) return;
                int[] viewport = new int[2], loc = new int[2];
                getLocationInWindow(viewport); cue.card.getLocationInWindow(loc);
                int topY = loc[1] - viewport[1];
                if (StudyScrollPolicy.cardOutside(topY, getHeight(), Ui.dp(this, 8), Ui.dp(this, 48)))
                    smoothScrollTo(0, Math.max(0, getScrollY() + topY - Ui.dp(this, 12)));
            });
        }
    }

    void reveal(String number) {
        View target=article.findViewWithTag("block/"+number);
        if(target==null)return;
        post(()->{
            if(!target.isAttachedToWindow())return;
            int[] here=new int[2],there=new int[2];getLocationInWindow(here);target.getLocationInWindow(there);
            smoothScrollTo(0,Math.max(0,getScrollY()+there[1]-here[1]-Ui.dp(this,12)));
        });
    }

    private void setCueActive(CueCard cue, boolean active, boolean playing) {
        cue.card.setBackground(Ui.rounded(getContext(), active ? Ui.WASH : Ui.WHITE,
                18, active ? Ui.BLUE : Ui.OUTLINE));
        cue.status.setText(active ? "●" : " ");
        cue.status.setContentDescription(active ? (playing ? "재생 중" : "선택된 문장") : "");
        cue.status.setVisibility(active ? View.VISIBLE : View.INVISIBLE);
        Ui.setIcon(cue.play, "play");
        cue.play.setContentDescription(active && playing ? "이 대사 다시 듣기" : "이 대사 듣기");
        cue.play.setTooltipText(active && playing ? "다시 듣기" : "듣기");
    }

    private void showBlock(StudyContent.Section section, StudyContent.Block block) {
        if (block.note) return;
        Context context = getContext();
        boolean numbered = !block.number.isEmpty();
        boolean dialogue = numbered && section.part == StudyContent.Part.LISTEN;
        boolean shadow = numbered && section.part == StudyContent.Part.SHADOW;
        boolean expression = numbered && section.part == StudyContent.Part.EXPRESSIONS;
        boolean grammar = numbered && section.part == StudyContent.Part.GRAMMAR;
        if (grammar && !block.category.equals(grammarCategory)) {
            grammarCategory = block.category;
            TextView group = Ui.text(context, grammarCategory.isEmpty() ? "핵심 정리" : grammarCategory,
                    19, Ui.INK, true);
            Ui.pad(group, 2, 7, 0, 5);
            if (android.os.Build.VERSION.SDK_INT >= 28) group.setAccessibilityHeading(true);
            article.addView(group);
            Ui.gap(article, 8);
        }
        if (!numbered && !block.prompt && block.paragraphs.isEmpty()) {
            if (block.heading.isEmpty()) return;
            TextView h = Ui.heading(context, block.heading, 18, Ui.INK);
            Ui.pad(h, 2, 5, 0, 6); article.addView(h); return;
        }
        LinearLayout card = Ui.column(context);
        card.setBackground(Ui.rounded(context, Ui.WHITE, 18, Ui.OUTLINE));
        Ui.pad(card, 12, 7, 12, 11);
        article.addView(card);
        if (!block.number.isEmpty()) card.setTag("block/"+block.number);
        LinearLayout meta = Ui.row(context);
        String label = numbered ? block.number : "";
        if (dialogue && !block.heading.isEmpty()) label += "  ·  " + block.heading;
        else if (shadow) label += "  ·  SHADOW";
        else if (grammar) label = block.category + "  " + label;
        else if (expression) label += "  ·  EXPRESSION";
        else if (section.part == StudyContent.Part.PRACTICE && numbered) label = "QUESTION  " + label;
        else if (section.part == StudyContent.Part.ANSWERS && numbered) label = "ANSWER  " + label;
        TextView eyebrow = Ui.text(context, label, 12, Ui.BLUE, true);
        if (dialogue || shadow) {
            eyebrow.setSingleLine(true);
            eyebrow.setEllipsize(android.text.TextUtils.TruncateAt.END);
        }
        meta.addView(eyebrow, new LinearLayout.LayoutParams(0, -2, 1));
        TextView status = Ui.text(context, "●", 11, Ui.BLUE, true);
        if (dialogue || shadow) {
            status.setVisibility(View.INVISIBLE);
            status.setGravity(Gravity.CENTER);
            meta.addView(status, new LinearLayout.LayoutParams(Ui.dp(this, 14), -2));
            int cueIndex = cueCards.size();
            View play = Ui.icon(context, "play", "이 대사 듣기", Ui.WASH, Ui.BLUE,
                    () -> { if (actions != null) actions.play(section.part, cueIndex, false); });
            View repeat = Ui.icon(context, "repeat", "이 대사 반복 듣기", Ui.WASH, Ui.BLUE,
                    () -> { if (actions != null) actions.play(section.part, cueIndex, true); });
            meta.addView(play);
            Ui.gap(meta, 3);
            meta.addView(repeat);
            Ui.gap(meta, 3);
            cueCards.add(new CueCard(card, play, status));
        }
        if (dialogue || shadow || expression) addFavorite(meta, section.part, block);
        if (!label.isEmpty() || dialogue || shadow || expression) card.addView(meta);
        if (!label.isEmpty()) Ui.gap(card, 3);

        if (dialogue || shadow) {
            String english = block.english.isEmpty() && !block.paragraphs.isEmpty() ? block.paragraphs.get(0) : block.english;
            TextView sentence = Ui.text(context, english, 20, Ui.INK, true);
            sentence.setLineSpacing(Ui.dp(this, 3), 1.03f);
            if (shadow) sentence.setText(shadowText(english));
            card.addView(sentence);
            if (!block.korean.isEmpty()) {
                Ui.gap(card, 6);
                TextView meaning = Ui.text(context, block.korean, 15, Ui.MUTED, false);
                meaning.setLineSpacing(Ui.dp(this, 3), 1.04f);
                card.addView(meaning);
            }
        } else {
            if (!block.heading.isEmpty()) {
                String heading = block.heading;
                String secondary = "";
                if (grammar && block.category.contains("발음")) {
                    int slash = heading.indexOf('/');
                    if (slash > 0) {
                        secondary = heading.substring(slash).trim();
                        heading = heading.substring(0, slash).trim();
                    }
                } else if (expression) {
                    java.util.regex.Matcher hangul = java.util.regex.Pattern.compile("[가-힣]").matcher(heading);
                    if (hangul.find() && hangul.start() > 0) {
                        int split = hangul.start();
                        while (split > 0 && "~· :".indexOf(heading.charAt(split - 1)) >= 0) split--;
                        secondary = heading.substring(split).trim();
                        heading = heading.substring(0, split).trim();
                    }
                }
                TextView title = Ui.text(context, heading, expression || grammar ? 20 : 18, Ui.INK, true);
                title.setLineSpacing(Ui.dp(this, 3), 1f);
                card.addView(title);
                if (!secondary.isEmpty()) {
                    Ui.gap(card, 6);
                    TextView detail = Ui.text(context, secondary, 15, Ui.BLUE, true);
                    card.addView(detail);
                }
                Ui.gap(card, 5);
            }
            if (grammar && block.category.contains("발음")) {
                TextView tip = Ui.text(context, "발음 포인트", 11, Ui.BLUE, true);
                card.addView(tip); Ui.gap(card, 5);
            }
            for (int i = 0; i < block.paragraphs.size(); i++) {
                String paragraph = block.paragraphs.get(i);
                boolean english = !paragraph.matches(".*[가-힣].*");
                TextView line = Ui.text(context, paragraph, english ? 18 : 15, english ? Ui.INK : Ui.MUTED, english);
                line.setLineSpacing(Ui.dp(this, 3), 1.04f);
                if ((grammar || expression) && english) {
                    LinearLayout example = Ui.column(context);
                    Ui.pad(example, 10, 7, 10, 8);
                    example.setBackground(Ui.rounded(context, Ui.WASH, 11, 0));
                    example.addView(Ui.text(context, "EXAMPLE", 10, Ui.BLUE, true));
                    Ui.gap(example, 4); example.addView(line); card.addView(example);
                } else card.addView(line);
                if (i + 1 < block.paragraphs.size()) Ui.gap(card, 5);
            }
        }
        if (block.prompt) {
            String key = section.part.name() + "/" + block.answerKey();
            addAnswer(card, key);
            if (section.part == StudyContent.Part.PRACTICE && actions != null) {
                StudyContent.Block answer = actions.answerFor(block.number);
                if (answer != null) addReveal(card, answer);
            }
            addInkExpander(card, key, "S펜 필기");
        }
        Ui.gap(article, 7);
    }

    private CharSequence shadowText(String english) {
        // PDF's slash markers indicate intentional chunk boundaries, not clickable checkboxes.
        SpannableString text = new SpannableString(english);
        for (int i = 0; i < english.length(); i++) if (english.charAt(i) == '/') {
            text.setSpan(new ForegroundColorSpan(Ui.BLUE), i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return text;
    }

    private void addFavorite(LinearLayout row, StudyContent.Part part, StudyContent.Block block) {
        if (actions == null) return;
        Context context = getContext();
        View container = Ui.icon(context, actions.saved(part, block) ? "bookmark-fill" : "bookmark",
                actions.saved(part, block) ? "문장 저장 해제" : "문장 저장", Ui.WHITE, Ui.BLUE, () -> {});
        row.addView(container);
        container.setOnClickListener(v -> {
            boolean saved = actions.toggleSaved(part, block);
            Ui.setIcon(v, saved ? "bookmark-fill" : "bookmark");
            v.setContentDescription(saved ? "문장 저장 해제" : "문장 저장");
            v.setTooltipText(saved ? "문장 저장 해제" : "문장 저장");
            v.setSelected(saved);
        });
    }

    private void addReveal(LinearLayout card, StudyContent.Block answer) {
        Context context = getContext();
        Ui.gap(card, 10);
        LinearLayout reveal = Ui.column(context);
        reveal.setBackground(Ui.rounded(context, Ui.WASH, 12, 0));
        Ui.pad(reveal, 13, 12, 13, 13);
        reveal.addView(Ui.text(context, "정답 및 해설", 12, Ui.BLUE, true));
        Ui.gap(reveal, 7);
        if (!answer.heading.isEmpty()) reveal.addView(Ui.text(context, answer.heading, 17, Ui.INK, true));
        for (String paragraph : answer.paragraphs) {
            boolean english = !paragraph.matches(".*[가-힣].*");
            TextView line = Ui.text(context, paragraph, english ? 18 : 15, english ? Ui.INK : Ui.MUTED, english);
            line.setLineSpacing(Ui.dp(this, 3), 1.04f);
            reveal.addView(line); Ui.gap(reveal, 5);
        }
        reveal.setVisibility(View.GONE);
        TextView toggle = Ui.button(context, "정답 확인  ▾", Ui.WASH, Ui.BLUE, () -> {});
        toggle.setOnClickListener(v -> {
            boolean open = reveal.getVisibility() != View.VISIBLE;
            reveal.setVisibility(open ? View.VISIBLE : View.GONE);
            toggle.setText(open ? "정답 숨기기  ▴" : "정답 확인  ▾");
        });
        card.addView(toggle); Ui.gap(card, 6); card.addView(reveal);
    }

    private void addAnswer(LinearLayout card, String key) {
        String preference = "answer/" + lesson.dayKey() + "/" + key;
        Ui.gap(card, 6);
        EditText answer = new EditText(getContext());
        answer.setGravity(Gravity.TOP | Gravity.START);
        answer.setTextSize(18);
        answer.setTextColor(Ui.INK);
        answer.setHintTextColor(Ui.MUTED);
        answer.setHint("영어로 답안 쓰기");
        answer.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        answer.setMinLines(2);
        answer.setBackground(Ui.rounded(getContext(), Ui.PAPER, 10, Ui.OUTLINE));
        Ui.pad(answer, 12, 10, 12, 10);
        answer.setText(progress.getString(preference, ""));
        answer.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                progress.edit().putString(preference, text.toString()).apply();
            }
        });
        card.addView(answer);
    }

    private void addInkExpander(LinearLayout card, String key, String label) {
        Context context = getContext();
        String filename = key.replaceAll("[^\\p{L}\\p{N}_-]+", "_") + ".json";
        File path = new File(context.getFilesDir(), "study-ink/" + lesson.number + "/" + filename);
        LinearLayout drawing = Ui.column(context);
        drawing.setVisibility(View.GONE);
        TextView toggle = Ui.button(context, label, Ui.WASH, Ui.BLUE, () -> {
            boolean open = drawing.getVisibility() != View.VISIBLE;
            if (open && drawing.getChildCount() == 0) addPad(drawing, path);
            drawing.setVisibility(open ? View.VISIBLE : View.GONE);
        });
        card.addView(toggle);
        card.addView(drawing);
    }

    private void addPad(LinearLayout drawing, File path) {
        Context context = getContext();
        InkPad pad = new InkPad(context, path, false, saveError);
        LinearLayout tools = Ui.row(context);
        View[] modes = new View[3];
        modes[0] = Ui.icon(context, "pen", "S펜으로 쓰기", Ui.WASH, Ui.BLUE, () -> {
            pad.stylusOnly();
            selectTool(modes, 0);
        });
        modes[1] = Ui.icon(context, "finger", "손가락으로 쓰기", Ui.PAPER, Ui.BLUE, () -> {
            pad.fingerInk();
            selectTool(modes, 1);
        });
        modes[2] = Ui.icon(context, "erase", "획 지우기", Ui.PAPER, Ui.BLUE, () -> {
            pad.eraseInk();
            selectTool(modes, 2);
        });
        for (View mode : modes) tools.addView(mode);
        selectTool(modes, 0);
        tools.addView(Ui.icon(context, "undo", "필기 실행 취소", Ui.PAPER, Ui.BLUE, pad::undo));
        drawing.addView(tools);
        drawing.addView(pad, new LinearLayout.LayoutParams(-1, Ui.dp(this, 208)));
    }

    private void selectTool(View[] modes, int selected) {
        for (int index = 0; index < modes.length; index++) {
            View mode = modes[index];
            mode.setSelected(index == selected);
            mode.setBackground(Ui.touch(getContext(), index == selected ? Ui.WASH : Ui.PAPER, 12, 0));
        }
    }
}
