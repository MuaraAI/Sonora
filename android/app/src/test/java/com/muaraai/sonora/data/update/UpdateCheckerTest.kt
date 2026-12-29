package com.muaraai.sonora.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun isNewerVersion_comparesSemverProperly() {
        assertTrue(UpdateVersionRules.isNewerVersion("0.0.1", "v0.0.2"))
        assertTrue(UpdateVersionRules.isNewerVersion("0.0.1", "0.1.0"))
        assertTrue(UpdateVersionRules.isNewerVersion("0.9.9", "1.0.0"))
        assertFalse(UpdateVersionRules.isNewerVersion("0.0.1", "v0.0.1"))
        assertFalse(UpdateVersionRules.isNewerVersion("0.1.0", "0.0.9"))
        assertFalse(UpdateVersionRules.isNewerVersion("0.0.1", "not-a-version"))
    }

    @Test
    fun isAllowedGitHubUrl_blocksNonHttpsAndUntrustedHosts() {
        assertTrue(UpdateVersionRules.isAllowedGitHubUrl("https://github.com/MuaraAI/Sonora/releases/download/v0.0.2/app.apk"))
        assertTrue(UpdateVersionRules.isAllowedGitHubUrl("https://objects.githubusercontent.com/abc/app.apk"))
        assertFalse(UpdateVersionRules.isAllowedGitHubUrl("http://github.com/MuaraAI/Sonora/releases/download/v0.0.2/app.apk"))
        assertFalse(UpdateVersionRules.isAllowedGitHubUrl("https://evil.example/app.apk"))
    }

    @Test
    fun pickApkAsset_prefersMatchingAbi() {
        val assets = listOf(
            GitHubAsset("sonora-x86_64.apk", "https://github.com/MuaraAI/Sonora/releases/download/v0.0.2/sonora-x86_64.apk"),
            GitHubAsset("sonora-arm64-v8a.apk", "https://github.com/MuaraAI/Sonora/releases/download/v0.0.2/sonora-arm64-v8a.apk")
        )
        val picked = UpdateVersionRules.pickApkAsset(assets, arrayOf("arm64-v8a", "armeabi-v7a"))
        assertEquals("sonora-arm64-v8a.apk", picked?.name)
    }

    @Test
    fun parseReleaseJson_handlesNullBodyAndOptionalFields() {
        val raw = """
            {
              "tag_name": "v0.0.17",
              "name": null,
              "body": null,
              "html_url": null,
              "assets": []
            }
        """.trimIndent()
        val parsed = UpdateChecker.parseReleaseJson(raw)
        assertEquals("v0.0.17", parsed.tagName)
        assertEquals(null, parsed.body)
        assertEquals(null, parsed.name)
        assertEquals(null, parsed.htmlUrl)
    }
}
