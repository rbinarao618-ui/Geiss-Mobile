package com.example

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.FirebaseApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("GeissDrop", appName)
    }

    @Test
    fun `firebase app and app check initialize cleanly with launch intent`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            putExtra("FIREBASE_APPCHECK_DEBUG_TOKEN", "00000000-0000-0000-0000-000000000001")
        }
        val ok = configureAppCheck(context, launchIntent)
        assertTrue("configureAppCheck should succeed", ok)
        assertFalse("FirebaseApp should be initialized", FirebaseApp.getApps(context).isEmpty())

        val activity = Robolectric.buildActivity(MainActivity::class.java, launchIntent)
            .create()
            .get()
        assertEquals("GeissDrop", activity.getString(R.string.app_name))
    }
}
