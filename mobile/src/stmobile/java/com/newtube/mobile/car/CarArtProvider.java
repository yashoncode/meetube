package com.newtube.mobile.car;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.util.Base64;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * MEETUBE(android auto, issue #253): cover art for the car. Android Auto and Android Automotive
 * never fetch a web link themselves; they read a content URI from the app. This serves a YouTube
 * image (and only those hosts: the provider is exported for the car) from a file in the cache,
 * with rounded corners (the car draws covers square), and draws the tiles of the car's own folders.
 */
public final class CarArtProvider extends ContentProvider {

    /** Tile segments come from an exported URI: nothing but a plain name / hex pair may reach a path. */
    private static final Pattern ICON = Pattern.compile("^[A-Za-z0-9_-]+$");
    private static final Pattern COLORS = Pattern.compile("^[0-9A-Fa-f]{1,8}-[0-9A-Fa-f]{1,8}$");
    private static final Pattern ALBUM_ART = Pattern.compile("^content://media/external/audio/albumart/[0-9]+$");
    private static final String HMAC_PREFS = "car_art_hmac";
    private static final String HMAC_KEY = "key";
    private static final String TOKEN_PARAM = "t";
    private static final int MAX_REDIRECTS = 3;
    /** Cover art is small; refuse anything larger instead of filling the cache / OOMing on decode. */
    private static final long MAX_BYTES = 8L * 1024 * 1024;
    private static final int MAX_SIDE = 1024;
    private static final int MAX_CACHE_FILES = 120;
    private static final long MAX_CACHE_BYTES = 24L * 1024 * 1024;

    /** The car-readable URI for a YouTube image link. */
    @NonNull
    public static Uri uri(@NonNull Context context, @NonNull String url) {
        return new Uri.Builder().scheme("content").authority(context.getPackageName() + ".carart")
                .appendPath(url)
                .appendQueryParameter(TOKEN_PARAM, sign(context, "u:" + url))
                .build();
    }

    /** A tile for one of the car's folders: {@code icon} (a white drawable of this app) on a gradient. */
    @NonNull
    public static Uri tile(@NonNull Context context, @NonNull String icon, int from, int to) {
        String colors = Integer.toHexString(from) + "-" + Integer.toHexString(to);
        return new Uri.Builder().scheme("content").authority(context.getPackageName() + ".carart")
                .appendPath("tile").appendPath(icon)
                .appendPath(colors)
                .appendQueryParameter(TOKEN_PARAM, sign(context, "t:" + icon + ":" + colors))
                .build();
    }

    /** A cover of a song on the phone (MeeTune's Phone music): MediaStore's album art, which the car cannot read itself. */
    public static boolean isAlbumArt(@Nullable String url) {
        return url != null && ALBUM_ART.matcher(url).matches();
    }

    static boolean allowed(@Nullable Uri url) {
        if (url != null && isAlbumArt(url.toString())) return true;
        String host = url != null ? url.getHost() : null;
        if (url == null || !"https".equalsIgnoreCase(url.getScheme()) || host == null) {
            return false;
        }
        String lower = host.toLowerCase(Locale.ROOT);
        return lower.endsWith(".googleusercontent.com") || lower.endsWith(".ytimg.com") || lower.endsWith(".ggpht.com");
    }

    private static synchronized byte[] hmacSecret(Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(HMAC_PREFS, Context.MODE_PRIVATE);
        String encoded = prefs.getString(HMAC_KEY, null);
        if (encoded != null) {
            try {
                byte[] decoded = Base64.decode(encoded, Base64.NO_WRAP);
                if (decoded.length == 32) return decoded;
            } catch (IllegalArgumentException ignored) {
            }
        }
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        prefs.edit().putString(HMAC_KEY, Base64.encodeToString(key, Base64.NO_WRAP)).apply();
        return key;
    }

    private static String sign(Context context, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hmacSecret(context), "HmacSHA256"));
            byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return Base64.encodeToString(digest, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
        } catch (Exception e) {
            throw new IllegalStateException("car art hmac failed", e);
        }
    }

    private static boolean verifyToken(Context context, String payload, @Nullable String provided) {
        if (provided == null || provided.isEmpty()) return false;
        byte[] expected = sign(context, payload).getBytes(StandardCharsets.UTF_8);
        byte[] actual = provided.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, actual);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Nullable
    @Override
    public ParcelFileDescriptor openFile(@NonNull Uri uri, @NonNull String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) {
            throw new FileNotFoundException("read-only");
        }
        Context context = getContext();
        if (context == null) {
            throw new FileNotFoundException("no context");
        }
        File dir = new File(context.getCacheDir(), "car_art");
        String token = uri.getQueryParameter(TOKEN_PARAM);
        if (uri.getPathSegments().size() == 3 && "tile".equals(uri.getPathSegments().get(0))) {
            String icon = uri.getPathSegments().get(1);
            String colors = uri.getPathSegments().get(2);
            if (!verifyToken(context, "t:" + icon + ":" + colors, token)) {
                throw new FileNotFoundException("unauthorized");
            }
            return tile(dir, icon, colors);
        }
        String url = uri.getLastPathSegment();
        if (url == null || !verifyToken(context, "u:" + url, token)) {
            throw new FileNotFoundException("unauthorized");
        }
        if (!allowed(Uri.parse(url))) {
            throw new FileNotFoundException("not a YouTube image: " + uri);
        }
        File file = new File(dir, sha256(url) + "_s.png");
        if (!file.exists()) {
            dir.mkdirs();
            // Unique per request: concurrent opens of the same art must not share one .part file.
            File part = new File(dir, file.getName() + "." + UUID.randomUUID() + ".part");
            try {
                HttpURLConnection http = isAlbumArt(url) ? null : openAllowedConnection(url);
                try (InputStream in = http != null ? http.getInputStream()
                        : context.getContentResolver().openInputStream(Uri.parse(url));
                     OutputStream out = new FileOutputStream(part)) {
                    if (in == null) throw new FileNotFoundException("no album art: " + url);
                    if (http != null && http.getContentLengthLong() > MAX_BYTES) {
                        throw new FileNotFoundException("car art too large: " + url);
                    }
                    byte[] buffer = new byte[16 * 1024];
                    long total = 0;
                    for (int n; (n = in.read(buffer)) > 0; ) {
                        total += n;
                        if (total > MAX_BYTES) throw new FileNotFoundException("car art too large: " + url);
                        out.write(buffer, 0, n);
                    }
                } finally {
                    if (http != null) http.disconnect();
                }
                round(part);
                if (!part.renameTo(file) && !file.exists()) {
                    throw new FileNotFoundException("car art: rename failed");
                }
                part.delete();
                trimCache(dir);
            } catch (FileNotFoundException e) {
                part.delete();
                throw e;
            } catch (Exception e) {
                part.delete();
                throw new FileNotFoundException("car art: " + e);
            }
        } else {
            file.setLastModified(System.currentTimeMillis());
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    private static HttpURLConnection openAllowedConnection(String initialUrl) throws IOException {
        String current = initialUrl;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            Uri parsed = Uri.parse(current);
            if (!allowed(parsed)) {
                throw new FileNotFoundException("disallowed image redirect: " + current);
            }
            HttpURLConnection http = (HttpURLConnection) new URL(current).openConnection();
            http.setInstanceFollowRedirects(false);
            http.setConnectTimeout(10_000);
            http.setReadTimeout(10_000);
            int code = http.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String location = http.getHeaderField("Location");
                http.disconnect();
                if (location == null || location.isEmpty() || hop == MAX_REDIRECTS) {
                    throw new FileNotFoundException("too many or empty redirects");
                }
                current = new URL(new URL(current), location).toString();
                continue;
            }
            return http;
        }
        throw new FileNotFoundException("too many redirects");
    }

    private static synchronized void trimCache(File dir) {
        File[] files = dir.listFiles((d, name) -> name.endsWith(".png"));
        if (files == null || files.length == 0) return;
        long total = 0;
        for (File f : files) total += f.length();
        if (files.length <= MAX_CACHE_FILES && total <= MAX_CACHE_BYTES) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        int remaining = files.length;
        for (File f : files) {
            if (remaining <= MAX_CACHE_FILES && total <= MAX_CACHE_BYTES) break;
            long len = f.length();
            if (f.delete()) {
                total -= len;
                remaining--;
            }
        }
    }

    /** The image in {@code file} again, its corners rounded (transparent). Left as it is if it will not decode. */
    private static void round(File file) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / (options.inSampleSize * 2) >= MAX_SIDE) {
            options.inSampleSize *= 2;
        }
        Bitmap cover = BitmapFactory.decodeFile(file.getPath(), options);
        if (cover == null) {
            return;
        }
        Bitmap out = null;
        try {
            // Square first: the car crops a video's 16:9 cover to its middle, which would cut the corners off.
            int side = Math.min(cover.getWidth(), cover.getHeight());
            out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
            BitmapShader shader = new BitmapShader(cover, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix middle = new Matrix();
            middle.setTranslate(-(cover.getWidth() - side) / 2f, -(cover.getHeight() - side) / 2f);
            shader.setLocalMatrix(middle);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setShader(shader);
            float radius = side * 0.08f;
            new Canvas(out).drawRoundRect(new RectF(0, 0, side, side), radius, radius, paint);
            try (OutputStream stream = new FileOutputStream(file)) {
                out.compress(Bitmap.CompressFormat.PNG, 100, stream);
            }
        } finally {
            cover.recycle();
            if (out != null) out.recycle();
        }
    }

    /** Draws (once) a folder tile: a rounded gradient with a soft light at the top and the icon in the middle. */
    private ParcelFileDescriptor tile(File dir, String icon, String colors) throws FileNotFoundException {
        // Exported provider: a decoded %2F in a segment must never become a path separator.
        if (!ICON.matcher(icon).matches() || !COLORS.matcher(colors).matches()) {
            throw new FileNotFoundException("no such tile: " + icon);
        }
        String[] pair = colors.split("-");
        int id = icon.startsWith("ic_") ? getContext().getResources().getIdentifier(icon, "drawable",
                getContext().getPackageName()) : 0;
        Drawable drawable = id != 0 ? ContextCompat.getDrawable(getContext(), id) : null;
        if (drawable == null || pair.length != 2) {
            throw new FileNotFoundException("no such tile: " + icon);
        }
        File file = new File(dir, "tile_" + icon + "_" + colors + ".png");
        if (!inside(dir, file)) {
            throw new FileNotFoundException("no such tile: " + icon);
        }
        if (!file.exists()) {
            int size = 384;
            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            try {
                Canvas canvas = new Canvas(out);
                RectF box = new RectF(0, 0, size, size);
                Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                paint.setShader(new LinearGradient(0, 0, size, size, (int) Long.parseLong(pair[0], 16),
                        (int) Long.parseLong(pair[1], 16), Shader.TileMode.CLAMP));
                canvas.drawRoundRect(box, size * 0.08f, size * 0.08f, paint);
                paint.setShader(new RadialGradient(size * 0.25f, 0, size * 0.9f, Color.argb(70, 255, 255, 255),
                        Color.TRANSPARENT, Shader.TileMode.CLAMP));
                canvas.drawRoundRect(box, size * 0.08f, size * 0.08f, paint);
                int inset = size * 3 / 10;
                drawable.setBounds(inset, inset, size - inset, size - inset);
                drawable.draw(canvas);
                dir.mkdirs();
                File part = new File(dir, file.getName() + "." + UUID.randomUUID() + ".part");
                try (OutputStream stream = new FileOutputStream(part)) {
                    out.compress(Bitmap.CompressFormat.PNG, 100, stream);
                } catch (Exception e) {
                    part.delete();
                    throw new FileNotFoundException("car tile: " + e);
                }
                if (!part.renameTo(file) && !file.exists()) {
                    part.delete();
                    throw new FileNotFoundException("car tile: rename failed");
                }
                part.delete();
                trimCache(dir);
            } finally {
                out.recycle();
            }
        } else {
            file.setLastModified(System.currentTimeMillis());
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    /** Defence in depth behind the segment regexes: the file must stay inside the art dir. */
    private static boolean inside(File dir, File file) {
        try {
            String base = dir.getCanonicalPath();
            return file.getCanonicalPath().startsWith(base + File.separator);
        } catch (Exception e) {
            return false;
        }
    }

    private static String sha256(String value) throws FileNotFoundException {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) hex.append(String.format(Locale.ROOT, "%02x", b));
            return hex.toString();
        } catch (Exception e) {
            throw new FileNotFoundException("car art: " + e);
        }
    }

    @Nullable
    @Override
    public String getType(@NonNull Uri uri) {
        return "image/*";
    }

    @Nullable
    @Override
    public Cursor query(@NonNull Uri uri, @Nullable String[] projection, @Nullable String selection,
                        @Nullable String[] selectionArgs, @Nullable String sortOrder) {
        return null;
    }

    @Nullable
    @Override
    public Uri insert(@NonNull Uri uri, @Nullable ContentValues values) {
        return null;
    }

    @Override
    public int delete(@NonNull Uri uri, @Nullable String selection, @Nullable String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(@NonNull Uri uri, @Nullable ContentValues values, @Nullable String selection,
                      @Nullable String[] selectionArgs) {
        return 0;
    }
}
