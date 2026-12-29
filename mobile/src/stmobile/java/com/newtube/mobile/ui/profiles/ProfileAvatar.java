package com.newtube.mobile.ui.profiles;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.liskovsoft.mediaserviceinterfaces.oauth.Account;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.Profiles;
import com.newtube.mobile.ui.signin.OneAccount;

/** MEETUBE(profiles): what a profile looks like everywhere: a face, or its kind's icon, on its colour, and its name. */
public final class ProfileAvatar {
    /** Each runs from the first, top left, to the second. White reads on all of them, in both themes. */
    static final int[][] COLORS = {{0xFF5AA0FF, 0xFF2446E5}, {0xFFFF7A6B, 0xFFD61F3F}, {0xFF35CE78, 0xFF0B7F46},
            {0xFFFFB03A, 0xFFE8540C}, {0xFFBC7BFF, 0xFF6426DC}, {0xFF2BD0C6, 0xFF0A7585}, {0xFFFF7DB8, 0xFFD41C74},
            {0xFF9BB0C1, 0xFF455C6E}};

    private ProfileAvatar() {
    }

    /** The main profile goes by its account's name until it is given one. */
    @NonNull
    public static String name(@NonNull Context context, @NonNull Profiles.Profile profile) {
        if (!profile.name.isEmpty()) {
            return profile.name;
        }
        Account account = account(context, profile);
        String name = account != null ? accountName(account) : "";
        return name.isEmpty() ? context.getString(R.string.profile_main) : name;
    }

    /** The account of the profile, as long as it is signed in on this phone. The one in use may have changed it. */
    @Nullable
    static Account account(Context context, Profiles.Profile profile) {
        boolean inUse = profile.id.equals(Profiles.active(context).id);
        for (Account account : OneAccount.accounts()) {
            if (inUse ? account.isSelected() : Profiles.accountKey(account).equals(profile.account)) {
                return account;
            }
        }
        return null;
    }

    @NonNull
    static String accountName(Account account) {
        String name = account.getName() != null ? account.getName() : account.getEmail();
        return name != null ? name : "";
    }

    /** The account's photo for the main profile, as on the You tab; everyone else is told apart by colour. */
    public static void show(@NonNull Activity activity, @NonNull ImageView view, @NonNull Profiles.Profile profile, int px) {
        Drawable drawn = new BitmapDrawable(activity.getResources(), bitmap(activity, profile, px));
        Account account = profile.isMain() ? account(activity, profile) : null;
        String photo = account != null ? account.getAvatarImageUrl() : null;
        if (photo != null && !photo.isEmpty()) {
            Glide.with(activity).load(photo).circleCrop().placeholder(drawn).error(drawn).into(view);
        } else {
            view.setImageDrawable(drawn);
        }
    }

    @NonNull
    public static Bitmap bitmap(@NonNull Context context, @NonNull Profiles.Profile profile, int px) {
        return bitmap(context, profile.type, profile.color, px);
    }

    static Bitmap bitmap(Context context, int type, int color, int px) {
        Bitmap bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        int[] colors = colors(color);
        paint.setShader(new LinearGradient(px * 0.15f, px * 0.15f, px * 0.85f, px * 0.85f, colors[0], colors[1],
                Shader.TileMode.CLAMP));
        canvas.drawCircle(px / 2f, px / 2f, px / 2f, paint);
        paint.setShader(null);
        int icon = icon(type);
        Drawable drawable = icon != 0 ? ContextCompat.getDrawable(context, icon) : null;
        if (drawable != null) {
            drawable = drawable.mutate();
            drawable.setTint(Color.WHITE);
            int inset = Math.round(px * 0.22f);
            drawable.setBounds(inset, inset, px - inset, px - inset);
            drawable.draw(canvas);
        } else {
            face(canvas, paint, Math.floorMod(color, 3), px);
        }
        return bitmap;
    }

    /** Smiling, winking or laughing, so that two of a colour's neighbours don't look the same. */
    private static void face(Canvas canvas, Paint paint, int mood, float px) {
        paint.setColor(Color.WHITE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(px * 0.055f);
        canvas.drawOval(px * 0.31f, px * 0.34f, px * 0.40f, px * 0.47f, paint);
        if (mood == 1) {
            paint.setStyle(Paint.Style.STROKE);
            canvas.drawArc(px * 0.58f, px * 0.37f, px * 0.71f, px * 0.49f, 200, 140, false, paint);
        } else {
            canvas.drawOval(px * 0.60f, px * 0.34f, px * 0.69f, px * 0.47f, paint);
        }
        if (mood == 2) {
            canvas.drawArc(px * 0.31f, px * 0.42f, px * 0.69f, px * 0.76f, 0, 180, true, paint);
        } else {
            paint.setStyle(Paint.Style.STROKE);
            canvas.drawArc(px * 0.31f, px * 0.36f, px * 0.69f, px * 0.70f, 25, 130, false, paint);
        }
    }

    static int[] colors(int index) {
        return COLORS[Math.floorMod(index, COLORS.length)];
    }

    private static int icon(int type) {
        switch (type) {
            case Profiles.KIDS:
                return R.drawable.ic_profile_kids;
            case Profiles.STUDENT:
                return R.drawable.ic_profile_student;
            case Profiles.INCOGNITO:
                return R.drawable.ic_mobile_incognito;
            default:
                return 0;
        }
    }
}
