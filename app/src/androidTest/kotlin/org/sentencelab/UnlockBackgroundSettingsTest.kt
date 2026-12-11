package org.sentencelab

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.sentencelab.unlock.UnlockBackgroundSettings

@RunWith(AndroidJUnit4::class)
class UnlockBackgroundSettingsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun huaweiDetectionIgnoresCaseAndDoesNotMatchOtherManufacturers() {
        assertTrue(UnlockBackgroundSettings.isHuawei("HUAWEI"))
        assertTrue(UnlockBackgroundSettings.isHuawei("Huawei"))
        assertFalse(UnlockBackgroundSettings.isHuawei("Google"))
        assertFalse(UnlockBackgroundSettings.isHuawei("samsung"))
    }

    @Test fun unavailableHuaweiScreenFallsBackToPublicSettings() {
        val intents = UnlockBackgroundSettings.appLaunch(context)
        assertEquals("com.huawei.systemmanager", intents.first().component?.packageName)
        val tried = mutableListOf<Intent>()
        assertTrue(UnlockBackgroundSettings.open(intents) {
            tried += it
            if (it.component != null) throw ActivityNotFoundException()
        })
        assertEquals(2, tried.size)
        assertEquals(Settings.ACTION_BATTERY_SAVER_SETTINGS, tried.last().action)
    }

    @Test fun protectedVendorScreenAndMissingBatteryScreenFallBackToAppDetails() {
        val tried = mutableListOf<Intent>()
        assertTrue(UnlockBackgroundSettings.open(UnlockBackgroundSettings.appLaunch(context)) {
            tried += it
            if (it.component != null) throw SecurityException()
            if (it.action == Settings.ACTION_BATTERY_SAVER_SETTINGS) throw ActivityNotFoundException()
        })
        assertEquals(3, tried.size)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, tried.last().action)
        assertEquals("package:${context.packageName}", tried.last().data.toString())
    }

    @Test fun batteryShortcutOpensTheListNotADirectExemptionRequest() {
        val intents = UnlockBackgroundSettings.batteryOptimization(context)
        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, intents.first().action)
        var launches = 0
        assertTrue(UnlockBackgroundSettings.open(intents) { launches++ })
        assertEquals(1, launches)
    }

    @Test fun noAvailableSettingsScreenReturnsFailureWithoutThrowing() {
        var launches = 0
        val intents = UnlockBackgroundSettings.batteryOptimization(context)
        assertEquals(Settings.ACTION_SETTINGS, intents.last().action)
        assertFalse(UnlockBackgroundSettings.open(intents) {
            launches++
            throw ActivityNotFoundException()
        })
        assertEquals(intents.size, launches)
    }
}
