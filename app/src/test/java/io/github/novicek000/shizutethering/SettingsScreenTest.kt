package io.github.novicek000.shizutethering

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import io.github.novicek000.shizutethering.access.AccessState
import io.github.novicek000.shizutethering.access.RootStatus
import io.github.novicek000.shizutethering.access.ShizukuStatus
import io.github.novicek000.shizutethering.ui.AppTheme
import io.github.novicek000.shizutethering.ui.SettingsActions
import io.github.novicek000.shizutethering.ui.SettingsScreen
import io.github.novicek000.shizutethering.update.UpdateResult
import io.github.novicek000.shizutethering.update.UpdateStatus
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "pl-w428dp-h1300dp-xhdpi")
class SettingsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val actions = object : SettingsActions {
        override fun requestAccess() { calls += "request" }
        override fun openShizuku() { calls += "shizuku" }
        override fun setMode(mode: AccessMode) { calls += "mode $mode" }
        override fun setWaitMinutes(minutes: Int) { calls += "wait $minutes" }
        override fun setNoTimeLimit(enabled: Boolean) { calls += "no limit $enabled" }
        override fun setAutoUpdate(enabled: Boolean) { calls += "auto $enabled" }
        override fun setUpdateIntervalDays(days: Int) { calls += "interval $days" }
        override fun setToken(token: String) { calls += "token $token" }
        override fun checkForUpdate() { calls += "check" }
    }
    private val ready = AccessState(AccessMode.AUTO, RootStatus.GRANTED, ShizukuStatus.GRANTED)
    private val checked = AppSettings(lastCheckAt = System.currentTimeMillis())

    private fun show(
        settings: AppSettings = checked,
        access: AccessState = ready,
        update: UpdateStatus = UpdateStatus.Idle,
        dark: Boolean = false,
    ) = compose.setContent {
        AppTheme(dark) { SettingsScreen(settings, access, update, "1.0.0", actions) }
    }

    private fun save(name: String) {
        val file = File("build/screenshots/$name.png").apply { parentFile!!.mkdirs() }
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun light() {
        show(checked.copy(hasToken = true))
        compose.onNodeWithText("Root działa").assertIsDisplayed()
        compose.onNodeWithText("Shizuku czeka w zapasie").assertIsDisplayed()
        save("light")
    }

    @Test
    fun dark() {
        show(dark = true)
        save("dark")
    }

    @Test
    fun `without access it offers the next step`() {
        show(
            settings = AppSettings(noTimeLimit = true, autoUpdate = false),
            access = AccessState(shizuku = ShizukuStatus.NOT_GRANTED),
            update = UpdateStatus.Finished(UpdateResult.RateLimited),
        )
        compose.onNodeWithText("Nadaj dostęp").performClick()
        assertEquals(listOf("request"), calls)
        save("no-access")
    }

    @Test
    @Config(qualifiers = "en-w320dp-h1500dp-xhdpi", fontScale = 1.5f)
    fun `small screen with large text`() {
        show()
        compose.onNodeWithText("Root works").assertIsDisplayed()
        save("small-large-text")
    }

    @Test
    fun `controls report changes`() {
        show()
        compose.onNodeWithText("Shizuku").performClick()
        compose.onNodeWithText("Bez limitu czasu").performClick()
        compose.onNodeWithText("Autoaktualizacja").performClick()
        compose.onNodeWithTag("token").performTextInput("ghp_test")
        compose.onNodeWithText("Zapisz").performClick()
        compose.onNodeWithText("Sprawdź teraz").performScrollTo().performClick()
        assertEquals(
            listOf("mode SHIZUKU", "no limit true", "auto false", "token ghp_test", "check"), calls,
        )
    }

    @Test
    fun `cannot check twice at once`() {
        show(update = UpdateStatus.Checking)
        compose.onNodeWithText("Sprawdzanie…").performScrollTo().performClick()
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    @Config(qualifiers = "pl-w360dp-h640dp-xhdpi")
    fun `the outcome of a check scrolls into view`() {
        var update by mutableStateOf<UpdateStatus>(UpdateStatus.Idle)
        compose.setContent {
            AppTheme(false) { SettingsScreen(checked, ready, update, "1.0.0", actions) }
        }
        compose.onNodeWithText("Sprawdź teraz").performScrollTo().performClick()
        update = UpdateStatus.Checking
        compose.waitForIdle()
        update = UpdateStatus.Finished(UpdateResult.UpToDate)
        compose.onNodeWithText("Masz najnowszą wersję").assertIsDisplayed()
        compose.onNodeWithText("Wersja 1.0.0, sprawdzono dzisiaj").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "pl-w360dp-h640dp-xhdpi")
    fun `a scheduled check does not scroll the screen`() {
        var update by mutableStateOf<UpdateStatus>(UpdateStatus.Idle)
        compose.setContent {
            AppTheme(false) { SettingsScreen(checked, ready, update, "1.0.0", actions) }
        }
        update = UpdateStatus.Checking
        compose.waitForIdle()
        update = UpdateStatus.Finished(UpdateResult.NetworkError)
        compose.onNodeWithText("Root działa").assertIsDisplayed()
    }
}
