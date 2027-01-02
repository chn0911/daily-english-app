package com.chn0911.dailyenglish;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

final class Ui {
    static final int PAPER = 0xfff4f6fa;
    static final int NAVY = 0xff192f54;
    static final int WHITE = Color.WHITE;
    static final int INK = 0xff18253d;
    static final int MUTED = 0xff56657b;
    static final int OUTLINE = 0xffe1e7f0;
    static final int BLUE = 0xff285dca;
    static final int DEEP = 0xff173d86;
    static final int WASH = 0xffedf3ff;
    static final int CANVAS = 0xffdce3ed;
    static final int GREEN = 0xff27624f;
    static final int MINT = 0xffe3f1e9;

    private Ui() {}

    static int dp(View view, float value) { return dp(view.getContext(), value); }

    static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static LinearLayout column(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    static LinearLayout row(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        layout.setBaselineAligned(false);
        return layout;
    }

    static TextView text(Context context, String value, int size, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setIncludeFontPadding(false);
        if (android.os.Build.VERSION.SDK_INT >= 28) view.setFallbackLineSpacing(true);
        view.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        return view;
    }

    static TextView heading(Context context, String value, int size, int color) {
        TextView view = text(context, value, size, color, false);
        view.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        return view;
    }

    static TextView button(Context context, String value, int background, int foreground, Runnable click) {
        TextView view = text(context, value, 14, foreground, true);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(context, 42));
        pad(view, 10, 0, 10, 0);
        view.setBackground(touch(context, background, 12, 0));
        view.setOnClickListener(ignored -> click.run());
        Accessibility.button(view);
        return view;
    }

    static View icon(Context context, String icon, String label, int background, int foreground, Runnable click) {
        View view = new IconView(context, icon, foreground, 22);
        view.setLayoutParams(new LinearLayout.LayoutParams(dp(context, 44), dp(context, 42)));
        view.setBackground(touch(context, background, 12, 0));
        view.setContentDescription(label);
        if (!label.isEmpty()) view.setTooltipText(label);
        view.setOnClickListener(ignored -> click.run());
        Accessibility.button(view);
        return view;
    }

    static void setIcon(View view, String name) {
        if (view instanceof IconView) {
            IconView icon = (IconView)view;
            if (!name.equals(icon.icon)) {
                icon.icon = name;
                view.invalidate();
            }
        }
    }

    static View book(Context context, int color, int size) {
        return new IconView(context, "book", color, size);
    }

    static void pad(View view, int left, int top, int right, int bottom) {
        view.setPadding(dp(view, left), dp(view, top), dp(view, right), dp(view, bottom));
    }

    static void gap(LinearLayout layout, int size) {
        View space = new View(layout.getContext());
        if (layout.getOrientation() == LinearLayout.VERTICAL) {
            layout.addView(space, new LinearLayout.LayoutParams(1, dp(layout, size)));
        } else {
            layout.addView(space, new LinearLayout.LayoutParams(dp(layout, size), 1));
        }
    }

