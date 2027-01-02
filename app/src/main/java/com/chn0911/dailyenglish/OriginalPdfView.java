package com.chn0911.dailyenglish;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import android.os.Handler;
import android.os.Looper;
import android.util.AtomicFile;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import org.json.JSONArray;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@android.annotation.SuppressLint("ViewConstructor") // Created with a lesson and listener by MainActivity.
final class OriginalPdfView extends View {
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static final int INK = Color.rgb(25, 72, 178);

    interface Listener {
        void pageChanged(int page, int total, boolean loading);
        void inkChanged(boolean canUndo);
        void failed(String message);
        void inkFailed(String message);
    }

    enum Tool { PEN, FINGER, ERASER }

    private static final class Point {
        final float x;
        final float y;
        final float pressure;

        Point(float x, float y, float pressure) {
            this.x = x;
            this.y = y;
            this.pressure = pressure;
        }
    }

    private static final class Page {
        final Bitmap image;
        final int total;
        final List<List<Point>> ink;

        Page(Bitmap image, int total, List<List<Point>> ink) {
            this.image = image;
            this.total = total;
            this.ink = ink;
        }
    }

    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ScaleGestureDetector scaleDetector;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF pageRect = new RectF();
    private final ArrayDeque<List<List<Point>>> undo = new ArrayDeque<>();
    private final File inkDirectory;
    private File pdf;
    private PdfRenderer renderer;
    private Bitmap bitmap;
    private List<List<Point>> strokes = new ArrayList<>();
    private List<Point> activeStroke;
    private List<List<Point>> beforeErase;
    private int pointer = -1;
    private boolean stylus;
    private boolean erasing;
    private boolean blockedFinger;
    private float previousX;
    private float previousY;
    private float zoom = 1f;
    private boolean focusMode;
    private boolean fitPage = true;
    private float offsetX;
    private float offsetY;
    private int page;
    private int total;
    private int generation;
    private boolean loading;
    private boolean closed;
    private Tool tool = Tool.PEN;

    OriginalPdfView(Context context, Lesson lesson, Listener listener) {
        this(context, lesson, listener, false);
    }

