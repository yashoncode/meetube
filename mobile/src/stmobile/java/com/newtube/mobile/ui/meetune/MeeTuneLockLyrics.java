package com.newtube.mobile.ui.meetune;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.os.SystemClock;
import android.text.Layout;
import android.text.SpannableString;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.widget.OverScroller;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Haptics;

import java.util.Arrays;

/**
 * MEETUNE(lock screen music): the big synced words on the lock screen. The sung line rests near the top and its
 * words fill as they are sung; the others are dim and a little blurred. It draws only while something changes.
 */
public final class MeeTuneLockLyrics extends View {
    public interface Seek {
        void to(long ms);
    }

    /** Where the sung line's top rests, of the height. */
    private static final float ANCHOR = 0.26f;
    private static final long GLIDE_MS = 450;
    /** Each following line starts its glide this much later, up to TRAIL_LINES of them. */
    private static final long TRAIL_MS = 30;
    private static final int TRAIL_LINES = 5;
    private static final long LIGHT_MS = 220;
    private static final long BACK_MS = 4_000;
    private static final int BLUR_STEPS = 3;
    private static final Box[] NO_BOXES = new Box[0];

    @Nullable private final Seek seek;
    private final float density;
    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint messagePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final OverScroller scroller;
    private final GestureDetector gestures;
    private final MeeTuneLockTiming.Clock clock = new MeeTuneLockTiming.Clock();
    private final Runnable wake = this::invalidate;
    private final Runnable goHome = this::goHome;

    // What the caller gave, without the empty lines of a timed song.
    @Nullable private MeeTuneLock.Words source;
    private boolean loading;
    private CharSequence[] lines = new CharSequence[0];
    @Nullable private long[] times;
    private long[] ends = new long[0];
    private long[][][] words = new long[0][][];

    // The choices.
    private float size;
    private int align;
    private boolean byWord;
    private boolean blurOthers;

    // Built once per width, words and choices.
    private int builtWidth = -1;
    private Box[] boxes = NO_BOXES;
    private float[] tops = new float[0];
    /** How far each line still was from its place when the glide began. */
    private float[] away = new float[0];
    private float total;
    @Nullable private StaticLayout message;
    private Shader edge;
    @Nullable private Blur blur;
    /** The next draw brings the lines up from below, one after another. */
    private boolean entering;

    // Where it is.
    private int line = -1;
    private boolean resting;
    private int lit = -1;
    private int wasLit = -1;
    private long litAt;
    private float scroll;
    private long glideAt;
    private long movingUntil;
    /** The next draw goes straight to its place. */
    private boolean snap = true;
    private boolean browsing;

    public MeeTuneLockLyrics(Context c, @Nullable Seek seek) {
        super(c);
        this.seek = seek;
        density = getResources().getDisplayMetrics().density;
        scroller = new OverScroller(c);
        gestures = new GestureDetector(c, new Touch());
        gestures.setIsLongpressEnabled(false);
        paint.density = density;
        dotPaint.setColor(Color.WHITE);
        setVerticalFadingEdgeEnabled(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        applyPrefs();
        describe();
    }

    public void setWords(@Nullable MeeTuneLock.Words words, boolean loading) {
        if (words == source && loading == this.loading && builtWidth >= 0) return;
        source = words;
        this.loading = loading;
        takeWords(words);
        line = lit = wasLit = -1;
        resting = false;
        stopBrowsing();
        rebuild();
        describe();
    }

    public void setPosition(long ms, boolean playing) {
        if (clock.report(ms, playing, SystemClock.uptimeMillis())) invalidate();
        plan();
    }

    /** The lines come up from below one after another, the sung one first (the player's canvas alone on the page). */
    public void enter() {
        entering = snap = true;
        invalidate();
    }

    public void applyPrefs() {
        Context context = getContext();
        size = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, MeeTuneLock.get(context, MeeTuneLock.LYRICS_SIZE),
                getResources().getDisplayMetrics());
        align = MeeTuneLock.get(context, MeeTuneLock.LYRICS_ALIGN);
        byWord = MeeTuneLock.on(context, MeeTuneLock.LYRICS_WORDS);
        blurOthers = MeeTuneLock.on(context, MeeTuneLock.LYRICS_BLUR);
        paint.setTypeface(MeeTune.lyricsTypeface(context));
        paint.setTextSize(size);
        messagePaint.setTypeface(paint.getTypeface());
        messagePaint.setTextSize(size * 0.6f);
        messagePaint.setColor(0x99FFFFFF);
        edge = edge(size);
        rebuild();
    }

