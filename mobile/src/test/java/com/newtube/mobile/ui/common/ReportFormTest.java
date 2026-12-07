package com.newtube.mobile.ui.common;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

@RunWith(RobolectricTestRunner.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
public class ReportFormTest {
    private static final ReportForm.Details PHONE = new ReportForm.Details("3.7.0", "vivo V2404, Android 16", "Yes", "Wi-Fi");

    @Test
    public void bugFillsTheBugTemplateFields() {
        String url = new ReportForm.Report(true, "", "It stopped", "https://youtu.be/x", PHONE).url();
        assertTrue(url.contains("template=1-bug_report.yml"));
        assertTrue(url.contains("title=%5BBug%5D%3A%20It%20stopped"));
        assertTrue(url.contains("what-happened=It%20stopped"));
        assertTrue(url.contains("app-version=3.7.0"));
        assertTrue(url.contains("signed-in=Yes"));
        assertTrue(url.contains("video="));
    }

    @Test
    public void ideaWithoutPhoneDetailsSendsNoDevice() {
        String url = new ReportForm.Report(false, "Dark mode", "Please", "", null).url();
        assertTrue(url.contains("template=2-feature-request.yml"));
        assertTrue(url.contains("what=Please"));
        assertFalse(url.contains("V2404"));
    }
}
