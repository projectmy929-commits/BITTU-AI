package com.bittu.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BittuMemoryCommandParserTest {
    @Test
    fun parsesCommaAndColonInHindiCommand() {
        assertTrue(BittuMemoryCommandParser.isSaveCommand("Bittu, yaad rakhna: Mujhe Hindi mein jawab dena"))
        assertEquals(
            "Mujhe Hindi mein jawab dena",
            BittuMemoryCommandParser.savedContent("Bittu, yaad rakhna: Mujhe Hindi mein jawab dena")
        )
    }

    @Test
    fun parsesEnglishAndHindiCommandsCaseInsensitively() {
        assertEquals(
            "Use short answers",
            BittuMemoryCommandParser.savedContent("PLEASE remember that: Use short answers")
        )
        assertEquals(
            "मुझे सरल भाषा पसंद है",
            BittuMemoryCommandParser.savedContent("याद रखना - मुझे सरल भाषा पसंद है")
        )
    }

    @Test
    fun doesNotTreatEmbeddedPhraseAsACommand() {
        assertFalse(BittuMemoryCommandParser.isSaveCommand("Please remember this when you can"))
        assertNull(BittuMemoryCommandParser.savedContent("Please remember this when you can"))
    }

    @Test
    fun identifiesEmptySaveCommandWithoutInventingContent() {
        assertTrue(BittuMemoryCommandParser.isSaveCommand("Bittu yaad rakhna"))
        assertEquals("", BittuMemoryCommandParser.savedContent("Bittu yaad rakhna"))
    }

    @Test
    fun identifiesMemoryClearPhrases() {
        assertTrue(BittuMemoryCommandParser.isClearCommand("Bittu, sab bhool jao"))
        assertTrue(BittuMemoryCommandParser.isClearCommand("मेरी यादें मिटा दो"))
        assertFalse(BittuMemoryCommandParser.isClearCommand("Bittu yaad rakhna: note"))
    }
}
