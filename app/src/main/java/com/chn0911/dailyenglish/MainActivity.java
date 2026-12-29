package com.chn0911.dailyenglish;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.EditText;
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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;

public final class MainActivity extends Activity {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter FULL_DATE =
            DateTimeFormatter.ofPattern("yyyy년 M월 d일 EEEE", Locale.KOREAN);
    private static final DateTimeFormatter SHORT_DATE =
            DateTimeFormatter.ofPattern("M월 d일 EEEE", Locale.KOREAN);
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("M/d HH:mm", Locale.KOREAN).withZone(SEOUL);

    private final Handler main = new Handler(Looper.getMainLooper());
    private GitHubRepository repository;
    private SharedPreferences progress;
    private GitHubRepository.Catalog catalog = new GitHubRepository.Catalog(Collections.emptyList(), "", 0);
    private LocalDate selectedDate;
    private boolean archive;
    private boolean connected;
    private boolean syncing;
    private boolean destroyed;
    private String syncProblem;
    private String restoreLesson;
    private int restorePage;
    private int homeScroll;
    private ScrollView homeView;

    private Lesson lesson;
    private WorksheetView worksheet;
    private WorksheetView.Tool tool = WorksheetView.Tool.PEN;
    private int page;
    private int total;
    private boolean pageLoading;
    private String pageError;
    private boolean undoable;
    private final Set<String> offlineOperations = new HashSet<>();
    private boolean saved;
    private boolean scriptLoading;
    private int sheetGeneration;
    private int audioGeneration;
    private Lesson.Kind track;
    private StudyAudio audio;
    private String audioError;
    private boolean foreground;
    private OnBackInvokedCallback backCallback;

