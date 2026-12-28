package com.example.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    @Test
    fun compareSemver_ordersVersionsAndPrereleasesCorrectly() {
        assertTrue(AppUpdater.compareSemver("2.0.0", "1.0") > 0)
        assertTrue(AppUpdater.compareSemver("2.0.1", "2.0.0") > 0)
        assertTrue(AppUpdater.compareSemver("2.10.0", "2.2.0") > 0)
        assertEquals(0, AppUpdater.compareSemver("2.0.0", "2.0"))
        assertTrue(AppUpdater.compareSemver("2.0.0", "2.0.0-beta.1") > 0)
    }

    @Test
    fun findLatestRelease_picksHighestMatchingNonDraftTagAndExtractsSha256() {
        val sha = "a".repeat(64)
        val json = """
            [
              {
                "tag_name": "sightline-v2.0.3",
                "name": "Sightline v2.0.3",
                "draft": false,
                "prerelease": false,
                "body": "Other app",
                "html_url": "https://example.com/s",
                "assets": [{"name": "Sightline-v2.0.3.apk", "browser_download_url": "https://example.com/s.apk", "size": 1000}]
              },
              {
                "tag_name": "dwarf-eq-guide-v1.0",
                "name": "Dwarf EQ Guide v1.0",
                "draft": false,
                "prerelease": false,
                "body": "Initial",
                "html_url": "https://example.com/1",
                "assets": [{"name": "Dwarf-EQ-Guide-v1.0.apk", "browser_download_url": "https://example.com/1.apk", "size": 500000}]
              },
              {
                "tag_name": "dwarf-eq-guide-v2.0.0",
                "name": "Dwarf EQ Guide v2.0.0",
                "draft": false,
                "prerelease": false,
                "body": "Release notes\nSHA-256: `$sha`",
                "html_url": "https://example.com/2",
                "assets": [{"name": "Dwarf-EQ-Guide-v2.0.0.apk", "browser_download_url": "https://example.com/2.apk", "size": 900000}]
              },
              {
                "tag_name": "dwarf-eq-guide-v3.0.0",
                "name": "Draft",
                "draft": true,
                "prerelease": false,
                "body": "",
                "html_url": "https://example.com/3",
                "assets": [{"name": "Dwarf-EQ-Guide-v3.0.0.apk", "browser_download_url": "https://example.com/3.apk", "size": 900000}]
              }
            ]
        """.trimIndent()

        val latest = AppUpdater.findLatestRelease(json, "dwarf-eq-guide-v")
        assertNotNull(latest)
        assertEquals("2.0.0", latest!!.versionName)
        assertEquals("https://example.com/2.apk", latest.apkDownloadUrl)
        assertEquals(sha, latest.expectedSha256)
    }

    @Test
    fun findLatestRelease_returnsNullWhenNoMatchingTags() {
        assertNull(AppUpdater.findLatestRelease("[]", "dwarf-eq-guide-v"))
    }
}
