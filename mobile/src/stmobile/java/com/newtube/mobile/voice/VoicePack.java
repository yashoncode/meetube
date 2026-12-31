package com.newtube.mobile.voice;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.tv.R;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.LongPredicate;
import java.util.zip.GZIPInputStream;

/**
 * MEETUBE(offline voice search): the languages of {@link TinyAsr}, one file for one or a few of them, downloaded when
 * one is turned on and deleted when the last of the file's is turned off. They come from tinyasr's own repository at
 * one fixed commit, and only the exact files listed here are taken.
 */
public final class VoicePack {
    private static final String TAG = "VoicePack";
    private static final String BASE =
            "https://raw.githubusercontent.com/dkaraush/tinyasr/c2e03f26442ab2e4b9e14c3919a85eede2f86d84/models/";
    private static final String KEY_ON = "voice_languages";
    private static final String KEY_LAST = "voice_language_last";

    private static final class Pack {
        final String file;
        final long size;
        final String sha1;
        final String[] languages;

        /** {@code size} and {@code sha1} (git's blob hash) are of the packed file. */
        Pack(String file, long size, String sha1, String languages) {
            this.file = file;
            this.size = size;
            this.sha1 = sha1;
            this.languages = languages.split(" ");
        }
    }

    /** Hears where there is speech at all. */
    private static final Pack VAD = new Pack("silero_vad.onnx", 1936861, "a7c248644718ed29544de783889463a292995045", "");
    /** Tells the languages apart. */
    private static final Pack LID = new Pack("tinylid.bin", 3878012, "80dfd7679551ab9c2e8e4319e77810aeadea3dd8", "");
    private static final Pack[] PACKS = {
            new Pack("am.tzf", 36730123, "16a7dd25be899759c681947841406842d7687f32", "am"),
            new Pack("ar.tzf", 31288207, "e5b5af55e1ffcb6a8810ac80c3f84070c519e02d", "ar"),
            new Pack("be.tzf", 36771925, "4511fad2161cfce94c09f848f9a7ce9930f0c2af", "be"),
            new Pack("bg-sr-hr-bs-sl-mk.tzf", 36792926, "b9ac452fb4267758da0232cb4420d6fa2fa7e804", "bg sr hr bs sl mk"),
            new Pack("bn.tzf", 35834382, "ee34ebaeaf5d2688142e9a1fb9daab21744f19a0", "bn"),
            new Pack("el.tzf", 35845004, "5818dac493899ecc51719473660717419e3ff072", "el"),
            new Pack("en-es-it-pt.tzf", 32201841, "fa7fd4dd5521159511303a93b307cef17dfbd7b7", "en es it pt"),
            new Pack("en-km.tzf", 30127841, "d27d2c9df9ecf6fdb60a7a4f5a08e22a402c2264", "km"),
            new Pack("en-ru-uk.tzf", 33400935, "b3c9fc7d8f0270eaeae847dfb85d43e81450308f", "ru uk"),
            new Pack("fa.tzf", 35815700, "548616f1c77cf1bc24e23b851b1d4f83310f2871", "fa"),
            new Pack("fr-de.tzf", 32274593, "12ade73014b8d33d2b7b12fa23b8e8fd5e9180e0", "fr de"),
            new Pack("gu-bn-pa-si-or-as.tzf", 38290793, "55dd275c1bdfaf5ed1d01f5681bac8d145a0c1f2", "gu pa si or as"),
            new Pack("he.tzf", 37799563, "31950e1a4d12af7f8964f91aefaf7d0b8449eb45", "he"),
            new Pack("hi-mr-ur.tzf", 31845599, "27176a4e7ca0cb5f1b4fe709a5c60c257c372aeb", "hi mr ur"),
            new Pack("hu-fi-et.tzf", 37774766, "06470ed242f8447ce4fbd9ff5474ab6a1bc18161", "hu fi et"),
            new Pack("id-ms.tzf", 31307751, "e62b09365ba24bfeb475a8704dd6c37104669bf6", "id ms"),
            new Pack("ja.tzf", 38764152, "72c82e4d2acc91d8a00adabec8f50d2e7c1266e4", "ja"),
            new Pack("ka-hy.tzf", 36813389, "912d07579523bce90740b97f6c34507873ecd3dd", "ka hy"),
            new Pack("kk-ky.tzf", 37766871, "2c7ee4f5d434a94861f4b47bc2fa406a59605ee1", "kk ky"),
            new Pack("ko.tzf", 37771646, "f9bdfb76ffc02fc10a2ae16b1b759f62f5679b08", "ko"),
            new Pack("ku.tzf", 36787172, "de6b8d4792a4e1aaaba0ccf8cc228ff0fa72f65a", "ku-Kurmanji ku-Sorani"),
            new Pack("lt-lv.tzf", 36807639, "86b59bf69fd4cba0d93dbf651f8c6f20320f57d8", "lt lv"),
            new Pack("mn.tzf", 36715471, "a41a44c3da359041fa0ba9e0a9220cd4bd11a799", "mn"),
            new Pack("my.tzf", 35838550, "43675ed1906ef782fd3e6638925d9512b7a50d9a", "my"),
            new Pack("nl-sv-no-da-is-af.tzf", 38278216, "3899856af968762647f00c6d296a93497e87b93b", "nl sv no da is af"),
            new Pack("pl-cs-sk.tzf", 31813790, "793fdfaa21522e330f0e2d62b8bd8154be4d40df", "pl cs sk"),
            new Pack("ro-sq.tzf", 36809390, "46092b338d97dc2892daa5025f33ea5ce5cccf6c", "ro sq"),
            new Pack("ta-te-kn-ml.tzf", 38749394, "023013fca051f4992c716fc187a42eb3ffd15deb", "ta te kn ml"),
            new Pack("tg.tzf", 36742404, "4890e8659d226ac50c34392eb592f522c1387aa7", "tg"),
            new Pack("th-lo.tzf", 36804890, "63c26a1290c918b402e7cb198f3a9e934bc73ff5", "th lo"),
            new Pack("tk.tzf", 36778359, "4747052681da3087fc354083ac8924fad98e2e24", "tk"),
            new Pack("tr-az.tzf", 31313514, "1aaa2c366bd33dc6d269f126d5704a2b4aecc2c7", "tr az"),
            new Pack("tt-ba.tzf", 37754690, "a1416247f9cfb009222f5ae4fe6ee2463b132fdb", "tt ba"),
            new Pack("uz.tzf", 34192850, "c401f86636f691edb358866ac1deafed68cc812f", "uz-Latn uz-Cyrl"),
            new Pack("vi.tzf", 36794081, "eeb9ddeb0ea627bf6e808eb1381d3c5a2d6fd790", "vi"),
            new Pack("yue.tzf", 39728127, "072482a3ba57013df0d1028769ff7af8dfa1e42d", "yue"),
            new Pack("zh.tzf", 37248441, "ba43ae0609a817720c61a403bf7f7dd3039740b4", "zh"),
    };

