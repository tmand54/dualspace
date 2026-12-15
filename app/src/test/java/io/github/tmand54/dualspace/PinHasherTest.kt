package io.github.tmand54.dualspace

import io.github.tmand54.dualspace.lock.PinHasher
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinHasherTest {

    @Test
    fun sameSaltGivesSameHash() {
        val salt = PinHasher.newSalt()
        assertArrayEquals(PinHasher.hash("1234", salt), PinHasher.hash("1234", salt))
        assertEquals(32, PinHasher.hash("1234", salt).size)
    }

    @Test
    fun saltChangesHash() {
        val a = PinHasher.hash("1234", PinHasher.newSalt())
        val b = PinHasher.hash("1234", PinHasher.newSalt())
        assertFalse(a.contentEquals(b))
    }

    @Test
    fun matchesOnlyTheRightPin() {
        val salt = PinHasher.newSalt()
        val stored = PinHasher.hash("482915", salt)
        assertTrue(PinHasher.matches("482915", salt, stored))
        assertFalse(PinHasher.matches("482914", salt, stored))
        assertFalse(PinHasher.matches("48291", salt, stored))
    }

    @Test
    fun validatesPinShape() {
        assertTrue(PinHasher.isValid("0000"))
        assertTrue(PinHasher.isValid("12345678"))
        assertFalse(PinHasher.isValid("123"))
        assertFalse(PinHasher.isValid("123456789"))
        assertFalse(PinHasher.isValid("12a4"))
        assertFalse(PinHasher.isValid("12 4"))
    }
}
