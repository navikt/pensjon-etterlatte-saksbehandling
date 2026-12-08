import no.nav.etterlatte.libs.database.withSerializableRetry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState

class SerializableRetryTest {
    @Test
    fun `returnerer resultatet uten retry ved suksess`() {
        var antallForsoek = 0

        val resultat =
            withSerializableRetry {
                antallForsoek++
                42
            }

        assertEquals(42, resultat)
        assertEquals(1, antallForsoek)
    }

    @Test
    fun `gjentar serialiseringsfeil og kan lykkes paa tredje forsoek`() {
        var antallForsoek = 0

        val resultat =
            withSerializableRetry {
                antallForsoek++
                if (antallForsoek < 3) throw PSQLException("Konflikt", PSQLState.SERIALIZATION_FAILURE)
                42
            }

        assertEquals(42, resultat)
        assertEquals(3, antallForsoek)
    }

    @Test
    fun `gjenkjenner serialiseringsfeil i aarsakskjeden`() {
        var antallForsoek = 0

        val resultat =
            withSerializableRetry {
                antallForsoek++
                if (antallForsoek == 1) {
                    throw IllegalStateException("Transaksjon feilet", PSQLException("Konflikt", PSQLState.SERIALIZATION_FAILURE))
                }
                42
            }

        assertEquals(42, resultat)
        assertEquals(2, antallForsoek)
    }

    @Test
    fun `kaster siste feil etter tre mislykkede forsoek`() {
        val feil = List(3) { PSQLException("Konflikt", PSQLState.SERIALIZATION_FAILURE) }
        var antallForsoek = 0

        val kastet =
            assertThrows<PSQLException> {
                withSerializableRetry {
                    throw feil[antallForsoek++]
                }
            }

        assertSame(feil.last(), kastet)
        assertEquals(3, antallForsoek)
    }

    @Test
    fun `andre databasefeil sendes videre uten retry`() {
        val feil = PSQLException("Duplikat", PSQLState.UNIQUE_VIOLATION)
        var antallForsoek = 0

        val kastet =
            assertThrows<PSQLException> {
                withSerializableRetry {
                    antallForsoek++
                    throw feil
                }
            }

        assertSame(feil, kastet)
        assertEquals(1, antallForsoek)
    }

    @Test
    fun `andre feil sendes videre uten retry`() {
        val feil = IllegalArgumentException("Ugyldig input")
        var antallForsoek = 0

        val kastet =
            assertThrows<IllegalArgumentException> {
                withSerializableRetry {
                    antallForsoek++
                    throw feil
                }
            }

        assertSame(feil, kastet)
        assertEquals(1, antallForsoek)
    }
}