    /** The languages being downloaded or waiting for it. */
    private static final Set<String> sWaiting = ConcurrentHashMap.newKeySet();
    private static final Executor sWorker = Executors.newSingleThreadExecutor(r -> new Thread(r, TAG));
    private static final Handler sMain = new Handler(Looper.getMainLooper());
    @Nullable private static volatile String sLoading;
    private static volatile int sPercent;
    /** The open Settings page, told of progress. */
    @Nullable private static volatile Runnable sWatcher;

    private VoicePack() {
    }

    public static void watch(@Nullable Runnable watcher) {
        sWatcher = watcher;
    }

    /** All it knows: the phone's own languages first, then by name. */
    @NonNull
    public static List<String> languages(@NonNull Context context) {
        List<String> all = new ArrayList<>();
        for (Pack pack : PACKS) Collections.addAll(all, pack.languages);
        Collator order = Collator.getInstance();
        all.sort((a, b) -> order.compare(name(context, a), name(context, b)));
        android.os.LocaleList phone = android.content.res.Resources.getSystem().getConfiguration().getLocales();
        for (int i = phone.size() - 1; i >= 0; i--) {
            String mine = phone.get(i).toLanguageTag().split("-")[0];
            List<String> own = new ArrayList<>();
            for (String lang : all) if (lang.split("-")[0].equals(mine)) own.add(lang);
            all.removeAll(own);
            all.addAll(0, own);
        }
        return all;
    }

