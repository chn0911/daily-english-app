package com.chn0911.dailyenglish;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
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
        int gutter = Ui.dp(this, width >= Ui.dp(this, 600) ? 25 : 16);
        FrameLayout.LayoutParams layout = (FrameLayout.LayoutParams) article.getLayoutParams();
        layout.width = Math.max(1, Math.min(width - gutter * 2, Ui.dp(this, 880)));
        article.setLayoutParams(layout);
    }

    void show(StudyContent.Section section, int index, int total, int restoreScroll) {
        article.removeAllViews();
        Ui.pad(article, 0, 17, 0, 22);
        TextView step = Ui.text(getContext(), String.format(Locale.ROOT, "%02d / %02d", index + 1, total),
                13, Ui.BLUE, true);
        article.addView(step);
        Ui.gap(article, 4);
        TextView title = Ui.heading(getContext(), section.part.label, 29, Ui.INK);
        if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        article.addView(title);
        Ui.gap(article, 12);

        for (StudyContent.Block block : section.blocks) {
            showBlock(section, block);
        }
        addInkExpander(article, section.part.name() + "/notes", "학습 메모");
        post(() -> scrollTo(0, restoreScroll));
    }

    private void showBlock(StudyContent.Section section, StudyContent.Block block) {
        Context context = getContext();
        if (block.note && block.paragraphs.isEmpty()) return;
        String label = block.heading;
        if (block.paragraphs.isEmpty() && !label.isEmpty() && !block.prompt) {
            Ui.gap(article, 5);
            TextView subheading = Ui.text(context, label, 18, Ui.INK, true);
            if (android.os.Build.VERSION.SDK_INT >= 28) subheading.setAccessibilityHeading(true);
            article.addView(subheading);
            Ui.gap(article, 10);
            return;
        }

        LinearLayout card = Ui.column(context);
        boolean keyed = !block.number.isEmpty() || block.prompt;
        if (keyed) {
            card.setBackground(Ui.rounded(context, Ui.WHITE, 15, Ui.OUTLINE));
            Ui.pad(card, 16, 12, 16, 13);
        } else {
            Ui.pad(card, 1, 5, 1, 5);
        }
        article.addView(card);
        boolean dialogue = keyed && section.part == StudyContent.Part.LISTEN && !block.number.isEmpty();
        if (!block.number.isEmpty()) {
            String labelWithNumber = dialogue && !label.isEmpty() ? block.number + "  ·  " + label : block.number;
            card.addView(Ui.text(context, labelWithNumber, 13, Ui.BLUE, true));
            Ui.gap(card, 4);
        }
        if (!label.isEmpty() && !dialogue) {
            card.addView(Ui.text(context, label, 19, Ui.INK, true));
            if (!block.paragraphs.isEmpty()) Ui.gap(card, 6);
        }
        for (int i = 0; i < block.paragraphs.size(); i++) {
            String paragraph = block.paragraphs.get(i);
            boolean lead = keyed && (label.isEmpty() || dialogue) && i == 0;
            TextView line = Ui.text(context, paragraph, lead ? 20 : 18, lead ? Ui.INK : Ui.MUTED, lead);
            line.setLineSpacing(Ui.dp(this, 4), 1f);
            card.addView(line);
            if (i + 1 < block.paragraphs.size()) Ui.gap(card, 7);
        }
        if (block.prompt) {
            String key = section.part.name() + "/" + block.answerKey();
            addAnswer(card, key);
            addInkExpander(card, key, "S펜 필기");
        }
        Ui.gap(article, 10);
    }

    private void addAnswer(LinearLayout card, String key) {
        String preference = "answer/" + lesson.dayKey() + "/" + key;
        Ui.gap(card, 9);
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
