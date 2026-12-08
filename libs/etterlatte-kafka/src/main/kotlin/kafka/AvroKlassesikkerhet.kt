package no.nav.etterlatte.kafka

import org.apache.avro.Schema
import org.apache.avro.util.ClassSecurityValidator
import java.util.concurrent.ConcurrentHashMap

/**
 * Fra Avro 1.12.2 stoler SpecificData bare på et fåtall java.lang-klasser som standard.
 * Genererte Avro-klasser fra eksterne skjema (f.eks. Leesah og Joark) må derfor tillates
 * eksplisitt, ellers feiler både serialisering og deserialisering med SecurityException.
 */
object AvroKlassesikkerhet {
    private val tillatteKlasser = ConcurrentHashMap.newKeySet<String>()

    init {
        ClassSecurityValidator.setGlobal(
            ClassSecurityValidator.composite(
                ClassSecurityValidator.getGlobal(),
                ClassSecurityValidator.ClassSecurityPredicate { tillatteKlasser.contains(it.name) },
            ),
        )
    }

    /** Tillater alle navngitte typer (record, enum og fixed) som [skjema] refererer til. */
    fun tillatKlasserISkjema(skjema: Schema) {
        tillatteKlasser.addAll(navngitteTyper(skjema))
    }

    private fun navngitteTyper(
        skjema: Schema,
        besoekt: MutableSet<String> = mutableSetOf(),
    ): Set<String> {
        when (skjema.type) {
            Schema.Type.RECORD -> {
                if (besoekt.add(skjema.fullName)) {
                    skjema.fields.forEach { navngitteTyper(it.schema(), besoekt) }
                }
            }

            Schema.Type.ENUM, Schema.Type.FIXED -> {
                besoekt.add(skjema.fullName)
            }

            Schema.Type.UNION -> {
                skjema.types.forEach { navngitteTyper(it, besoekt) }
            }

            Schema.Type.ARRAY -> {
                navngitteTyper(skjema.elementType, besoekt)
            }

            Schema.Type.MAP -> {
                navngitteTyper(skjema.valueType, besoekt)
            }

            else -> {
                Unit
            }
        }
        return besoekt
    }
}