    @NonNull
    public static String name(@NonNull Context context, @NonNull String lang) {
        Locale shown = context.getResources().getConfiguration().getLocales().get(0);
        String name = lang.startsWith("ku-")
                ? new Locale("ku").getDisplayLanguage(shown) + " (" + lang.substring(3) + ")" // two languages, no code each in Android
                : Locale.forLanguageTag(lang).getDisplayName(shown);
        return name.isEmpty() ? lang : name.substring(0, 1).toUpperCase(shown) + name.substring(1);
    }

    public static int megabytes(@NonNull String lang) {
        return Math.round(pack(lang).size / 1e6f);
    }

    /** Turned on, whether or not its file is in yet. */
    public static boolean isOn(@NonNull Context context, @NonNull String lang) {
        return sWaiting.contains(lang) || isReady(context, lang);
    }

    public static boolean isReady(@NonNull Context context, @NonNull String lang) {
        return on(context).contains(lang) && file(context, pack(lang)).isFile();
    }

    /** Its download in percent; 0 while it waits for another's, -1 when there is none. */
    public static int percent(@NonNull String lang) {
        return !sWaiting.contains(lang) ? -1 : lang.equals(sLoading) ? sPercent : 0;
    }

    /** The languages to listen for, the one heard last first. */
    @NonNull
    public static List<String> ready(@NonNull Context context) {
        List<String> ready = new ArrayList<>();
        if (!TinyAsr.supported(context) || !file(context, VAD).isFile()) return ready;
        for (String lang : languages(context)) if (isReady(context, lang)) ready.add(lang);
        String last = prefs(context).getString(KEY_LAST, null);
        if (ready.remove(last)) ready.add(0, last);
        return ready;
    }

    public static void setLast(@NonNull Context context, @NonNull String lang) {
        prefs(context).edit().putString(KEY_LAST, lang).apply();
    }

    @NonNull
    public static File model(@NonNull Context context, @NonNull String lang) {
        return file(context, pack(lang));
    }

    @NonNull
    public static File vad(@NonNull Context context) {
        return file(context, VAD);
    }

    /** Tells which language is spoken. */
    @NonNull
    public static File detector(@NonNull Context context) {
        return file(context, LID);
    }

    public static void set(@NonNull Context context, @NonNull String lang, boolean on) {
        Context app = context.getApplicationContext();
        if (on && sWaiting.add(lang)) {
            sWorker.execute(() -> download(app, lang));
        } else if (!on) {
            sWaiting.remove(lang); // stops its download
            save(app, lang, false);
            sWorker.execute(() -> deleteUnused(app));
        }
    }

    private static void download(Context context, String lang) {
        if (!sWaiting.contains(lang)) return; // turned off again
        sPercent = 0;
        sLoading = lang;
        changed();
        try {
            List<Pack> missing = new ArrayList<>();
            long total = 0;
            for (Pack pack : new Pack[] {VAD, LID, pack(lang)}) {
                if (file(context, pack).isFile()) continue;
                missing.add(pack);
                total += pack.size;
            }
            long done = 0;
            for (Pack pack : missing) {
                fetch(context, lang, pack, done, total);
                done += pack.size;
            }
            if (sWaiting.contains(lang)) save(context, lang, true);
        } catch (IOException | GeneralSecurityException e) {
            Log.w(TAG, "could not get " + lang, e);
            if (sWaiting.contains(lang)) {
                sMain.post(() -> Toast.makeText(context, R.string.voice_offline_failed, Toast.LENGTH_LONG).show());
            }
        } finally {
            sLoading = null;
            sWaiting.remove(lang);
            deleteUnused(context);
            changed();
        }
    }