    OriginalPdfView(Context context, Lesson lesson, Listener listener, boolean vocabulary) {
        super(context);
        this.listener = listener;
        // Wordbook annotations must never overwrite the notes on the original conversation PDF.
        inkDirectory = new File(context.getFilesDir(), (vocabulary ? "vocabulary-ink/" : "ink/") + lesson.id);
        setBackgroundColor(Ui.CANVAS);
        setContentDescription("영어 학습지. 손가락으로 이동하거나 확대하고 펜으로 필기합니다.");
        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector detector) {
                zoomAt(detector.getScaleFactor(), detector.getFocusX(), detector.getFocusY());
                return true;
            }
        });
        scaleDetector.setQuickScaleEnabled(false);
        scaleDetector.setStylusScaleEnabled(false);
    }

    void open(File file, int startPage) {
        if (closed) return;
        pdf = file;
        load(Math.max(0, startPage));
    }

    int page() {
        return page;
    }

    void go(int direction) {
        if (!loading && page + direction >= 0 && page + direction < total) load(page + direction);
    }

    void goTo(int index) {
        if (!loading && index >= 0 && index < total && index != page) load(index);
    }

    void flushInk() { finishInk(true); }

    void setTool(Tool tool) {
        this.tool = tool;
    }

    void setFocusMode(boolean enabled) {
        if (focusMode == enabled) return;
        finishInk(true);
        focusMode = enabled;
        layoutPage();
        invalidate();
    }

    boolean isFitPage() { return fitPage; }
    void fitWholePage() {
        fitPage = true; zoom = 1f;
        offsetX = offsetY = 0f;
        layoutPage(); invalidate();
    }

    void toggleFitPage() {
        if (bitmap == null || loading) return;
        fitPage = !fitPage;
        zoom = 1f;
        offsetX = offsetY = 0f;
        layoutPage();
        invalidate();
    }

    void zoomBy(float factor) {
        zoomAt(factor, getWidth() / 2f, getHeight() / 2f);
    }

    void undo() {
        if (loading || undo.isEmpty()) return;
        strokes = undo.pop();
        save();
        invalidate();
    }

    void close() {
        if (closed) return;
        finishInk(true);
        closed = true;
        generation++;
        Bitmap old = bitmap;
        bitmap = null;
        if (old != null) old.recycle();
        WORK.execute(this::closeRenderer);
    }

    private void load(int requested) {
        if (closed || pdf == null) return;
        finishInk(true);
        loading = true;
        listener.pageChanged(requested, total, true);
        int request = ++generation;
        File file = pdf;
        WORK.execute(() -> {
            try {
                Page result = render(file, requested);
                main.post(() -> {
                    if (generation != request) {
                        result.image.recycle();
                        return;
                    }
                    page = Math.max(0, Math.min(requested, result.total - 1));
                    total = result.total;
                    Bitmap old = bitmap;
                    bitmap = result.image;
                    if (old != null) old.recycle();
                    strokes = result.ink;
                    undo.clear();
                    zoom = 1f;
                    offsetX = 0;
                    offsetY = 0;
                    loading = false;
                    layoutPage();
                    invalidate();
                    listener.pageChanged(page, total, false);
                    listener.inkChanged(false);
                });
            } catch (Exception invalid) {
                closeRenderer();
                main.post(() -> {
                    if (generation != request) return;
                    loading = false;
                    listener.pageChanged(page, total, false);
                    listener.failed("학습지를 열 수 없습니다. 다시 시도해 주세요.");
                });
            }
        });
    }

    private Page render(File file, int requested) throws Exception {
        if (renderer == null) {
            ParcelFileDescriptor descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
            try {
                renderer = new PdfRenderer(descriptor);
            } catch (Exception failure) {
                descriptor.close();
                throw failure;
            }
        }
        int count = renderer.getPageCount();
        if (count <= 0) throw new IOException("Empty PDF");
        int index = Math.max(0, Math.min(requested, count - 1));
        try (PdfRenderer.Page source = renderer.openPage(index)) {
            float scale = 2300f / Math.max(source.getWidth(), source.getHeight());
            int width = Math.max(1, Math.round(source.getWidth() * scale));
            int height = Math.max(1, Math.round(source.getHeight() * scale));
            Bitmap image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            image.eraseColor(Color.WHITE);
            source.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            try { return new Page(image, count, readInk(index)); }
            catch (Exception error) { image.recycle(); throw error; }
        }
    }

    private void closeRenderer() {
        if (renderer == null) return;
        renderer.close();
        renderer = null;
    }

    private void layoutPage() {
        if (bitmap == null) return;
        float gutter = Ui.dp(this, focusMode ? 4 : 2);
        float availableWidth = Math.max(1f, getWidth() - gutter * 2);
        float width = PdfViewport.pageWidth(getWidth(), getHeight(), gutter,
                (float) bitmap.getHeight() / bitmap.getWidth(),
                Float.MAX_VALUE,
                fitPage, zoom);
        float height = width * bitmap.getHeight() / bitmap.getWidth();
        float horizontalRange = Math.max(0, (width - availableWidth) / 2);
        offsetX = clamp(offsetX, -horizontalRange, horizontalRange);
        float verticalRoom = getHeight() - height - gutter * 2;
        offsetY = clamp(offsetY, Math.min(0, verticalRoom), 0);
        float left = (getWidth() - width) / 2 + offsetX;
        float top = gutter + Math.max(0, verticalRoom / 2) + offsetY;
        pageRect.set(left, top, left + width, top + height);
    }

    private void zoomAt(float factor, float focusX, float focusY) {
        if (bitmap == null || loading || pageRect.isEmpty()) return;
        float targetX = (focusX - pageRect.left) / pageRect.width();
        float targetY = (focusY - pageRect.top) / pageRect.height();
        zoom = clamp(zoom * factor, 1, 5);
        layoutPage();
        offsetX += focusX - (pageRect.left + pageRect.width() * targetX);
        offsetY += focusY - (pageRect.top + pageRect.height() * targetY);
        layoutPage();
        invalidate();
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        layoutPage();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (bitmap == null) return;
        paint.setColor(Color.WHITE);
        canvas.drawBitmap(bitmap, null, pageRect, paint);
        canvas.save();
        canvas.clipRect(pageRect);
        paint.setColor(INK);
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (List<Point> stroke : strokes) drawStroke(canvas, stroke);
        if (activeStroke != null) drawStroke(canvas, activeStroke);
        canvas.restore();
    }

    private void drawStroke(Canvas canvas, List<Point> stroke) {
        Point previous = stroke.get(0);
        if (stroke.size() == 1) {
            canvas.drawCircle(x(previous), y(previous), width(previous) / 2, paint);
            return;
        }
        for (int i = 1; i < stroke.size(); i++) {
            Point p = stroke.get(i);
            paint.setStrokeWidth((width(previous) + width(p)) / 2);
            canvas.drawLine(x(previous), y(previous), x(p), y(p), paint);
            previous = p;
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (closed || bitmap == null || loading) return true;
        int action = event.getActionMasked();
        int index = event.getActionIndex();
        int id = event.getPointerId(index);
        int type = event.getToolType(index);
        boolean pen = type == MotionEvent.TOOL_TYPE_STYLUS || type == MotionEvent.TOOL_TYPE_ERASER;
        if (action == MotionEvent.ACTION_DOWN) {
            blockedFinger = false;
            pointer = -1;
        }
        if ((action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) && pen) {
            finishInk(false);
            beginInk(event, index, true, type == MotionEvent.TOOL_TYPE_ERASER
                    || (event.getButtonState() & MotionEvent.BUTTON_STYLUS_PRIMARY) != 0);
            return true;
        }
        if (stylus) {
            if (action == MotionEvent.ACTION_MOVE) {
                int active = event.findPointerIndex(pointer);
                if (active >= 0) addHistory(event, active);
            } else if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) && id == pointer) {
                addHistory(event, index);
                finishInk(shouldCommit(event));
                blockedFinger = true;
            } else if (action == MotionEvent.ACTION_CANCEL) {
                finishInk(false);
            }
            return true;
        }

        scaleDetector.onTouchEvent(event);
        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                previousX = event.getX();
                previousY = event.getY();
                if (tool != Tool.PEN) beginInk(event, index, false, false);
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN: {
                finishInk(false);
                blockedFinger = true;
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (event.getPointerCount() != 1 || scaleDetector.isInProgress()) return true;
                if (pointer != -1) {
                    addHistory(event, 0);
                } else if (!blockedFinger) {
                    offsetX += event.getX() - previousX;
                    offsetY += event.getY() - previousY;
                    layoutPage();
                    invalidate();
                }
                previousX = event.getX();
                previousY = event.getY();
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP: {
                int remaining = index == 0 ? 1 : 0;
                previousX = event.getX(remaining);
                previousY = event.getY(remaining);
                blockedFinger = tool != Tool.PEN;
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (pointer != -1) addHistory(event, index);
                finishInk(shouldCommit(event));
                performClick();
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                finishInk(false);
                return true;
            }
            default: return true;
        }
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    private static boolean shouldCommit(MotionEvent event) {
        return android.os.Build.VERSION.SDK_INT < 33 || (event.getFlags() & MotionEvent.FLAG_CANCELED) == 0;
    }

    private void beginInk(MotionEvent event, int index, boolean pen, boolean hardwareEraser) {
        if (!pageRect.contains(event.getX(index), event.getY(index))) return;
        pointer = event.getPointerId(index);
        stylus = pen;
        erasing = hardwareEraser || tool == Tool.ERASER;
        if (erasing) beforeErase = new ArrayList<>(strokes);
        else activeStroke = new ArrayList<>();
        point(event.getX(index), event.getY(index), event.getPressure(index));
    }

    private void addHistory(MotionEvent event, int index) {
        for (int i = 0; i < event.getHistorySize(); i++) {
            point(event.getHistoricalX(index, i), event.getHistoricalY(index, i),
                    event.getHistoricalPressure(index, i));
        }
        point(event.getX(index), event.getY(index), event.getPressure(index));
    }

    private void point(float x, float y, float pressure) {
        if (!pageRect.contains(x, y)) return;
        if (erasing) {
            float radius = Ui.dp(this, 15);
            strokes.removeIf(stroke -> hits(stroke, x, y, radius));
        } else if (activeStroke != null) {
            activeStroke.add(new Point((x - pageRect.left) / pageRect.width(),
                    (y - pageRect.top) / pageRect.height(), stylus ? clamp(pressure, 0.15f, 1f) : 0.6f));
        }
        invalidate();
    }

    private boolean hits(List<Point> stroke, float x, float y, float radius) {
        Point previous = stroke.get(0);
        for (Point p : stroke) {
            float dx = x(p) - x(previous);
            float dy = y(p) - y(previous);
            float lengthSquared = dx * dx + dy * dy;
            float t = lengthSquared == 0 ? 0 : clamp(
                    ((x - x(previous)) * dx + (y - y(previous)) * dy) / lengthSquared, 0, 1);
            float ex = x - (x(previous) + t * dx);
            float ey = y - (y(previous) + t * dy);
            if (ex * ex + ey * ey <= radius * radius) return true;
            previous = p;
        }
        return false;
    }

    private void finishInk(boolean commit) {
        if (beforeErase != null) {
            if (!commit) strokes = beforeErase;
            else if (!beforeErase.equals(strokes)) {
                remember(beforeErase);
                save();
            }
        }
        if (commit && activeStroke != null && !activeStroke.isEmpty()) {
            remember(new ArrayList<>(strokes));
            strokes.add(activeStroke);
            save();
        }
        activeStroke = null;
        beforeErase = null;
        pointer = -1;
        stylus = false;
        erasing = false;
        invalidate();
    }

    private void remember(List<List<Point>> snapshot) {
        undo.push(snapshot);
        if (undo.size() > 40) undo.removeLast();
    }

    private AtomicFile inkFile(int index) {
        return new AtomicFile(new File(inkDirectory, index + ".json"));
    }

    private List<List<Point>> readInk(int index) throws Exception {
        List<List<Point>> ink = new ArrayList<>();
        byte[] saved;
        try {
            saved = inkFile(index).readFully();
        } catch (FileNotFoundException missing) {
            return ink;
        }
        JSONArray data = new JSONArray(new String(saved, StandardCharsets.UTF_8));
        for (int i = 0; i < data.length(); i++) {
            JSONArray points = data.getJSONArray(i);
            List<Point> stroke = new ArrayList<>();
            for (int j = 0; j + 2 < points.length(); j += 3) {
                stroke.add(new Point((float) points.getDouble(j), (float) points.getDouble(j + 1),
                        (float) points.getDouble(j + 2)));
            }
            if (!stroke.isEmpty()) ink.add(stroke);
        }
        return ink;
    }

    private void save() {
        List<List<Point>> snapshot = new ArrayList<>(strokes);
        int index = page;
        listener.inkChanged(!undo.isEmpty());
        WORK.execute(() -> {
            try {
                if (!inkDirectory.isDirectory() && !inkDirectory.mkdirs()) throw new IOException();
                JSONArray data = new JSONArray();
                for (List<Point> stroke : snapshot) {
                    JSONArray points = new JSONArray();
                    for (Point p : stroke) points.put(p.x).put(p.y).put(p.pressure);
                    data.put(points);
                }
                GitHubRepository.write(inkFile(index), data.toString().getBytes(StandardCharsets.UTF_8));
            } catch (Exception error) {
                main.post(() -> { if (!closed) listener.inkFailed("필기를 저장할 수 없습니다. 기기 저장 공간을 확인해 주세요."); });
            }
        });
    }

    private float x(Point point) { return pageRect.left + point.x * pageRect.width(); }
    private float y(Point point) { return pageRect.top + point.y * pageRect.height(); }
    private float width(Point point) { return pageRect.width() * (0.0014f + 0.0024f * point.pressure); }
    private static float clamp(float value, float min, float max) { return Math.max(min, Math.min(max, value)); }
}
