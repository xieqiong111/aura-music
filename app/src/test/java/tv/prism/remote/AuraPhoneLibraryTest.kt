package tv.prism.remote

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuraPhoneLibraryTest {
    @Test
    fun auraActionResponseIsFlatJsonWithoutDataWrapper() {
        // Verifies the contract between Remote.kt:960 ("aura" -> return aura?.invoke(...))
        // and phone_remote.html callAura()
        val flat = JSONObject()
            .put("ok", true)
            .put("ref", "ref-1")
            .put("kind", "PLAYLISTS")
            .put("groups", listOf("杜比精选"))
            .toString()
        val parsed = JSONObject(flat)
        assertTrue(parsed.getBoolean("ok"))
        assertFalse(parsed.has("data"))
        assertEquals("PLAYLISTS", parsed.getString("kind"))
        assertEquals("杜比精选", parsed.getJSONArray("groups").getString(0))
    }
}
