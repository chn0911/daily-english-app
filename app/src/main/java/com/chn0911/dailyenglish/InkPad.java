package com.chn0911.dailyenglish;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AtomicFile;
import android.view.MotionEvent;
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

@SuppressLint("ViewConstructor") // Each pad is created with its own backing file by the worksheet.
final class InkPad extends View {
    private enum Input { STYLUS, FINGER, ERASE }

    private static final ExecutorService STORAGE = Executors.newSingleThreadExecutor();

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

    private final File location;
    private final boolean readOnly;
    private final Runnable saveError;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ArrayDeque<List<List<Point>>> undo = new ArrayDeque<>();
    private List<List<Point>> ink = new ArrayList<>();
    private List<Point> stroke;
    private List<List<Point>> beforeErase;
    private Input input = Input.STYLUS;
    private int pointer = -1;
    private boolean stylus;
    private boolean loaded;

    InkPad(Context context, File location, boolean readOnly, Runnable saveError) {
        super(context);
        this.location = location;
        this.readOnly = readOnly;
        this.saveError = saveError;
        setBackground(Ui.rounded(context, Ui.WHITE, 12, Ui.OUTLINE));
        setContentDescription(readOnly ? "기존 S펜 필기" : "필기 영역");
        paint.setStrokeCap(Paint.Cap.ROUND);
        STORAGE.execute(() -> {
            try {
                List<List<Point>> saved = read(location);
                post(() -> {
                    ink = saved;
                    loaded = true;
                    invalidate();
                });
            } catch (Exception error) {
                post(saveError);
            }
        });
    }

    void stylusOnly() { input = Input.STYLUS; }
    void fingerInk() { input = Input.FINGER; }
    void eraseInk() { input = Input.ERASE; }

    void undo() {
        if (readOnly || !loaded || undo.isEmpty()) return;
        ink = undo.pop();
        persist();
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        paint.setColor(Ui.OUTLINE);
        paint.setStrokeWidth(1);
        int baseline = Ui.dp(this, 36);
        for (int y = baseline; y < getHeight(); y += baseline) {
            canvas.drawLine(Ui.dp(this, 10), y, getWidth() - Ui.dp(this, 10), y, paint);
        }
        paint.setColor(Ui.BLUE);
        for (List<Point> line : ink) drawStroke(canvas, line);
        if (stroke != null && !stroke.isEmpty()) drawStroke(canvas, stroke);
    }

