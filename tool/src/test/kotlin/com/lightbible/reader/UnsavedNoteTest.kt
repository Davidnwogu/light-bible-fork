package com.lightbible.reader

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UnsavedNoteTest {
    @Test
    fun newOrChangedTextIsUnsaved() {
        assertTrue(hasUnsavedNote(saved = "", typed = "Grace"))
        assertTrue(hasUnsavedNote(saved = "Grace", typed = "Grace and peace"))
    }

    @Test
    fun sameTextIsNot() {
        assertFalse(hasUnsavedNote(saved = "", typed = ""))
        assertFalse(hasUnsavedNote(saved = "Grace", typed = "Grace"))
    }

    @Test
    fun spacesAroundTheNoteDoNotCount() {
        // they are trimmed when a note is saved
        assertFalse(hasUnsavedNote(saved = "", typed = " \n "))
        assertFalse(hasUnsavedNote(saved = "Grace", typed = "Grace\n"))
    }

    @Test
    fun clearedTextCountsUnlessItIsStillSaved() {
        assertTrue(hasUnsavedNote(saved = "", typed = "", cleared = "Grace"))
        assertTrue(hasUnsavedNote(saved = "Grace", typed = "", cleared = "Grace and peace"))
        assertFalse(hasUnsavedNote(saved = "Grace", typed = "", cleared = "Grace"))
    }
}
