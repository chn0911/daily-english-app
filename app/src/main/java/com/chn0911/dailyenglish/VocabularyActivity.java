package com.chn0911.dailyenglish;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** A native companion to the Day worksheet, sharing its cache, audio player and design language. */
public final class VocabularyActivity extends Activity {
    static final String EXTRA_DAY = "day";
    static final String EXTRA_WORD = "word";
    private enum Filter { ALL, UNLEARNED, SAVED }
    private enum Clip { WHOLE, WORD, EXAMPLE, REPEAT }

    private static final class Request {
        final Vocabulary.Entry entry;
        final Clip clip;
        Request(Vocabulary.Entry entry, Clip clip) { this.entry = entry; this.clip = clip; }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private GitHubRepository repository;
    private FavoriteStore favorites;
    private VocabularyProgress progress;
    private SharedPreferences viewState;
    private StudyAudio audio;
    private Lesson lesson;
    private Vocabulary vocabulary;
    private int day, scrollPosition, pdfPage, pdfTotal;
    private String anchorWord = "";
    private boolean destroyed, foreground, recall, pdfMode, wantedPdf, loadingAudio, detailedAudio, pdfImmersive;
    private boolean pdfLoading, seeking;
    private int pdfGeneration;
    private Filter filter = Filter.ALL;
    private final Set<String> revealed = new HashSet<>();
    private Set<String> favoriteWords = new HashSet<>();
    private final Map<String, LinearLayout> cards = new HashMap<>();
    private final Map<String, TextView> learnedButtons = new HashMap<>();
    private final Map<String, View> bookmarkButtons = new HashMap<>();
    private final Map<String, LinearLayout> answerPanels = new HashMap<>();
    private final Map<String, TextView> revealButtons = new HashMap<>();
    private ScrollView scroll;
    private LinearLayout list;
    private TextView count, filterButton, recallButton;
    private ProgressBar bar;
    private TextView playerStatus, playerTime, wholeButton, speedButton, repeatButton;
    private View pauseButton;
    private SeekBar seek;
    private LinearLayout details;
    private Request pending, current;
    private File audioFile;
    private String audioProblem;
    private OriginalPdfView pdf;
    private FrameLayout pdfStatus;
    private TextView pageLabel;
    private View pagePrev, pageNext, undoButton;
    private OnBackInvokedCallback backCallback;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            paintPlayer();
            if (foreground) main.postDelayed(this, 180);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        day = getIntent().getIntExtra(EXTRA_DAY, -1);
        anchorWord = getIntent().getStringExtra(EXTRA_WORD);
        if (anchorWord == null) anchorWord = "";
        if (day <= 0) { finish(); return; }
        repository = new GitHubRepository(this);
        favorites = new FavoriteStore(this);
        progress = new VocabularyProgress(this);
        viewState = getSharedPreferences("vocabulary-view", MODE_PRIVATE);
        scrollPosition = viewState.getInt("scroll/" + day, 0);
        if (state != null) {
            scrollPosition = state.getInt("scroll", scrollPosition);
            wantedPdf = state.getBoolean("pdf");
            recall = state.getBoolean("recall");
            detailedAudio = state.getBoolean("details");
            anchorWord = state.getString("anchor", "");
            String savedFilter = state.getString("filter", "ALL");
            try { filter = Filter.valueOf(savedFilter); } catch (IllegalArgumentException ignored) {}
            java.util.ArrayList<String> shown = state.getStringArrayList("revealed");
            if (shown != null) revealed.addAll(shown);
        }
        if (!anchorWord.isEmpty()) { filter = Filter.ALL; recall = false; }
        pdfPage = viewState.getInt("page/" + day, 0);
        audio = new StudyAudio(this, this::paintPlayer);
        audio.setSpeed(viewState.getFloat("speed", 1f));
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Build.VERSION.SDK_INT >= 27 ? Color.TRANSPARENT : Ui.DEEP);
        if (Build.VERSION.SDK_INT >= 29) getWindow().setNavigationBarContrastEnforced(false);
        if (Build.VERSION.SDK_INT >= 30) {
            // PhoneWindow has no DecorView yet during onCreate. Requesting its
            // InsetsController before installing the loading view crashes on API 30+.
            getWindow().setDecorFitsSystemWindows(false);
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
        // load() installs the initial content/decor synchronously; only then
        // configure window appearance and register the back callback.
        load(false);
        applyPdfWindowMode();
        if (Build.VERSION.SDK_INT >= 33) {
            backCallback = this::goBack;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        if (vocabulary != null && !pdfMode && list != null) {
            favoriteWords = favorites.vocabularyKeys(day);
            if (filter == Filter.SAVED || filter == Filter.UNLEARNED) renderList(true);
            else { updateLearnedCount(); for (Vocabulary.Entry entry : vocabulary.entries) paintCard(entry); }
        }
        main.post(ticker);
    }
    @Override protected void onPause() {
        super.onPause();
        foreground = false;
        rememberScroll();
        if (pdf != null) pdf.flushInk();
        pending = null;
        if (audio != null) audio.pause();
        main.removeCallbacks(ticker);
    }
    @Override protected void onDestroy() {
        destroyed = true;
        if (Build.VERSION.SDK_INT >= 33 && backCallback != null)
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(backCallback);
        main.removeCallbacksAndMessages(null);
        if (audio != null) audio.release();
        if (pdf != null) pdf.close();
        super.onDestroy();
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        rememberScroll();
        state.putInt("scroll", scrollPosition);
        state.putBoolean("pdf", pdfMode || wantedPdf);
        state.putBoolean("recall", recall);
        state.putBoolean("details", detailedAudio);
        state.putString("filter", filter.name());
        state.putString("anchor", anchorWord);
        state.putStringArrayList("revealed", new java.util.ArrayList<>(revealed));
    }
    @Override public void onBackPressed() { goBack(); }
    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) applyPdfWindowMode();
    }
    private void goBack() {
        if (pdfImmersive) { setPdfImmersive(false); return; }
        if (pdfMode) returnToCards();
        else finish();
    }
    private void returnToCards() {
        closePdf();
        showCards();
    }
    private void setPdfImmersive(boolean enabled) {
        pdfImmersive=enabled;
        if (pdf!=null) pdf.setFocusMode(enabled);
        applyPdfWindowMode();
    }
    private void applyPdfWindowMode() {
        if (Build.VERSION.SDK_INT>=30) {
            // The installed DecorView may exist before it is attached; a null
            // controller is normal then. Window focus reapplies the appearance.
            android.view.WindowInsetsController controller=getWindow().getDecorView().getWindowInsetsController();
            if(controller!=null) {
                if(pdfImmersive) {
                    controller.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                    controller.hide(WindowInsets.Type.systemBars());
                } else {
                    controller.show(WindowInsets.Type.systemBars());
                }
                int lightBars=android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(lightBars, lightBars);
            }
        } else {
            int flags=View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    |View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    |View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            if(pdfImmersive) flags|=View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION;
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
    }

    private void load(boolean force) {
        showLoading("단어장을 불러오는 중", true, null);
        GitHubRepository.SYNC.execute(() -> {
            try {
                Lesson target = findLesson(repository.current());
                if (force || target == null || !target.hasVocabulary()) {
                    if (repository.connected()) {
                        repository.refresh(true);
                        target = findLesson(repository.current());
                    }
                }
                if (target == null || !target.hasVocabulary()) {
                    final boolean connected = repository.connected();
                    main.post(() -> {
                        if (!destroyed) showLoading(connected
                                ? "이 Day의 단어장은 아직 준비 중이에요."
                                : "자료 동기화가 필요합니다. 교재 목록에서 GitHub를 연결해 주세요.",
                                false, () -> load(true));
                    });
                    return;
                }
                File file = repository.open(target, Lesson.Kind.VOCABULARY_JSON);
                if (file.length() <= 0 || file.length() > Vocabulary.MAX_BYTES)
                    throw new IOException("단어장 자료 형식이 올바르지 않습니다.");
                Vocabulary words = Vocabulary.parse(
                        new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8),
                        target.number, target.date.toString());
                final Lesson resolved = target;
                main.post(() -> {
                    if (destroyed) return;
                    lesson = resolved;
                    vocabulary = words;
                    favoriteWords = favorites.vocabularyKeys(day);
                    progress.rememberManifest(words, lesson.asset(Lesson.Kind.VOCABULARY_JSON).sha);
                    if (wantedPdf) { wantedPdf = false; showPdf(); }
                    else showCards();
                });
            } catch (Exception failure) {
                main.post(() -> {
                    if (!destroyed) showLoading("단어장을 열 수 없어요. GitHub 연결과 자료를 확인해 주세요.",
                            false, () -> load(true));
                });
            }
        });
    }

    private Lesson findLesson(GitHubRepository.Catalog catalog) {
        for (Lesson candidate : catalog.lessons) if (candidate.number == day) return candidate;
        return null;
    }

    private LinearLayout root(int background) {
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(background);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = pdfImmersive ? Insets.NONE : insets.getInsets(WindowInsets.Type.systemBars());
                Insets cutout = insets.getInsetsIgnoringVisibility(WindowInsets.Type.displayCutout());
                view.setPadding(Math.max(bars.left,cutout.left),Math.max(bars.top,cutout.top),
                        Math.max(bars.right,cutout.right),Math.max(bars.bottom,cutout.bottom));
            } else if(pdfImmersive) {
                android.view.DisplayCutout cutout=Build.VERSION.SDK_INT>=28?insets.getDisplayCutout():null;
                if(Build.VERSION.SDK_INT>=28&&cutout!=null)view.setPadding(cutout.getSafeInsetLeft(),cutout.getSafeInsetTop(),
                        cutout.getSafeInsetRight(),cutout.getSafeInsetBottom());
                else view.setPadding(0,0,0,0);
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        root.setFocusableInTouchMode(true);
        setContentView(root);
        root.requestApplyInsets();
        return root;
    }

    private String dayLabel() { return String.format(Locale.ROOT, "Day %03d", day); }
    private void showLoading(String label, boolean busy, Runnable retry) {
        LinearLayout root = root(Ui.PAPER);
        LinearLayout header = Ui.row(this);
        header.setBackgroundColor(Ui.WHITE);
        header.addView(icon("back", "교재로 돌아가기", this::finish));
        header.addView(Ui.heading(this, dayLabel() + " · 단어장", 18, Ui.INK));
        root.addView(header);
        LinearLayout box = Ui.column(this);
        box.setGravity(Gravity.CENTER);
        Ui.pad(box, 24, 24, 24, 24);
        if (busy) box.addView(new ProgressBar(this), new LinearLayout.LayoutParams(dp(32), dp(32)));
        Ui.gap(box, 14);
        TextView info = Ui.text(this, label, 16, Ui.MUTED, true);
        info.setGravity(Gravity.CENTER);
        box.addView(info);
        if (retry != null) {
            Ui.gap(box, 16);
            box.addView(Ui.button(this, "자료 새로고침", Ui.BLUE, Ui.WHITE, retry));
        }
        root.addView(box, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private void showCards() {
        if (vocabulary == null) return;
        pdfMode = false;
        LinearLayout root = root(Ui.PAPER);
        LinearLayout header = Ui.row(this);
        header.setBackgroundColor(Ui.WHITE);
        header.addView(icon("back", "교재로 돌아가기", this::finish));
        LinearLayout title = Ui.column(this);
        title.addView(Ui.text(this, dayLabel() + " · VOCABULARY", 11, Ui.BLUE, true));
        Ui.gap(title, 2);
        title.addView(Ui.heading(this, "오늘의 단어장", 20, Ui.INK));
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(button("원본 PDF", this::showPdf));
        header.addView(button("···", this::showMenu));
        root.addView(header, new LinearLayout.LayoutParams(-1, dp(54)));

        LinearLayout summary = Ui.column(this);
        Ui.pad(summary, 14, 9, 14, 9);
        summary.setBackgroundColor(Ui.WHITE);
        LinearLayout top = Ui.row(this);
        count = Ui.text(this, "", 13, Ui.BLUE, true);
        top.addView(count, new LinearLayout.LayoutParams(0, -2, 1));
        recallButton = button(recall ? "뜻 표시" : "뜻 가리기", () -> {
            recall = !recall;
            revealed.clear();
            updateFilterButtons();
            for (Vocabulary.Entry entry : vocabulary.entries) paintAnswer(entry);
        });
        top.addView(recallButton);
        filterButton = button("", this::chooseFilter);
        top.addView(filterButton);
        summary.addView(top);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(Vocabulary.COUNT);
        bar.setProgressTintList(ColorStateList.valueOf(Ui.GREEN));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(Ui.OUTLINE));
        summary.addView(bar, new LinearLayout.LayoutParams(-1, dp(5)));
        root.addView(summary);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        FrameLayout container = new FrameLayout(this);
        list = Ui.column(this);
        int width = Math.min(720, getResources().getConfiguration().screenWidthDp);
        Ui.pad(list, 12, 12, 12, 16);
        container.addView(list, new FrameLayout.LayoutParams(dp(width), -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        scroll.addView(container, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        buildPlayer(root, false);
        updateFilterButtons();
        renderList(false);
        ScrollView target = scroll;
        target.post(() -> {
            if (scroll != target || destroyed) return;
            if (!anchorWord.isEmpty()) {
                LinearLayout card = cards.get(anchorWord);
                if (card != null) {
                    int[] child = new int[2], parent = new int[2];
                    card.getLocationOnScreen(child); target.getLocationOnScreen(parent);
                    target.scrollBy(0, child[1] - parent[1] - dp(8));
                }
                anchorWord = "";
            } else target.scrollTo(0, scrollPosition);
        });
    }

    private void chooseFilter() {
        String[] choices = {"모든 단어", "미암기만", "저장한 단어"};
        new AlertDialog.Builder(this).setTitle("단어 보기")
                .setSingleChoiceItems(choices, filter.ordinal(), (dialog, choice) -> {
                    dialog.dismiss();
                    filter = Filter.values()[choice];
                    updateFilterButtons();
                    renderList(false);
                    scroll.scrollTo(0, 0);
                }).setNegativeButton("닫기", null).show();
    }
    private void updateFilterButtons() {
        if (filterButton != null) filterButton.setText(filter == Filter.ALL ? "전체 ▾"
                : filter == Filter.UNLEARNED ? "미암기 ▾" : "저장 ▾");
        if (recallButton != null) {
            recallButton.setText(recall ? "뜻 표시" : "뜻 가리기");
            recallButton.setContentDescription(recall ? "모든 뜻과 예문 표시" : "뜻과 예문 가리고 복습");
            recallButton.setBackground(Ui.touch(this, recall ? Ui.BLUE : Ui.WASH, 10, 0));
            recallButton.setTextColor(recall ? Ui.WHITE : Ui.BLUE);
        }
    }

    private void renderList(boolean keepScroll) {
        if (list == null) return;
        int y = scroll.getScrollY();
        list.removeAllViews();
        cards.clear();
        learnedButtons.clear();
        bookmarkButtons.clear();
        answerPanels.clear();
        revealButtons.clear();
        Set<String> learned = progress.learned(day);
        int shown = 0;
        if (lesson != null && !lesson.koreanTitle.isEmpty()) {
            TextView theme = Ui.text(this, lesson.koreanTitle, 13, Ui.MUTED, true);
            list.addView(theme); Ui.gap(list, 10);
        }
        for (int i = 0; i < vocabulary.entries.size(); i++) {
            Vocabulary.Entry entry = vocabulary.entries.get(i);
            if (filter == Filter.UNLEARNED && learned.contains(entry.key)) continue;
            if (filter == Filter.SAVED && !favoriteWords.contains(entry.key)) continue;
            list.addView(card(entry, i + 1));
            Ui.gap(list, 9);
            shown++;
        }
        if (shown == 0) {
            TextView none = Ui.text(this, filter == Filter.UNLEARNED ? "모든 단어를 암기했어요!" :
                    "북마크로 단어를 저장하면 여기에 모여요.", 16, Ui.MUTED, false);
            Ui.pad(none, 12, 26, 12, 26);
            list.addView(none);
        }
        updateLearnedCount();
        if (keepScroll) {
            ScrollView target=scroll;
            target.post(() -> { if (scroll == target) target.scrollTo(0,y); });
        }
    }

    private LinearLayout card(Vocabulary.Entry entry, int index) {
        LinearLayout card = Ui.column(this);
        Ui.pad(card, 13, 10, 13, 9);
        cards.put(entry.key, card);
        LinearLayout top = Ui.row(this);
        TextView ordinal = Ui.text(this, String.format(Locale.ROOT, "%02d", index), 12, Ui.BLUE, true);
        top.addView(ordinal);
        Ui.gap(top, 8);
        TextView word = Ui.heading(this, entry.word, 22, Ui.INK);
        word.setTextLocale(Locale.US);
        word.setTextIsSelectable(true);
        top.addView(word, new LinearLayout.LayoutParams(0, -2, 1));
        TextView learned = button("", () -> {
            progress.toggle(day, entry.key);
            updateLearnedCount();
            if (filter == Filter.UNLEARNED) renderList(true);
            else paintCard(entry);
        });
        learnedButtons.put(entry.key, learned);
        top.addView(learned);
        View bookmark = icon("bookmark", "단어 저장", () -> {
            favorites.toggleVocabulary(lesson, entry);
            favoriteWords = favorites.vocabularyKeys(day);
            if (filter == Filter.SAVED) renderList(true);
            else paintCard(entry);
        });
        bookmarkButtons.put(entry.key, bookmark);
        top.addView(bookmark);
        card.addView(top);
        TextView ipa = Ui.text(this, entry.ipa + "   ·   " + entry.pos, 14, Ui.MUTED, false);
        ipa.setTextLocale(Locale.US);
        card.addView(ipa);
        Ui.gap(card, 8);

        LinearLayout answer = Ui.column(this);
        TextView meaning = Ui.text(this, entry.meaning, 17, Ui.INK, true);
        answer.addView(meaning);
        Ui.gap(answer, 7);
        TextView collocation = Ui.text(this, "함께 쓰는 말  ·  " + entry.collocation, 13, Ui.BLUE, true);
        collocation.setBackground(Ui.rounded(this, Ui.WASH, 8, 0));
        Ui.pad(collocation, 8, 6, 8, 6);
        answer.addView(collocation);
        Ui.gap(answer, 8);
        TextView example = Ui.text(this, entry.example, 16, Ui.INK, true);
        example.setTextLocale(Locale.US);
        example.setTextIsSelectable(true);
        example.setLineSpacing(dp(3), 1f);
        answer.addView(example);
        Ui.gap(answer, 4);
        TextView translation = Ui.text(this, entry.translation, 14, Ui.MUTED, false);
        translation.setLineSpacing(dp(2), 1f);
        answer.addView(translation);
        answerPanels.put(entry.key, answer);
        card.addView(answer);

        TextView reveal = Ui.button(this, "", Ui.WASH, Ui.BLUE, () -> {
            if (!revealed.add(entry.key)) revealed.remove(entry.key);
            paintAnswer(entry);
        });
        revealButtons.put(entry.key, reveal);
        card.addView(reveal);
        Ui.gap(card, 5);
        LinearLayout actions = Ui.row(this);
        addWeightedButton(actions, "▷ 발음", "단어 발음 듣기: " + entry.word,
                () -> request(new Request(entry, Clip.WORD)));
        addWeightedButton(actions, "▷ 예문", "예문 듣기: " + entry.word,
                () -> request(new Request(entry, Clip.EXAMPLE)));
        addWeightedButton(actions, "↻ 반복", "단어와 예문 반복 듣기: " + entry.word,
                () -> request(new Request(entry, Clip.REPEAT)));
        card.addView(actions);
        paintCard(entry);
        paintAnswer(entry);
        return card;
    }

    private void paintAnswer(Vocabulary.Entry entry) {
        LinearLayout answer = answerPanels.get(entry.key);
        TextView button = revealButtons.get(entry.key);
        if (answer == null || button == null) return;
        boolean shown = !recall || revealed.contains(entry.key);
        answer.setVisibility(shown ? View.VISIBLE : View.GONE);
        button.setVisibility(recall ? View.VISIBLE : View.GONE);
        button.setText(shown ? "뜻·예문 다시 가리기" : "뜻·예문 확인");
    }
    private void paintCard(Vocabulary.Entry entry) {
        LinearLayout card = cards.get(entry.key);
        if (card == null) return;
        boolean learned = progress.learned(day).contains(entry.key);
        boolean saved = favoriteWords.contains(entry.key);
        boolean selected = current != null && current.entry == entry;
        card.setBackground(Ui.rounded(this, learned ? Ui.MINT : Ui.WHITE, 15,
                selected ? Ui.BLUE : learned ? 0xffa8cdb7 : Ui.OUTLINE));
        TextView done = learnedButtons.get(entry.key);
        done.setText(learned ? "✓ 암기" : "암기");
        done.setTextColor(learned ? Ui.GREEN : Ui.MUTED);
        done.setBackground(Ui.touch(this, learned ? 0xffcce6d6 : Ui.PAPER, 9, 0));
        done.setContentDescription(entry.word + (learned ? " 암기 표시 취소" : " 암기 완료 표시"));
        View mark = bookmarkButtons.get(entry.key);
        Ui.setIcon(mark, saved ? "bookmark-fill" : "bookmark");
        mark.setContentDescription(entry.word + (saved ? " 저장 취소" : " 단어 저장"));
        mark.setTooltipText(saved ? "저장 취소" : "단어 저장");
        mark.setBackground(Ui.touch(this, saved ? Ui.WASH : Ui.WHITE, 10, 0));
    }
    private void updateLearnedCount() {
        if (vocabulary == null || lesson == null) return;
        progress.rememberManifest(vocabulary, lesson.asset(Lesson.Kind.VOCABULARY_JSON).sha);
        int known = vocabulary.knownEntries(progress.learned(day)).size();
        if (bar != null) bar.setProgress(known);
        if (count != null) count.setText(getString(R.string.vocabulary_learned,known));
    }

    private void showMenu() {
        String[] choices = {"이 Day 암기 표시 초기화", "단어장 PDF 보기", "음원 속도"};
        new AlertDialog.Builder(this).setTitle(dayLabel() + " 단어장")
                .setItems(choices, (d, i) -> {
                    if (i == 0) resetLearned();
                    else if (i == 1) showPdf();
                    else chooseSpeed();
                }).setNegativeButton("닫기", null).show();
    }
    private void resetLearned() {
        new AlertDialog.Builder(this).setTitle("이 Day만 초기화할까요?")
                .setMessage("20개 암기 표시만 지웁니다. 저장한 단어, PDF 필기, 회화 학습 기록은 그대로 두어요.")
                .setNegativeButton("취소", null).setPositiveButton("초기화", (d, w) -> {
                    progress.reset(day);
                    updateLearnedCount();
                    renderList(true);
                }).show();
    }

    private void rememberScroll() {
        if (viewState != null && scroll != null && !pdfMode) {
            scrollPosition = scroll.getScrollY();
            viewState.edit().putInt("scroll/" + day, scrollPosition).apply();
        }
    }
    private void showPdf() {
        if (vocabulary == null || lesson == null || pdfMode) return;
        rememberScroll();
        pdfMode = true;
        scroll = null; list = null; cards.clear(); learnedButtons.clear(); bookmarkButtons.clear();
        answerPanels.clear(); revealButtons.clear();
        LinearLayout root = root(Ui.CANVAS);
        LinearLayout header = Ui.row(this);
        header.setBackgroundColor(Ui.WHITE);
        header.addView(icon("back", "단어장 카드로 돌아가기", this::returnToCards));
        pagePrev = icon("left", "이전 쪽", () -> { if (pdf != null) pdf.go(-1); });
        header.addView(pagePrev);
        pageLabel = button(dayLabel() + "\nPDF", this::choosePage);
        pageLabel.setMaxLines(2);
        pageLabel.setTextSize(12);
        header.addView(pageLabel, new LinearLayout.LayoutParams(0, dp(48), 1));
        pageNext = icon("right", "다음 쪽", () -> { if (pdf != null) pdf.go(1); });
        header.addView(pageNext);
        pdfToolsToggle=button("필기", this::togglePdfTools);
        header.addView(pdfToolsToggle);
        header.addView(button("···", this::showPdfMenu));
        root.addView(header, new LinearLayout.LayoutParams(-1, dp(48)));

        LinearLayout tools = Ui.row(this);
        tools.setBackgroundColor(Ui.WHITE);
        tools.setVisibility(View.GONE);
        addWeightedButton(tools, "펜", "S Pen 필기", () -> setTool(OriginalPdfView.Tool.PEN, tools, 0));
        addWeightedButton(tools, "손가락", "손가락 필기", () -> setTool(OriginalPdfView.Tool.FINGER, tools, 1));
        addWeightedButton(tools, "지우개", "지우개", () -> setTool(OriginalPdfView.Tool.ERASER, tools, 2));
        undoButton = icon("undo", "필기 실행 취소", () -> { if (pdf != null) pdf.undo(); });
        tools.addView(undoButton);
        root.addView(tools);
        pdfTools = tools;

        android.content.res.Configuration config=getResources().getConfiguration();
        final boolean wide=config.screenWidthDp>=760 && config.screenWidthDp>=config.screenHeightDp;
        LinearLayout area=Ui.row(this);
        area.setGravity(Gravity.TOP);
        root.addView(area,new LinearLayout.LayoutParams(-1,0,1));
        FrameLayout viewport = new FrameLayout(this);
        area.addView(viewport, new LinearLayout.LayoutParams(0, -1, 1));
        final int generation = ++pdfGeneration;
        pdf = new OriginalPdfView(this, lesson, new OriginalPdfView.Listener() {
            @Override public void pageChanged(int page, int total, boolean loading) {
                if (generation != pdfGeneration || destroyed) return;
                pdfLoading = loading;
                if (!loading && total > 0) {
                    pdfPage = page; pdfTotal = total;
                    viewState.edit().putInt("page/" + day, page).apply();
                }
                paintPdf();
            }
            @Override public void inkChanged(boolean canUndo) {
                if (generation == pdfGeneration && undoButton != null) enable(undoButton, canUndo);
            }
            @Override public void failed(String error) {
                if (generation == pdfGeneration && !destroyed) pdfError();
            }
            @Override public void inkFailed(String error) { if (!destroyed) toast(error); }
        }, true);
        viewport.addView(pdf, new FrameLayout.LayoutParams(-1, -1));
        pdfStatus = new FrameLayout(this);
        FrameLayout.LayoutParams position = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        position.setMargins(dp(16), 0, dp(16), 0);
        viewport.addView(pdfStatus, position);
        detailedAudio = false;
        if(wide) {
            ScrollView side=new ScrollView(this);side.setFillViewport(true);
            LinearLayout player=Ui.column(this);player.setBackgroundColor(Ui.WHITE);
            side.addView(player,new ScrollView.LayoutParams(-1,-2));
            area.addView(side,new LinearLayout.LayoutParams(dp(238),-1));
            buildPlayer(player,true);
        } else buildPlayer(root, true);
        pdfLoading = true;
        paintPdf();
        final Lesson target = lesson;
        GitHubRepository.FILES.execute(() -> {
            try {
                File file = repository.open(target, Lesson.Kind.VOCABULARY_PDF);
                main.post(() -> {
                    if (!destroyed && generation == pdfGeneration && pdf != null) pdf.open(file, pdfPage);
                });
            } catch (Exception error) {
                main.post(() -> { if (!destroyed && generation == pdfGeneration) pdfError(); });
            }
        });
    }

    private LinearLayout pdfTools;
    private TextView pdfToolsToggle;
    private void setTool(OriginalPdfView.Tool tool, LinearLayout buttons, int selected) {
        if (pdf != null) pdf.setTool(tool);
        for (int i = 0; i < 3; i++) {
            TextView b = (TextView)buttons.getChildAt(i);
            b.setTextColor(i == selected ? Ui.WHITE : Ui.BLUE);
            b.setBackground(Ui.touch(this, i == selected ? Ui.BLUE : Ui.WASH, 9, 0));
        }
    }
    private void paintPdf() {
        if (pageLabel == null || !pdfMode) return;
        pageLabel.setText(pdfTotal>0?getString(R.string.vocabulary_pdf_page,dayLabel(),pdfPage+1,pdfTotal)
                :getString(R.string.vocabulary_pdf_loading,dayLabel()));
        enable(pagePrev, !pdfLoading && pdfPage > 0);
        enable(pageNext, !pdfLoading && pdfPage + 1 < pdfTotal);
        if (pdfStatus == null) return;
        pdfStatus.removeAllViews();
        pdfStatus.setVisibility(pdfLoading ? View.VISIBLE : View.GONE);
        if (pdfLoading) {
            TextView label = Ui.text(this, "PDF 불러오는 중", 15, Ui.INK, true);
            label.setGravity(Gravity.CENTER);
            Ui.pad(label, 18, 18, 18, 18);
            label.setBackground(Ui.rounded(this, Ui.WHITE, 14, Ui.OUTLINE));
            pdfStatus.addView(label);
        }
    }
    private void pdfError() {
        pdfLoading = false;
        paintPdf();
        if (pdfStatus == null) return;
        pdfStatus.setVisibility(View.VISIBLE);
        LinearLayout box = Ui.column(this);
        Ui.pad(box, 15, 15, 15, 15);
        box.setBackground(Ui.rounded(this, Ui.WHITE, 14, Ui.OUTLINE));
        box.addView(Ui.text(this, "단어장 PDF를 열지 못했어요.", 16, Ui.INK, true));
        box.addView(Ui.button(this, "다시 불러오기", Ui.WASH, Ui.BLUE, () -> { closePdf(); showPdf(); }));
        pdfStatus.addView(box);
    }
    private void choosePage() {
        if (pdfTotal <= 0 || pdf == null) return;
        String[] options = new String[pdfTotal];
        for (int i=0;i<pdfTotal;i++) options[i] = (i+1) + "쪽";
        new AlertDialog.Builder(this).setTitle("PDF 페이지").setSingleChoiceItems(options, pdfPage, (d,i) -> {
            d.dismiss(); if (pdf != null) pdf.goTo(i);
        }).setNegativeButton("닫기", null).show();
    }
    private void showPdfMenu() {
        boolean visible = pdfTools != null && pdfTools.getVisibility() == View.VISIBLE;
        String[] choices = {"한 쪽에 맞추기", "너비에 맞추기", visible ? "필기 도구 숨기기" : "필기 도구 보기",
                pdfImmersive?"전체 화면 종료":"전체 화면", "단어장 카드 보기", "음원 속도"};
        new AlertDialog.Builder(this).setTitle("단어장 PDF").setItems(choices, (d,i) -> {
            if (pdf == null) return;
            if (i == 0) pdf.fitWholePage();
            else if (i == 1 && pdf.isFitPage()) pdf.toggleFitPage();
            else if (i == 2 && pdfTools != null) togglePdfTools();
            else if (i == 3) setPdfImmersive(!pdfImmersive);
            else if (i == 4) returnToCards();
            else if (i == 5) chooseSpeed();
        }).setNegativeButton("닫기",null).show();
    }
    private void togglePdfTools() {
        if (pdfTools == null || pdf == null) return;
        boolean visible=pdfTools.getVisibility()==View.VISIBLE;
        if (visible) pdf.flushInk();
        setTool(OriginalPdfView.Tool.PEN,pdfTools,0);
        pdfTools.setVisibility(visible?View.GONE:View.VISIBLE);
        if (pdfToolsToggle!=null) {
            pdfToolsToggle.setBackground(Ui.touch(this,visible?Ui.WASH:Ui.BLUE,10,0));
            pdfToolsToggle.setTextColor(visible?Ui.BLUE:Ui.WHITE);
            pdfToolsToggle.setContentDescription(visible?"필기 도구 보기":"필기 도구 숨기기");
        }
    }
    private void closePdf() {
        if(pdfImmersive) setPdfImmersive(false);
        pdfGeneration++;
        if (pdf != null) pdf.close();
        pdf = null;
        pdfMode = false;
        pdfStatus = null;
        pdfTotal = 0;
        pageLabel = null;
        pdfTools = null;
        pdfToolsToggle = null;
    }

    private void buildPlayer(LinearLayout root, boolean compact) {
        LinearLayout panel = Ui.column(this);
        panel.setBackgroundColor(Ui.WHITE);
        Ui.pad(panel, 5, 3, 5, 3);
        LinearLayout row = Ui.row(this);
        pauseButton = icon("play", "음원 재생 또는 일시정지", this::togglePlayback);
        row.addView(pauseButton);
        playerStatus = Ui.text(this, "", 12, Ui.INK, true);
        android.content.res.Configuration config=getResources().getConfiguration();
        boolean side=compact&&config.screenWidthDp>=760&&config.screenWidthDp>=config.screenHeightDp;
        playerStatus.setMaxLines(side?2:1);
        playerStatus.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if(side) {
            Ui.pad(playerStatus,7,5,7,5);
            playerStatus.setGravity(Gravity.CENTER_VERTICAL);
            panel.addView(playerStatus,new LinearLayout.LayoutParams(-1,dp(42)));
            row.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        } else row.addView(playerStatus, new LinearLayout.LayoutParams(0, -2, 1));
        wholeButton = button("전체 듣기", this::wholePlayback);
        row.addView(wholeButton);
        TextView expand = button("···", () -> {
            detailedAudio = !detailedAudio;
            details.setVisibility(detailedAudio ? View.VISIBLE : View.GONE);
        });
        expand.setContentDescription("재생 상세 조절 보기");
        row.addView(expand);
        panel.addView(row, new LinearLayout.LayoutParams(-1, dp(48)));
        details = Ui.column(this);
        LinearLayout timing = Ui.row(this);
        seek = new SeekBar(this);
        seek.setContentDescription("단어장 음원 재생 위치");
        seek.setMax(1);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int position, boolean user) {
                if (user && audio.ready()) audio.seek(position);
            }
            @Override public void onStartTrackingTouch(SeekBar b) { seeking = true; }
            @Override public void onStopTrackingTouch(SeekBar b) { seeking = false; paintPlayer(); }
        });
        timing.addView(seek, new LinearLayout.LayoutParams(0, dp(38), 1));
        playerTime = Ui.text(this, "0:00 / 0:00", 11, Ui.MUTED, false);
        timing.addView(playerTime);
        details.addView(timing);
        LinearLayout settings = Ui.row(this);
        speedButton = button("", this::chooseSpeed);
        settings.addView(speedButton, new LinearLayout.LayoutParams(0, -2, 1));
        repeatButton = button("", () -> {
            audio.setRepeatAll(!audio.repeatAll());
            if (current != null && current.clip != Clip.WHOLE) toast("전체 음원 재생에 적용됩니다.");
        });
        settings.addView(repeatButton, new LinearLayout.LayoutParams(0, -2, 1));
        details.addView(settings);
        details.setVisibility(detailedAudio && !compact ? View.VISIBLE : View.GONE);
        panel.addView(details);
        root.addView(panel);
        paintPlayer();
    }

    private void chooseSpeed() {
        float[] values = {.65f, .8f, 1f, 1.15f, 1.3f};
        String[] labels = {"0.65×", "0.8×", "1.0×", "1.15×", "1.3×"};
        int chosen = 2;
        for (int i=0;i<values.length;i++) if (Math.abs(values[i]-audio.speed()) < .001f) chosen=i;
        new AlertDialog.Builder(this).setTitle("음원 재생 속도").setSingleChoiceItems(labels, chosen, (d,i)-> {
            d.dismiss(); audio.setSpeed(values[i]); viewState.edit().putFloat("speed",values[i]).apply();
        }).setNegativeButton("닫기",null).show();
    }
    private void wholePlayback() {
        if (audio.ready() && current != null && current.clip == Clip.WHOLE) {
            if (audio.playRequested()) audio.pause();
            else if (!audio.play()) toast("재생을 시작할 수 없습니다.");
        } else request(new Request(null, Clip.WHOLE));
    }
    private void togglePlayback() {
        if (loadingAudio) { pending = null; paintPlayer(); return; }
        if (audio.playRequested()) {
            audio.pause(); return;
        }
        if (audio.ready() && current != null) {
            if (!audio.play()) toast("재생을 시작할 수 없습니다.");
        } else request(current != null ? current : new Request(null, Clip.WHOLE));
    }
    private void request(Request request) {
        if (lesson == null || vocabulary == null) return;
        pending = request;
        audioProblem = null;
        if (audioFile != null && audioFile.isFile()) {
            startPending();
            return;
        }
        if (loadingAudio) { paintPlayer(); return; }
        if(audio.playRequested())audio.pause();
        loadingAudio = true;
        paintPlayer();
        final Lesson target = lesson;
        final Vocabulary manifest = vocabulary;
        GitHubRepository.FILES.execute(() -> {
            MediaMetadataRetriever metadata = new MediaMetadataRetriever();
            try {
                File file = repository.open(target, Lesson.Kind.VOCABULARY_AUDIO);
                metadata.setDataSource(file.getAbsolutePath());
                String value = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                int duration = value == null ? 0 : Integer.parseInt(value);
                if (!manifest.matchesDuration(duration)) throw new IOException("단어장 음원 시간이 다릅니다.");
                main.post(() -> {
                    if (destroyed) return;
                    loadingAudio = false; audioFile = file;
                    if (foreground && pending != null) startPending(); else paintPlayer();
                });
            } catch (Exception error) {
                main.post(() -> {
                    if (destroyed) return;
                    loadingAudio = false; pending = null;
                    audioProblem = "음원을 열 수 없어요";
                    paintPlayer(); toast("단어장 음원 또는 연결을 확인하고 다시 눌러 주세요.");
                });
            } finally {
                try { metadata.release(); } catch (Exception ignored) {}
            }
        });
    }
    private void startPending() {
        if (pending == null || audioFile == null || !foreground) return;
        Request before = current;
        Request next = pending;
        pending = null;
        current = next;
        if (before != null && before.entry != null) paintCard(before.entry);
        if (next.entry != null) paintCard(next.entry);
        // A ready player reuses its downloaded track. A preparing player is replaced safely
        // so a previously queued seek can never play the wrong card.
        if (!audio.ready()) audio.load(audioFile, this::audioFailed);
        if (next.clip == Clip.WHOLE) {
            audio.clearRange(); audio.seek(0); audio.play();
        } else {
            Vocabulary.Entry entry = next.entry;
            int start = entry.guardedStart(next.clip == Clip.EXAMPLE);
            int end = entry.guardedEnd(next.clip == Clip.WORD);
            if (!audio.playRange(start,end,next.clip == Clip.REPEAT)) audioFailed();
        }
        paintPlayer();
    }
    private void audioFailed() {
        if (destroyed) return;
        audioProblem = "재생 실패 · 다시 시도";
        pending = null;
        paintPlayer();
    }
    private void paintPlayer() {
        if (destroyed || audio == null || pauseButton == null || playerStatus == null) return;
        boolean playing = audio.playRequested();
        Ui.setIcon(pauseButton, playing || loadingAudio && pending != null ? "pause" : "play");
        pauseButton.setContentDescription(playing ? "일시정지" : "음원 재생");
        String label = "단어+예문 음원";
        if (current != null && current.entry != null) label = current.entry.word + (current.clip == Clip.EXAMPLE
                ? " · 예문" : current.clip == Clip.WORD ? " · 발음" : " · 반복");
        if (loadingAudio) label = pending == null ? "음원 준비 중" : "음원 불러오는 중";
        else if (audioProblem != null) label = audioProblem;
        else if (audio.playRequested() && !audio.ready()) label = "재생 준비 중";
        setText(playerStatus,label);
        setText(wholeButton,current != null && current.clip == Clip.WHOLE && playing ? "일시정지" : "전체 듣기");
        if (seek != null && !seeking) {
            seek.setMax(Math.max(1, audio.duration()));
            seek.setProgress(audio.position());
            seek.setEnabled(audio.ready());
        }
        setText(playerTime,clock(audio.position()) + " / " + clock(audio.duration()));
        setText(speedButton,String.format(Locale.US, "속도 %.2g×", audio.speed()));
        if (repeatButton != null && (repeatButton.getText().length()==0 || repeatButton.isSelected()!=audio.repeatAll())) {
            repeatButton.setSelected(audio.repeatAll());
            setText(repeatButton,audio.repeatAll() ? "전체 반복 켜짐" : "전체 반복 꺼짐");
            repeatButton.setTextColor(audio.repeatAll() ? Ui.WHITE : Ui.BLUE);
            repeatButton.setBackground(Ui.touch(this,audio.repeatAll()?Ui.BLUE:Ui.WASH, 10, 0));
        }
    }
    private static void setText(TextView view,String value) {
        if (view!=null && !value.contentEquals(view.getText())) view.setText(value);
    }
    private static String clock(int ms) {
        int seconds = Math.max(0,ms)/1000;
        return String.format(Locale.ROOT,"%d:%02d",seconds/60,seconds%60);
    }
    private TextView button(String label, Runnable action) {
        TextView b = Ui.button(this,label,Ui.WASH,Ui.BLUE,action);
        b.setTextSize(12); b.setMinHeight(dp(44)); Ui.pad(b,8,0,8,0);
        return b;
    }
    private View icon(String icon, String description, Runnable action) {
        View view=Ui.icon(this,icon,description,Ui.WHITE,Ui.BLUE,action);
        view.setLayoutParams(new LinearLayout.LayoutParams(dp(48),dp(48)));
        return view;
    }
    private void addWeightedButton(LinearLayout row, String text, String desc, Runnable action) {
        TextView b = button(text,action);
        b.setContentDescription(desc);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, dp(44), 1);
        size.setMargins(dp(2),0,dp(2),0);
        row.addView(b,size);
    }
    private void toast(String label) { Toast.makeText(this,label,Toast.LENGTH_SHORT).show(); }
    private int dp(int size) { return Ui.dp(this,size); }
    private static void enable(View view, boolean enabled) {
        if (view == null) return;
        view.setEnabled(enabled); view.setAlpha(enabled ? 1f : .4f);
    }
}
