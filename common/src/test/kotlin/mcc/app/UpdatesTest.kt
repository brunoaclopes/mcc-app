package mcc.app

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdatesTest {
    private fun release(name: String, assets: List<String>, pre: Boolean = false) = """
        {"tag_name":"v0.14.0","name":"$name","draft":false,"prerelease":$pre,
         "html_url":"https://github.com/brunoaclopes/mcc-app/releases/tag/v0.14.0",
         "assets":[${assets.joinToString(",") { "{\"name\":\"$it\",\"size\":1}" }}]}"""

    @Test fun machineVersionComesFromTheApkName() {
        val r = Updates.parse(release("v0.14.0 · phone 0.12.0 · machine 1.10.0", listOf("mcc-phone-0.12.0.apk", "mcc-machine-1.10.0.apk", "SHA256SUMS.txt")))!!
        assertEquals("v0.14.0", r.tag)
        assertEquals("1.10.0", r.machineVersion)
        assertEquals("https://github.com/brunoaclopes/mcc-app/releases/tag/v0.14.0", r.url)
        assertEquals(r, Updates.Release.decode(r.encode()))
    }

    @Test fun titleIsTheFallbackAndPreReleasesAreIgnored() {
        assertEquals("1.9.1", Updates.parse(release("v0.14.0 · phone 0.12.0 · machine 1.9.1", emptyList()))!!.machineVersion)
        assertNull(Updates.parse(release("v0.14.0 · machine 2.0.0", listOf("mcc-machine-2.0.0.apk"), pre = true)))
        assertNull(Updates.parse(release("v0.14.0", listOf("mcc-phone-0.12.0.apk"))))
        assertNull(Updates.parse("not json"))
    }

    @Test fun versionOrder() {
        assertTrue(Updates.compare("1.10.0", "1.9.0") > 0)
        assertTrue(Updates.compare("1.9.0", "1.9") == 0)
        assertTrue(Updates.compare("1.9.1", "1.9.0") > 0)
        assertTrue(Updates.compare("2.0.0", "10.0.0") < 0)
        assertTrue(Updates.compare("1.9.0", "1.9.0-test.1") > 0)   // a test build is offered the final release
        assertTrue(Updates.compare("v1.9.0", "1.9.0") == 0)
    }

    @Test fun onlyANewerMachineAppIsNews() {
        val r = Updates.Release("v0.14.0", "1.10.0", "u")
        assertNotNull(Updates.newer("1.9.0", r))
        assertNotNull(Updates.newer("1.10.0-test.2", r))
        assertNull(Updates.newer("1.10.0", r))   // a release that changed only the phone app or the server
        assertNull(Updates.newer("1.11.0", r))   // a local build ahead of the release
        assertNull(Updates.newer("1.9.0", null))
    }
}
