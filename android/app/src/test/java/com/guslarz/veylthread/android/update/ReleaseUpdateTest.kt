package com.guslarz.veylthread.android.update

import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ReleaseUpdateTest {
    private val asset = JSONObject()
        .put("name", "veylthread-0.10.0.apk")
        .put("state", "uploaded")
        .put("size", 123)
        .put("digest", "sha256:" + "a".repeat(64))
        .put("browser_download_url", "https://github.com/Guslarz/veylthread/releases/download/v0.10.0/veylthread-0.10.0.apk")
    private val release = JSONObject()
        .put("tag_name", "v0.10.0")
        .put("assets", JSONArray().put(asset))

    @Test
    fun selectsNewerStableVersionNumerically() {
        assertEquals("0.10.0", findUpdate(release, releaseVersionCode("v0.9.9")!!)?.version)
        assertNull(findUpdate(release, releaseVersionCode("v0.10.0")!!))
        assertNull(findUpdate(release, releaseVersionCode("v1.0.0")!!))
        assertNull(findUpdate(release.put("prerelease", true), 1))
        assertNull(releaseVersionCode("v00.10.0"))
        assertNull(releaseVersionCode("dev"))
    }

    @Test
    fun rejectsMissingDigestAndUnexpectedUrl() {
        asset.remove("digest")
        assertThrows(IOException::class.java) { findUpdate(release, 1) }
        asset.put("digest", "sha256:" + "a".repeat(64))
        asset.put("browser_download_url", "https://example.com/veylthread-0.10.0.apk")
        assertThrows(IOException::class.java) { findUpdate(release, 1) }
    }
}
