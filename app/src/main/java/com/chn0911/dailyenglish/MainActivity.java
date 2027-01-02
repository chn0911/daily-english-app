package com.chn0911.dailyenglish;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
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
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;

public final class MainActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private GitHubRepository repository;
    private SharedPreferences progress;
    private GitHubRepository.Catalog catalog = new GitHubRepository.Catalog(Collections.emptyList(), "", 0);
    private boolean archive;
    private boolean notebook;
    private boolean vocabularyHome;
    private boolean returningFromVocabulary;
    private String notebookQuery = "";
    private String vocabularyQuery = "";
    private int vocabularyLimit = 40;
    private VocabularyProgress vocabularyProgress;
    private String archiveQuery = "";
    private int archiveLimit = 40;
    private FavoriteStore favorites;
    private FavoriteStore.Entry openFavorite;
    private final java.util.EnumMap<Lesson.Kind, AudioTiming> cues = new java.util.EnumMap<>(Lesson.Kind.class);
    private final Set<Lesson.Kind> cueLoading = new HashSet<>();
    private final Set<Lesson.Kind> cueFailed = new HashSet<>();
    private File currentAudioFile;
    private int pendingCue = -1;
    private boolean pendingCueRepeat;
    private boolean pendingTrackPlay;
    private boolean alignStatus;
    private TextView loopButton, speedButton, rangeLabel;
    private View backSentence, nextSentence;
    private boolean playerExpanded = true;
    private boolean pdfPlayerExpanded;
    private TextView playerToggle;
    private boolean followAudio = true;
    private static final int DONE_BG = 0xffdeeee5;
    private static final int DONE_EDGE = 0xff83ad96;
    private boolean connected;
    private boolean syncing;
    private boolean manualSync;
    private boolean lastManualSync;
    private int syncGeneration;
    private boolean destroyed;
    private String syncProblem;
    private int restoreDay;
    private String pendingPart;
    private int pendingScroll;
    private int homeScroll;
    private ScrollView homeView;
    private EditText homeSearch;

    private Lesson lesson;
    private WorksheetView worksheet;
    private OriginalPdfView originalPdf;
    private boolean pdfMode;
    private boolean pdfFocus;
    private boolean focusToolsVisible = true;
    private boolean focusAudioExpanded;
    private boolean focusClean;
    private View focusHeader, focusToolbar, focusPanel, focusRestore;
    private TextView focusToolsToggle, focusAudioToggle;
    private View pdfFit;
    private View normalPdfToolbar;
    private TextView normalPdfToolsToggle;
    private boolean textRequested;
    private boolean pdfRequested;
    private int pdfPage;
    private int pdfRequestedPage;
    private int pdfTotal;
    private boolean pdfLoading;
    private boolean pdfUndoable;
    private String pdfError;
    private OriginalPdfView.Tool pdfTool = OriginalPdfView.Tool.PEN;
    private View pdfPen, pdfFinger, pdfEraser, pdfUndo;

    private StudyContent content;
    private int step;
    private boolean lessonLoading;
    private String lessonError;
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

    private TextView dayHeader;
    private TextView pages;
    private View previous;
    private TextView next;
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
            if (foreground) main.postDelayed(this, 125);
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
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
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
        favorites = new FavoriteStore(this);
        vocabularyProgress = new VocabularyProgress(this);
        ReminderSettings.ensureScheduled(this);
        playerExpanded = progress.getBoolean("player/expanded", true);
        pdfPlayerExpanded = progress.getBoolean("player/pdfExpanded", false);
        followAudio = progress.getBoolean("player/follow", true);
        if (state != null) {
            archive = state.getBoolean("archive");
            notebook = state.getBoolean("notebook");
            vocabularyHome = state.getBoolean("vocabularyHome");
            notebookQuery = state.getString("notebookQuery", "");
            vocabularyQuery = state.getString("vocabularyQuery", "");
            restoreDay = state.getInt("day");
            pendingPart = state.getString("part");
            pendingScroll = state.getInt("scroll");
            homeScroll = state.getInt("homeScroll");
        }
        CatalogSync.schedule(this);
        showHome();
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        if (returningFromVocabulary) {
            returningFromVocabulary = false;
            // A vocabulary card may have been saved or marked learned while the Day list was paused.
            if (lesson == null) showHome();
        }
        applyStudyWindowMode();
        main.post(ticker);
        main.post(autoSync);
    }

    @Override protected void onPause() {
        super.onPause();
        foreground = false;
        main.removeCallbacks(ticker);
        main.removeCallbacks(autoSync);
        audio.pause();
        pendingCue=-1;pendingTrackPlay=false;
        saveReadingPosition();
    }

    @Override protected void onDestroy() {
        destroyed = true;
        unregisterBack();
        main.removeCallbacksAndMessages(null);
        audio.release();
        if (originalPdf != null) originalPdf.close();
        super.onDestroy();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("archive", archive);
        state.putBoolean("notebook", notebook);
        state.putBoolean("vocabularyHome", vocabularyHome);
        state.putString("notebookQuery", notebookQuery);
        state.putString("vocabularyQuery", vocabularyQuery);
        state.putInt("homeScroll", lesson == null && homeView != null ? homeView.getScrollY() : homeScroll);
        if (lesson != null) {
            state.putInt("day", lesson.number);
            state.putString("part", content != null ? content.sections.get(step).part.name() : pendingPart);
            state.putInt("scroll", content != null && !pdfMode ? worksheet.getScrollY() :
                    progress.getInt("scroll/" + lesson.dayKey(), pendingScroll));
        }
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (lesson == null) showHome();
        else { saveReadingPosition(); showWorksheet(); }
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && pdfFocus) applyStudyWindowMode();
    }

    @Override public void onBackPressed() {
        if (lesson != null || archive || notebook || vocabularyHome) goBack();
        else super.onBackPressed();
    }

    private void goBack() {
        if (lesson == null && (archive || notebook || vocabularyHome) && getCurrentFocus() instanceof EditText) {
            View focused = getCurrentFocus();
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(focused.getWindowToken(), 0);
            focused.clearFocus();
            return;
        }
        if (lesson != null && pdfFocus && focusClean) toggleFocusClean();
        else if (lesson != null && pdfFocus) togglePdfFocus();
        else if (lesson != null) leaveWorksheet();
        else chooseArchive(false);
    }

    private void updateBack() {
        if (android.os.Build.VERSION.SDK_INT < 33) return;
        boolean handlesBack = lesson != null || archive || notebook || vocabularyHome;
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
        if (syncing) {
            if (!force) return;
            // A manual refresh during an automatic check queues a fresh request.
        }
        syncing = true;
        if (force) manualSync = true;
        if (force && lesson == null) showHome();
        int generation = ++syncGeneration;
        run(GitHubRepository.SYNC, () -> {
            GitHubRepository.Catalog before = repository.current();
            boolean linked = repository.connected();
            try {
                if (linked) repository.refresh(force);
                return new SyncResult(linked ? repository.current() : before, linked, null);
            } catch (Exception error) {
                return new SyncResult(before, linked, message(error, "자료를 동기화할 수 없습니다."));
            }
        }, result -> {
            if (generation == syncGeneration) applySync(result);
        }, error -> {
            if (generation == syncGeneration) applySync(new SyncResult(catalog, connected,
                    message(error, "자료 목록을 읽을 수 없습니다.")));
        });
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
        boolean wasManual=manualSync;
        boolean sameContent=sameCatalog(catalog.lessons,result.catalog.lessons);
        boolean sameStatus=connected==result.connected && java.util.Objects.equals(syncProblem,result.problem);
        lastManualSync = manualSync && result.problem == null;
        manualSync = false;
        catalog = result.catalog;
        connected = result.connected;
        syncProblem = result.problem;
        if (restoreDay > 0) {
            int number = restoreDay;
            restoreDay = 0;
            for (Lesson candidate : catalog.lessons) {
                if (candidate.number == number) {
                    openLesson(candidate, pendingPart, pendingScroll);
                    return;
                }
            }
        }
        // Automatic freshness checks should not destroy a focused search field.
        // The notebook records are independent of the catalog, so its current list
        // can remain visible on new Day sync as long as the connection state is unchanged.
        if (lesson == null && !wasManual && sameStatus && (sameContent || notebook)
                && homeView!=null && getCurrentFocus() instanceof EditText) return;
        if (lesson == null) showHome();
    }

    private static boolean sameCatalog(List<Lesson> before,List<Lesson> after) {
        if(before.size()!=after.size())return false;
        for(int i=0;i<before.size();i++){
            Lesson a=before.get(i),b=after.get(i);
            if(!a.id.equals(b.id)||!a.koreanTitle.equals(b.koreanTitle)||!a.title.equals(b.title))return false;
            for(Lesson.Kind kind:Lesson.Kind.values()){
                Lesson.Asset x=a.asset(kind),y=b.asset(kind);
                if(x==null?y!=null:y==null||!x.sha.equals(y.sha)||x.size!=y.size)return false;
            }
        }
        return true;
    }

    private void showHome() {
        if (lesson != null) return;
        boolean preserveSearchFocus=homeView!=null&&homeSearch!=null&&homeSearch.hasFocus();
        int selectionStart=preserveSearchFocus?homeSearch.getSelectionStart():0;
        int selectionEnd=preserveSearchFocus?homeSearch.getSelectionEnd():0;
        homeSearch=null;
        if (homeView != null) homeScroll = homeView.getScrollY();
        LinearLayout root = root(Ui.PAPER);
        LinearLayout header = Ui.row(this);
        Ui.pad(header, 16, 4, 8, 4);
        View mark = Ui.book(this, Ui.WHITE, 24);
        mark.setBackground(Ui.rounded(this, Ui.DEEP, 12, 0));
        header.addView(mark, new LinearLayout.LayoutParams(dp(42), dp(42)));
        Ui.gap(header, 10);
        header.addView(Ui.heading(this, "데일리 영어", 24, Ui.INK),
                new LinearLayout.LayoutParams(0, -2, 1));
        if (syncing && manualSync) {
            ProgressBar spinner = new ProgressBar(this);
            spinner.setContentDescription("GitHub 자료 확인 중");
            header.addView(spinner, new LinearLayout.LayoutParams(dp(26), dp(26)));
            Ui.gap(header, 8);
        } else {
            View refresh = Ui.icon(this, "refresh", "GitHub 자료 새로고침", Ui.PAPER, Ui.BLUE,
                    () -> { if (connected) refresh(true); else showConnection(); });
            header.addView(refresh);
        }
        header.addView(Ui.icon(this, "settings", "앱 설정", Ui.PAPER, Ui.INK, this::showSettings));
        root.addView(header);

        homeView = new ScrollView(this);
        homeView.setFillViewport(true);
        root.addView(homeView, new LinearLayout.LayoutParams(-1, 0, 1));
        FrameLayout outer = new FrameLayout(this);
        homeView.addView(outer, new ScrollView.LayoutParams(-1, -2));
        LinearLayout body = Ui.column(this);
        int width = Math.min(getResources().getConfiguration().screenWidthDp, 1040);
        outer.addView(body, new FrameLayout.LayoutParams(dp(width), -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        int spacing = width >= 600 ? 28 : 16;
        Ui.pad(body, spacing, 12, spacing, 24);

        LinearLayout tabs = Ui.row(this);
        tabs.setBackground(Ui.rounded(this, Ui.WHITE, 16, Ui.OUTLINE));
        Ui.pad(tabs, 4, 4, 4, 4);
        tabs.addView(homeTab("학습 홈", !archive && !notebook && !vocabularyHome, () -> chooseArchive(false)),
                new LinearLayout.LayoutParams(0, -2, 1));
        tabs.addView(homeTab("전체 교재", archive && !notebook && !vocabularyHome, () -> chooseArchive(true)),
                new LinearLayout.LayoutParams(0, -2, 1));
        tabs.addView(homeTab("단어장", vocabularyHome, this::chooseVocabularyHome),
                new LinearLayout.LayoutParams(0, -2, 1));
        tabs.addView(homeTab("문장·단어", notebook, this::chooseNotebook),
                new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(tabs);
        showSyncStatus(body);
        Ui.gap(body, 16);

        List<Lesson> items = catalog.lessons;
        if (notebook) showNotebook(body);
        else if (vocabularyHome && !items.isEmpty()) showVocabularyHome(body,items);
        else if (items.isEmpty()) showEmpty(body);
        else if (archive) showArchive(body, items, width >= 680);
        else showContinue(body, items);
        ScrollView target = homeView;
        if(preserveSearchFocus && homeSearch!=null){
            homeSearch.requestFocus();
            homeSearch.setSelection(Math.max(0,Math.min(homeSearch.length(),selectionStart)),
                    Math.max(0,Math.min(homeSearch.length(),selectionEnd)));
        }
        target.post(() -> target.scrollTo(0, homeScroll));
    }

    private void chooseArchive(boolean open) {
        archive = open;
        notebook = false;
        vocabularyHome = false;
        archiveQuery = "";
        archiveLimit = 40;
        homeScroll = 0;
        homeView = null;
        showHome();
    }

    private TextView homeTab(String title, boolean selected, Runnable click) {
        TextView view=Ui.button(this,title,selected?Ui.NAVY:Ui.WHITE,selected?Ui.WHITE:Ui.MUTED,click);
        view.setSelected(selected);
        view.setTextSize(13);
        Ui.pad(view,3,0,3,0);
        return view;
    }

    private void chooseNotebook() {
        archive=false; notebook=true; vocabularyHome=false; homeScroll=0; homeView=null; showHome();
    }

    private void chooseVocabularyHome() {
        archive=false; notebook=false; vocabularyHome=true;
        homeScroll=0; homeView=null; showHome();
    }

    private void openVocabulary(Lesson item) { openVocabulary(item, ""); }

    private void openVocabulary(Lesson item, String word) {
        if (item == null || returningFromVocabulary) return;
        saveReadingPosition();
        returningFromVocabulary=true;
        Intent intent = new Intent(this, VocabularyActivity.class);
        intent.putExtra(VocabularyActivity.EXTRA_DAY,item.number);
        intent.putExtra(VocabularyActivity.EXTRA_WORD,word);
        startActivity(intent);
    }

    private void showVocabularyHome(LinearLayout body, List<Lesson> items) {
        int available=0, learned=0;
        for (Lesson item:items) if(item.hasVocabulary()) {
            available++; learned+=vocabularyProgress.availableCount(item);
        }
        LinearLayout hero=Ui.column(this);
        GradientDrawable gradient = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Ui.DEEP,0xff2962d2});
        gradient.setCornerRadius(dp(20)); hero.setBackground(gradient);
        Ui.pad(hero,17,14,17,14);
        hero.addView(Ui.text(this,"VOCABULARY  ·  Day별 실전 어휘",12,0xffdce9ff,true));
        Ui.gap(hero,5); hero.addView(Ui.heading(this,"나의 단어장",26,Ui.WHITE));
        Ui.gap(hero,5); hero.addView(Ui.text(this,available+"개 Day · "+(available*20)+"개 어휘 · "+learned+"개 암기",14,Ui.WHITE,true));
        body.addView(hero); Ui.gap(body,12);
        EditText search=new EditText(this);
        homeSearch=search;
        search.setSingleLine(true);search.setHint("Day 번호 또는 영어·한국어 주제");
        search.setTextSize(15); search.setTextColor(Ui.INK); search.setHintTextColor(Ui.MUTED);
        search.setBackground(Ui.rounded(this,Ui.WHITE,14,Ui.OUTLINE)); Ui.pad(search,13,10,13,10);
        search.setText(vocabularyQuery); search.setSelection(search.length());
        body.addView(search); Ui.gap(body,10);
        LinearLayout rows=Ui.column(this);body.addView(rows);
        Runnable render=()->renderVocabularyRows(rows,items);
        search.addTextChangedListener(new android.text.TextWatcher(){
            @Override public void beforeTextChanged(CharSequence a,int b,int c,int d){}
            @Override public void onTextChanged(CharSequence a,int b,int c,int d){vocabularyQuery=a.toString();vocabularyLimit=40;render.run();}
            @Override public void afterTextChanged(android.text.Editable a){}
        });
        render.run();
    }
    private void renderVocabularyRows(LinearLayout rows,List<Lesson> items) {
        rows.removeAllViews();
        List<Lesson> matching=new ArrayList<>();
        for(Lesson item:items) if(item.matchesQuery(vocabularyQuery))matching.add(item);
        int size=Math.min(vocabularyLimit,matching.size());
        for(int i=0;i<size;i++) {
            Lesson item=matching.get(i);
            boolean available=item.hasVocabulary();
            int known=vocabularyProgress.availableCount(item);
            LinearLayout row=Ui.row(this);
            row.setBackground(Ui.touch(this,known==20?DONE_BG:Ui.WHITE,15,known==20?DONE_EDGE:Ui.OUTLINE));
            Ui.pad(row,13,10,9,10);
            LinearLayout details=Ui.column(this);
            details.addView(Ui.text(this,item.label()+"  ·  "+(available?"20개 어휘":"준비 중"),12,Ui.BLUE,true));
            Ui.gap(details,4);
            TextView title=Ui.text(this,item.koreanTitle.isEmpty()?item.title:item.koreanTitle,16,Ui.INK,true);
            details.addView(title);
            if(available){Ui.gap(details,5); details.addView(Ui.text(this,known+"/20 암기",12,known==20?Ui.GREEN:Ui.MUTED,true));}
            row.addView(details,new LinearLayout.LayoutParams(0,-2,1));
            row.addView(Ui.icon(this,"right","단어장 열기",Ui.WHITE,Ui.BLUE,()->openVocabulary(item)));
            row.setOnClickListener(v->openVocabulary(item));Ui.Accessibility.button(row);
            rows.addView(row);Ui.gap(rows,8);
        }
        if(matching.isEmpty())rows.addView(Ui.text(this,"검색 결과가 없습니다.",15,Ui.MUTED,false));
        else if(size<matching.size()) rows.addView(Ui.button(this,"더 보기 ("+(matching.size()-size)+"개)",Ui.WASH,Ui.BLUE,()->{vocabularyLimit+=40;renderVocabularyRows(rows,items);}));
    }

    private void showNotebook(LinearLayout body) {
        body.addView(Ui.heading(this,"나의 문장·단어 모음",25,Ui.INK));
        Ui.gap(body,4);
        TextView total=Ui.text(this,"",14,Ui.MUTED,false);
        body.addView(total); Ui.gap(body,14);
        EditText search=new EditText(this);
        homeSearch=search;
        search.setSingleLine(true); search.setHint("영어·한국어·Day 검색"); search.setTextSize(15);
        search.setTextColor(Ui.INK); search.setHintTextColor(Ui.MUTED);
        search.setBackground(Ui.rounded(this,Ui.WHITE,14,Ui.OUTLINE));
        Ui.pad(search,13,10,13,10);
        search.setText(notebookQuery);search.setSelection(search.length());
        body.addView(search); Ui.gap(body,12);
        LinearLayout list=Ui.column(this); body.addView(list);
        Runnable render=()->renderNotebookList(list,total);
        render.run();
        search.addTextChangedListener(new android.text.TextWatcher(){
            @Override public void beforeTextChanged(CharSequence a,int b,int c,int d){}
            @Override public void onTextChanged(CharSequence a,int b,int c,int d){notebookQuery=a.toString();render.run();}
            @Override public void afterTextChanged(android.text.Editable a){}
        });
    }
    private void renderNotebookList(LinearLayout list, TextView total) {
        List<FavoriteStore.Entry> entries=favorites.list();
        total.setText(getString(R.string.notebook_count,entries.size()));
        list.removeAllViews();
        String q=notebookQuery.trim().toLowerCase(Locale.ROOT);
        for(FavoriteStore.Entry entry:entries){
            if(!q.isEmpty() && !(entry.english+" "+entry.korean+" Day "+entry.day+" Day "+String.format(Locale.ROOT,"%03d",entry.day)+" "+entry.topic).toLowerCase(Locale.ROOT).contains(q))continue;
            boolean word=Vocabulary.FAVORITE_PART.equals(entry.part);
            LinearLayout card=Ui.column(this);
            card.setBackground(Ui.rounded(this,Ui.WHITE,18,Ui.OUTLINE));
            Ui.pad(card,16,12,16,11);
            LinearLayout top=Ui.row(this);
            top.addView(Ui.text(this,"Day "+String.format(Locale.ROOT,"%03d",entry.day)+(word?" · 단어":" · 문장"),12,Ui.BLUE,true),new LinearLayout.LayoutParams(0,-2,1));
            top.addView(Ui.icon(this,"bookmark-fill","모음에서 삭제",Ui.WASH,Ui.BLUE,()->{
                favorites.remove(entry.key);
                // Preserve the active query and search field/focus instead of rebuilding the tab.
                renderNotebookList(list,total);
            }));
            card.addView(top);
            TextView en=Ui.text(this,entry.english,20,Ui.INK,true);
            en.setTextLocale(Locale.ENGLISH); en.setTextIsSelectable(true); en.setLineSpacing(dp(3),1f);
            card.addView(en);Ui.gap(card,7);
            TextView ko=Ui.text(this,entry.korean,15,Ui.MUTED,false);ko.setLineSpacing(dp(3),1f);card.addView(ko);
            Ui.gap(card,9);
            card.addView(Ui.button(this,word?"단어장에서 복습":"원래 교재에서 복습",Ui.WASH,Ui.BLUE,()->openCollected(entry)));
            list.addView(card); Ui.gap(list,10);
        }
        if(list.getChildCount()==0)list.addView(Ui.text(this,entries.isEmpty()?"교재나 단어장에서 북마크를 눌러 함께 모아 보세요.":"검색 결과가 없습니다.",15,Ui.MUTED,false));
    }

    private void openCollected(FavoriteStore.Entry entry) {
        boolean word=Vocabulary.FAVORITE_PART.equals(entry.part);
        for(Lesson item:catalog.lessons) if(item.id.equals(entry.lessonId) || word && item.number==entry.day){
            if(word) openVocabulary(item,entry.number);
            else {openFavorite=entry; openLesson(item,entry.part,0);}
            return;
        }
        toast("원래 교재가 아직 동기화되지 않았습니다. 저장한 표현은 계속 볼 수 있어요.");
    }

    private void showSettings() {
        LinearLayout menu=Ui.column(this); Ui.pad(menu,18,8,18,14);
        ScrollView scroll=new ScrollView(this); scroll.addView(menu);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("설정").setView(scroll)
                .setNegativeButton("닫기",null).create();
        menu.addView(Ui.text(this,"학습 습관",13,Ui.BLUE,true)); Ui.gap(menu,8);
        ReminderSettings.addControls(this,menu);
        Ui.gap(menu,12);
        android.widget.Switch auto=new android.widget.Switch(this);
        auto.setText("음원에 맞춰 문장 자동 이동");
        auto.setTextColor(Ui.INK); auto.setTextSize(15);auto.setChecked(followAudio);
        auto.setOnCheckedChangeListener((b,v)->{followAudio=v;progress.edit().putBoolean("player/follow",v).apply();});
        menu.addView(auto); Ui.gap(menu,18);
        menu.addView(Ui.text(this,"자료 및 기록",13,Ui.BLUE,true)); Ui.gap(menu,8);
        menu.addView(Ui.button(this,connected?"GitHub 연결 관리":"GitHub 연결",Ui.WASH,Ui.BLUE,()->{dialog.dismiss();showConnection();}));
        Ui.gap(menu,7);
        menu.addView(Ui.button(this,"모든 학습 완료 표시 초기화",Ui.PAPER,Ui.INK,()->{dialog.dismiss();resetCompletions();}));
        Ui.gap(menu,6);
        menu.addView(Ui.text(this,"완료 표시만 초기화합니다. 필기, 저장한 문장, 입력한 답과 파일은 삭제하지 않습니다.",13,Ui.MUTED,false));
        Ui.gap(menu,16);menu.addView(Ui.text(this,"데일리 영어  ·  1.4.0",12,Ui.MUTED,true));
        dialog.show();
    }

    private void resetCompletions() {
        new AlertDialog.Builder(this).setTitle("완료 표시를 초기화할까요?")
                .setMessage("모든 Day를 미완료로 바꿉니다. 필기, 문장 모음, 답안, 교재 파일은 그대로 보존합니다.")
                .setNegativeButton("취소",null)
                .setPositiveButton("완료 표시 초기화",(d,w)->{
                    SharedPreferences.Editor edit=progress.edit();
                    for(String key:progress.getAll().keySet()) if(key.startsWith("done/")) edit.remove(key);
                    edit.apply(); toast("완료 표시를 모두 초기화했어요."); if(lesson==null)showHome(); else updateActions();
                }).show();
    }

    private StudyContent.Part partFor(Lesson.Kind kind){
        return kind==Lesson.Kind.SHADOW ? StudyContent.Part.SHADOW : StudyContent.Part.LISTEN;
    }
    private List<String> cueTexts(Lesson.Kind kind) {
        List<String> lines=new ArrayList<>();
        if(content==null) return lines;
        for(StudyContent.Section section:content.sections) if(section.part==partFor(kind)) {
            for(StudyContent.Block block:section.blocks) if(!block.number.isEmpty() && !block.english.isEmpty())
                lines.add(block.english.replace(" / "," ").replace("**","").replace("□","").trim());
            break;
        }
        return lines;
    }

    private void playSentence(StudyContent.Part part,int index, boolean repeat) {
        Lesson.Kind kind=part==StudyContent.Part.SHADOW?Lesson.Kind.SHADOW:Lesson.Kind.DIALOGUE;
        if(lesson==null || lesson.asset(kind)==null){toast("이 교재에는 해당 음원이 없습니다.");return;}
        AudioTiming timing=cues.get(kind);
        if(kind==track && timing!=null && audio.ready()) {
            playCue(index,repeat);return;
        }
        pendingCue=index; pendingCueRepeat=repeat;pendingTrackPlay=true;
        if(kind==track && currentAudioFile!=null) {
            if(cueFailed.contains(kind)) {cueFailed.remove(kind);}
            audio.pause(); prepareTiming(kind,currentAudioFile); updateAudio();
        }else startTrack(kind,true);
    }

    private void prepareTiming(Lesson.Kind kind,File file) {
        if(content==null || cueLoading.contains(kind) || cueFailed.contains(kind)) return;
        AudioTiming existing=cues.get(kind);
        if(existing!=null){if(kind==track&&pendingCue>=0&&foreground)applyPendingCue(file);return;}
        List<String> lines=cueTexts(kind);
        int expected=kind==Lesson.Kind.SHADOW?10:16;
        if(lines.size()!=expected) {
            if(kind==track && pendingCue>=0) {pendingCue=-1;pendingTrackPlay=false;toast("문장과 음원 개수가 일치하지 않아 문장별 재생을 사용할 수 없습니다. 전체 음원을 이용해 주세요.");updateAudio();}
            return;
        }
        final int generation=sheetGeneration;
        cueLoading.add(kind);
        alignStatus=kind==track;
        updateAudio();
        run(GitHubRepository.FILES,()->AudioTiming.read(file,lines,kind==Lesson.Kind.SHADOW), timing->{
            if(sheetGeneration!=generation)return;
            cueLoading.remove(kind);cues.put(kind,timing);
            if(kind==track){alignStatus=false;if(pendingCue>=0&&foreground)applyPendingCue(file);updateAudio();}
        },error->{
            if(sheetGeneration!=generation)return;
            cueLoading.remove(kind);cueFailed.add(kind);
            if(kind==track){
                alignStatus=false;
                if(pendingCue>=0){
                    pendingCue=-1;pendingTrackPlay=false;
                    toast("대사·쉐도잉 구간을 정확히 찾지 못했어요. 전체 재생 또는 직접 구간 반복을 이용해 주세요.");
                }
                updateAudio();
            }
        });
    }

    private void applyPendingCue(File file){
        int index=pendingCue;boolean repeat=pendingCueRepeat;
        pendingCue=-1;pendingTrackPlay=false;
        if(index<0||track==null||!foreground)return;
        AudioTiming timing=cues.get(track);
        if(timing==null||index>=timing.cues.size())return;
        if(!audio.ready()) audio.load(file,()->audioFailed("음원을 재생할 수 없습니다."));
        playCue(index,repeat);
    }
    private void playCue(int index,boolean repeat){
        playCue(index,repeat,false);
    }
    private void playCue(int index,boolean repeat,boolean revealCue){
        AudioTiming timing=cues.get(track);
        if(timing==null||index<0||index>=timing.cues.size()){toast("이 문장 구간이 아직 준비되지 않았어요.");return;}
        AudioTiming.Cue cue=timing.cues.get(index);
        audio.setRepeatAll(false);
        if(!audio.playRange(cue.startMs,cue.endMs,repeat))toast("문장을 재생할 수 없습니다.");
        if(!pdfMode&&worksheet!=null)worksheet.highlight(partFor(track),index,true,revealCue&&followAudio);
        updateAudio();
    }
    private void skipSentence(int delta) {
        AudioTiming timing=cues.get(track);
        if(timing==null){if(audio.ready())audio.seek(audio.position()+delta*5000);return;}
        int index=timing.indexAt(audio.position());
        int target=Math.max(0,Math.min(timing.cues.size()-1,index+delta));
        playCue(target,audio.rangeRepeating(),true);
    }
    private void chooseLoop(){
        if(!audio.ready()){toast("먼저 음원을 재생해 주세요.");return;}
        String[] choices={"반복 끄기 · 계속 듣기","전체 음원 반복","현재 대사·쉐도잉 문장 반복","A–B 구간 반복 (직접 지정)"};
        new AlertDialog.Builder(this).setTitle("반복 듣기").setItems(choices,(d,w)->{
            if(w==0){audio.clearRange();audio.setRepeatAll(false);}
            else if(w==1){audio.clearRange();audio.setRepeatAll(true);if(!audio.playRequested())audio.play();}
            else if(w==2){
                AudioTiming timing=cues.get(track);
                if(timing==null)toast("동기화가 완료되면 현재 대사 또는 쉐도잉 문장을 반복할 수 있어요.");
                else playCue(timing.indexAt(audio.position()),true);
            }else chooseAB();
            updateAudio();
        }).setNegativeButton("닫기",null).show();
    }
    private void chooseAB(){
        if(!audio.ready())return;
        final int duration=audio.duration();
        final int[] marks={Math.max(0,audio.rangeStart()>=0?audio.rangeStart():audio.position()),
                audio.rangeEnd()>0?audio.rangeEnd():Math.min(duration,audio.position()+10000)};
        if(marks[1]-marks[0]<500)marks[0]=Math.max(0,marks[1]-5000);
        LinearLayout body=Ui.column(this);Ui.pad(body,20,12,20,12);
        TextView label=Ui.text(this,"",19,Ui.INK,true);body.addView(label);
        Runnable update=()->label.setText(getString(R.string.ab_marks,clock(marks[0]),clock(marks[1])));
        SeekBar a=new SeekBar(this),b=new SeekBar(this);a.setMax(duration);b.setMax(duration);
        a.setProgress(marks[0]);b.setProgress(marks[1]);
        body.addView(Ui.text(this,"시작 지점 A",13,Ui.BLUE,true));body.addView(a);
        body.addView(Ui.text(this,"끝 지점 B",13,Ui.BLUE,true));body.addView(b);
        SeekBar.OnSeekBarChangeListener listener=new SeekBar.OnSeekBarChangeListener(){
            @Override public void onProgressChanged(SeekBar bar,int value,boolean user){if(!user)return;marks[bar==a?0:1]=value;update.run();}
            @Override public void onStartTrackingTouch(SeekBar bar){}
            @Override public void onStopTrackingTouch(SeekBar bar){}
        };
        a.setOnSeekBarChangeListener(listener);b.setOnSeekBarChangeListener(listener);
        update.run();
        TextView hint=Ui.text(this,"두 지점을 지정하고 반복하세요. 녹음 전체가 아니라 지정한 구간만 재생됩니다.",13,Ui.MUTED,false);
        body.addView(hint);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("A–B 구간 반복").setView(body)
                .setNegativeButton("취소",null).setPositiveButton("반복 시작",null).create();
        dialog.setOnShowListener(x->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(marks[1]-marks[0]<500){hint.setText("끝 지점 B는 시작 A보다 0.5초 이상 뒤여야 해요.");return;}
            audio.setRepeatAll(false);audio.playRange(marks[0],marks[1],true);dialog.dismiss();updateAudio();
        }));dialog.show();
    }
    private void chooseSpeed(){
        float[] rates={0.65f,0.8f,1.0f,1.15f,1.3f};
        String[] labels={"0.65× · 아주 천천히","0.8× · 천천히","1.0× · 원래 속도","1.15× · 조금 빠르게","1.3× · 빠르게"};
        new AlertDialog.Builder(this).setTitle("재생 속도").setItems(labels,(d,i)->{audio.setSpeed(rates[i]);updateAudio();}).setNegativeButton("닫기",null).show();
    }

    private void showEmpty(LinearLayout body) {
        body.addView(Ui.heading(this, "Day 001부터 시작하기", 29, Ui.INK));
        Ui.gap(body, 10);
        String empty = syncing ? "GitHub에서 학습 자료를 확인하는 중입니다."
                : connected ? "올라온 학습 자료가 없습니다." : "GitHub를 연결해 학습 자료를 불러오세요.";
        body.addView(Ui.text(this, empty, 16, Ui.MUTED, false));
        if (!connected && !syncing) {
            Ui.gap(body, 14);
            body.addView(Ui.button(this, "GitHub 연결", Ui.BLUE, Ui.WHITE, this::showConnection));
        }
    }

    private void showContinue(LinearLayout body, List<Lesson> items) {
        Lesson firstIncomplete = null;
        int done = 0;
        for (Lesson item : items) {
            if (completed(item)) done++;
            else if (firstIncomplete == null) firstIncomplete = item;
        }
        LinearLayout hero = Ui.column(this);
        GradientDrawable backdrop = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Ui.DEEP, 0xff2962d2});
        backdrop.setCornerRadius(dp(23));
        hero.setBackground(backdrop);
        Ui.pad(hero, 20, 17, 20, 17);
        hero.addView(Ui.text(this, "MY LEARNING   ·   " + items.size() + "개 중 " + done + "개 완료", 13, 0xffdce9ff, true));
        Ui.gap(hero, 9);
        ProgressBar progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(Math.max(1, items.size()));
        progressBar.setProgress(done);
        progressBar.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.WHITE));
        progressBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x557fa4ff));
        hero.addView(progressBar, new LinearLayout.LayoutParams(-1, dp(6)));
        Ui.gap(hero, 13);
        if (firstIncomplete == null) {
            hero.addView(Ui.heading(this, "공개된 Day를 모두 완료했어요", 29, Ui.WHITE));
            Ui.gap(hero, 15);
            hero.addView(Ui.button(this, "전체 Day 다시 보기", Ui.WHITE, Ui.BLUE, () -> chooseArchive(true)));
        } else {
            Lesson upcoming = firstIncomplete;
            TextView day = Ui.heading(this, upcoming.label(), 36, Ui.WHITE);
            day.setTextLocale(Locale.ENGLISH);
            hero.addView(day);
            Ui.gap(hero, 3);
            TextView topic = Ui.text(this, upcoming.title, 21, Ui.WHITE, true);
            topic.setTextLocale(Locale.ENGLISH);
            hero.addView(topic);
            Ui.gap(hero, 12);
            LinearLayout actions=Ui.row(this);
            actions.addView(Ui.button(this, started(upcoming) ? upcoming.label() + " 이어서 학습"
                    : upcoming.label() + " 시작하기", Ui.WHITE, Ui.BLUE, () -> openLesson(upcoming)),
                    new LinearLayout.LayoutParams(0,-2,1));
            Ui.gap(actions,6);
            actions.addView(Ui.button(this,"단어장",Ui.WASH,Ui.BLUE,()->openVocabulary(upcoming)));
            hero.addView(actions);
        }
        body.addView(hero);
        Ui.gap(body, 18);
        LinearLayout libraryCard = Ui.column(this);
        libraryCard.setBackground(Ui.rounded(this, Ui.WHITE, 20, Ui.OUTLINE));
        Ui.pad(libraryCard, 17, 17, 17, 17);
        libraryCard.addView(Ui.text(this, "LIBRARY · 전체 교재", 12, Ui.BLUE, true));
        Ui.gap(libraryCard, 4);
        libraryCard.addView(Ui.heading(this, items.get(0).label() + " – " + items.get(items.size()-1).label(), 23, Ui.INK));
        libraryCard.addView(Ui.text(this, "Day 번호 또는 영어·한국어 주제로 원하는 교재 찾기", 13, Ui.MUTED, false));
        Ui.gap(libraryCard, 10);
        libraryCard.addView(Ui.button(this, "전체 교재 검색", Ui.WASH, Ui.BLUE, () -> chooseArchive(true)));
        body.addView(libraryCard);

        List<Lesson> sequence = new ArrayList<>();
        int last = firstIncomplete == null ? items.size() : items.indexOf(firstIncomplete);
        for (int index = last + 1; index < items.size() && sequence.size() < 3; index++) {
            sequence.add(items.get(index));
        }
        if (sequence.isEmpty()) return;
        Ui.gap(body, 22);
        body.addView(Ui.text(this, "이어지는 Day", 18, Ui.INK, true));
        Ui.gap(body, 10);
        for (Lesson item : sequence) {
            body.addView(lessonCard(item));
            Ui.gap(body, 8);
        }
    }

    private View lessonCard(Lesson item) {
        LinearLayout card = Ui.column(this);
        Ui.pad(card, 12, 10, 12, 12);
        boolean done = completed(item);
        card.setBackground(Ui.touch(this, done ? DONE_BG : Ui.WHITE, 17, done ? DONE_EDGE : Ui.OUTLINE));
        card.setOnClickListener(clicked -> openLesson(item));
        Ui.Accessibility.button(card);

        LinearLayout top = Ui.row(this);
        TextView number = Ui.text(this, item.label(), 13, done ? Ui.GREEN : Ui.BLUE, true);
        number.setTextLocale(Locale.ENGLISH);
        number.setGravity(Gravity.CENTER);
        number.setBackground(Ui.rounded(this, done ? 0xffc6e4d2 : Ui.WASH, 10, 0));
        Ui.pad(number, 8, 3, 8, 3);
        number.setMinHeight(dp(32));
        top.addView(number);
        Ui.gap(top, 8);
        String meta = done ? "학습 완료" : started(item) ? "학습 중" : "미학습";
        if (repository.isSaved(item)) meta += " · 저장됨";
        TextView status = Ui.text(this, meta, 11, done ? Ui.GREEN : Ui.MUTED, true);
        status.setMaxLines(1);
        status.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        TextView completion = Ui.button(this, done ? "완료 취소" : "✓ 완료 표시",
                done ? 0xffe0eee5 : Ui.PAPER, done ? Ui.GREEN : Ui.MUTED, () -> {
                    setCompleted(item, !completed(item));
                    if (archive && card.getParent() instanceof LinearLayout) {
                        // Refresh only this row: retain the live search field, scroll and expanded limit.
                        LinearLayout parent = (LinearLayout) card.getParent();
                        int index = parent.indexOfChild(card);
                        ViewGroup.LayoutParams layout = card.getLayoutParams();
                        parent.removeView(card);
                        parent.addView(lessonCard(item), index, layout);
                    } else showHome();
                });
        completion.setTextSize(12);
        completion.setMinHeight(dp(40));
        Ui.pad(completion, 8, 0, 8, 0);
        completion.setContentDescription(item.label() + (done ? " 완료 표시 취소" : " 학습 완료 표시"));
        top.addView(completion, new LinearLayout.LayoutParams(-2, dp(40)));
        card.addView(top);
        Ui.gap(card, 5);
        LinearLayout bottom=Ui.row(this);
        LinearLayout names=Ui.column(this);
        TextView title = Ui.text(this, item.title, 16, Ui.INK, true);
        title.setTextLocale(Locale.ENGLISH);
        names.addView(title);
        if (!item.koreanTitle.isEmpty()) {
            Ui.gap(names, 3);
            TextView korean = Ui.text(this, item.koreanTitle, 13, Ui.MUTED, false);
            korean.setMaxLines(2);
            korean.setEllipsize(TextUtils.TruncateAt.END);
            names.addView(korean);
        }
        bottom.addView(names,new LinearLayout.LayoutParams(0,-2,1));
        Ui.gap(bottom,7);
        int known=vocabularyProgress.availableCount(item);
        TextView vocab=Ui.button(this,item.hasVocabulary()?"단어장\n"+known+"/20":"단어장",
                known==20?Ui.MINT:Ui.WASH,known==20?Ui.GREEN:Ui.BLUE,()->openVocabulary(item));
        vocab.setTextSize(12);Ui.pad(vocab,6,2,6,2);
        vocab.setContentDescription(item.label()+" 단어장 열기");
        bottom.addView(vocab,new LinearLayout.LayoutParams(dp(64),dp(48)));
        card.addView(bottom);
        return card;
    }

    private void showArchive(LinearLayout body, List<Lesson> items, boolean columns) {
        TextView heading = Ui.heading(this, "전체 교재", 28, Ui.INK);
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        body.addView(heading);
        Ui.gap(body, 8);
        EditText search = new EditText(this);
        homeSearch=search;
        search.setSingleLine(true);
        search.setHint("Day 번호 또는 영어·한국어 주제");
        search.setTextSize(15);
        search.setTextColor(Ui.INK);
        search.setHintTextColor(Ui.MUTED);
        search.setBackground(Ui.rounded(this, Ui.WHITE, 14, Ui.OUTLINE));
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        Ui.pad(search, 13, 10, 13, 10);
        search.setText(archiveQuery);
        search.setSelection(search.length());
        LinearLayout searchRow = Ui.row(this);
        searchRow.addView(search, new LinearLayout.LayoutParams(0, -2, 1));
        Ui.gap(searchRow, 6);
        searchRow.addView(Ui.button(this, "지우기", Ui.PAPER, Ui.MUTED, () -> search.setText("")));
        body.addView(searchRow);
        Ui.gap(body, 8);
        TextView count = Ui.text(this, "", 13, Ui.MUTED, false);
        body.addView(count);
        Ui.gap(body, 10);
        LinearLayout rows = Ui.column(this);
        body.addView(rows);

        List<Lesson> ordered = new ArrayList<>(items);
        ordered.sort(java.util.Comparator.comparingInt(item -> item.number));
        Runnable render = () -> renderDayRows(rows, count, ordered, columns);
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                archiveQuery = s.toString();
                archiveLimit = 40;
                render.run();
            }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });
        search.setOnEditorActionListener((v, action, event) -> {
            if (action == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                getSystemService(InputMethodManager.class).hideSoftInputFromWindow(search.getWindowToken(), 0);
                search.clearFocus();
                return true;
            }
            return false;
        });
        body.setFocusableInTouchMode(true);
        body.requestFocus();
        render.run();
    }

    private void renderDayRows(LinearLayout rows, TextView count, List<Lesson> items, boolean columns) {
        rows.removeAllViews();
        List<Lesson> matches = new ArrayList<>();
        for (Lesson item : items) if (item.matchesQuery(archiveQuery)) matches.add(item);
        int shown = Math.min(archiveLimit, matches.size());
        count.setText(shown < matches.size() ? getString(R.string.archive_count_visible,matches.size(),shown)
                : getString(R.string.archive_count,matches.size()));
        if (matches.isEmpty()) {
            rows.addView(Ui.text(this, "검색 결과가 없습니다. Day 번호나 다른 주제를 입력해 보세요.", 15, Ui.MUTED, false));
            return;
        }
        for (int index = 0; index < shown;) {
            if (columns) {
                LinearLayout pair = Ui.row(this);
                pair.setGravity(Gravity.TOP);
                pair.addView(lessonCard(matches.get(index++)), new LinearLayout.LayoutParams(0, -2, 1));
                Ui.gap(pair, 12);
                View right = index < shown ? lessonCard(matches.get(index++)) : new View(this);
                pair.addView(right, new LinearLayout.LayoutParams(0, -2, 1));
                rows.addView(pair);
            } else {
                rows.addView(lessonCard(matches.get(index++)));
            }
            Ui.gap(rows, 9);
        }
        if (shown < matches.size()) {
            rows.addView(Ui.button(this, "교재 더 보기 (" + (matches.size() - shown) + "개 남음)", Ui.WASH, Ui.BLUE, () -> {
                archiveLimit += 40;
                renderDayRows(rows, count, items, columns);
            }));
        }
    }

    private void showSyncStatus(LinearLayout body) {
        String status = syncProblem;
        if (syncing && manualSync) status = "GitHub 자료 확인 중…";
        if (status == null && lastManualSync) status = "학습 자료를 확인했습니다.";
        if (status == null) return;
        Ui.gap(body, 7);
        TextView label = Ui.text(this, status, 13, Ui.MUTED, false);
        label.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(label);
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

    private void openLesson(Lesson item) {
        openLesson(item, null, 0);
    }

    private void openLesson(Lesson item, String restoredPart, int restoredScroll) {
        if (homeView != null) homeScroll = homeView.getScrollY();
        lesson = item;
        content = null;
        step = 0;
        lessonLoading = false;
        textRequested = false;
        pdfRequested = false;
        pdfMode = openFavorite == null && progress.getBoolean("mode/originalPdf", false);
        pdfFocus = pdfMode && progress.getBoolean("mode/pdfFocus", false);
        if (pdfMode && !pdfFocus) prepareCompactPdfEntry();
        focusClean = false;
        focusToolsVisible = progress.getBoolean("mode/focusTools", true);
        focusAudioExpanded = progress.getBoolean("mode/focusAudioExpanded", false);
        pdfPage = Math.max(0, progress.getInt("page/" + item.id, 0));
        pdfRequestedPage = pdfPage;
        pdfTotal = 0;
        pdfLoading = false;
        pdfUndoable = false;
        pdfError = null;
        pdfTool = OriginalPdfView.Tool.PEN;
        scriptLoading = false;
        saved = repository.isSaved(item);
        lessonError = null;
        String destination = restoredPart != null ? restoredPart :
                progress.getString("section/" + item.dayKey(), null);
        pendingPart = destination;
        pendingScroll = restoredPart != null ? restoredScroll : progress.getInt("scroll/" + item.dayKey(), 0);
        int generation = ++sheetGeneration;
        worksheet = new WorksheetView(this, item, progress, () -> toast("필기를 저장하지 못했습니다."));
        worksheet.setActions(new WorksheetView.Actions() {
            @Override public void play(StudyContent.Part part, int index, boolean repeat) {
                playSentence(part,index,repeat);
            }
            @Override public boolean saved(StudyContent.Part part, StudyContent.Block block) {
                return favorites.contains(item,block);
            }
            @Override public boolean toggleSaved(StudyContent.Part part, StudyContent.Block block) {
                boolean added=favorites.toggle(item,part,block);
                toast(added ? "문장 모음에 저장했어요." : "문장 모음에서 제거했어요.");
                return added;
            }
            @Override public StudyContent.Block answerFor(String number) {
                return content==null ? null : content.answerFor(number);
            }
        });
        originalPdf = new OriginalPdfView(this, item, new OriginalPdfView.Listener() {
            @Override public void pageChanged(int index, int count, boolean loading) {
                if (sheetGeneration != generation) return;
                pdfLoading = loading;
                if (loading) pdfRequestedPage = index;
                if (!loading && count > 0) {
                    pdfPage = index;
                    pdfTotal = count;
                    progress.edit().putInt("page/" + item.id, index).apply();
                }
                updateWorksheet();
            }

            @Override public void inkChanged(boolean canUndo) {
                if (sheetGeneration != generation) return;
                pdfUndoable = canUndo;
                updateWorksheet();
            }

            @Override public void failed(String message) {
                if (sheetGeneration != generation) return;
                pdfLoading = false;
                pdfError = message;
                updateWorksheet();
            }

            @Override public void inkFailed(String message) {
                if (sheetGeneration == generation) toast(message);
            }
        });
        showWorksheet();
        requestActiveMode();
    }

    private void requestActiveMode() {
        if (pdfMode) {
            if (!pdfRequested) fetchOriginalPdf(lesson, sheetGeneration);
        } else if (!textRequested) {
            fetchWorksheet(lesson, sheetGeneration);
        }
    }

    private void switchMode(boolean original) {
        if (pdfMode == original) return;
        saveReadingPosition();
        if (getCurrentFocus() instanceof EditText) {
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(
                    getCurrentFocus().getWindowToken(), 0);
            getCurrentFocus().clearFocus();
        }
        pdfMode = original;
        if (!original) pdfFocus = false;
        else {
            prepareCompactPdfEntry();
            if (originalPdf != null) originalPdf.fitWholePage();
        }
        progress.edit().putBoolean("mode/originalPdf", original)
                .putBoolean("mode/pdfFocus", pdfFocus).apply();
        showWorksheet();
        if (!original && content != null) {
            int restore = progress.getInt("scroll/" + lesson.dayKey(), 0);
            WorksheetView current = worksheet;
            current.post(() -> { if (worksheet == current && !pdfMode) current.scrollTo(0, restore); });
        }
        requestActiveMode();
    }

    /** Opening the original always starts with the largest ordinary page, not yesterday's open controls. */
    private void prepareCompactPdfEntry() {
        pdfPlayerExpanded = false;
        progress.edit().putBoolean("player/pdfExpanded", false)
                .putBoolean("mode/normalPdfTools", false).apply();
    }

    private void fetchOriginalPdf(Lesson item, int generation) {
        pdfRequested = true;
        pdfLoading = true;
        pdfError = null;
        updateWorksheet();
        run(GitHubRepository.FILES, () -> repository.open(item, Lesson.Kind.PDF), file -> {
            if (sheetGeneration == generation && originalPdf != null) originalPdf.open(file, pdfRequestedPage);
        }, error -> {
            if (sheetGeneration != generation) return;
            pdfLoading = false;
            pdfError = message(error, "원본 PDF를 불러올 수 없습니다.");
            updateWorksheet();
        });
    }

    private void fetchWorksheet(Lesson item, int generation) {
        textRequested = true;
        lessonLoading = true;
        lessonError = null;
        updateWorksheet();
        run(GitHubRepository.FILES, () -> {
            File file = repository.open(item, Lesson.Kind.PDF);
            try {
                File script = null;
                if (item.asset(Lesson.Kind.SCRIPT) != null) {
                    try { script=repository.open(item, Lesson.Kind.SCRIPT); }
                    catch(Exception unavailable) { /* PDF-only offline fallback */ }
                }
                return StudyDocument.read(this, file, item, script);
            } catch (Exception error) {
                if (error.getMessage() != null && error.getMessage().startsWith("학습지에서")) throw error;
                throw new java.io.IOException("학습지 내용을 읽지 못했습니다. 자료를 다시 확인해 주세요.", error);
            }
        }, loaded -> {
            if (sheetGeneration != generation) return;
            content = loaded;
            lessonLoading = false;
            String destination = pendingPart;
            if (destination == null) {
                int oldPage = progress.getInt("page/" + item.id, 0);
                if (oldPage >= 0 && oldPage < loaded.sourcePages.size()) {
                    destination = loaded.sourcePages.get(oldPage).name();
                }
            }
            int initial = 0;
            for (int index = 0; index < loaded.sections.size(); index++) {
                if (loaded.sections.get(index).part.name().equals(destination)) {
                    initial = index;
                    break;
                }
            }
            renderStep(initial, pendingScroll);
            if (track != null && currentAudioFile != null) prepareTiming(track, currentAudioFile);
            if (openFavorite != null && openFavorite.lessonId.equals(item.id)) {
                FavoriteStore.Entry entry=openFavorite; openFavorite=null;
                worksheet.reveal(entry.number);
                StudyContent.Section section=content.sections.get(step);
                int cueIndex=0;
                for(StudyContent.Block b:section.blocks) {
                    if(b.number.isEmpty()) continue;
                    if(b.number.equals(entry.number)){
                        if(section.part==StudyContent.Part.LISTEN || section.part==StudyContent.Part.SHADOW)
                            worksheet.highlight(section.part,cueIndex,false,true);
                        break;
                    }
                    cueIndex++;
                }
            }
        }, error -> {
            if (sheetGeneration != generation) return;
            lessonLoading = false;
            lessonError = message(error, "학습지를 불러올 수 없습니다.");
            updateWorksheet();
        });
    }

    private void renderStep(int index, int scroll) {
        if (content == null || index < 0 || index >= content.sections.size()) return;
        if (index != step && getCurrentFocus() instanceof EditText) {
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(worksheet.getWindowToken(), 0);
            getCurrentFocus().clearFocus();
        }
        step = index;
        StudyContent.Section section = content.sections.get(index);
        progress.edit().putString("section/" + lesson.dayKey(), section.part.name())
                .putInt("scroll/" + lesson.dayKey(), scroll).apply();
        worksheet.show(section, index, content.sections.size(), scroll);
        updateWorksheet();
        updatePosition();
    }

    private void saveReadingPosition() {
        if (lesson != null && pdfMode && originalPdf != null) { originalPdf.flushInk(); }
        if (lesson != null && !pdfMode && content != null && worksheet != null) {
            progress.edit().putInt("scroll/" + lesson.dayKey(), worksheet.getScrollY()).apply();
        }
    }

    private void resetWorksheet() {
        saveReadingPosition();
        sheetGeneration++;
        audioGeneration++;
        track = null;
        audioError = null;
        cues.clear(); cueLoading.clear(); cueFailed.clear();
        currentAudioFile=null; pendingCue=-1; pendingTrackPlay=false; alignStatus=false;openFavorite=null;
        audio.release();
        if (originalPdf != null) originalPdf.close();
        originalPdf = null;
        worksheet = null;
        lesson = null;
        content = null;
        pdfFocus = false;
        focusHeader = focusToolbar = focusPanel = focusRestore = pdfFit = null;
        focusClean = false;
        focusToolsToggle = focusAudioToggle = null;
        pages = null;
        dayHeader=null;
        dialogue = null;
        homeView = null;
    }

    private void leaveWorksheet() {
        resetWorksheet();
        showHome();
    }

    private void finishDay() {
        if (!completed(lesson)) setCompleted(lesson, true);
        Lesson nextLesson = followingLesson();
        if (nextLesson == null) {
            archive = false;
            leaveWorksheet();
        } else {
            resetWorksheet();
            openLesson(nextLesson);
        }
    }

    private Lesson followingLesson() {
        for (Lesson item : catalog.lessons) if (item.number > lesson.number) return item;
        return null;
    }

    private void togglePdfFocus() {
        if (lesson == null || !pdfMode || originalPdf == null) return;
        originalPdf.flushInk();
        pdfFocus = !pdfFocus;
        focusClean = false;
        progress.edit().putBoolean("mode/pdfFocus", pdfFocus).apply();
        showWorksheet();
    }

    private void showWorksheet() {
        if (pdfMode && pdfFocus) { showFocusWorksheet(); return; }
        if (pdfMode) { showCompactPdfWorksheet(); return; }
        normalPdfToolbar = null; normalPdfToolsToggle = null;
        if (originalPdf != null) originalPdf.setFocusMode(false);
        focusHeader = focusToolbar = focusPanel = focusRestore = pdfFit = null;
        focusToolsToggle = focusAudioToggle = null;
        LinearLayout root = root(Ui.PAPER);
        boolean wide = getResources().getConfiguration().screenWidthDp >= 760;
        LinearLayout top = Ui.row(this);
        top.setBackgroundColor(Ui.WHITE);
        Ui.pad(top, 2, 2, 6, 2);
        top.addView(Ui.icon(this, "back", "Day 목록으로 돌아가기", Ui.WHITE, Ui.INK, this::leaveWorksheet));
        LinearLayout title = Ui.column(this);
        TextView day = Ui.text(this, lesson.label(), 13, completed(lesson)?Ui.GREEN:Ui.BLUE, true);
        dayHeader=day;
        day.setOnClickListener(v -> toggleComplete());
        Ui.Accessibility.button(day);
        day.setSingleLine(true);
        day.setEllipsize(TextUtils.TruncateAt.END);
        day.setContentDescription(lesson.label() + (completed(lesson) ? " 완료 표시 취소" : " 학습 완료 표시"));
        title.addView(day);
        TextView topic = Ui.text(this, lesson.title, 14, Ui.INK, true);
        topic.setTextLocale(Locale.ENGLISH);
        topic.setSingleLine(true);
        topic.setEllipsize(TextUtils.TruncateAt.END);
        topic.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle(lesson.label())
                .setMessage(lesson.title + (lesson.koreanTitle.isEmpty() ? "" : "\n"+lesson.koreanTitle))
                .setPositiveButton("닫기",null).show());
        title.addView(topic);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView vocab = Ui.button(this,"단어장",Ui.WHITE,Ui.BLUE,()->openVocabulary(lesson));
        vocab.setTextSize(12); Ui.pad(vocab,5,0,5,0);
        top.addView(vocab,new LinearLayout.LayoutParams(-2,dp(42)));
        Ui.gap(top,3);
        TextView pdfSwitch = Ui.button(this, "원본 PDF", Ui.WASH, Ui.BLUE, () -> switchMode(true));
        pdfSwitch.setSingleLine(true);
        pdfSwitch.setTextSize(12);
        Ui.pad(pdfSwitch,8,0,8,0);
        top.addView(pdfSwitch, new LinearLayout.LayoutParams(-2,dp(42)));
        Ui.gap(top,4);
        if (!wide) {
            TextView materials = Ui.button(this, "자료", Ui.WHITE, Ui.BLUE, this::showStudyActions);
            Ui.pad(materials,8,0,8,0);
            top.addView(materials, new LinearLayout.LayoutParams(dp(44),dp(42)));
        }
        root.addView(top);

        LinearLayout area = Ui.row(this);
        area.setGravity(Gravity.TOP);
        root.addView(area, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout sheet = Ui.column(this);
        area.addView(sheet, new LinearLayout.LayoutParams(0, -1, 1));
        if (pdfMode) sheet.addView(pdfTools(false));
        else pdfPen = pdfFinger = pdfEraser = pdfUndo = null;
        FrameLayout viewport = new FrameLayout(this);
        sheet.addView(viewport, new LinearLayout.LayoutParams(-1, 0, 1));
        View active = pdfMode ? originalPdf : worksheet;
        if (active.getParent() instanceof ViewGroup) ((ViewGroup) active.getParent()).removeView(active);
        viewport.addView(active, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout status = new FrameLayout(this);
        FrameLayout.LayoutParams statusLayout = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        statusLayout.setMargins(dp(20), 0, dp(20), 0);
        viewport.addView(status, statusLayout);
        sheetStatus = status;

        LinearLayout nav = Ui.row(this);
        nav.setGravity(Gravity.CENTER);
        nav.setBackgroundColor(Ui.WHITE);
        Ui.pad(nav, 7, 2, 7, 2);
        previous = Ui.icon(this, "left", pdfMode ? "이전 페이지" : "이전 학습 단계", Ui.WHITE, Ui.BLUE,
                () -> { if (pdfMode) originalPdf.go(-1); else renderStep(step - 1, 0); });
        pages = Ui.button(this, "", Ui.WHITE, Ui.BLUE, this::chooseLocation);
        next = Ui.button(this, pdfMode ? "다음 쪽" : "다음 단계", Ui.WASH, Ui.BLUE, this::nextLocation);
        nav.addView(previous);
        nav.addView(pages, new LinearLayout.LayoutParams(0, -2, 1));
        nav.addView(next);
        sheet.addView(nav);

        LinearLayout panel = Ui.column(this);
        panel.setBackgroundColor(Ui.PAPER);
        Ui.pad(panel, wide ? 12 : 5, wide ? 12 : 0, wide ? 12 : 5, wide ? 8 : 0);
        if (wide) {
            ScrollView sidebar = new ScrollView(this);
            sidebar.setFillViewport(true);
            sidebar.addView(panel, new ScrollView.LayoutParams(-1, -2));
            area.addView(sidebar, new LinearLayout.LayoutParams(dp(250), -1));
            panel.addView(Ui.heading(this, "듣기 연습", 22, Ui.INK));
            Ui.gap(panel, 10);
        } else {
            root.addView(panel);
        }
        addAudioControls(panel, wide, false);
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
            if (!pdfMode && legacyInk().length != 0) {
                Ui.gap(panel, 8);
                panel.addView(Ui.button(this, "이전 교재 필기", Ui.WHITE, Ui.INK, this::showLegacyInk));
            }
        }
        updateWorksheet();
        updateAudio();
        updateActions();
    }

    /** Ordinary PDF reader: real system bars stay visible, all controls outside the page.
     * Merge the old title, mode selector and bottom page navigator into one 48dp row. */
    private void showCompactPdfWorksheet() {
        originalPdf.setFocusMode(false);
        focusHeader = focusToolbar = focusPanel = focusRestore = pdfFit = null;
        focusToolsToggle = focusAudioToggle = null;
        dayHeader = null;
        LinearLayout root = root(Ui.CANVAS);
        android.content.res.Configuration config = getResources().getConfiguration();
        final boolean wide = config.screenWidthDp >= 760 && config.screenWidthDp >= config.screenHeightDp;
        LinearLayout top = Ui.row(this);
        top.setBackgroundColor(Ui.WHITE);
        Ui.pad(top, 0, 0, 0, 0);
        top.addView(Ui.icon(this, "back", "Day 목록으로 돌아가기", Ui.WHITE, Ui.INK, this::leaveWorksheet));
        if (wide) {
            TextView title = Ui.button(this, lesson.label(), Ui.WHITE, Ui.INK, this::toggleComplete);
            title.setSingleLine(true);
            title.setContentDescription("학습 완료 표시 또는 취소");
            dayHeader = title;
            top.addView(title, new LinearLayout.LayoutParams(0, dp(48), 1));
        }
        previous = Ui.icon(this, "left", "이전 페이지", Ui.WHITE, Ui.BLUE, () -> originalPdf.go(-1));
        top.addView(previous, new LinearLayout.LayoutParams(dp(44), dp(48)));
        pages = Ui.button(this, "", Ui.WHITE, Ui.BLUE, this::chooseLocation);
        Ui.pad(pages, 2, 0, 2, 0);
        pages.setSingleLine(wide);
        pages.setMaxLines(wide ? 1 : 2);
        pages.setTextSize(wide ? 14 : 12);
        pages.setAutoSizeTextTypeUniformWithConfiguration(10, wide ? 14 : 12, 1,
                android.util.TypedValue.COMPLEX_UNIT_SP);
        top.addView(pages, new LinearLayout.LayoutParams(0, dp(48), wide ? 0.6f : 1));
        next = Ui.button(this, "›", Ui.WASH, Ui.BLUE, this::nextLocation);
        Ui.pad(next, 2, 0, 2, 0);
        next.setSingleLine(true);
        next.setTextSize(21);
        top.addView(next, new LinearLayout.LayoutParams(dp(44), dp(48)));
        TextView stepMode = Ui.button(this,"단계",Ui.WHITE,Ui.BLUE,()->switchMode(false));
        stepMode.setContentDescription("단계별 학습으로 전환");
        stepMode.setTooltipText("단계별 학습");
        stepMode.setTextSize(12); Ui.pad(stepMode,2,0,2,0);
        top.addView(stepMode,new LinearLayout.LayoutParams(dp(44),dp(48)));
        normalPdfToolsToggle = Ui.button(this, "필기", Ui.WHITE, Ui.BLUE, this::toggleNormalPdfTools);
        normalPdfToolsToggle.setTextSize(12);
        Ui.pad(normalPdfToolsToggle, 2, 0, 2, 0);
        top.addView(normalPdfToolsToggle, new LinearLayout.LayoutParams(dp(44), dp(48)));
        TextView menu = Ui.button(this, "···", Ui.WHITE, Ui.INK, this::showPdfReaderMenu);
        menu.setTextSize(22);
        Ui.pad(menu, 0, 0, 0, 0);
        menu.setContentDescription("PDF 보기 설정 및 학습 자료");
        menu.setTooltipText("PDF 메뉴");
        top.addView(menu, new LinearLayout.LayoutParams(dp(44), dp(48)));
        root.addView(top, new LinearLayout.LayoutParams(-1, dp(48)));

        LinearLayout area = Ui.row(this);
        area.setGravity(Gravity.TOP);
        root.addView(area, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout sheet = Ui.column(this);
        area.addView(sheet, new LinearLayout.LayoutParams(0, -1, 1));
        normalPdfToolbar = pdfTools(false);
        sheet.addView(normalPdfToolbar);
        // Pen is active without a visible toolbar. Open controls only when choosing a tool.
        boolean toolsVisible = progress.getBoolean("mode/normalPdfTools", false);
        if (!toolsVisible && pdfTool == OriginalPdfView.Tool.ERASER) {
            pdfTool = OriginalPdfView.Tool.PEN; originalPdf.setTool(pdfTool);
        }
        show(normalPdfToolbar, toolsVisible);
        paintNormalPdfTools();

        FrameLayout viewport = new FrameLayout(this);
        sheet.addView(viewport, new LinearLayout.LayoutParams(-1, 0, 1));
        if (originalPdf.getParent() instanceof ViewGroup)
            ((ViewGroup) originalPdf.getParent()).removeView(originalPdf);
        viewport.addView(originalPdf, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout status = new FrameLayout(this);
        FrameLayout.LayoutParams statusLayout = new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER);
        statusLayout.setMargins(dp(20),0,dp(20),0);
        viewport.addView(status,statusLayout);
        sheetStatus=status;

        LinearLayout panel=Ui.column(this);
        panel.setBackgroundColor(Ui.WHITE);
        Ui.pad(panel, wide ? 10 : 4, wide ? 8 : 0, wide ? 10 : 4, wide ? 8 : 0);
        if (wide) {
            ScrollView sidebar = new ScrollView(this);
            sidebar.addView(panel,new ScrollView.LayoutParams(-1,-2));
            area.addView(sidebar,new LinearLayout.LayoutParams(dp(230),-1));
        } else root.addView(panel);
        addAudioControls(panel,wide,false);
        scriptButton=saveButton=completeButton=null;
        updateWorksheet(); updateAudio(); updateActions();
    }

    private void toggleNormalPdfTools() {
        if (normalPdfToolbar == null || originalPdf == null) return;
        boolean visible = normalPdfToolbar.getVisibility() != View.VISIBLE;
        if (!visible) {
            originalPdf.flushInk();
            if (pdfTool == OriginalPdfView.Tool.ERASER) setPdfTool(OriginalPdfView.Tool.PEN);
        }
        show(normalPdfToolbar, visible);
        progress.edit().putBoolean("mode/normalPdfTools", visible).apply();
        paintNormalPdfTools();
    }

    private void paintNormalPdfTools() {
        if (normalPdfToolsToggle == null || normalPdfToolbar == null) return;
        boolean visible=normalPdfToolbar.getVisibility()==View.VISIBLE;
        normalPdfToolsToggle.setSelected(visible);
        normalPdfToolsToggle.setBackground(Ui.touch(this,visible?Ui.BLUE:Ui.WHITE,12,0));
        normalPdfToolsToggle.setTextColor(visible?Ui.WHITE:Ui.BLUE);
        normalPdfToolsToggle.setContentDescription(visible?"필기 도구 숨기기":"필기 도구 표시");
    }

    private void showPdfReaderMenu() {
        if (lesson == null || originalPdf == null) return;
        String[] choices = {"단계별 학습", "한 쪽에 맞추기", "너비에 맞추기", "전체화면",
                completed(lesson) ? "학습 완료 취소" : "학습 완료 표시", "단어장", "학습 자료"};
        new AlertDialog.Builder(this).setTitle(lesson.label()+"  ·  "+lesson.title)
                .setItems(choices,(dialog,index)->{
                    if(index==0) switchMode(false);
                    else if(index==1) {originalPdf.fitWholePage();updateWorksheet();}
                    else if(index==2) {
                        if(originalPdf.isFitPage()) originalPdf.toggleFitPage();
                        updateWorksheet();
                    }
                    else if(index==3) togglePdfFocus();
                    else if(index==4) toggleComplete();
                    else if(index==5) openVocabulary(lesson);
                    else showStudyActions();
                }).setNegativeButton("닫기",null).show();
    }

    private void showFocusWorksheet() {
        normalPdfToolbar = null; normalPdfToolsToggle = null;
        originalPdf.setFocusMode(true);
        LinearLayout root = root(Ui.CANVAS);
        LinearLayout top = Ui.row(this);
        top.setBackgroundColor(Ui.WHITE);
        Ui.pad(top, 2, 0, 4, 0);
        top.addView(Ui.icon(this, "collapse", "전체화면 종료", Ui.WHITE, Ui.BLUE, this::togglePdfFocus));
        TextView day = Ui.text(this, lesson.label(), 12, Ui.INK, true);
        day.setSingleLine(true);
        day.setTextLocale(Locale.ENGLISH);
        if (getResources().getConfiguration().screenWidthDp >= 440) top.addView(day);
        previous = Ui.icon(this, "left", "이전 페이지", Ui.WHITE, Ui.BLUE, () -> originalPdf.go(-1));
        pages = Ui.button(this, "", Ui.WHITE, Ui.BLUE, this::chooseLocation);
        Ui.pad(pages, 3, 0, 3, 0);
        next = Ui.button(this, "다음 쪽", Ui.WASH, Ui.BLUE, this::nextLocation);
        Ui.pad(next, 8, 0, 8, 0);
        top.addView(previous);
        top.addView(pages, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(next);
        top.addView(Ui.icon(this, "expand", "PDF만 보기, 도구 숨기기", Ui.WHITE, Ui.BLUE, this::toggleFocusClean));
        root.addView(top);
        focusHeader = top;

        FrameLayout viewport = new FrameLayout(this);
        root.addView(viewport, new LinearLayout.LayoutParams(-1, 0, 1));
        if (originalPdf.getParent() instanceof ViewGroup) {
            ((ViewGroup) originalPdf.getParent()).removeView(originalPdf);
        }
        viewport.addView(originalPdf, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout status = new FrameLayout(this);
        FrameLayout.LayoutParams statusLayout = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        statusLayout.setMargins(dp(20), 0, dp(20), 0);
        viewport.addView(status, statusLayout);
        sheetStatus = status;
        focusRestore = Ui.icon(this, "collapse", "PDF 보기 도구 다시 표시",
                Ui.BLUE, Ui.WHITE, this::toggleFocusClean);
        focusRestore.setElevation(dp(5));
        FrameLayout.LayoutParams restorePosition = new FrameLayout.LayoutParams(
                dp(48), dp(48), Gravity.BOTTOM | Gravity.END);
        restorePosition.setMargins(dp(8), dp(8), dp(8), dp(8));
        viewport.addView(focusRestore, restorePosition);

        focusToolbar = pdfTools(true);
        root.addView(focusToolbar);
        show(focusToolbar, focusToolsVisible);
        LinearLayout panel = Ui.column(this);
        panel.setBackgroundColor(Ui.WHITE);
        Ui.pad(panel, 5, 2, 5, 3);
        root.addView(panel);
        focusPanel = panel;
        addAudioControls(panel, false, true);
        applyFocusChrome();
        // Focus mode only changes the layout. The current lesson, PDF, and MediaPlayer remain alive.
        scriptButton = null;
        saveButton = null;
        completeButton = null;
        updateWorksheet();
        updateAudio();
    }

    private void toggleFocusClean() {
        if (!pdfFocus) return;
        originalPdf.flushInk();
        focusClean = !focusClean;
        if (focusClean && pdfTool == OriginalPdfView.Tool.ERASER) setPdfTool(OriginalPdfView.Tool.PEN);
        applyFocusChrome();
    }

    private void applyFocusChrome() {
        if (focusHeader == null || focusPanel == null || focusRestore == null) return;
        show(focusHeader, !focusClean);
        show(focusToolbar, !focusClean && focusToolsVisible);
        show(focusPanel, !focusClean);
        show(focusRestore, focusClean);
    }

    private void toggleFocusTools() {
        focusToolsVisible = !focusToolsVisible;
        if (!focusToolsVisible && originalPdf != null) originalPdf.flushInk();
        progress.edit().putBoolean("mode/focusTools", focusToolsVisible).apply();
        applyFocusChrome();
        paintFocusButtons();
    }

    private void toggleFocusAudio() {
        focusAudioExpanded = !focusAudioExpanded;
        progress.edit().putBoolean("mode/focusAudioExpanded", focusAudioExpanded).apply();
        paintFocusButtons();
        updateAudio();
    }

    private void paintFocusButtons() {
        if (focusToolsToggle != null) {
            focusToolsToggle.setSelected(focusToolsVisible);
            focusToolsToggle.setBackground(Ui.touch(this,
                    focusToolsVisible ? Ui.BLUE : Ui.WASH, 12, 0));
            focusToolsToggle.setTextColor(focusToolsVisible ? Ui.WHITE : Ui.BLUE);
            focusToolsToggle.setContentDescription(focusToolsVisible ? "필기 도구 숨기기" : "필기 도구 표시");
        }
        if (focusAudioToggle != null) {
            focusAudioToggle.setSelected(focusAudioExpanded);
            focusAudioToggle.setBackground(Ui.touch(this,
                    focusAudioExpanded ? Ui.BLUE : Ui.WASH, 12, 0));
            focusAudioToggle.setTextColor(focusAudioExpanded ? Ui.WHITE : Ui.BLUE);
            focusAudioToggle.setContentDescription(focusAudioExpanded ? "재생 위치 막대 숨기기" : "재생 위치 막대 표시");
        }
    }

    private void addAudioControls(LinearLayout panel, boolean wide, boolean focus) {
        LinearLayout tracks = wide ? Ui.column(this) : Ui.row(this);
        dialogue = Ui.button(this, "▷ 자연 대화", Ui.WASH, Ui.BLUE, () -> play(Lesson.Kind.DIALOGUE));
        shadow = Ui.button(this, "▷ 느린 쉐도잉", Ui.WASH, Ui.BLUE, () -> play(Lesson.Kind.SHADOW));
        final int trackHeight=44;
        compactPlayerButton(dialogue,focus?11:13);
        compactPlayerButton(shadow,focus?11:13);
        if (wide) {
            tracks.addView(dialogue,new LinearLayout.LayoutParams(-1,dp(trackHeight)));
            Ui.gap(tracks,4);
            tracks.addView(shadow,new LinearLayout.LayoutParams(-1,dp(trackHeight)));
        } else {
            tracks.addView(dialogue,new LinearLayout.LayoutParams(0,dp(trackHeight),1));
            Ui.gap(tracks,4);
            tracks.addView(shadow,new LinearLayout.LayoutParams(0,dp(trackHeight),1));
        }
        if (!focus && !wide) {
            playerToggle=Ui.button(this,"재생바",Ui.WHITE,Ui.BLUE,()->{
                if(pdfMode){
                    pdfPlayerExpanded=!pdfPlayerExpanded;
                    progress.edit().putBoolean("player/pdfExpanded",pdfPlayerExpanded).apply();
                } else {
                    playerExpanded=!playerExpanded;
                    progress.edit().putBoolean("player/expanded",playerExpanded).apply();
                }
                updateAudio();
            });
            compactPlayerButton(playerToggle,12);
            Ui.gap(tracks,4);
            tracks.addView(playerToggle,new LinearLayout.LayoutParams(dp(58),dp(trackHeight)));
        } else playerToggle=null;
        if (focus) {
            focusToolsToggle=Ui.button(this,"필기",Ui.WASH,Ui.BLUE,this::toggleFocusTools);
            compactPlayerButton(focusToolsToggle,12);
            tracks.addView(focusToolsToggle,0,new LinearLayout.LayoutParams(dp(44),dp(trackHeight)));
            focusAudioToggle=Ui.button(this,"재생바",Ui.WASH,Ui.BLUE,this::toggleFocusAudio);
            compactPlayerButton(focusAudioToggle,12);
            tracks.addView(focusAudioToggle,new LinearLayout.LayoutParams(dp(54),dp(trackHeight)));
            paintFocusButtons();
        }
        panel.addView(tracks);

        seeking=false;
        transport=Ui.column(this);
        LinearLayout timeline=Ui.row(this);
        seek=new SeekBar(this);
        seek.setContentDescription("음원 재생 위치");
        seek.setMax(1000);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar,int position,boolean fromUser) {
                if(fromUser&&audio.ready())setPlayerText(time,getString(R.string.audio_time,
                        clock(Math.round(audio.duration()*position/1000f)),clock(audio.duration())));
            }
            @Override public void onStartTrackingTouch(SeekBar bar){seeking=true;}
            @Override public void onStopTrackingTouch(SeekBar bar){
                if(audio.ready()){
                    int target=Math.round(audio.duration()*bar.getProgress()/1000f);
                    if(audio.rangeStart()>=0&&(target<audio.rangeStart()||target>=audio.rangeEnd()))audio.clearRange();
                    audio.seek(target);
                }
                seeking=false;
            }
        });
        timeline.addView(seek,new LinearLayout.LayoutParams(0,dp(38),1));
        LinearLayout metrics=Ui.column(this);
        metrics.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);
        time=Ui.text(this,"0:00 / 0:00",11,Ui.INK,true);
        time.setSingleLine(true);
        time.setGravity(Gravity.END);
        metrics.addView(time,new LinearLayout.LayoutParams(-1,dp(17)));
        // Loading/errors and current range share one permanent line. There is
        // no status row appearing/disappearing, hence no viewport remeasure
        // induced by a new track becoming prepared or by cue analysis.
        FrameLayout detail=new FrameLayout(this);
        audioStatus=Ui.text(this,"",10,Ui.MUTED,false);
        rangeLabel=Ui.text(this,"",10,Ui.MUTED,false);
        for(TextView label:new TextView[]{audioStatus,rangeLabel}){
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setGravity(Gravity.END);
            detail.addView(label,new FrameLayout.LayoutParams(-1,-1));
        }
        audioStatus.setVisibility(View.INVISIBLE);
        metrics.addView(detail,new LinearLayout.LayoutParams(-1,dp(15)));
        timeline.addView(metrics,new LinearLayout.LayoutParams(dp(108),dp(38)));
        transport.addView(timeline,new LinearLayout.LayoutParams(-1,dp(38)));

        LinearLayout controls=Ui.row(this);
        backSentence=Ui.icon(this,"skip-back","이전 문장 또는 5초 전",Ui.WHITE,Ui.BLUE,()->skipSentence(-1));
        nextSentence=Ui.icon(this,"skip-next","다음 문장 또는 5초 후",Ui.WHITE,Ui.BLUE,()->skipSentence(1));
        loopButton=Ui.button(this,"반복",Ui.WASH,Ui.BLUE,this::chooseLoop);
        speedButton=Ui.button(this,"1.0×",Ui.WHITE,Ui.BLUE,this::chooseSpeed);
        compactPlayerButton(loopButton,12);
        compactPlayerButton(speedButton,12);
        controls.addView(backSentence,new LinearLayout.LayoutParams(0,dp(40),1));
        controls.addView(nextSentence,new LinearLayout.LayoutParams(0,dp(40),1));
        Ui.gap(controls,4);
        controls.addView(loopButton,new LinearLayout.LayoutParams(0,dp(40),2));
        Ui.gap(controls,4);
        controls.addView(speedButton,new LinearLayout.LayoutParams(0,dp(40),1.5f));
        transport.addView(controls,new LinearLayout.LayoutParams(-1,dp(40)));
        panel.addView(transport);
    }

    private void compactPlayerButton(TextView button,int textSize){
        button.setMinimumHeight(0);
        button.setMinHeight(0);
        button.setTextSize(textSize);
        button.setSingleLine(true);
        button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        Ui.pad(button,4,0,4,0);
    }

    private static void setPlayerText(TextView view,String value){
        if(!value.contentEquals(view.getText()))view.setText(value);
    }

    private LinearLayout pdfTools(boolean focus) {
        LinearLayout tools = Ui.row(this);
        tools.setGravity(Gravity.CENTER);
        tools.setBackgroundColor(Ui.WHITE);
        pdfPen = Ui.icon(this, "pen", "S펜 필기, 손가락으로 이동", Ui.WHITE, Ui.BLUE,
                () -> setPdfTool(OriginalPdfView.Tool.PEN));
        pdfFinger = Ui.icon(this, "finger", "손가락 필기", Ui.WHITE, Ui.BLUE,
                () -> setPdfTool(OriginalPdfView.Tool.FINGER));
        pdfEraser = Ui.icon(this, "erase", "획 지우개", Ui.WHITE, Ui.BLUE,
                () -> setPdfTool(OriginalPdfView.Tool.ERASER));
        pdfUndo = Ui.icon(this, "undo", "필기 실행 취소", Ui.WHITE, Ui.BLUE, () -> originalPdf.undo());
        tools.addView(pdfPen);
        tools.addView(pdfFinger);
        tools.addView(pdfEraser);
        tools.addView(pdfUndo);
        tools.addView(Ui.icon(this, "minus", "원본 PDF 축소", Ui.WHITE, Ui.INK, () -> originalPdf.zoomBy(0.8f)));
        tools.addView(Ui.icon(this, "plus", "원본 PDF 확대", Ui.WHITE, Ui.INK, () -> originalPdf.zoomBy(1.25f)));
        {
            pdfFit = Ui.icon(this, "fit", "한쪽 또는 너비에 맞추기", Ui.WHITE, Ui.BLUE, () -> {
                originalPdf.toggleFitPage();
                updateWorksheet();
            });
            tools.addView(pdfFit);
            // Equal width controls fit compact phones as well as landscape tablets.
            for (int i = 0; i < tools.getChildCount(); i++) {
                View control = tools.getChildAt(i);
                control.setLayoutParams(new LinearLayout.LayoutParams(0, dp(48), 1));
            }
        }
        // Keep the seven tools grouped instead of stretching them across a large tablet.
        FrameLayout container = new FrameLayout(this);
        container.setBackgroundColor(Ui.WHITE);
        int screen = getResources().getConfiguration().screenWidthDp;
        container.addView(tools, new FrameLayout.LayoutParams(
                focus && screen >= 600 ? dp(448) : -1, -2, Gravity.CENTER));
        LinearLayout bar = Ui.column(this);
        bar.addView(container);
        return bar;
    }

    private void setPdfTool(OriginalPdfView.Tool tool) {
        pdfTool = tool;
        originalPdf.setTool(tool);
        updateWorksheet();
    }

    private void paintTool(View view, boolean selected) {
        view.setSelected(selected);
        view.setBackground(Ui.touch(this, selected ? Ui.WASH : Ui.WHITE, 12, 0));
    }

    private void chooseLocation() {
        if (!pdfMode) { chooseStep(); return; }
        if (pdfLoading || pdfTotal <= 0 || pdfError != null) return;
        String[] titles = new String[pdfTotal];
        for (int i = 0; i < pdfTotal; i++) titles[i] = (i + 1) + "쪽";
        new AlertDialog.Builder(this).setTitle("원본 PDF 페이지")
                .setSingleChoiceItems(titles, pdfPage, (dialog, index) -> {
                    dialog.dismiss();
                    originalPdf.goTo(index);
                }).setNegativeButton("닫기", null).show();
    }

    private void nextLocation() {
        if (!pdfMode) { nextStep(); return; }
        if (pdfLoading || pdfTotal <= 0 || pdfError != null) return;
        if (pdfPage + 1 < pdfTotal) originalPdf.go(1);
        else finishDay();
    }

    private void chooseStep() {
        if (content == null) return;
        String[] titles = new String[content.sections.size()];
        for (int i = 0; i < titles.length; i++) titles[i] = content.sections.get(i).part.label;
        new AlertDialog.Builder(this).setTitle("학습 단계")
                .setSingleChoiceItems(titles, step, (dialog, index) -> {
                    dialog.dismiss();
                    renderStep(index, 0);
                }).setNegativeButton("닫기", null).show();
    }

    private void nextStep() {
        if (content == null) return;
        if (step + 1 < content.sections.size()) renderStep(step + 1, 0);
        else finishDay();
    }

    private void updateWorksheet() {
        if (pages == null || lesson == null) return;
        if (pdfMode) {
            boolean ready = !pdfLoading && pdfTotal > 0 && pdfError == null;
            String pageLabel = pdfTotal > 0 ? (pdfPage + 1) + " / " + pdfTotal + "쪽" : "원본 PDF";
            boolean compactPhone = !pdfFocus && dayHeader == null;
            pages.setText(compactPhone ? String.format(Locale.ENGLISH, "Day %03d", lesson.number) + "\n"
                    + pageLabel : pageLabel);
            pages.setContentDescription(lesson.label() + ", " + (ready
                    ? "페이지 선택, " + (pdfPage + 1) + " / " + pdfTotal : "원본 PDF"));
            enable(pages, ready);
            enable(previous, ready && pdfPage > 0);
            enable(next, ready);
            boolean atLastPage = ready && pdfPage + 1 == pdfTotal;
            next.setText(pdfFocus
                    ? (atLastPage ? (followingLesson() != null ? "다음 Day" : "Day 마치기") : "다음 쪽")
                    : (atLastPage ? "완료" : "›"));
            if (!pdfFocus) next.setTextSize(atLastPage ? 12 : 22);
            next.setContentDescription(atLastPage
                    ? (followingLesson() != null ? "학습 완료 후 다음 Day" : "Day 학습 마치기") : "다음 페이지");
            if (pdfUndo != null) {
                enable(pdfUndo, ready && pdfUndoable);
                paintTool(pdfPen, pdfTool == OriginalPdfView.Tool.PEN);
                paintTool(pdfFinger, pdfTool == OriginalPdfView.Tool.FINGER);
                paintTool(pdfEraser, pdfTool == OriginalPdfView.Tool.ERASER);
                enable(pdfPen, ready);
                enable(pdfFinger, ready);
                enable(pdfEraser, ready);
                if (pdfFit != null) {
                    paintTool(pdfFit, originalPdf.isFitPage());
                    enable(pdfFit, ready);
                    pdfFit.setContentDescription(originalPdf.isFitPage()
                            ? "너비에 맞추기" : "한쪽에 맞추기");
                }
            }
            showLessonStatus(pdfError, pdfLoading, "원본 PDF 여는 중",
                    () -> fetchOriginalPdf(lesson, sheetGeneration));
            return;
        }
        boolean ready = !lessonLoading && content != null;
        pages.setText(ready ? content.sections.get(step).part.label : "학습 단계");
        pages.setContentDescription(ready ? "학습 단계 선택, " + (step + 1) + " / " + content.sections.size()
                + ", " + content.sections.get(step).part.label : "학습 단계");
        enable(pages, ready);
        enable(previous, ready && step > 0);
        enable(next, ready);
        boolean atEnd = ready && step + 1 == content.sections.size();
        next.setText(atEnd ? (followingLesson() != null ? "다음 Day" : "Day 마치기") : "다음 단계");
        showLessonStatus(lessonError, lessonLoading, "학습지 여는 중",
                () -> fetchWorksheet(lesson, sheetGeneration));
    }

    private void showLessonStatus(String error, boolean loading, String loadingLabel, Runnable retry) {
        FrameLayout status = (FrameLayout) sheetStatus;
        status.removeAllViews();
        if (error != null) {
            LinearLayout card = Ui.column(this);
            Ui.pad(card, 16, 12, 16, 12);
            card.setBackground(Ui.rounded(this, Ui.WHITE, 16, Ui.OUTLINE));
            TextView text = Ui.text(this, error, 15, Ui.INK, false);
            text.setGravity(Gravity.CENTER);
            card.addView(text);
            Ui.gap(card, 8);
            card.addView(Ui.button(this, "다시 시도", Ui.WASH, Ui.BLUE,
                    retry));
            status.addView(card, new FrameLayout.LayoutParams(-1, -2));
        } else if (loading) {
            ProgressBar spinner = new ProgressBar(this);
            spinner.setContentDescription(loadingLabel);
            status.addView(spinner, new FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER));
        }
    }

    private File[] legacyInk() {
        File directory = new File(getFilesDir(), "ink/" + lesson.id);
        File[] files = directory.listFiles((folder, name) -> name.matches("[0-9]+\\.json"));
        if (files == null) return new File[0];
        Arrays.sort(files, (left, right) -> Integer.compare(legacyPage(left), legacyPage(right)));
        return files;
    }

    private static int legacyPage(File file) {
        return Integer.parseInt(file.getName().replace(".json", "")) + 1;
    }

    private void showLegacyInk() {
        File[] files = legacyInk();
        String[] labels = new String[files.length];
        for (int i = 0; i < files.length; i++) labels[i] = "이전 교재 " + legacyPage(files[i]) + "쪽 필기";
        new AlertDialog.Builder(this).setTitle("이전 교재 필기")
                .setItems(labels, (dialog, index) -> {
                    FrameLayout frame = new FrameLayout(this);
                    InkPad paper = new InkPad(this, files[index], true, () -> toast("필기를 읽을 수 없습니다."));
                    frame.addView(paper, new FrameLayout.LayoutParams(-1, dp(380)));
                    new AlertDialog.Builder(this).setTitle(labels[index]).setView(frame)
                            .setPositiveButton("닫기", null).show();
                }).setNegativeButton("닫기", null).show();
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
        Ui.gap(menu,7);
        menu.addView(Ui.button(this,"단어장 · 20개 실전 어휘",Ui.WASH,Ui.BLUE,()->{
            dialog.dismiss(); openVocabulary(lesson);
        }));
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
        if (!pdfMode && legacyInk().length != 0) {
            Ui.gap(menu, 7);
            menu.addView(Ui.button(this, "이전 교재 필기", Ui.WHITE, Ui.INK, () -> {
                dialog.dismiss();
                showLegacyInk();
            }));
        }
        dialog.show();
    }

    private void updateActions() {
        if(lesson==null)return;
        if(dayHeader!=null) {
            dayHeader.setText(completed(lesson)?"✓ "+lesson.label()+" · 완료 취소":lesson.label()+" · 완료 표시");
            dayHeader.setTextColor(completed(lesson)?Ui.GREEN:Ui.BLUE);
            dayHeader.setContentDescription(lesson.label() + (completed(lesson) ? " 완료 표시 취소" : " 학습 완료 표시"));
        }
        if(scriptButton==null)return;
        enable(scriptButton, lesson.asset(Lesson.Kind.SCRIPT) != null && !scriptLoading);
        saveButton.setText(offlineLabel());
        enable(saveButton, !offlineBusy());
        completeButton.setText(completeLabel());
        completeButton.setBackground(Ui.touch(this, completed(lesson)?DONE_BG:Ui.WASH,12,0));
        completeButton.setTextColor(completed(lesson)?Ui.GREEN:Ui.BLUE);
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
        return progress.getBoolean("done/" + item.dayKey(),
                progress.getBoolean("done/" + item.id, false));
    }

    private boolean started(Lesson item) {
        return progress.contains("section/" + item.dayKey()) || progress.contains("page/" + item.id);
    }

    private void setCompleted(Lesson item, boolean done) {
        // Write just this canonical completion flag. False must be explicit to override legacy date IDs.
        progress.edit().putBoolean("done/" + item.dayKey(), done).apply();
        toast(item.label() + (done ? " 학습 완료로 표시했습니다." : " 완료 표시를 취소했습니다."));
    }

    private void toggleComplete() {
        if (lesson == null) return;
        setCompleted(lesson, !completed(lesson));
        updateActions();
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
            if (pendingCue>=0 && cueLoading.contains(kind)) {
                pendingCue=-1;pendingTrackPlay=false;
                updateAudio();return;
            }
            if (audio.playRequested()) audio.pause();
            else if(audio.ready()) {if(!audio.play())toast("현재 음원을 재생할 수 없습니다.");}
            else if(currentAudioFile!=null) {pendingCue=-1;audio.load(currentAudioFile,()->audioFailed("음원을 재생할 수 없습니다."));}
            else {track=null;audioGeneration++;pendingCue=-1;pendingTrackPlay=false;updateAudio();}
            return;
        }
        pendingCue=-1;pendingTrackPlay=true;startTrack(kind,false);
    }

    private void startTrack(Lesson.Kind kind,boolean sentence) {
        if(lesson==null||lesson.asset(kind)==null)return;
        Lesson item = lesson;
        track=kind; audioError=null;currentAudioFile=null;alignStatus=false;
        if(!sentence)pendingCue=-1;
        pendingTrackPlay=true;
        audio.release();audio.setRepeatAll(false);
        if(!pdfMode&&worksheet!=null)worksheet.highlight(partFor(kind),-1,false,false);
        int request=++audioGeneration;
        run(GitHubRepository.FILES, () -> repository.open(item,kind), file -> {
            if(audioGeneration!=request || lesson==null || !item.id.equals(lesson.id))return;
            if(!foreground){track=null;pendingCue=-1;pendingTrackPlay=false;updateAudio();return;}
            currentAudioFile=file;
            if(pendingCue<0){pendingTrackPlay=false;audio.load(file,()->audioFailed("음원을 재생할 수 없습니다."));}
            if(cueFailed.contains(kind)&&pendingCue>=0)cueFailed.remove(kind);
            prepareTiming(kind,file);
            updateAudio();
        },error->{if(audioGeneration==request)audioFailed(message(error,"음원을 불러올 수 없습니다."));});
    }

    private void audioFailed(String error) {
        audioError=error;pendingCue=-1;pendingTrackPlay=false;
        updateAudio();
        toast(error);
    }

    private void updateAudio() {
        if(dialogue==null||lesson==null||audio==null)return;
        boolean narrow=pdfFocus||getResources().getConfiguration().screenWidthDp<375;
        updateTrack(dialogue,Lesson.Kind.DIALOGUE,narrow?"대화":"자연 대화");
        updateTrack(shadow,Lesson.Kind.SHADOW,narrow?"쉐도잉":"느린 쉐도잉");
        boolean loading=track!=null&&!audio.ready()&&audioError==null&&(pendingTrackPlay||audio.playRequested());
        boolean hasStatus=loading||alignStatus||audioError!=null;
        audioStatus.setVisibility(hasStatus?View.VISIBLE:View.INVISIBLE);
        rangeLabel.setVisibility(hasStatus?View.INVISIBLE:View.VISIBLE);
        setPlayerText(audioStatus,audioError!=null?"재생 오류":alignStatus?"문장 분석 중":loading?"준비 중":"");
        audioStatus.setContentDescription(audioError!=null?audioError:audioStatus.getText());
        android.content.res.Configuration config=getResources().getConfiguration();
        boolean wide=config.screenWidthDp>=760&&(!pdfMode||config.screenWidthDp>=config.screenHeightDp);
        boolean expanded=pdfFocus?focusAudioExpanded:wide||(pdfMode?pdfPlayerExpanded:playerExpanded);
        // Transport has fixed geometry for the entire life of this view. Its
        // visibility changes only when the user explicitly expands/collapses.
        show(transport,expanded);
        if(playerToggle!=null)setPlayerText(playerToggle,expanded?"접기":"재생바");
        boolean ready=audio.ready();
        enable(seek,ready);
        enable(backSentence,ready);
        enable(nextSentence,ready);
        enable(loopButton,ready);
        enable(speedButton,ready);
        if(!ready){
            if(!seeking&&seek.getProgress()!=0)seek.setProgress(0);
            setPlayerText(time,"0:00 / 0:00");
            setPlayerText(rangeLabel,"");
            setPlayerText(loopButton,"반복");
            loopButton.setBackground(Ui.touch(this,Ui.WASH,12,0));
            loopButton.setTextColor(Ui.BLUE);
        }
        updatePosition();
    }

    private void updateTrack(TextView button,Lesson.Kind kind,String label) {
        boolean playing=track==kind&&(audio.playRequested()||pendingTrackPlay);
        boolean current=track==kind&&audioError==null;
        boolean missing=lesson.asset(kind)==null;
        boolean busy=current&&!audio.ready()&&(pendingTrackPlay||audio.playRequested());
        String display=(busy?"…  ":playing?"Ⅱ  ":"▷  ")+label;
        setPlayerText(button,display);
        button.setContentDescription(label+(busy?" 준비 중, 취소":playing?" 일시정지":" 재생"));
        if(button.isSelected()!=current){
            button.setSelected(current);
            button.setBackground(Ui.touch(this,current?Ui.NAVY:Ui.WASH,12,0));
            button.setTextColor(current?Ui.WHITE:Ui.BLUE);
        }
        enable(button,!missing);
    }

    private void updatePosition() {
        if(dialogue==null||audio==null||!audio.ready())return;
        int duration=audio.duration(),position=audio.position();
        if(!seeking){int value=duration==0?0:Math.round(position*1000f/duration);if(seek.getProgress()!=value)seek.setProgress(value);}
        if(!seeking)setPlayerText(time,getString(R.string.audio_time,clock(position),clock(duration)));
        AudioTiming timing=track==null?null:cues.get(track);
        if(!pdfMode&&worksheet!=null&&track!=null){
            worksheet.highlight(partFor(track),timing==null?-1:timing.indexAt(position),audio.playing(),followAudio);
        }
        if(loopButton!=null){
            String loop=audio.rangeRepeating()?"↻ 구간":audio.repeatAll()?"↻ 전체":"반복";
            if(!loop.contentEquals(loopButton.getText())){
                loopButton.setText(loop);
                loopButton.setBackground(Ui.touch(this,audio.rangeRepeating()||audio.repeatAll()?Ui.NAVY:Ui.WASH,12,0));
                loopButton.setTextColor(audio.rangeRepeating()||audio.repeatAll()?Ui.WHITE:Ui.BLUE);
            }
            loopButton.setContentDescription(audio.rangeRepeating()?"구간 반복 설정":audio.repeatAll()?"전체 반복 설정":"반복 설정");
        }
        if(speedButton!=null)setPlayerText(speedButton,String.format(Locale.ROOT,"%.2g×",audio.speed()));
        if(rangeLabel!=null){
            String mode="";
            if(audio.rangeStart()>=0)mode=clock(audio.rangeStart())+"–"+clock(audio.rangeEnd());
            else if(timing!=null)mode=(track==Lesson.Kind.SHADOW?"쉐도잉 ":"대사 ")+(timing.indexAt(position)+1)+"/"+timing.cues.size();
            else if(cueFailed.contains(track))mode="직접 A–B";
            setPlayerText(rangeLabel,mode);
        }
    }

    private static String clock(int milliseconds) {
        int seconds = milliseconds / 1000;
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    private void applyStudyWindowMode() {
        boolean immerse = lesson != null && pdfMode && pdfFocus;
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                if (immerse) {
                    controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                    controller.hide(WindowInsets.Type.systemBars());
                } else {
                    controller.show(WindowInsets.Type.systemBars());
                    controller.setSystemBarsAppearance(
                            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
                }
            }
        } else {
            int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            if (immerse) flags |= View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION;
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
    }

    private LinearLayout root(int background) {
        LinearLayout result = Ui.column(this);
        result.setBackgroundColor(background);
        result.setOnApplyWindowInsetsListener((view, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                Insets bars = pdfFocus ? Insets.NONE : insets.getInsets(WindowInsets.Type.systemBars());
                Insets cutout = insets.getInsetsIgnoringVisibility(WindowInsets.Type.displayCutout());
                Insets keyboard = insets.getInsets(WindowInsets.Type.ime());
                view.setPadding(Math.max(bars.left, cutout.left), Math.max(bars.top, cutout.top),
                        Math.max(bars.right, cutout.right),
                        Math.max(Math.max(bars.bottom, cutout.bottom), keyboard.bottom));
            } else if (pdfFocus) {
                // Immersive content may extend under hidden system bars, never under a cutout.
                android.view.DisplayCutout cutout = android.os.Build.VERSION.SDK_INT >= 28
                        ? insets.getDisplayCutout() : null;
                if (android.os.Build.VERSION.SDK_INT >= 28 && cutout != null) {
                    view.setPadding(cutout.getSafeInsetLeft(), cutout.getSafeInsetTop(),
                            cutout.getSafeInsetRight(), cutout.getSafeInsetBottom());
                } else view.setPadding(0, 0, 0, 0);
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        result.setFocusableInTouchMode(true);
        setContentView(result);
        updateBack();
        applyStudyWindowMode();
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