    // ------------------------------------------------------------------ words

    /** An empty timed line only says when the one before it ends, so it goes, and its time stays. */
    private void takeWords(@Nullable MeeTuneLock.Words from) {
        int count = from == null ? 0 : from.lines.length;
        boolean timed = count > 0 && from.times != null;
        if (timed) count = Math.min(count, from.times.length);
        lines = new CharSequence[count];
        times = timed ? new long[count] : null;
        ends = new long[count];
        words = new long[count][][];
        int kept = 0;
        for (int i = 0; i < count; i++) {
            CharSequence text = from.lines[i] == null ? "" : from.lines[i];
            if (timed) {
                if (TextUtils.getTrimmedLength(text) == 0) {
                    if (kept > 0 && ends[kept - 1] < 0) ends[kept - 1] = from.times[i];
                    continue;
                }
                times[kept] = from.times[i];
                long[][] its = from.words != null && i < from.words.length ? from.words[i] : null;
                words[kept] = its != null && its.length > 0 ? its : null;
                ends[kept] = MeeTuneLockTiming.endOf(words[kept]);
            }
            lines[kept++] = text;
        }
        lines = Arrays.copyOf(lines, kept);
        if (timed) times = Arrays.copyOf(times, kept);
        ends = Arrays.copyOf(ends, kept);
        words = Arrays.copyOf(words, kept);
    }

    /** What TalkBack reads: the sung line, or all of an untimed song. */
    private void describe() {
        if (lines.length == 0) setContentDescription(messageText());
        else if (times == null) setContentDescription(TextUtils.join("\n", lines));
        else setContentDescription(lines[Math.max(0, line)].toString());
    }

    private String messageText() {
        return getContext().getString(loading ? R.string.meetune_lyrics_finding : R.string.meetune_lyrics_none);
    }

    // ----------------------------------------------------------------- layout

    private void rebuild() {
        builtWidth = -1;
        boxes = NO_BOXES;
        snap = true;
        invalidate();
    }

    private int innerWidth() {
        return Math.max(0, getWidth() - getPaddingLeft() - getPaddingRight());
    }

    private int innerHeight() {
        return getHeight() - getPaddingTop() - getPaddingBottom();
    }

