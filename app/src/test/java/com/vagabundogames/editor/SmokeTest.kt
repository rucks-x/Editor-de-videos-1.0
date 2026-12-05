package com.vagabundogames.editor

import com.vagabundogames.editor.core.model.AspectRatio
import org.junit.Assert.assertEquals
import org.junit.Test

class SmokeTest {
    @Test
    fun exportResolutionsAreEven() {
        for (a in AspectRatio.entries) {
            for (s in listOf(360, 480, 720, 1080, 1440, 2160, 4320)) {
                val (w, h) = a.sizeForShortSide(s)
                assertEquals(0, w % 2)
                assertEquals(0, h % 2)
            }
        }
    }
}
