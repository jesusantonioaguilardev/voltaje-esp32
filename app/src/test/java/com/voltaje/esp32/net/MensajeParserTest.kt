package com.voltaje.esp32.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MensajeParserTest {
    @Test fun jsonCompleto() {
        val l = MensajeParser.parsear("""{"id":"esp32-1","vrms":127.3,"freq":60.0,"ts":123}""")!!
        assertEquals("esp32-1", l.dispositivo)
        assertEquals(127.3, l.vrms, 1e-9)
        assertEquals(60.0, l.frecuencia!!, 1e-9)
    }

    @Test fun jsonSoloVoltajeYClavesAlternas() {
        assertEquals(120.5, MensajeParser.parsear("""{"v":120.5}""")!!.vrms, 1e-9)
        assertEquals(118.0, MensajeParser.parsear("""{"voltaje":"118"}""")!!.vrms, 1e-9)
        assertNull(MensajeParser.parsear("""{"vrms":127}""")!!.dispositivo)
    }

    @Test fun textoPlano() {
        assertEquals(127.4, MensajeParser.parsear(" 127.4\n")!!.vrms, 1e-9)
        assertEquals(127.4, MensajeParser.parsear("127,4")!!.vrms, 1e-9)
    }

    @Test fun mensajesInvalidos() {
        assertNull(MensajeParser.parsear(""))
        assertNull(MensajeParser.parsear("hola"))
        assertNull(MensajeParser.parsear("{malformado"))
        assertNull(MensajeParser.parsear("""{"freq":60}"""))
        assertNull(MensajeParser.parsear("-5"))
        assertNull(MensajeParser.parsear("NaN"))
        assertNull(MensajeParser.parsear("""{"vrms":null}"""))
    }
}
