package com.luskyle.clockintest

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class AppUpdateTest {
    @get:Rule val folder = TemporaryFolder()
    private val hash = "a".repeat(64)

    private fun release(tag: String, kind: String = "update", draft: Boolean = false): JSONObject {
        val name = "damn-clock-in-${tag.drop(1)}-$kind.apk"
        val asset = JSONObject().put("name", name).put("state", "uploaded")
            .put("browser_download_url", "https://github.com/luskyle/damn-clock-in/releases/download/$tag/$name")
            .put("size", 3).put("digest", "sha256:$hash")
        return JSONObject().put("tag_name", tag).put("prerelease", true).put("draft", draft)
            .put("assets", JSONArray().put(asset))
    }

    @Test fun findsNewestNumericVersionIncludingPrereleasesAndIgnoresDrafts() {
        val data = JSONArray().put(release("v9.0.0", draft = true)).put(release("v0.9.9"))
            .put(release("v0.10.0")).put(release("v0.8.0"))
        val update = requireNotNull(GitHubUpdates.select(data, "0.9.8"))
        assertEquals("0.10.0", update.version)
        assertEquals(hash, update.sha256)
        assertEquals(3L, update.bytes)
        assertNull(GitHubUpdates.select(data, "0.10.0"))
        assertNull(GitHubUpdates.select(data, "0.10.1"))
    }

    @Test fun neverOffersUnsignedTestOrUntrustedAssets() {
        for (kind in listOf("unsigned", "test")) {
            assertThrows(IOException::class.java) {
                GitHubUpdates.select(JSONArray().put(release("v0.10.0", kind)), "0.9.9")
            }
        }
        for ((key, value) in listOf(
            "browser_download_url" to "https://example.com/damn-clock-in-0.10.0-update.apk",
            "digest" to "bad-hash",
            "size" to 0
        )) {
            val release = release("v0.10.0")
            release.getJSONArray("assets").getJSONObject(0).put(key, value)
            assertThrows(IOException::class.java) {
                GitHubUpdates.select(JSONArray().put(release), "0.9.9")
            }
        }
    }

    @Test fun requiresExactSizeAndHash() {
        val file = folder.newFile().apply { writeText("abc") }
        val valid = UpdateAsset("0.10.0", "", 3,
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        verifyDigest(file, valid)
        assertThrows(IOException::class.java) { verifyDigest(file, valid.copy(bytes = 2)) }
        file.writeText("abd")
        assertThrows(IOException::class.java) { verifyDigest(file, valid) }
    }
}
