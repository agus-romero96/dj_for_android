package com.djaccesible.core.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ControlStepsTest {

    @Test
    fun `subir desde un valor intermedio cae en el siguiente multiplo de 10`() {
        assertEquals(50, ControlSteps.snapToCoarse(45, +1))
        assertEquals(60, ControlSteps.snapToCoarse(50, +1))
        assertEquals(10, ControlSteps.snapToCoarse(0, +1))
    }

    @Test
    fun `bajar desde un valor intermedio cae en el multiplo de 10 anterior`() {
        assertEquals(50, ControlSteps.snapToCoarse(55, -1))
        assertEquals(40, ControlSteps.snapToCoarse(50, -1))
        assertEquals(90, ControlSteps.snapToCoarse(100, -1))
    }

    @Test
    fun `en los topes no se sale de 0 a 100`() {
        assertEquals(100, ControlSteps.snapToCoarse(100, +1))
        assertEquals(100, ControlSteps.snapToCoarse(95, +1))
        assertEquals(0, ControlSteps.snapToCoarse(0, -1))
        assertEquals(0, ControlSteps.snapToCoarse(3, -1))
    }
}
