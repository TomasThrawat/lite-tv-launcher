package dev.lite.launcher

import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Smoke test that boots [LauncherActivity] on a device or emulator and checks
 * that the basic UI scaffolding is laid out.
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class LauncherSmokeTest {

    @Test
    fun boots_andHasContentView() {
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            // Wait for the main looper to drain and the activity to resume.
            getInstrumentation().waitForIdleSync()

            scenario.onActivity { a ->
                assertNotNull("LauncherActivity should be created", a)
                val root: View = a.findViewById(android.R.id.content)
                assertNotNull("content view present", root)
                // The initial measure and layout passes should be complete.
                assertTrue(
                    "content view laid out (width > 0)",
                    root.width > 0
                )
                assertTrue(
                    "content view laid out (height > 0)",
                    root.height > 0
                )
            }
        }
    }
}
