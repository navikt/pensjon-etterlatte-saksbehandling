package no.nav.etterlatte.kafka

import org.apache.avro.SchemaBuilder
import org.apache.avro.util.ClassSecurityValidator
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows

class AvroKlassesikkerhetTest {
    @Test
    fun `tillater klasser som skjemaet refererer til, ogsaa nestet i union og array, men ikke andre`() {
        val nestetEnum = SchemaBuilder.enumeration(TillattEnum::class.java.name).symbols("A")
        val nestetRecord =
            SchemaBuilder
                .record(TillattNestetKlasse::class.java.name)
                .fields()
                .name("liste")
                .type()
                .array()
                .items(nestetEnum)
                .noDefault()
                .endRecord()
        val skjema =
            SchemaBuilder
                .record(TillattKlasse::class.java.name)
                .fields()
                .name("nestet")
                .type()
                .optional()
                .type(nestetRecord)
                .endRecord()

        AvroKlassesikkerhet.tillatKlasserISkjema(skjema)

        assertDoesNotThrow { ClassSecurityValidator.validate(TillattKlasse::class.java) }
        assertDoesNotThrow { ClassSecurityValidator.validate(TillattNestetKlasse::class.java) }
        assertDoesNotThrow { ClassSecurityValidator.validate(TillattEnum::class.java) }
        assertDoesNotThrow { ClassSecurityValidator.validate(String::class.java) }
        assertThrows<SecurityException> { ClassSecurityValidator.validate(IkkeTillattKlasse::class.java) }
    }
}

private class TillattKlasse

private class TillattNestetKlasse

private enum class TillattEnum

private class IkkeTillattKlasse
