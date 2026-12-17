package no.nav.etterlatte.samordning.vedtak

import com.typesafe.config.Config
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import no.nav.etterlatte.libs.common.deserialize
import no.nav.etterlatte.libs.common.logging.sikkerlogger
import no.nav.etterlatte.libs.common.objectMapper
import no.nav.etterlatte.libs.common.person.Folkeregisteridentifikator
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import org.slf4j.LoggerFactory

class TjenestepensjonKlient(
    config: Config,
    private val httpClient: HttpClient,
) {
    private val logger = LoggerFactory.getLogger(TjenestepensjonKlient::class.java)
    private val sikkerLogg = sikkerlogger()

    private val tjenestepensjonUrl = "${config.getString("tjenestepensjon.url")}/api/tjenestepensjon"

    suspend fun harTpForhold(
        fnr: Folkeregisteridentifikator,
        tpNummer: Tjenestepensjonnummer,
        orgnr: String,
    ): Boolean {
        logger.info("Sjekker om det finnes tjenestepensjonsforhold. fnr=${fnr.value}, tpnr=${tpNummer.value}, orgnr=$orgnr")

        val respons: TjenestepensjonRespons =
            handleFeil(fnr, tpNummer, orgnr) {
                httpClient.post {
                    url("$tjenestepensjonUrl/hasForhold")
                    parameter("orgnr", orgnr)
                    setBody(fnr.value)
                }
            }.let { deserialize(it.body()) }

        return respons.forhold
    }

    private suspend inline fun <T> handleFeil(
        fnr: Folkeregisteridentifikator,
        tpNummer: Tjenestepensjonnummer,
        orgnr: String,
        block: () -> T,
    ): T {
        try {
            return block.invoke()
        } catch (e: ClientRequestException) {
            when (e.response.status) {
                HttpStatusCode.Unauthorized -> {
                    logError("Feil ved tilgang til TP-registeret", fnr, tpNummer, orgnr, e)
                    throw TjenestepensjonInternFeil("TP: Ikke tilgang")
                }

                HttpStatusCode.BadRequest -> {
                    logError("Feil ved input til TP-registeret", fnr, tpNummer, orgnr, e)
                    throw TjenestepensjonUgyldigForesporselException("TP: Ugyldig forespørsel")
                }

                HttpStatusCode.NotFound -> {
                    val tpError = e.toTjenestepensjonFeil()
                    if (tpError.message.contains("Person ikke funnet")) {
                        logWarn(fnr, tpNummer, orgnr, "Fant ikke person i oppslag av TP")
                        throw TjenestepensjonIkkeFunnetException("TP: Person ikke funnet")
                    } else {
                        logError("Fant ikke forespurt ressurs i TP-registeret", fnr, tpNummer, orgnr, e)
                        throw TjenestepensjonInternFeil("TP: Ressurs ikke funnet")
                    }
                }

                else -> {
                    logError("Feil i kontroll mot TP-registeret", fnr, tpNummer, orgnr, e)
                    throw e
                }
            }
        }
    }

    private fun logError(
        melding: String,
        fnr: Folkeregisteridentifikator,
        tpNummer: Tjenestepensjonnummer,
        orgnr: String,
        e: Throwable,
    ) {
        logger.error("$melding for [fnr=$fnr, tpnr=${tpNummer.value}, orgnr=$orgnr]", e)
        sikkerLogg.error("$melding for [fnr=${fnr.value}, tpnr=${tpNummer.value}, orgnr=$orgnr]", e)
    }

    @Suppress("SameParameterValue")
    private fun logWarn(
        fnr: Folkeregisteridentifikator,
        tpNummer: Tjenestepensjonnummer,
        orgnr: String,
        melding: String,
    ) {
        logger.warn("$melding for [fnr=$fnr, tpnr=${tpNummer.value}, orgnr=$orgnr]")
        sikkerLogg.warn("$melding for [fnr=${fnr.value}, tpnr=${tpNummer.value}, orgnr=$orgnr]")
    }
}

data class TjenestepensjonFeil(
    val status: Int,
    val error: String,
    val message: String,
    val path: String,
    val timestamp: Tidspunkt,
)

internal data class TjenestepensjonRespons(
    val forhold: Boolean,
)

private suspend fun ClientRequestException.toTjenestepensjonFeil() =
    objectMapper.readValue(this.response.bodyAsText(), TjenestepensjonFeil::class.java)
