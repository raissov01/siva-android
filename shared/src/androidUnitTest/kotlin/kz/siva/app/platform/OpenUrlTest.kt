package kz.siva.app.platform

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** openUrl gets server and user content (club join links, announcement URLs): only the safe schemes leave the app */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class OpenUrlTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val actions = AndroidPlatformActions(app)

    @Test fun unsafeSchemesStartNothing() {
        for (u in listOf("intent://x#Intent;scheme=x;end", "file:///sdcard/a.pdf", "content://x/y", "javascript:alert(1)", "market://details?id=x", "https://a:b@evil.tld/")) {
            actions.openUrl(u)
            assertNull(u, shadowOf(app).nextStartedActivity)
        }
    }

    @Test fun safeSchemesOpen() {
        for (u in listOf("https://t.me/x", "tel:+77001234567", "mailto:a@b.kz")) {
            actions.openUrl(u)
            val i = shadowOf(app).nextStartedActivity
            assertEquals(Intent.ACTION_VIEW, i.action)
            assertEquals(u, i.dataString)
        }
    }
}
