package com.newtube.mobile.car;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.io.FileNotFoundException;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = android.app.Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class CarArtProviderTest {
    private Context mContext;
    private CarArtProvider mProvider;

    @Before
    public void setUp() {
        mContext = RuntimeEnvironment.getApplication();
        mProvider = Robolectric.setupContentProvider(CarArtProvider.class, mContext.getPackageName() + ".carart");
    }

    @Test
    public void isAlbumArt_acceptsOnlyNumericIds() {
        assertTrue(CarArtProvider.isAlbumArt("content://media/external/audio/albumart/12345"));
        assertFalse(CarArtProvider.isAlbumArt("content://media/external/audio/albumart/"));
        assertFalse(CarArtProvider.isAlbumArt("content://media/external/audio/albumart/../secret"));
        assertFalse(CarArtProvider.isAlbumArt("content://media/external/audio/albumart/12?foo=bar"));
        assertFalse(CarArtProvider.isAlbumArt(null));
    }

    @Test
    public void allowed_checksHttpsAndTrustedSuffix() {
        assertTrue(CarArtProvider.allowed(Uri.parse("https://i.ytimg.com/vi/abc/hqdefault.jpg")));
        assertTrue(CarArtProvider.allowed(Uri.parse("https://lh3.googleusercontent.com/abc")));
        assertTrue(CarArtProvider.allowed(Uri.parse("https://yt3.ggpht.com/abc")));
        assertFalse(CarArtProvider.allowed(Uri.parse("http://i.ytimg.com/vi/abc/hqdefault.jpg")));
        assertFalse(CarArtProvider.allowed(Uri.parse("https://evil.example.com/a.jpg")));
        assertFalse(CarArtProvider.allowed(Uri.parse("https://evilytimg.com/a.jpg")));
        assertFalse(CarArtProvider.allowed(null));
    }

    @Test
    public void openFile_rejectsUnsignedAndWriteMode() {
        Uri unsigned = new Uri.Builder().scheme("content").authority(mContext.getPackageName() + ".carart")
                .appendPath("tile").appendPath("ic_meetune_library").appendPath("ff0000-00ff00").build();
        assertThrows(FileNotFoundException.class, () -> mProvider.openFile(unsigned, "r"));

        Uri signed = CarArtProvider.tile(mContext, "ic_meetune_library", 0xFF5A5F6E, 0xFF23262F);
        assertThrows(FileNotFoundException.class, () -> mProvider.openFile(signed, "w"));
    }

    @Test
    public void openFile_acceptsSignedTile() throws Exception {
        Uri signed = CarArtProvider.tile(mContext, "ic_meetune_library", 0xFF5A5F6E, 0xFF23262F);
        try (ParcelFileDescriptor pfd = mProvider.openFile(signed, "r")) {
            assertNotNull(pfd);
        }
    }
}