    private TextView pages;
    private View previous;
    private View next;
    private View pen;
    private View finger;
    private View eraser;
    private View undo;
    private View sheetStatus;
    private TextView dialogue;
    private TextView shadow;
    private TextView audioStatus;
    private LinearLayout transport;
    private SeekBar seek;
    private TextView time;
    private TextView saveButton;
    private TextView completeButton;
    private View scriptButton;
    private boolean seeking;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            updatePosition();
            if (foreground) main.postDelayed(this, 350);
        }
    };
    private final Runnable autoSync = new Runnable() {
        @Override public void run() {
            refresh(false);
            if (foreground) main.postDelayed(this, 15 * 60 * 1000L);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(android.os.Build.VERSION.SDK_INT >= 27 ? Color.TRANSPARENT : Ui.DEEP);
        if (android.os.Build.VERSION.SDK_INT >= 29) getWindow().setNavigationBarContrastEnforced(false);
        if (android.os.Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        else getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        repository = new GitHubRepository(this);
        progress = getSharedPreferences("progress", MODE_PRIVATE);
        audio = new StudyAudio(this, this::updateAudio);
        if (state != null) {
            String date = state.getString("date");
            if (date != null) selectedDate = LocalDate.parse(date);
            archive = state.getBoolean("archive");
            restoreLesson = state.getString("lesson");
            restorePage = state.getInt("page");
            homeScroll = state.getInt("homeScroll");
        }
        CatalogSync.schedule(this);
        showHome();
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        main.post(ticker);
        main.post(autoSync);
    }

    @Override protected void onPause() {
        super.onPause();
        foreground = false;
        main.removeCallbacks(ticker);
        main.removeCallbacks(autoSync);
        audio.pause();
    }

    @Override protected void onDestroy() {
        destroyed = true;
        unregisterBack();
        main.removeCallbacksAndMessages(null);
        if (worksheet != null) worksheet.close();
        audio.release();
        super.onDestroy();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (selectedDate != null) state.putString("date", selectedDate.toString());
        state.putBoolean("archive", archive);
        state.putInt("homeScroll", lesson == null && homeView != null ? homeView.getScrollY() : homeScroll);
        if (lesson != null) {
            state.putString("lesson", lesson.id);
            state.putInt("page", page);
        }
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (lesson == null) showHome();
        else showWorksheet();
    }

    @Override public void onBackPressed() {
        if (lesson != null || archive || selectedDate != null) goBack();
        else super.onBackPressed();
    }

    private void goBack() {
        if (lesson != null) leaveWorksheet();
        else chooseToday();
    }

    private void updateBack() {
        if (android.os.Build.VERSION.SDK_INT < 33) return;
        boolean handlesBack = lesson != null || archive || selectedDate != null;
        if (handlesBack && backCallback == null) {
            backCallback = this::goBack;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback);
        } else if (!handlesBack) {
            unregisterBack();
        }
    }

    private void unregisterBack() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && backCallback != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(backCallback);
            backCallback = null;
        }
    }

    private void refresh(boolean force) {
        if (syncing) return;
        syncing = true;
        if (force && lesson == null) showHome();
        run(GitHubRepository.SYNC, () -> {
            GitHubRepository.Catalog before = repository.current();
            boolean linked = repository.connected();
            try {
                if (linked) repository.refresh(force);
                return new SyncResult(linked ? repository.current() : before, linked, null);
            } catch (Exception error) {
                return new SyncResult(before, linked, message(error, "자료를 동기화할 수 없습니다."));
            }
        }, this::applySync, error -> applySync(new SyncResult(catalog, connected,
                message(error, "자료 목록을 읽을 수 없습니다."))));
    }

    private static final class SyncResult {
        final GitHubRepository.Catalog catalog;
        final boolean connected;
        final String problem;

        SyncResult(GitHubRepository.Catalog catalog, boolean connected, String problem) {
            this.catalog = catalog;
            this.connected = connected;
            this.problem = problem;
        }
    }

    private void applySync(SyncResult result) {
        syncing = false;
        catalog = result.catalog;
        connected = result.connected;
        syncProblem = result.problem;
        if (restoreLesson != null) {
            String id = restoreLesson;
            restoreLesson = null;
            for (Lesson candidate : catalog.lessons) {
                if (candidate.id.equals(id)) {
                    openLesson(candidate, restorePage);
                    return;
                }
            }
        }
        if (lesson == null) showHome();
    }

    private void showHome() {
        if (lesson != null) return;
        if (homeView != null) homeScroll = homeView.getScrollY();
        LinearLayout root = root(Ui.PAPER);
        LinearLayout header = Ui.row(this);
        Ui.pad(header, 16, 4, 8, 4);
        View mark = Ui.book(this, Ui.WHITE, 24);
        mark.setBackground(Ui.rounded(this, Ui.DEEP, 12, 0));
        header.addView(mark, new LinearLayout.LayoutParams(dp(42), dp(42)));
        Ui.gap(header, 10);
        header.addView(Ui.heading(this, "Daily English", 24, Ui.INK),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        View refresh = Ui.icon(this, "refresh", "GitHub 자료 새로고침", Ui.PAPER, Ui.BLUE,
                () -> { if (connected) refresh(true); else showConnection(); });
        refresh.setEnabled(!syncing);
        header.addView(refresh);
        header.addView(Ui.icon(this, "settings", "GitHub 연결 설정", Ui.PAPER, Ui.INK, this::showConnection));
        root.addView(header);

        homeView = new ScrollView(this);
        homeView.setFillViewport(true);
        homeView.setClipToPadding(false);
        root.addView(homeView, new LinearLayout.LayoutParams(-1, 0, 1));
        FrameLayout outer = new FrameLayout(this);
        homeView.addView(outer, new ScrollView.LayoutParams(-1, -2));
        LinearLayout body = Ui.column(this);
        int width = Math.min(getResources().getConfiguration().screenWidthDp, 1040);
        FrameLayout.LayoutParams bodyLayout = new FrameLayout.LayoutParams(dp(width), -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        outer.addView(body, bodyLayout);
        int spacing = width >= 600 ? 28 : 16;
        Ui.pad(body, spacing, 12, spacing, 24);

        LinearLayout tabs = Ui.row(this);
        tabs.addView(Ui.button(this, "오늘의 학습", !archive && selectedDate == null ? Ui.WASH : Ui.PAPER,
                !archive && selectedDate == null ? Ui.BLUE : Ui.MUTED, this::chooseToday));
        Ui.gap(tabs, 8);
        tabs.addView(Ui.button(this, "날짜별 자료", archive || selectedDate != null ? Ui.WASH : Ui.PAPER,
                archive || selectedDate != null ? Ui.BLUE : Ui.MUTED, () -> {
                    archive = true;
                    resetHomeScroll();
                    showHome();
                }));
        body.addView(tabs);
        Ui.gap(body, 16);

        Map<LocalDate, List<Lesson>> dates = new LinkedHashMap<>();
        for (Lesson item : catalog.lessons) dates.computeIfAbsent(item.date, date -> new ArrayList<>()).add(item);
        LocalDate today = LocalDate.now(SEOUL);
        LocalDate date = selectedDate != null ? selectedDate : today;
        if (selectedDate == null && !dates.containsKey(today)) {
            for (LocalDate available : dates.keySet()) {
                if (!available.isAfter(today)) {
                    date = available;
                    break;
                }
            }
        }

        if (archive) {
            showArchive(body, dates, today);
        } else {
            List<Lesson> items = dates.getOrDefault(date, Collections.emptyList());
            showDay(body, date, today, items, width >= 680);
        }
        showSyncStatus(body);
        ScrollView target = homeView;
        target.post(() -> target.scrollTo(0, homeScroll));
    }

    private void chooseToday() {
        archive = false;
        selectedDate = null;
        resetHomeScroll();
        showHome();
    }

    private void resetHomeScroll() {
        homeScroll = 0;
        homeView = null;
    }

    private void showDay(LinearLayout body, LocalDate date, LocalDate today, List<Lesson> items, boolean columns) {
        LinearLayout hero = Ui.row(this);
        hero.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                new int[]{Ui.DEEP, 0xff2962d2}));
        ((android.graphics.drawable.GradientDrawable) hero.getBackground()).setCornerRadius(dp(23));
        Ui.pad(hero, 21, 24, 21, 24);
        LinearLayout copy = Ui.column(this);
        copy.addView(Ui.text(this, FULL_DATE.format(date), 14, 0xffdce9ff, true));
        Ui.gap(copy, 7);
        String heading = date.equals(today) ? "오늘의 영어" : selectedDate == null ? "최근 학습지" : "영어 학습지";
        copy.addView(Ui.heading(this, heading, 33, Ui.WHITE));
        if (!items.isEmpty()) {
            Ui.gap(copy, 11);
            long completed = 0;
            for (Lesson item : items) if (completed(item)) completed++;
            copy.addView(Ui.text(this, items.size() + "개 학습 세트  ·  " + completed + "개 완료", 15, Ui.WHITE, false));
        }
        hero.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        View icon = Ui.book(this, 0xffc5daff, columns ? 62 : 42);
        icon.setBackground(Ui.rounded(this, 0x24ffffff, 22, 0));
        int size = dp(columns ? 94 : 59);
        hero.addView(icon, new LinearLayout.LayoutParams(size, size));
        body.addView(hero);

        Ui.gap(body, 21);
        if (items.isEmpty()) {
            String empty = !connected && !syncing ? "GitHub를 연결하면 학습지가 여기에 표시됩니다."
                    : syncing ? "GitHub에서 학습지를 확인하는 중입니다." : "이 날짜의 학습지가 아직 없습니다.";
            body.addView(Ui.text(this, empty, 16, Ui.MUTED, false));
            if (!connected && !syncing) {
                Ui.gap(body, 14);
                body.addView(Ui.button(this, "GitHub 연결", Ui.BLUE, Ui.WHITE, this::showConnection));
            }
            return;
        }

        TextView label = Ui.text(this, "학습 세트", 18, Ui.INK, true);
        if (android.os.Build.VERSION.SDK_INT >= 28) label.setAccessibilityHeading(true);
        body.addView(label);
        Ui.gap(body, 10);
        if (!columns) {
            for (Lesson item : items) {
                body.addView(lessonCard(item));
                Ui.gap(body, 9);
            }
            return;
        }
        for (int i = 0; i < items.size(); i += 2) {
            LinearLayout pair = Ui.row(this);
            pair.setGravity(Gravity.TOP);
            pair.addView(lessonCard(items.get(i)), new LinearLayout.LayoutParams(0, -1, 1));
            Ui.gap(pair, 12);
            if (i + 1 < items.size()) pair.addView(lessonCard(items.get(i + 1)), new LinearLayout.LayoutParams(0, -1, 1));
            else pair.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
            body.addView(pair);
            Ui.gap(body, 12);
        }
    }

    private View lessonCard(Lesson item) {
        LinearLayout card = Ui.row(this);
        card.setMinimumHeight(dp(92));
        Ui.pad(card, 14, 13, 10, 13);
        card.setBackground(Ui.touch(this, Ui.WHITE, 16, Ui.OUTLINE));
        card.setOnClickListener(clicked -> openLesson(item, progress.getInt("page/" + item.id, 0)));
        Ui.Accessibility.button(card);
        TextView number = Ui.text(this, "DAY\n" + item.number, 13, Ui.BLUE, true);
        number.setGravity(Gravity.CENTER);
        number.setBackground(Ui.rounded(this, Ui.WASH, 12, 0));
        card.addView(number, new LinearLayout.LayoutParams(dp(50), dp(52)));
        Ui.gap(card, 12);
        LinearLayout details = Ui.column(this);
        TextView title = Ui.text(this, item.title, 17, Ui.INK, true);
        title.setTextLocale(Locale.ENGLISH);
        details.addView(title);
        boolean done = completed(item);
        boolean stored = repository.isSaved(item);
        String meta = done ? "완료" : progress.contains("page/" + item.id) ? "이어서 학습" : "교재 · 듣기";
        if (stored) meta += "  ·  오프라인 저장됨";
        Ui.gap(details, 4);
        details.addView(Ui.text(this, meta, 12, done ? Ui.GREEN : Ui.MUTED, true));
        card.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
        View arrow = Ui.icon(this, "right", "", Color.TRANSPARENT, Ui.BLUE, () -> {});
        arrow.setOnClickListener(null);
        arrow.setClickable(false);
        arrow.setFocusable(false);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(arrow, new LinearLayout.LayoutParams(dp(27), dp(38)));
        return card;
    }

    private void showArchive(LinearLayout body, Map<LocalDate, List<Lesson>> dates, LocalDate today) {
        TextView heading = Ui.heading(this, "날짜별 자료", 32, Ui.INK);
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        body.addView(heading);
        Ui.gap(body, 16);
        String month = "";
        for (Map.Entry<LocalDate, List<Lesson>> entry : dates.entrySet()) {
            LocalDate date = entry.getKey();
            String group = date.getYear() + "년 " + date.getMonthValue() + "월";
            if (!month.equals(group)) {
                Ui.gap(body, 8);
                body.addView(Ui.text(this, group, 16, Ui.MUTED, true));
                Ui.gap(body, 8);
                month = group;
            }
            int done = 0;
            for (Lesson item : entry.getValue()) if (completed(item)) done++;
            String label = (date.equals(today) ? "오늘  ·  " : "") + SHORT_DATE.format(date)
                    + "     " + done + "/" + entry.getValue().size() + " 완료";
            TextView row = Ui.button(this, label, Ui.WHITE, Ui.INK, () -> {
                archive = false;
                selectedDate = date;
                resetHomeScroll();
                showHome();
            });
            row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            Ui.pad(row, 16, 0, 16, 0);
            body.addView(row);
            Ui.gap(body, 6);
        }
        if (dates.isEmpty()) body.addView(Ui.text(this, "표시할 학습지가 없습니다.", 16, Ui.MUTED, false));
    }

    private void showSyncStatus(LinearLayout body) {
        if (syncProblem != null || syncing || catalog.checkedAt > 0) {
            Ui.gap(body, 14);
            String status = syncProblem != null ? syncProblem : syncing ? "GitHub 자료 확인 중…"
                    : "GitHub 확인  " + TIME.format(Instant.ofEpochMilli(catalog.checkedAt)) + " KST";
            body.addView(Ui.text(this, status, 12, Ui.MUTED, false));
        }
    }

    private void showConnection() {
        LinearLayout content = Ui.column(this);
        Ui.pad(content, 22, 8, 22, 4);
        content.addView(Ui.text(this, "비공개 daily-english 자료를 읽으려면 GitHub 토큰을 등록하세요.", 15, Ui.INK, false));
        Ui.gap(content, 8);
        content.addView(Ui.button(this, "GitHub에서 토큰 발급", Ui.WASH, Ui.BLUE, () -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(GitHubRepository.TOKEN_URL)));
            } catch (Exception error) {
                toast("브라우저에서 GitHub 토큰 설정을 열어 주세요.");
            }
        }));
        Ui.gap(content, 8);
        content.addView(Ui.text(this, "chn0911/daily-english 저장소만 선택하고 Contents를 Read-only로 설정하세요.", 13, Ui.MUTED, false));
        EditText input = new EditText(this);
        input.setSingleLine();
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setHint("github_pat_…");
        input.setContentDescription("GitHub 읽기 전용 토큰");
        content.addView(input);
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(connected ? "GitHub 연결됨" : "GitHub 연결")
                .setView(content).setNegativeButton("닫기", null)
                .setPositiveButton(connected ? "토큰 변경" : "연결", null);
        if (connected) builder.setNeutralButton("연결 해제", (dialog, which) -> disconnect());
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(clicked -> {
            String token = input.getText().toString().trim();
            if (!token.matches("github_pat_[A-Za-z0-9_]+")) {
                input.setError("GitHub의 Fine-grained 토큰을 입력해 주세요.");
                return;
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            input.setEnabled(false);
            run(GitHubRepository.SYNC, () -> {
                repository.connect(token);
                return new SyncResult(repository.current(), true, null);
            }, result -> {
                if (dialog.isShowing()) dialog.dismiss();
                applySync(result);
            }, error -> {
                if (dialog.isShowing()) {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                    input.setEnabled(true);
                    input.setError(message(error, "토큰을 등록할 수 없습니다."));
                }
            });
        }));
        dialog.show();
    }

    private void disconnect() {
        run(GitHubRepository.SYNC, () -> {
            repository.disconnect();
            return repository.current();
        }, result -> applySync(new SyncResult(result, false, null)), error -> toast("연결을 해제할 수 없습니다."));
    }

    private void openLesson(Lesson item, int startPage) {
        if (homeView != null) homeScroll = homeView.getScrollY();
        lesson = item;
        page = startPage;
        total = 0;
        pageLoading = true;
        undoable = false;
        scriptLoading = false;
        saved = repository.isSaved(item);
        pageError = null;
        tool = WorksheetView.Tool.PEN;
        int generation = ++sheetGeneration;
        worksheet = new WorksheetView(this, item, new WorksheetView.Listener() {
            @Override public void pageChanged(int index, int count, boolean loading) {
                if (sheetGeneration != generation) return;
                pageLoading = loading;
                if (!loading && count > 0) {
                    page = index;
                    total = count;
                    progress.edit().putInt("page/" + item.id, page).apply();
                }
                updateWorksheet();
            }

            @Override public void inkChanged(boolean canUndo) {
                if (sheetGeneration != generation) return;
                undoable = canUndo;
                updateWorksheet();
            }

            @Override public void failed(String message) {
                if (sheetGeneration != generation) return;
                if (total == 0) {
                    pageError = message;
                    updateWorksheet();
                } else {
                    toast(message);
                }
            }
        });
        showWorksheet();
        fetchWorksheet(item, startPage, generation);
    }

    private void fetchWorksheet(Lesson item, int startPage, int generation) {
        pageLoading = true;
        pageError = null;
        updateWorksheet();
        run(GitHubRepository.FILES, () -> repository.open(item, Lesson.Kind.PDF), file -> {
            if (sheetGeneration == generation) worksheet.open(file, startPage);
        }, error -> {
            if (sheetGeneration != generation) return;
            pageLoading = false;
            pageError = message(error, "학습지를 불러올 수 없습니다.");
            updateWorksheet();
        });
    }

    private void leaveWorksheet() {
        sheetGeneration++;
        audioGeneration++;
        track = null;
        audioError = null;
        audio.release();
        worksheet.close();
        worksheet = null;
        lesson = null;
        pages = null;
        dialogue = null;
        if (homeView != null) homeView = null;
        showHome();
    }

    private void showWorksheet() {
        LinearLayout root = root(Ui.PAPER);
        boolean wide = getResources().getConfiguration().screenWidthDp >= 720;
        LinearLayout top = Ui.row(this);
        Ui.pad(top, 5, 3, 10, 3);
        top.addView(Ui.icon(this, "back", "학습 목록으로 돌아가기", Ui.PAPER, Ui.INK, this::leaveWorksheet));
        LinearLayout title = Ui.column(this);
        TextView day = Ui.text(this, "DAY " + lesson.number + "  ·  " + lesson.date, 11, Ui.BLUE, true);
        title.addView(day);
        TextView topic = Ui.text(this, lesson.title, 16, Ui.INK, true);
        topic.setTextLocale(Locale.ENGLISH);
        topic.setSingleLine(true);
        topic.setEllipsize(TextUtils.TruncateAt.END);
        title.addView(topic);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        if (!wide) top.addView(Ui.button(this, "자료", Ui.WASH, Ui.BLUE, this::showStudyActions));
        root.addView(top);

        LinearLayout area = Ui.row(this);
        area.setGravity(Gravity.TOP);
        root.addView(area, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout sheet = Ui.column(this);
        area.addView(sheet, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout tools = Ui.row(this);
        tools.setGravity(Gravity.CENTER);
        tools.setBackgroundColor(Ui.WHITE);
        pen = Ui.icon(this, "pen", "S펜 모드", Ui.WHITE, Ui.BLUE, () -> setTool(WorksheetView.Tool.PEN));
        finger = Ui.icon(this, "finger", "손가락 필기", Ui.WHITE, Ui.BLUE, () -> setTool(WorksheetView.Tool.FINGER));
        eraser = Ui.icon(this, "erase", "획 지우개", Ui.WHITE, Ui.BLUE, () -> setTool(WorksheetView.Tool.ERASER));
        undo = Ui.icon(this, "undo", "필기 실행 취소", Ui.WHITE, Ui.BLUE, () -> worksheet.undo());
        tools.addView(pen);
        tools.addView(finger);
        tools.addView(eraser);
        tools.addView(undo);
        tools.addView(Ui.icon(this, "minus", "학습지 축소", Ui.WHITE, Ui.INK, () -> worksheet.zoomBy(0.8f)));
        tools.addView(Ui.icon(this, "plus", "학습지 확대", Ui.WHITE, Ui.INK, () -> worksheet.zoomBy(1.25f)));
        sheet.addView(tools);

        FrameLayout viewport = new FrameLayout(this);
        sheet.addView(viewport, new LinearLayout.LayoutParams(-1, 0, 1));
        if (worksheet.getParent() instanceof ViewGroup) ((ViewGroup) worksheet.getParent()).removeView(worksheet);
        viewport.addView(worksheet, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout status = new FrameLayout(this);
        FrameLayout.LayoutParams statusLayout = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        statusLayout.setMargins(dp(20), 0, dp(20), 0);
        viewport.addView(status, statusLayout);
        sheetStatus = status;
        LinearLayout nav = Ui.row(this);
        nav.setGravity(Gravity.CENTER);
        nav.setBackgroundColor(Ui.WHITE);
        previous = Ui.icon(this, "left", "이전 페이지", Ui.WHITE, Ui.BLUE, () -> worksheet.go(-1));
        next = Ui.icon(this, "right", "다음 페이지", Ui.WHITE, Ui.BLUE, () -> worksheet.go(1));
        pages = Ui.text(this, "", 14, Ui.INK, true);
        pages.setGravity(Gravity.CENTER);
        nav.addView(previous);
        nav.addView(pages, new LinearLayout.LayoutParams(dp(92), -2));
        nav.addView(next);
        sheet.addView(nav);

        LinearLayout panel = Ui.column(this);
        panel.setBackgroundColor(Ui.PAPER);
        Ui.pad(panel, wide ? 16 : 9, wide ? 18 : 4, wide ? 16 : 9, wide ? 12 : 5);
        if (wide) {
            ScrollView sidebar = new ScrollView(this);
            sidebar.setFillViewport(true);
            sidebar.addView(panel, new ScrollView.LayoutParams(-1, -2));
            area.addView(sidebar, new LinearLayout.LayoutParams(dp(260), -1));
            panel.addView(Ui.heading(this, "듣기 연습", 22, Ui.INK));
            Ui.gap(panel, 10);
        } else {
            root.addView(panel);
        }
        LinearLayout tracks = wide ? Ui.column(this) : Ui.row(this);
        dialogue = Ui.button(this, "▷  자연 대화", Ui.WASH, Ui.BLUE, () -> play(Lesson.Kind.DIALOGUE));
        shadow = Ui.button(this, "▷  느린 쉐도잉", Ui.WASH, Ui.BLUE, () -> play(Lesson.Kind.SHADOW));
        if (wide) {
            tracks.addView(dialogue);
            Ui.gap(tracks, 6);
            tracks.addView(shadow);
        } else {
            tracks.addView(dialogue, new LinearLayout.LayoutParams(0, -2, 1));
            Ui.gap(tracks, 6);
            tracks.addView(shadow, new LinearLayout.LayoutParams(0, -2, 1));
        }
        panel.addView(tracks);
        audioStatus = Ui.text(this, "", 12, Ui.MUTED, false);
        audioStatus.setGravity(Gravity.CENTER);
        panel.addView(audioStatus);
        seeking = false;
        transport = Ui.column(this);
        LinearLayout timeline = Ui.row(this);
        seek = new SeekBar(this);
        seek.setContentDescription("음원 재생 위치");
        seek.setMax(1000);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int position, boolean fromUser) {
                if (fromUser && audio.ready()) audio.seek(Math.round(audio.duration() * position / 1000f));
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { seeking = true; }
            @Override public void onStopTrackingTouch(SeekBar bar) { seeking = false; }
        });
        timeline.addView(seek, new LinearLayout.LayoutParams(0, dp(36), 1));
        time = Ui.text(this, "", 11, Ui.MUTED, false);
        timeline.addView(time);
        transport.addView(timeline);
        panel.addView(transport);
        scriptButton = null;
        saveButton = null;
        completeButton = null;
        if (wide) {
            Ui.gap(panel, 22);
            panel.addView(Ui.heading(this, "학습 자료", 22, Ui.INK));
            Ui.gap(panel, 10);
            scriptButton = Ui.button(this, "영어 대본", Ui.WHITE, Ui.INK, this::openScript);
            saveButton = Ui.button(this, "", Ui.WHITE, Ui.INK, this::toggleOffline);
            completeButton = Ui.button(this, "", Ui.MINT, Ui.GREEN, this::toggleComplete);
            panel.addView(scriptButton);
            Ui.gap(panel, 6);
            panel.addView(saveButton);
            Ui.gap(panel, 16);
            panel.addView(completeButton);
        }
        updateWorksheet();
        updateAudio();
        updateActions();
    }

    private void updateWorksheet() {
        if (pages == null || lesson == null) return;
        pages.setText(total > 0 ? (page + 1) + " / " + total : "—");
        enable(previous, !pageLoading && page > 0);
        enable(next, !pageLoading && page + 1 < total);
        enable(undo, !pageLoading && undoable);
        paintTool(pen, tool == WorksheetView.Tool.PEN);
        paintTool(finger, tool == WorksheetView.Tool.FINGER);
        paintTool(eraser, tool == WorksheetView.Tool.ERASER);
        FrameLayout status = (FrameLayout) sheetStatus;
        status.removeAllViews();
        if (pageError != null) {
            LinearLayout card = Ui.column(this);
            Ui.pad(card, 16, 12, 16, 12);
            card.setBackground(Ui.rounded(this, Ui.WHITE, 16, Ui.OUTLINE));
            TextView text = Ui.text(this, pageError, 15, Ui.INK, false);
            text.setGravity(Gravity.CENTER);
            card.addView(text);
            Ui.gap(card, 8);
            card.addView(Ui.button(this, "다시 시도", Ui.WASH, Ui.BLUE,
                    () -> fetchWorksheet(lesson, page, sheetGeneration)));
            status.addView(card, new FrameLayout.LayoutParams(-1, -2));
        } else if (pageLoading) {
            ProgressBar progressBar = new ProgressBar(this);
            progressBar.setContentDescription("학습지 여는 중");
            status.addView(progressBar, new FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER));
        }
    }

    private void setTool(WorksheetView.Tool nextTool) {
        tool = nextTool;
        worksheet.setTool(tool);
        updateWorksheet();
    }

    private void paintTool(View view, boolean selected) {
        view.setSelected(selected);
        view.setBackground(Ui.touch(this, selected ? Ui.WASH : Ui.WHITE, 12, 0));
    }

    private void showStudyActions() {
        if (lesson == null) return;
        LinearLayout menu = Ui.column(this);
        Ui.pad(menu, 18, 5, 18, 13);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("학습 자료").setView(menu)
                .setNegativeButton("닫기", null).create();
        TextView script = Ui.button(this, "영어 대본", Ui.WASH, Ui.BLUE, () -> {
            dialog.dismiss();
            openScript();
        });
        enable(script, lesson.asset(Lesson.Kind.SCRIPT) != null && !scriptLoading);
        menu.addView(script);
        Ui.gap(menu, 7);
        TextView offline = Ui.button(this, offlineLabel(), Ui.WASH, Ui.BLUE, () -> {
            dialog.dismiss();
            toggleOffline();
        });
        enable(offline, !offlineBusy());
        menu.addView(offline);
        Ui.gap(menu, 7);
        menu.addView(Ui.button(this, completeLabel(), Ui.MINT, Ui.GREEN, () -> {
            dialog.dismiss();
            toggleComplete();
        }));
        dialog.show();
    }

    private void updateActions() {
        if (lesson == null || scriptButton == null) return;
        enable(scriptButton, lesson.asset(Lesson.Kind.SCRIPT) != null && !scriptLoading);
        saveButton.setText(offlineLabel());
        enable(saveButton, !offlineBusy());
        completeButton.setText(completeLabel());
    }

    private boolean offlineBusy() {
        return lesson != null && offlineOperations.contains(lesson.id);
    }

    private String offlineLabel() {
        if (offlineBusy()) return "오프라인 저장 처리 중…";
        return saved ? "저장됨 · 오프라인 파일 삭제" : "오프라인 저장";
    }

    private String completeLabel() {
        return completed(lesson) ? "✓ 완료 · 표시 취소" : "학습 완료 표시";
    }

    private boolean completed(Lesson item) {
        return progress.getBoolean("done/" + item.id, false);
    }

    private void toggleComplete() {
        boolean done = !completed(lesson);
        progress.edit().putBoolean("done/" + lesson.id, done).apply();
        updateActions();
        toast(done ? "학습 완료로 표시했습니다." : "완료 표시를 취소했습니다.");
    }

    private void toggleOffline() {
        if (offlineBusy()) return;
        Lesson item = lesson;
        if (saved) {
            new AlertDialog.Builder(this).setTitle("오프라인 파일 삭제")
                    .setMessage("이 세트의 교재, 음원, 대본을 기기 저장 목록에서 삭제합니다. 필기와 학습 기록은 유지됩니다.")
                    .setNegativeButton("취소", null)
                    .setPositiveButton("삭제", (dialog, which) -> saveOffline(item, false)).show();
        } else {
            saveOffline(item, true);
        }
    }

    private void saveOffline(Lesson item, boolean download) {
        if (!offlineOperations.add(item.id)) return;
        updateActions();
        toast(download ? "교재와 음원을 저장하는 중입니다." : "저장한 자료를 삭제하는 중입니다.");
        run(GitHubRepository.OFFLINE, () -> {
            if (download) repository.save(item);
            else repository.removeOffline(item);
            return repository.isSaved(item);
        }, result -> {
            offlineOperations.remove(item.id);
            if (lesson != null && lesson.id.equals(item.id)) {
                saved = result;
                updateActions();
            }
            if (lesson == null) showHome();
            toast(result ? "오프라인에서 학습할 수 있습니다." : "저장한 자료를 삭제했습니다.");
        }, error -> {
            offlineOperations.remove(item.id);
            if (lesson != null && lesson.id.equals(item.id)) {
                saved = repository.isSaved(item);
                updateActions();
            }
            toast(message(error, "오프라인 저장을 완료할 수 없습니다."));
        });
    }

    private void openScript() {
        Lesson item = lesson;
        if (scriptLoading || item.asset(Lesson.Kind.SCRIPT) == null) return;
        scriptLoading = true;
        updateActions();
        int generation = sheetGeneration;
        run(GitHubRepository.FILES, () -> {
            File file = repository.open(item, Lesson.Kind.SCRIPT);
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        }, script -> {
            if (sheetGeneration != generation) return;
            scriptLoading = false;
            updateActions();
            if (!foreground) return;
            ScrollView scroll = new ScrollView(this);
            TextView text = Ui.text(this, script, 16, Ui.INK, false);
            text.setTextLocale(Locale.ENGLISH);
            text.setTextIsSelectable(true);
            text.setLineSpacing(dp(3), 1f);
            Ui.pad(text, 20, 9, 20, 20);
            scroll.addView(text);
            new AlertDialog.Builder(this).setTitle("영어 대본").setView(scroll)
                    .setPositiveButton("닫기", null).show();
        }, error -> {
            if (sheetGeneration != generation) return;
            scriptLoading = false;
            updateActions();
            toast(message(error, "대본을 불러올 수 없습니다."));
        });
    }

    private void play(Lesson.Kind kind) {
        if (lesson == null || lesson.asset(kind) == null) return;
        if (track == kind && audioError == null) {
            if (!audio.ready()) return;
            if (audio.playing()) audio.pause();
            else if (!audio.play()) toast("현재 음원을 재생할 수 없습니다.");
            return;
        }
        Lesson item = lesson;
        track = kind;
        audioError = null;
        audio.release();
        int request = ++audioGeneration;
        run(GitHubRepository.FILES, () -> repository.open(item, kind), file -> {
            if (audioGeneration != request) return;
            if (foreground) audio.load(file, () -> audioFailed("음원을 재생할 수 없습니다."));
            else {
                track = null;
                updateAudio();
            }
        }, error -> {
            if (audioGeneration == request) audioFailed(message(error, "음원을 불러올 수 없습니다."));
        });
    }

    private void audioFailed(String error) {
        audioError = error;
        updateAudio();
    }

    private void updateAudio() {
        if (dialogue == null || lesson == null || audio == null) return;
        updateTrack(dialogue, Lesson.Kind.DIALOGUE, "자연 대화");
        updateTrack(shadow, Lesson.Kind.SHADOW, "느린 쉐도잉");
        boolean loading = track != null && !audio.ready() && audioError == null;
        show(audioStatus, loading || audioError != null);
        audioStatus.setText(audioError != null ? audioError : loading ? "음원 여는 중…" : "");
        show(transport, audio.ready());
        updatePosition();
    }

    private void updateTrack(TextView button, Lesson.Kind kind, String label) {
        boolean playing = track == kind && audio.playing();
        boolean current = track == kind && audioError == null;
        boolean missing = lesson.asset(kind) == null;
        button.setText(getString(playing ? R.string.track_playing : R.string.track_paused, label));
        button.setContentDescription(label + (playing ? " 일시정지" : " 재생"));
        button.setBackground(Ui.touch(this, current ? Ui.BLUE : Ui.WASH, 12, 0));
        button.setTextColor(current ? Ui.WHITE : Ui.BLUE);
        enable(button, !missing && !(current && !audio.ready()));
    }

    private void updatePosition() {
        if (dialogue == null || audio == null || !audio.ready()) return;
        int duration = audio.duration();
        int position = audio.position();
        if (!seeking) seek.setProgress(duration == 0 ? 0 : Math.round(position * 1000f / duration));
        time.setText(getString(R.string.audio_time, clock(position), clock(duration)));
    }

    private static String clock(int milliseconds) {
        int seconds = milliseconds / 1000;
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    private LinearLayout root(int background) {
        LinearLayout result = Ui.column(this);
        result.setBackgroundColor(background);
        result.setOnApplyWindowInsetsListener((view, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        setContentView(result);
        updateBack();
        result.requestApplyInsets();
        return result;
    }

    private <T> void run(ExecutorService executor, Callable<T> work, Consumer<T> success, Consumer<Exception> failure) {
        executor.execute(() -> {
            try {
                T result = work.call();
                main.post(() -> { if (!destroyed) success.accept(result); });
            } catch (Exception error) {
                main.post(() -> { if (!destroyed) failure.accept(error); });
            }
        });
    }

    private static String message(Exception error, String fallback) {
        String value = error.getMessage();
        if (value != null && value.codePoints().anyMatch(point -> point >= 0xac00 && point <= 0xd7af)) return value;
        if (error instanceof java.net.SocketTimeoutException || error instanceof java.net.UnknownHostException
                || error instanceof java.net.ConnectException) return "인터넷 연결을 확인하고 다시 시도해 주세요.";
        return fallback;
    }

    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }
    private int dp(int size) { return Ui.dp(this, size); }
    private static void show(View view, boolean visible) { view.setVisibility(visible ? View.VISIBLE : View.GONE); }
    private static void enable(View view, boolean enabled) {
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : 0.38f);
    }
}
