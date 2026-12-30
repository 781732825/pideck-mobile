package dev.pideck.nativeapp.data

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CleartextHintTest {

    @Test
    fun httpsAddressHasNoHint() {
        assertNull(cleartextHintFor("https://pideck.kun.pp.ua"))
        assertNull(cleartextHintFor("https://pideck.kun.pp.ua:8443/sub"))
    }

    @Test
    fun httpAddressGetsHint() {
        assertNotNull(cleartextHintFor("http://192.168.1.5:8765"))
        assertNotNull(cleartextHintFor("  HTTP://example.com  "))
    }

    @Test
    fun blankOrMalformedGivesNoHint() {
        assertNull(cleartextHintFor(null))
        assertNull(cleartextHintFor(""))
        assertNull(cleartextHintFor("192.168.1.5:8765"))
        assertNull(cleartextHintFor("pideck://pair?host=192.168.1.5&token=abc"))
    }
}