    static GradientDrawable rounded(Context context, int color, int radius, int stroke) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(context, radius));
        if (stroke != 0) drawable.setStroke(dp(context, 1), stroke);
        return drawable;
    }

    static RippleDrawable touch(Context context, int color, int radius, int stroke) {
        int ripple = color == BLUE || color == DEEP ? 0x33ffffff : 0x252459cc;
        return new RippleDrawable(ColorStateList.valueOf(ripple), rounded(context, color, radius, stroke),
                rounded(context, WHITE, radius, 0));
    }

    static final class Accessibility extends View.AccessibilityDelegate {
        static void button(View view) {
            view.setAccessibilityDelegate(new Accessibility());
        }

        @Override public void onInitializeAccessibilityNodeInfo(View host,
                android.view.accessibility.AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(host, info);
            info.setClassName("android.widget.Button");
        }
    }

    private static final class IconView extends View {
        private String icon;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int size;
        private final Path path = new Path();

        IconView(Context context, String icon, int color, int size) {
            super(context);
            this.icon = icon;
            this.size = size;
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.7f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override protected void onDraw(Canvas canvas) {
            float side = Math.min(dp(this, size), Math.min(getWidth(), getHeight()));
            canvas.save();
            canvas.translate((getWidth() - side) / 2, (getHeight() - side) / 2);
            canvas.scale(side / 24, side / 24);
            switch (icon) {
                case "play": {
                    line(canvas, 8, 5, 19, 12, 8, 19, 8, 5);
                    break;
                }
                case "pause": {
                    line(canvas, 9, 5, 9, 19); line(canvas, 15, 5, 15, 19); break;
                }
                case "repeat": {
                    line(canvas, 3, 9, 3, 7, 5, 5, 20, 5);
                    line(canvas, 17, 2, 20, 5, 17, 8);
                    line(canvas, 21, 15, 21, 17, 19, 19, 4, 19);
                    line(canvas, 7, 16, 4, 19, 7, 22); break;
                }
                case "star": {
                    line(canvas, 12, 3, 15, 9, 21, 10, 17, 15, 18, 21, 12, 18, 6, 21, 7, 15, 3, 10, 9, 9, 12, 3); break;
                }
                case "bookmark":
                case "bookmark-fill": {
                    path.rewind();
                    path.moveTo(6, 3); path.lineTo(18, 3); path.lineTo(18, 21);
                    path.lineTo(12, 17); path.lineTo(6, 21); path.close();
                    if ("bookmark-fill".equals(icon)) paint.setStyle(Paint.Style.FILL);
                    canvas.drawPath(path, paint); paint.setStyle(Paint.Style.STROKE); break;
                }
                case "skip-back": {
                    line(canvas, 5, 5, 5, 19); line(canvas, 18, 5, 8, 12, 18, 19, 18, 5); break;
                }
                case "skip-next": {
                    line(canvas, 19, 5, 19, 19); line(canvas, 6, 5, 16, 12, 6, 19, 6, 5); break;
                }
                case "book": {
                    line(canvas, 3, 5, 8, 5, 12, 7, 16, 5, 21, 5, 21, 19, 16, 19, 12, 21, 8, 19, 3, 19, 3, 5);
                    line(canvas, 12, 7, 12, 21);
                    line(canvas, 6, 9, 8, 9, 9, 10);
                    line(canvas, 6, 13, 8, 13, 9, 14);
                    line(canvas, 15, 10, 16, 9, 18, 9);
                    line(canvas, 15, 14, 16, 13, 18, 13);
                    break;
                }
                case "refresh": {
                    path.rewind();
                    path.moveTo(19.7f, 14.5f);
                    path.cubicTo(18.7f, 18, 15.7f, 20, 12, 20);
                    path.cubicTo(7.6f, 20, 4, 16.4f, 4, 12);
                    path.cubicTo(4, 7.6f, 7.6f, 4, 12, 4);
                    path.cubicTo(15, 4, 18, 5.7f, 20, 9);
                    canvas.drawPath(path, paint);
                    line(canvas, 20, 3, 20, 9, 14, 9);
                    break;
                }
                case "settings": {
                    canvas.drawCircle(12, 12, 3, paint);
                    line(canvas, 10, 3, 14, 3, 15, 6, 18, 6, 20, 9, 18, 12, 20, 15, 18, 18,
                            15, 18, 14, 21, 10, 21, 9, 18, 6, 18, 4, 15, 6, 12, 4, 9, 6, 6, 9, 6, 10, 3);
                    break;
                }
                case "left": line(canvas, 15, 6, 9, 12, 15, 18); break;
                case "right": line(canvas, 9, 6, 15, 12, 9, 18); break;
                case "back": {
                    line(canvas, 11, 5, 4, 12, 11, 19);
                    line(canvas, 4, 12, 20, 12);
                    break;
                }
                case "expand": {
                    line(canvas, 9, 9, 3, 3, 3, 8);
                    line(canvas, 3, 3, 8, 3);
                    line(canvas, 15, 15, 21, 21, 21, 16);
                    line(canvas, 21, 21, 16, 21);
                    break;
                }
                case "collapse": {
                    line(canvas, 3, 3, 9, 9, 9, 4);
                    line(canvas, 9, 9, 4, 9);
                    line(canvas, 21, 21, 15, 15, 15, 20);
                    line(canvas, 15, 15, 20, 15);
                    break;
                }
                case "fit": {
                    line(canvas, 3, 8, 3, 3, 8, 3);
                    line(canvas, 16, 3, 21, 3, 21, 8);
                    line(canvas, 21, 16, 21, 21, 16, 21);
                    line(canvas, 8, 21, 3, 21, 3, 16);
                    line(canvas, 9, 7, 15, 7, 15, 17, 9, 17, 9, 7);
                    break;
                }
                case "minus": line(canvas, 6, 12, 18, 12); break;
                case "plus": {
                    line(canvas, 6, 12, 18, 12);
                    line(canvas, 12, 6, 12, 18);
                    break;
                }
                case "pen": {
                    line(canvas, 4, 20, 5, 15, 16, 4, 20, 8, 9, 19, 4, 20);
                    line(canvas, 14, 6, 18, 10);
                    break;
                }
                case "finger": {
                    line(canvas, 9, 12, 9, 5, 10, 4, 12, 4, 13, 5, 13, 10, 17, 10,
                            20, 12, 20, 17, 17, 21, 10, 21, 5, 15, 6, 13, 9, 15);
                    break;
                }
                case "erase": {
                    line(canvas, 3, 14, 13, 4, 20, 11, 11, 20, 8, 20, 3, 15, 3, 14);
                    line(canvas, 9, 9, 15, 15);
                    line(canvas, 11, 20, 21, 20);
                    break;
                }
                case "undo": {
                    line(canvas, 8, 4, 3, 9, 8, 14);
                    path.rewind();
                    path.moveTo(3, 9);
                    path.lineTo(14, 9);
                    path.cubicTo(22, 9, 22, 20, 14, 20);
                    canvas.drawPath(path, paint);
                    break;
                }
                default: break;
            }
            canvas.restore();
        }

        private void line(Canvas canvas, float... coordinates) {
            path.rewind();
            path.moveTo(coordinates[0], coordinates[1]);
            for (int i = 2; i < coordinates.length; i += 2) path.lineTo(coordinates[i], coordinates[i + 1]);
            canvas.drawPath(path, paint);
        }
    }
}