    private void build(int width) {
        builtWidth = width;
        snap = true;
        if (blur != null && Build.VERSION.SDK_INT >= 31) blur.drop();
        blur = null;
        message = null;
        boxes = NO_BOXES;
        if (lines.length == 0) {
            String text = messageText();
            message = StaticLayout.Builder.obtain(text, 0, text.length(), messagePaint, width)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER).build();
            return;
        }
        int count = lines.length;
        Box[] built = new Box[count];
        tops = new float[count];
        away = new float[count];
        Layout.Alignment side = align == 1 ? Layout.Alignment.ALIGN_CENTER
                : align == 2 ? Layout.Alignment.ALIGN_OPPOSITE : Layout.Alignment.ALIGN_NORMAL;
        paint.setShader(null);
        float y = 0;
        for (int i = 0; i < count; i++) {
            SpannableString text = new SpannableString(lines[i]);
            // The colours are this view's, and a colour of its own would not dim.
            for (ForegroundColorSpan span : text.getSpans(0, text.length(), ForegroundColorSpan.class)) text.removeSpan(span);
            StaticLayout layout = StaticLayout.Builder.obtain(text, 0, text.length(), paint, width).setAlignment(side).build();
            built[i] = new Box(layout, byWord ? words[i] : null);
            tops[i] = y;
            y += layout.getHeight() + gap();
        }
        total = y - gap();
        boxes = built;
        if (blurOthers && times != null && Build.VERSION.SDK_INT >= 31) blur = new Blur(density, count);
    }

    private float gap() {
        return size * 0.6f;
    }

    private float dotsHeight() {
        return size + gap();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        setFadingEdgeLength(fade());
        snap = true;
    }

    private int fade() {
        return (int) Math.min(64 * density, innerHeight() * 0.16f);
    }

    // The view's own fading edges, always at full strength.
    @Override
    protected float getTopFadingEdgeStrength() {
        return lines.length == 0 ? 0 : 1;
    }

    @Override
    protected float getBottomFadingEdgeStrength() {
        return lines.length == 0 ? 0 : 1;
    }

    // --------------------------------------------------------------- movement

    private float anchor() {
        return getPaddingTop() + innerHeight() * ANCHOR;
    }

    private float minScroll() {
        return times != null ? -anchor() : -(getPaddingTop() + fade());
    }

    private float maxScroll() {
        float max = times != null ? tops[tops.length - 1] - anchor() : total - (getHeight() - getPaddingBottom() - fade());
        return Math.max(minScroll(), max);
    }

    /** The scroll with the sung line, or the dots before the next one, at its place. */
    private float homeScroll() {
        return tops[resting ? line + 1 : Math.max(0, line)] - anchor();
    }

    /** Where a line belongs; the dots push those after them down. */
    private float placeOf(int i) {
        return tops[i] - scroll + (resting && i > line ? dotsHeight() : 0);
    }

    /** Where a line is now, on its way there. */
    private float yOf(int i, long up) {
        long late = TRAIL_MS * Math.max(0, Math.min(TRAIL_LINES, i - Math.max(0, line)));
        float left = 1 - Math.max(0, Math.min(1, (up - glideAt - late) / (float) GLIDE_MS));
        return placeOf(i) + away[i] * left * left * left;
    }

    private void moveTo(int newLine, boolean newResting, boolean home, long up) {
        boolean glide = !snap && animated();
        if (glide) for (int i = 0; i < boxes.length; i++) away[i] = yOf(i, up);
        line = newLine;
        resting = newResting;
        if (home) scroll = homeScroll();
        if (glide) {
            float most = getHeight() * 1.5f;
            for (int i = 0; i < boxes.length; i++) away[i] = Math.max(-most, Math.min(most, away[i] - placeOf(i)));
            glideAt = up;
            movingUntil = Math.max(movingUntil, up + GLIDE_MS + TRAIL_MS * TRAIL_LINES);
        } else {
            Arrays.fill(away, 0);
        }
    }

    private static boolean animated() {
        return Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled();
    }

    /** Brings line, dots and light to the song's position. */
    private void follow(long ms, long up) {
        int at = MeeTuneLockTiming.lineAt(times, ms);
        boolean rest = MeeTuneLockTiming.inBreak(times, ends, at, ms);
        if (!snap && at == line && rest == resting) return;
        boolean newLine = at != line;
        moveTo(at, rest, snap || !browsing, up);
        int light = rest ? -1 : at;
        if (light != lit) {
            boolean ease = !snap && animated();
            wasLit = ease ? lit : -1;
            lit = light;
            litAt = ease ? up : 0;
            if (ease) movingUntil = Math.max(movingUntil, up + LIGHT_MS);
        }
        if (newLine) describe();
    }

    private void goHome() {
        browsing = false;
        scroller.forceFinished(true);
        if (times == null || boxes.length == 0) return;
        if (scroll != homeScroll()) moveTo(line, resting, true, SystemClock.uptimeMillis());
        invalidate();
    }

    private void stopBrowsing() {
        browsing = false;
        removeCallbacks(goHome);
        scroller.forceFinished(true);
    }

    // ---------------------------------------------------------------- drawing

    private boolean seen() {
        return isAttachedToWindow() && getVisibility() == VISIBLE && getAlpha() > 0
                && getWindowVisibility() == VISIBLE && isShown();
    }

    /** The next frame at once while something moves, else at the next change, else none. */
    private void plan() {
        removeCallbacks(wake);
        if (boxes.length == 0 || !seen()) return;
        long up = SystemClock.uptimeMillis();
        if (up < movingUntil || !scroller.isFinished()) {
            postInvalidateOnAnimation();
            return;
        }
        if (times == null || !clock.isPlaying()) return;
        long ms = clock.now(up);
        int at = MeeTuneLockTiming.lineAt(times, ms);
        long next = at != line || MeeTuneLockTiming.inBreak(times, ends, at, ms) != resting ? ms
                : MeeTuneLockTiming.nextChange(times, ends, at < 0 ? null : boxes[at].words, at, ms);
        if (next <= ms) postInvalidateOnAnimation();
        else if (next != Long.MAX_VALUE) postDelayed(wake, clock.until(next - ms));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        int width = innerWidth();
        if (width == 0 || innerHeight() <= 0) return;
        if (width != builtWidth) build(width);
        if (message != null) {
            canvas.save();
            canvas.translate(getPaddingLeft(), getPaddingTop() + (innerHeight() - message.getHeight()) / 2f);
            message.draw(canvas);
            canvas.restore();
            return;
        }
        long up = SystemClock.uptimeMillis();
        long ms = clock.now(up);
        if (scroller.computeScrollOffset()) scroll = scroller.getCurrY();
        if (times != null) follow(ms, up);
        else if (snap) scroll = minScroll();
        snap = false;
        if (entering) {
            entering = false;
            if (animated()) {
                for (int i = 0; i < away.length; i++) away[i] = density * (80 + 60 * Math.max(0, i - Math.max(0, line)));
                glideAt = up;
                movingUntil = up + GLIDE_MS + TRAIL_MS * TRAIL_LINES;
            }
        }

        int top = getPaddingTop(), bottom = getHeight() - getPaddingBottom();
        float light = Math.max(0, Math.min(1, (up - litAt) / (float) LIGHT_MS));
        canvas.save();
        canvas.clipRect(0, top, getWidth(), bottom);
        for (int i = 0; i < boxes.length; i++) {
            Box box = boxes[i];
            float y = yOf(i, up);
            if (y > bottom + size || y + box.layout.getHeight() < top - size) continue;
            if (times == null) {
                drawPlain(canvas, box, y, 0.9f);
                continue;
            }
            float bright = i == lit ? light : i == wasLit ? 1 - light : 0;
            int far = resting && i <= line ? line - i + 1 : Math.abs(i - line);
            float dim = i == lit ? 0.45f : 0.5f - 0.05f * Math.min(2, Math.max(0, far - 1));
            if (blur != null && Build.VERSION.SDK_INT >= 31 && bright == 0 && far > 0 && !browsing && canvas.isHardwareAccelerated()) {
                blur.draw(canvas, i, box.layout, paint, getPaddingLeft(), y, dim, Math.min(BLUR_STEPS, far) - 1);
                continue;
            }
            drawPlain(canvas, box, y, dim);
            if (bright > 0) drawBright(canvas, box, y, bright, ms);
        }
        if (resting) drawDots(canvas, ms, yOf(line + 1, up) - dotsHeight());
        canvas.restore();
        plan();
    }

    private void drawPlain(Canvas canvas, Box box, float y, float alpha) {
        paint.setShader(null);
        paint.setColor(Color.WHITE);
        paint.setAlpha(Math.round(alpha * 255));
        canvas.save();
        canvas.translate(getPaddingLeft(), y);
        box.layout.draw(canvas);
        canvas.restore();
    }

    /** The sung part, over the dim whole. */
    private void drawBright(Canvas canvas, Box box, float y, float alpha, long ms) {
        paint.setColor(Color.WHITE);
        paint.setAlpha(Math.round(alpha * 255));
        canvas.save();
        canvas.translate(getPaddingLeft(), y);
        drawSung(canvas, box, paint, edge, matrix, size, ms);
        canvas.restore();
    }

    /**
     * What is sung of a line, in {@code paint} (its layout's own): rows done or without words in one go, the row
     * being sung up to its soft edge. {@link SungLine} on the player's page draws with it too.
     */
    static void drawSung(Canvas canvas, Box box, TextPaint paint, Shader edge, Matrix matrix, float size, long ms) {
        int rows = box.layout.getLineCount();
        int from = 0;
        for (int row = 0; row < rows; row++) {
            float reach = box.reach(row, ms);
            if (reach == Box.ALL) continue;
            drawRows(canvas, box.layout, from, row, paint, null, size);
            from = row + 1;
            if (reach == Box.NONE) continue;
            matrix.setScale(box.layout.getParagraphDirection(row) == Layout.DIR_RIGHT_TO_LEFT ? -1 : 1, 1);
            matrix.postTranslate(reach, 0);
            edge.setLocalMatrix(matrix);
            drawRows(canvas, box.layout, row, row + 1, paint, edge, size);
        }
        drawRows(canvas, box.layout, from, rows, paint, null, size);
    }

    /** The soft edge between what is sung and what is not, for words of {@code size}. */
    static Shader edge(float size) {
        float soft = size * 0.2f;
        return new LinearGradient(-soft, 0, soft, 0, Color.WHITE, 0x00FFFFFF, Shader.TileMode.CLAMP);
    }

    private static void drawRows(Canvas canvas, Layout layout, int from, int to, TextPaint paint, @Nullable Shader shader, float size) {
        if (from >= to) return;
        paint.setShader(shader);
        canvas.save();
        canvas.clipRect(-size, from == 0 ? -size : layout.getLineTop(from), layout.getWidth() + size,
                to == layout.getLineCount() ? layout.getHeight() + size : layout.getLineTop(to));
        layout.draw(canvas);
        canvas.restore();
        paint.setShader(null);
    }

    /** Three dots where the next line will come: they fill in turn, breathe, and shrink away as it starts. */
    private void drawDots(Canvas canvas, long ms, float y) {
        long start = MeeTuneLockTiming.breakStart(times, ends, line);
        long end = times[line + 1];
        float scale = Math.max(0, Math.min(1, Math.min((ms - start) / 300f, (end - ms) / 300f)));
        if (animated()) scale *= 1 + 0.08f * (float) Math.sin(ms * 2 * Math.PI / 2_600);
        float radius = size * 0.17f, step = size * 0.56f;
        boolean rtl = boxes[line + 1].layout.getParagraphDirection(0) == Layout.DIR_RIGHT_TO_LEFT;
        float half = step + radius * 1.2f;
        float middle = align == 1 ? getPaddingLeft() + builtWidth / 2f
                : (align == 2) != rtl ? getPaddingLeft() + builtWidth - half : getPaddingLeft() + half;
        for (int dot = 0; dot < 3; dot++) {
            float full = MeeTuneLockTiming.dotFill(start, end, ms, dot);
            dotPaint.setAlpha(Math.round(255 * (0.35f + 0.65f * full)));
            canvas.drawCircle(middle + (dot - 1) * (rtl ? -step : step) * scale, y + size * 0.6f, radius * scale, dotPaint);
        }
    }

    // ------------------------------------------------------------------ touch

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (seek == null || boxes.length == 0) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) removeCallbacks(goHome);
        boolean used = gestures.onTouchEvent(event);
        if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && browsing && times != null) {
            removeCallbacks(goHome);
            postDelayed(goHome, BACK_MS);
        }
        return used || action != MotionEvent.ACTION_DOWN;
    }

    private final class Touch extends GestureDetector.SimpleOnGestureListener {
        private boolean stopped;
        private boolean decided;
        private boolean dragging;

        @Override
        public boolean onDown(@NonNull MotionEvent e) {
            stopped = !scroller.isFinished();
            scroller.forceFinished(true);
            decided = dragging = false;
            return true;
        }

        @Override
        public boolean onScroll(@Nullable MotionEvent down, @NonNull MotionEvent e, float dx, float dy) {
            if (!decided) {
                decided = true;
                // A sideways one is the screen's.
                dragging = Math.abs(dy) > Math.abs(dx);
                if (dragging) {
                    browsing = true;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                }
            }
            if (!dragging) return false;
            scroll = Math.max(minScroll(), Math.min(maxScroll(), scroll + dy));
            invalidate();
            return true;
        }

        @Override
        public boolean onFling(@Nullable MotionEvent down, @NonNull MotionEvent e, float vx, float vy) {
            if (!dragging) return false;
            scroller.fling(0, Math.round(scroll), 0, Math.round(-vy), 0, 0, (int) Math.ceil(minScroll()), (int) maxScroll());
            postInvalidateOnAnimation();
            return true;
        }

        @Override
        public boolean onSingleTapUp(@NonNull MotionEvent e) {
            if (stopped || times == null || seek == null) return true;
            long up = SystemClock.uptimeMillis();
            for (int i = 0; i < boxes.length; i++) {
                float y = yOf(i, up) - gap() / 2;
                if (e.getY() < y || e.getY() >= y + boxes[i].layout.getHeight() + gap()) continue;
                Haptics.click(MeeTuneLockLyrics.this);
                stopBrowsing();
                seek.to(times[i]);
                // The new position glides it there; this is for a tap on the line already sung.
                postDelayed(goHome, 600);
                break;
            }
            return true;
        }
    }

    // -------------------------------------------------------------- lifecycle

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        if (isVisible) {
            // An untimed song stays where it was being read.
            if (times != null) snap = true;
            invalidate();
        } else {
            removeCallbacks(wake);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(wake);
        stopBrowsing();
        if (blur != null && Build.VERSION.SDK_INT >= 31) blur.drop();
    }

    // ------------------------------------------------------------------ parts

    /** A laid out line and where its words lie, a word on two rows as two pieces. */
    static final class Box {
        static final float ALL = Float.MAX_VALUE;
        static final float NONE = -Float.MAX_VALUE;
        final Layout layout;
        @Nullable final long[][] words;
        private int pieces;
        private int[] row = new int[0];
        private int[] word = row;
        private float[] start = new float[0];
        private float[] end = start;

        Box(Layout layout, @Nullable long[][] words) {
            this.layout = layout;
            this.words = words;
            if (words == null) return;
            int most = words.length + layout.getLineCount();
            row = new int[most];
            word = new int[most];
            start = new float[most];
            end = new float[most];
            int length = layout.getText().length();
            for (int w = 0; w < words.length; w++) {
                int first = (int) Math.max(0, Math.min(length, words[w][2]));
                int last = (int) Math.max(first, Math.min(length, words[w][3]));
                if (first == last) continue;
                for (int r = layout.getLineForOffset(first); r <= layout.getLineForOffset(last - 1); r++) {
                    if (pieces == row.length) grow();
                    boolean rtl = layout.getParagraphDirection(r) == Layout.DIR_RIGHT_TO_LEFT;
                    float a = layout.getPrimaryHorizontal(Math.max(first, layout.getLineStart(r)));
                    // The offset after a row's last letter belongs to the next row.
                    float b = last >= layout.getLineVisibleEnd(r) ? (rtl ? layout.getLineLeft(r) : layout.getLineRight(r))
                            : layout.getPrimaryHorizontal(last);
                    row[pieces] = r;
                    word[pieces] = w;
                    start[pieces] = rtl ? Math.max(a, b) : Math.min(a, b);
                    end[pieces++] = rtl ? Math.min(a, b) : Math.max(a, b);
                }
            }
        }

        private void grow() {
            int most = pieces * 2 + 1;
            row = Arrays.copyOf(row, most);
            word = Arrays.copyOf(word, most);
            start = Arrays.copyOf(start, most);
            end = Arrays.copyOf(end, most);
        }

        /**
         * How far along a row the song is, in px; ALL when it is done or has no words of its own, NONE before it.
         * ponytail: one edge per row in the row's own direction, so a run of the other direction inside it fills
         * the row's way; per-run edges if that ever looks wrong.
         */
        float reach(int r, long ms) {
            boolean rtl = layout.getParagraphDirection(r) == Layout.DIR_RIGHT_TO_LEFT;
            boolean done = true;
            float reach = NONE;
            for (int i = 0; i < pieces; i++) {
                if (row[i] != r) continue;
                // A word over two rows fills them one after the other.
                float full = pieceFill(i, ms);
                if (full < 1) done = false;
                if (full <= 0) continue;
                float x = start[i] + (end[i] - start[i]) * full;
                reach = reach == NONE ? x : rtl ? Math.min(reach, x) : Math.max(reach, x);
            }
            return done ? ALL : reach;
        }

        private float pieceFill(int i, long ms) {
            float full = MeeTuneLockTiming.fill(words[word[i]], ms);
            float before = 0, all = 0;
            for (int j = i; j >= 0 && word[j] == word[i]; j--) {
                if (j < i) before += Math.abs(end[j] - start[j]);
                all += Math.abs(end[j] - start[j]);
            }
            for (int j = i + 1; j < pieces && word[j] == word[i]; j++) all += Math.abs(end[j] - start[j]);
            float own = Math.abs(end[i] - start[i]);
            return own <= 0 || full >= 1 ? full : Math.max(0, Math.min(1, (full * all - before) / own));
        }
    }

    /** The blurred lines, each kept by the phone's graphics as a picture that only moves. */
    @RequiresApi(31)
    private static final class Blur {
        private final RenderEffect[] effects = new RenderEffect[BLUR_STEPS];
        private final RenderNode[] nodes;
        /** Room for the blur to spill into. */
        private final int pad;

        Blur(float density, int count) {
            nodes = new RenderNode[count];
            pad = Math.round(10 * density);
            for (int i = 0; i < BLUR_STEPS; i++) {
                float radius = (1 + 0.8f * i) * density;
                effects[i] = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL);
            }
        }

        void draw(Canvas canvas, int i, Layout layout, TextPaint paint, float x, float y, float alpha, int step) {
            RenderNode node = nodes[i];
            if (node == null) node = nodes[i] = new RenderNode("lyrics");
            if (!node.hasDisplayList()) {
                node.setPosition(0, 0, layout.getWidth() + 2 * pad, layout.getHeight() + 2 * pad);
                RecordingCanvas into = node.beginRecording();
                into.translate(pad, pad);
                paint.setShader(null);
                paint.setColor(Color.WHITE);
                layout.draw(into);
                node.endRecording();
            }
            node.setRenderEffect(effects[step]);
            node.setAlpha(alpha);
            canvas.save();
            canvas.translate(x - pad, y - pad);
            canvas.drawRenderNode(node);
            canvas.restore();
        }

        void drop() {
            for (RenderNode node : nodes) if (node != null) node.discardDisplayList();
        }
    }
}
