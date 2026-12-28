package com.newtube.mobile.ui.settings;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.player.VideoColors;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.common.MobileSheets;

import java.util.Locale;

/**
 * MEETUBE(video colours): presets shown on the playing video's own frame, and a slider for each part
 * of a look. Everything shows on the video at once.
 */
public final class VideoColorsSheet {
    private static final int CUSTOM = VideoColors.PRESET_NAMES.length;

    private final Context mContext;
    private final Runnable mOnChange;
    private final HorizontalScrollView mStrip;
    private final LinearLayout mPresets;
    private final SeekBar[] mSliders = new SeekBar[VideoColors.SLIDERS.length];
    private final TextView[] mValues = new TextView[VideoColors.SLIDERS.length];
    private final int[] mLook;
    private final float mDp;
    private int mPicked = -1;

    private VideoColorsSheet(Context context, View content, Bitmap frame, Runnable onChange) {
        mContext = context;
        mOnChange = onChange;
        mDp = context.getResources().getDisplayMetrics().density;
        mLook = VideoColors.get(context);
        mStrip = content.findViewById(R.id.video_colors_strip);
        mPresets = content.findViewById(R.id.video_colors_presets);
        for (int i = 0; i <= CUSTOM; i++) {
            addPreset(i, frame);
        }
        LinearLayout sliders = content.findViewById(R.id.video_colors_sliders);
        for (int i = 0; i < mSliders.length; i++) {
            addSlider(sliders, i);
        }
        content.findViewById(R.id.video_colors_reset).setOnClickListener(v -> pick(VideoColors.preset(0)));
        View compare = content.findViewById(R.id.video_colors_compare);
        compare.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                VideoColors.showOriginal(context, true);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                VideoColors.showOriginal(context, false);
            }
            return false;
        });
        compare.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull View v) {
            }

            @Override
            public void onViewDetachedFromWindow(@NonNull View v) {
                VideoColors.showOriginal(context, false); // closed with the button still held
            }
        });
        showLook();
    }

    static void show(SettingsPageFragment page) {
        BottomSheetDialog sheet = create(page.requireContext(), null, () -> { });
        sheet.setOnShowListener(dialog -> MobileSheets.expandTo(sheet, 0.85f));
        sheet.setOnDismissListener(dialog -> page.rebuild());
        page.showDialog(sheet);
        sheet.show();
    }

    /** {@code frame}: the video's picture for the presets, or null for a drawn one. The caller shows the sheet. */
    public static BottomSheetDialog create(Context context, @Nullable Bitmap frame, Runnable onChange) {
        BottomSheetDialog sheet = Haptics.watch(new BottomSheetDialog(context));
        View content = LayoutInflater.from(sheet.getContext()).inflate(R.layout.sheet_mobile_video_colors, null);
        new VideoColorsSheet(sheet.getContext(), content, frame != null ? frame : sample(), onChange);
        sheet.setContentView(content);
        sheet.getBehavior().setSkipCollapsed(true);
        return sheet;
    }

    public static String summary(Context context) {
        int preset = VideoColors.indexOf(VideoColors.get(context));
        return context.getString(preset >= 0 ? VideoColors.PRESET_NAMES[preset] : R.string.mobile_settings_equalizer_custom);
    }

    private void addPreset(int preset, Bitmap frame) {
        LinearLayout item = new LinearLayout(mContext);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView image = new ImageView(mContext);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setImageBitmap(frame);
        image.setClipToOutline(true);
        image.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(12));
            }
        });
        if (preset != CUSTOM) {
            image.setColorFilter(VideoColors.filter(VideoColors.preset(preset)));
        }
        FrameLayout holder = new FrameLayout(mContext); // room around the picture for the ring
        holder.setPadding(dp(4), dp(4), dp(4), dp(4));
        holder.addView(image, new FrameLayout.LayoutParams(dp(92), dp(56)));
        item.addView(holder, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView label = new TextView(mContext);
        label.setText(preset == CUSTOM ? R.string.mobile_settings_equalizer_custom : VideoColors.PRESET_NAMES[preset]);
        label.setTextSize(12);
        label.setMaxLines(1);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, dp(3), 0, 0);
        item.addView(label, new LinearLayout.LayoutParams(dp(92), ViewGroup.LayoutParams.WRAP_CONTENT));
        item.setFocusable(true);
        item.setOnClickListener(v -> {
            int[] look = preset == CUSTOM ? VideoColors.getCustom(mContext) : VideoColors.preset(preset);
            if (look != null) {
                pick(look);
            }
        });
        mPresets.addView(item);
    }

    private void addSlider(LinearLayout parent, int index) {
        View row = LayoutInflater.from(mContext).inflate(R.layout.item_mobile_equalizer_band, parent, false);
        String name = mContext.getString(VideoColors.SLIDERS[index]);
        ((TextView) row.findViewById(R.id.equalizer_band_frequency)).setText(name);
        mValues[index] = row.findViewById(R.id.equalizer_band_level);
        SeekBar slider = row.findViewById(R.id.equalizer_band_slider);
        slider.setContentDescription(name);
        slider.setMax(200);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    int value = progress - 100;
                    mLook[index] = Math.abs(value) <= 2 ? 0 : value; // the middle is easy to find again
                    VideoColors.set(mContext, mLook, true);
                    showPicked();
                    mOnChange.run();
                }
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        mSliders[index] = slider;
        parent.addView(row);
    }

    private void pick(int[] look) {
        System.arraycopy(look, 0, mLook, 0, mLook.length);
        VideoColors.set(mContext, mLook, false);
        showLook();
        mOnChange.run();
    }

    private void showLook() {
        for (int i = 0; i < mSliders.length; i++) {
            mSliders[i].setProgress(mLook[i] + 100);
        }
        showPicked();
    }

    /** The values, and the picked preset outlined and scrolled into view. */
    private void showPicked() {
        for (int i = 0; i < mValues.length; i++) {
            mValues[i].setText(mLook[i] == 0 ? "0" : String.format(Locale.getDefault(), "%+d", mLook[i]));
        }
        int[] custom = VideoColors.getCustom(mContext);
        View own = mPresets.getChildAt(CUSTOM);
        own.setVisibility(custom != null ? View.VISIBLE : View.GONE);
        if (custom != null) {
            picture(CUSTOM).setColorFilter(VideoColors.filter(custom));
        }
        int preset = VideoColors.indexOf(mLook);
        int picked = preset >= 0 ? preset : CUSTOM;
        if (picked == mPicked) {
            return;
        }
        mPicked = picked;
        for (int i = 0; i <= CUSTOM; i++) {
            boolean on = i == picked;
            mPresets.getChildAt(i).setSelected(on);
            GradientDrawable ring = null;
            if (on) {
                ring = new GradientDrawable();
                ring.setCornerRadius(dp(15)); // of the stroke's middle: the picture's 12 + 2 gap + half the stroke
                ring.setStroke(dp(2), ContextCompat.getColor(mContext, R.color.meetube_accent));
            }
            ((View) picture(i).getParent()).setBackground(ring);
            ((TextView) ((ViewGroup) mPresets.getChildAt(i)).getChildAt(1)).setTextColor(ContextCompat.getColor(mContext,
                    on ? R.color.mobile_color_on_surface : R.color.mobile_color_on_surface_secondary));
        }
        mStrip.post(() -> {
            View item = mPresets.getChildAt(picked);
            mStrip.smoothScrollTo(item.getLeft() - (mStrip.getWidth() - item.getWidth()) / 2, 0);
        });
    }

    private ImageView picture(int preset) {
        ViewGroup item = (ViewGroup) mPresets.getChildAt(preset);
        return (ImageView) ((ViewGroup) item.getChildAt(0)).getChildAt(0);
    }

    private int dp(float value) {
        return Math.round(value * mDp);
    }

    /** No video to show the presets on (opened from Settings): a small landscape with a bit of every colour. */
    private static Bitmap sample() {
        Bitmap bitmap = Bitmap.createBitmap(184, 112, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(0, 0, 0, 90, 0xFF3F86D8, 0xFFF7C59F, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, 184, 112, paint);
        paint.setShader(null);
        paint.setColor(0xFFFFE9A8);
        canvas.drawCircle(136, 42, 13, paint);
        paint.setColor(0xFF6A8F6B);
        canvas.drawOval(60, 62, 240, 180, paint);
        paint.setColor(0xFF3C7A46);
        canvas.drawOval(-60, 72, 130, 190, paint);
        paint.setColor(0xFFD9483B);
        canvas.drawCircle(52, 36, 14, paint);
        paint.setColor(0xFF7A4E2D);
        canvas.drawRect(48, 53, 56, 59, paint);
        return bitmap;
    }
}
