package com.sealease.app.updates

import com.sealease.app.data.ApiJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppUpdatesTest {

    private val release = AppRelease(versionCode = 5, versionName = "1.2.0", minVersionCode = 3, url = "/downloads/sealease.apk",
        sizeBytes = 100, sha256 = "a".repeat(64))

    @Test
    fun `an update is offered only for a newer version, and required below the minimum`() {
        assertEquals(UpdateStatus.UpToDate, updateStatus(5, release))
        assertEquals(UpdateStatus.UpToDate, updateStatus(6, release))
        assertEquals(UpdateStatus.UpToDate, updateStatus(4, null))
        assertEquals(UpdateStatus.Available(release, required = false), updateStatus(4, release))
        assertEquals(UpdateStatus.Available(release, required = false), updateStatus(3, release))
        assertEquals(UpdateStatus.Available(release, required = true), updateStatus(2, release))
    }

    @Test
    fun `the APK address follows the manifest's, with the version against stale caches`() {
        val manifest = "https://www.sealease.in/downloads/android.json"
        assertEquals("https://www.sealease.in/downloads/sealease.apk?v=5", apkUrl(manifest, release))
        assertEquals("https://cdn.sealease.in/app.apk?v=5", apkUrl(manifest, release.copy(url = "https://cdn.sealease.in/app.apk")))
        // Never downgraded to plain HTTP.
        assertNull(apkUrl(manifest, release.copy(url = "http://www.sealease.in/downloads/sealease.apk")))
        assertNull(apkUrl("", release))
    }

    @Test
    fun `the published description reads as the website writes it`() {
        val json = """{"versionCode":2,"versionName":"0.2.0","minVersionCode":1,"url":"/downloads/sealease.apk","sizeBytes":24602520,
            "sha256":"${"b".repeat(64)}","publishedAt":"2026-12-15T10:00:00Z","notes":["Support in the app"],"extra":true}"""
        val read = ApiJson.decodeFromString(AppRelease.serializer(), json)
        assertEquals(2, read.versionCode)
        assertEquals(listOf("Support in the app"), read.notes)
    }
}
