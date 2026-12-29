package io.github.novicek000.shizutethering

import android.content.Intent
import io.github.novicek000.shizutethering.tether.UsbStatus
import io.github.novicek000.shizutethering.tether.toUsbStatus
import io.github.novicek000.shizutethering.update.Release
import io.github.novicek000.shizutethering.update.isNewer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReleaseTest {
    private fun json(tag: String, asset: String) = """
        {"tag_name": "$tag", "assets": [
          {"name": "notes.txt", "size": 1, "browser_download_url": "https://example.com/n"},
          {"name": "$asset", "size": 42, "digest": "sha256:abc",
           "browser_download_url": "https://example.com/a"}]}
    """

    @Test
    fun `reads a release`() {
        assertEquals(
            Release("1.2.3", "https://example.com/a", 42, "abc"),
            Release.parse(json("v1.2.3", "ShizuTethering-1.2.3.apk")),
        )
    }

    @Test
    fun `ignores releases without an APK or a proper version`() {
        assertNull(Release.parse(json("v1.2.3", "source.zip")))
        assertNull(Release.parse(json("nightly", "app.apk")))
    }

    @Test
    fun `compares versions by number`() {
        assertTrue(isNewer("1.10.0", "1.9.9"))
        assertTrue(isNewer("2.0.0", "1.9.9"))
        assertFalse(isNewer("1.0.0", "1.0.0"))
        assertFalse(isNewer("1.0.9", "1.1.0"))
    }

    @Test
    fun `reads the USB broadcast`() {
        fun usb(vararg on: String) = Intent().apply { on.forEach { putExtra(it, true) } }.toUsbStatus()
        assertEquals(UsbStatus(connected = false, tethering = false), null.toUsbStatus())
        assertEquals(UsbStatus(connected = true, tethering = false), usb("connected", "configured", "mtp"))
        assertEquals(UsbStatus(connected = true, tethering = false), usb("connected", "rndis"))
        assertEquals(UsbStatus(connected = true, tethering = true), usb("connected", "configured", "rndis"))
        assertEquals(UsbStatus(connected = true, tethering = true), usb("connected", "configured", "ncm"))
    }
}
