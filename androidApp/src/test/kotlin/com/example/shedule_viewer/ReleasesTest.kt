package com.example.shedule_viewer.update

import kotlin.test.*

class ReleasesTest {
    private fun payload(tag: String = "v1.10.0") = """
        {"draft":false,"prerelease":false,"tag_name":"$tag","assets":[
            {"name":"notes.txt"},
            {"name":"androidApp-release.apk","size":17720312,
             "digest":"sha256:${"a".repeat(64)}",
             "browser_download_url":"https://github.com/IPodymov/schedule_viewer_mobile/releases/download/$tag/androidApp-release.apk"}
        ]}
    """.trimIndent()

    @Test fun comparesNumericVersions() {
        assertEquals("1.10.0", latestRelease(payload(), "1.9.9")?.version)
        assertNull(latestRelease(payload("v1.0.0"), "1.0"))
        assertNull(latestRelease(payload(), "2.0.0"))
    }

    @Test fun ignoresUnpublishedBuilds() {
        assertNull(latestRelease(payload().replace("false", "true"), "1.0"))
        assertNull(latestRelease(payload().replace("prerelease\":false", "prerelease\":true"), "1.0"))
    }

    @Test fun rejectsInvalidAssets() {
        for (invalid in listOf(
            payload().replace("github.com", "example.org"),
            payload().replace("sha256:", "missing:"),
            payload().replace("17720312", "0")
        )) assertFails { latestRelease(invalid, "1.0") }
    }
}
