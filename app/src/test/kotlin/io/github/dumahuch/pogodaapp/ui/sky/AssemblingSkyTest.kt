package io.github.dumahuch.pogodaapp.ui.sky

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AssemblingSkyTest {
    @Test
    fun `часть ждёт своей очереди, выходит и остаётся на месте`() {
        assertEquals(0f, assemblyStep(0.1f, start = 0.2f, length = 0.4f), 0f)
        assertTrue(assemblyStep(0.4f, start = 0.2f, length = 0.4f) in 0.1f..0.9f)
        assertEquals(1f, assemblyStep(1f, start = 0.2f, length = 0.4f), 0.001f)
    }
}