    private void drawStroke(Canvas canvas, List<Point> line) {
        Point previous = line.get(0);
        if (line.size() == 1) {
            canvas.drawCircle(x(previous), y(previous), penWidth(previous) / 2, paint);
        }
        for (int i = 1; i < line.size(); i++) {
            Point next = line.get(i);
            paint.setStrokeWidth((penWidth(previous) + penWidth(next)) / 2);
            canvas.drawLine(x(previous), y(previous), x(next), y(next), paint);
            previous = next;
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (readOnly || !loaded) return false;
        int action = event.getActionMasked();
        int index = event.getActionIndex();
        int type = event.getToolType(index);
        boolean pen = type == MotionEvent.TOOL_TYPE_STYLUS || type == MotionEvent.TOOL_TYPE_ERASER;
        if (action == MotionEvent.ACTION_DOWN ||
                (action == MotionEvent.ACTION_POINTER_DOWN && pen && !stylus)) {
            if (pointer != -1) finish(false);
            if (!pen && input == Input.STYLUS) return false;
            getParent().requestDisallowInterceptTouchEvent(true);
            pointer = event.getPointerId(index);
            stylus = pen;
            if (input == Input.ERASE || type == MotionEvent.TOOL_TYPE_ERASER ||
                    (event.getButtonState() & MotionEvent.BUTTON_STYLUS_PRIMARY) != 0) {
                beforeErase = new ArrayList<>(ink);
            } else {
                stroke = new ArrayList<>();
            }
            capture(event, index);
            return true;
        }
        if (pointer == -1) return false;
        if (action == MotionEvent.ACTION_MOVE) {
            int down = event.findPointerIndex(pointer);
            if (down >= 0) capture(event, down);
        } else if (action == MotionEvent.ACTION_CANCEL ||
                (action == MotionEvent.ACTION_POINTER_DOWN && !stylus)) {
            finish(false);
        } else if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP)
                && event.getPointerId(index) == pointer) {
            capture(event, index);
            boolean canceled = android.os.Build.VERSION.SDK_INT >= 33 &&
                    (event.getFlags() & MotionEvent.FLAG_CANCELED) != 0;
            finish(!canceled);
            performClick();
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    private void capture(MotionEvent event, int index) {
        for (int h = 0; h < event.getHistorySize(); h++) {
            add(event.getHistoricalX(index, h), event.getHistoricalY(index, h),
                    event.getHistoricalPressure(index, h));
        }
        add(event.getX(index), event.getY(index), event.getPressure(index));
        invalidate();
    }

    private void add(float x, float y, float pressure) {
        if (x < 0 || y < 0 || x > getWidth() || y > getHeight()) return;
        if (beforeErase != null) {
            ink.removeIf(line -> touches(line, x, y));
        } else if (stroke != null) {
            stroke.add(new Point(x / getWidth(), y / getHeight(),
                    stylus ? Math.max(0.15f, Math.min(pressure, 1f)) : 0.6f));
        }
    }

    private boolean touches(List<Point> line, float x, float y) {
        float radius = Ui.dp(this, 14);
        Point previous = line.get(0);
        for (Point next : line) {
            float dx = x(next) - x(previous);
            float dy = y(next) - y(previous);
            float length = dx * dx + dy * dy;
            float fraction = length == 0 ? 0 : Math.max(0, Math.min(1,
                    ((x - x(previous)) * dx + (y - y(previous)) * dy) / length));
            float sx = x - x(previous) - fraction * dx;
            float sy = y - y(previous) - fraction * dy;
            if (sx * sx + sy * sy <= radius * radius) return true;
            previous = next;
        }
        return false;
    }

    private void finish(boolean keep) {
        if (beforeErase != null) {
            if (!keep) ink = beforeErase;
            else if (!ink.equals(beforeErase)) {
                remember(beforeErase);
                persist();
            }
        }
        if (keep && stroke != null && !stroke.isEmpty()) {
            remember(new ArrayList<>(ink));
            ink.add(stroke);
            persist();
        }
        beforeErase = null;
        stroke = null;
        pointer = -1;
        stylus = false;
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
        invalidate();
    }

    private void remember(List<List<Point>> snapshot) {
        undo.push(snapshot);
        if (undo.size() > 30) undo.removeLast();
    }

    private void persist() {
        List<List<Point>> snapshot = new ArrayList<>(ink);
        STORAGE.execute(() -> {
            try {
                File directory = location.getParentFile();
                if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException();
                JSONArray data = new JSONArray();
                for (List<Point> line : snapshot) {
                    JSONArray points = new JSONArray();
                    for (Point p : line) points.put(p.x).put(p.y).put(p.pressure);
                    data.put(points);
                }
                GitHubRepository.write(new AtomicFile(location), data.toString().getBytes(StandardCharsets.UTF_8));
            } catch (Exception error) {
                post(saveError);
            }
        });
    }

    private static List<List<Point>> read(File location) throws Exception {
        List<List<Point>> ink = new ArrayList<>();
        byte[] bytes;
        try {
            bytes = new AtomicFile(location).readFully();
        } catch (FileNotFoundException missing) {
            return ink;
        }
        JSONArray data = new JSONArray(new String(bytes, StandardCharsets.UTF_8));
        for (int i = 0; i < data.length(); i++) {
            JSONArray points = data.getJSONArray(i);
            List<Point> line = new ArrayList<>();
            for (int j = 0; j + 2 < points.length(); j += 3) {
                line.add(new Point((float) points.getDouble(j), (float) points.getDouble(j + 1),
                        (float) points.getDouble(j + 2)));
            }
            if (!line.isEmpty()) ink.add(line);
        }
        return ink;
    }

    private float x(Point point) { return point.x * getWidth(); }
    private float y(Point point) { return point.y * getHeight(); }
    private float penWidth(Point point) { return Ui.dp(this, 1) * (1 + 2 * point.pressure); }
}
