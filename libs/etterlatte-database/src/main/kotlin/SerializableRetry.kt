package no.nav.etterlatte.libs.database

import org.postgresql.util.PSQLException
import org.slf4j.LoggerFactory

private const val SERIALIZATION_FAILURE_SQLSTATE = "40001"
private const val SERIALIZABLE_RETRY_MAX = 3
private val logger = LoggerFactory.getLogger("SerializableRetry")

/**
 * Kjører [block] inntil tre ganger ved PostgreSQL serialization failure (SQLState 40001).
 * [block] må starte en ny transaksjon per forsøk og rulle tilbake ved feil.
 * Eksterne sideeffekter må holdes utenfor blokken.
 */
fun <T> withSerializableRetry(block: () -> T): T {
    for (attempt in 1..SERIALIZABLE_RETRY_MAX) {
        try {
            return block()
        } catch (e: Exception) {
            if (e.isSerializationFailure() && attempt < SERIALIZABLE_RETRY_MAX) {
                logger.warn("Serialization failure (forsøk $attempt/$SERIALIZABLE_RETRY_MAX), prøver igjen")
            } else {
                throw e
            }
        }
    }
    throw IllegalStateException("Uventet tilstand i withSerializableRetry")
}

private fun Exception.isSerializationFailure(): Boolean {
    var cause: Throwable? = this
    while (cause != null) {
        if (cause is PSQLException && cause.sqlState == SERIALIZATION_FAILURE_SQLSTATE) return true
        cause = cause.cause
    }
    return false
}