    private static void fetch(Context context, String lang, Pack pack, long before, long total)
            throws IOException, GeneralSecurityException {
        File target = file(context, pack);
        File part = new File(target.getPath() + ".part");
        if (!target.getParentFile().isDirectory() && !target.getParentFile().mkdirs()) throw new IOException("no folder");
        HttpURLConnection connection = (HttpURLConnection) new URL(BASE + pack.file + ".gz").openConnection();
        try {
            connection.setConnectTimeout(20_000);
            connection.setReadTimeout(20_000);
            connection.setRequestProperty("Accept-Encoding", "identity"); // the file itself is the gzip
            if (connection.getResponseCode() != 200) throw new IOException("HTTP " + connection.getResponseCode());
            unpack(connection.getInputStream(), part, pack.size, pack.sha1, got -> {
                int percent = (int) (100 * (before + got) / total);
                if (percent != sPercent) {
                    sPercent = percent;
                    changed();
                }
                return sWaiting.contains(lang);
            });
            if (!part.renameTo(target)) throw new IOException("could not keep " + target);
        } finally {
            connection.disconnect();
            part.delete();
        }
    }

    /** Unpacks {@code in} to {@code out} on the way; throws unless it was exactly the file with this size and hash. */
    static void unpack(InputStream in, File out, long size, String sha1, LongPredicate goOn)
            throws IOException, GeneralSecurityException {
        MessageDigest digest = blobDigest(size);
        long[] got = {0};
        InputStream checked = new FilterInputStream(in) {
            @Override
            public int read() throws IOException {
                byte[] one = new byte[1];
                return read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
            }

            @Override
            public int read(byte[] buffer, int offset, int length) throws IOException {
                int n = super.read(buffer, offset, length);
                if (n > 0) {
                    got[0] += n;
                    if (got[0] > size) throw new IOException("too large");
                    digest.update(buffer, offset, n);
                    if (!goOn.test(got[0])) throw new IOException("turned off");
                }
                return n;
            }
        };
        byte[] buffer = new byte[64 * 1024];
        try (InputStream unpacked = new GZIPInputStream(checked, buffer.length); OutputStream file = new FileOutputStream(out)) {
            for (int n; (n = unpacked.read(buffer)) >= 0; ) file.write(buffer, 0, n);
            while (checked.read(buffer, 0, buffer.length) >= 0) { // to its end, for the hash
            }
        }
        if (got[0] != size || !hex(digest.digest()).equals(sha1)) throw new IOException("not the expected file");
    }

    static String blobSha1(byte[] file) throws GeneralSecurityException {
        return hex(blobDigest(file.length).digest(file));
    }

    private static MessageDigest blobDigest(long size) throws GeneralSecurityException {
        MessageDigest digest = MessageDigest.getInstance("SHA-1");
        digest.update(("blob " + size + "\0").getBytes(StandardCharsets.US_ASCII));
        return digest;
    }

    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder();
        for (byte b : bytes) out.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
        return out.toString();
    }

    /** On the worker: files of languages that are off, and what a killed download left. */
    private static void deleteUnused(Context context) {
        Set<String> needed = new HashSet<>();
        for (String lang : on(context)) needed.add(pack(lang).file);
        for (String lang : sWaiting) needed.add(pack(lang).file);
        if (!needed.isEmpty()) Collections.addAll(needed, VAD.file, LID.file);
        File[] files = folder(context).listFiles();
        if (files == null) return;
        for (File file : files) {
            if (!needed.contains(file.getName()) && !file.delete()) Log.w(TAG, "could not delete " + file);
        }
    }

    private static void changed() {
        sMain.post(() -> {
            Runnable watcher = sWatcher;
            if (watcher != null) watcher.run();
        });
    }

    private static Pack pack(String lang) {
        for (Pack pack : PACKS) {
            for (String known : pack.languages) if (known.equals(lang)) return pack;
        }
        throw new IllegalArgumentException(lang);
    }

    private static Set<String> on(Context context) {
        return prefs(context).getStringSet(KEY_ON, Collections.emptySet());
    }

    private static synchronized void save(Context context, String lang, boolean on) {
        Set<String> langs = new HashSet<>(on(context));
        if (on ? langs.add(lang) : langs.remove(lang)) prefs(context).edit().putStringSet(KEY_ON, langs).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("meetube_app", Context.MODE_PRIVATE);
    }

    private static File folder(Context context) {
        return new File(context.getFilesDir(), "voice");
    }

    private static File file(Context context, Pack pack) {
        return new File(folder(context), pack.file);
    }
}
