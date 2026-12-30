package com.newtube.mobile.player;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class VideoRendererTest {
    @Test
    public void onlyTheSystemsSurfaceCrashCounts() throws IOException {
        String libgui = "\n\u0012android::SurfaceComposerClient::Transaction::registerSurfaceControlForCallback("
                + "android::sp<android::SurfaceControl> const&)";
        String moved = "\"Aandroid.view.SurfaceView$SurfaceViewPositionUpdateListener.positionChanged\u0000\u00ff";
        assertTrue(isSurfaceCrash(libgui + moved));
        assertFalse(isSurfaceCrash(moved)); // another thread's crash while a surface moved
        assertFalse(isSurfaceCrash("libmpv.so"));
        assertFalse(isSurfaceCrash(""));
    }

    private static boolean isSurfaceCrash(String trace) throws IOException {
        return VideoRenderer.isSurfaceCrash(new ByteArrayInputStream(trace.getBytes(StandardCharsets.ISO_8859_1)));
    }
}
