package br.com.becash.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AppearanceSettingsTest {
    @Test
    fun selectedThemePersistsAcrossSettingsInstances() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = AppearanceSettings(context)
        try {
            settings.setTheme("DARK")
            assertEquals("DARK", AppearanceSettings(context).theme.first())
            settings.setTheme("LIGHT")
            assertEquals("LIGHT", AppearanceSettings(context).theme.first())
        } finally {
            settings.setTheme("SYSTEM")
        }
    }
}
