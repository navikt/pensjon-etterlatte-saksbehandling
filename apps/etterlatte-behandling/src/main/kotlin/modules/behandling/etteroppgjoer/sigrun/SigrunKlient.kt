package no.nav.etterlatte.modules.behandling.etteroppgjoer.sigrun

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.plugins.retry
import io.ktor.client.request.accept
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.plugins.NotFoundException
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleService
import no.nav.etterlatte.libs.common.RetryResult
import no.nav.etterlatte.libs.common.feilhaandtering.InternfeilException
import no.nav.etterlatte.libs.common.logging.sikkerlogger
import no.nav.etterlatte.libs.common.objectMapper
import no.nav.etterlatte.libs.common.retry
import no.nav.etterlatte.libs.common.tidspunkt.norskTidssone
import no.nav.etterlatte.libs.ktor.navConsumerId
import no.nav.etterlatte.modules.behandling.etteroppgjoer.EtteroppgjoerToggles
import no.nav.etterlatte.modules.behandling.etteroppgjoer.HendelserSekvensnummerFraSkatt
import no.nav.etterlatte.modules.behandling.etteroppgjoer.HendelseslisteFraSkatt
import tools.jackson.module.kotlin.readValue
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.CancellationException

enum class SigrunRettighetspakke(
    val rettighetspakke: String,
) {
    OMSTILLINGSSTOENAD("navomstillingsstoenad"),
}

interface SigrunKlient {
    companion object {
        const val HENDELSETYPE_NY = "ny"
    }

    suspend fun hentPensjonsgivendeInntekt(
        ident: String,
        inntektsaar: Int,
    ): PensjonsgivendeInntektAarResponse

    suspend fun hentHendelsesliste(
        antall: Int,
        sekvensnummerStart: Long,
        brukAktoerId: Boolean = false,
    ): HendelseslisteFraSkatt

    suspend fun hentSekvensnummerForLesingFraDato(dato: LocalDate): Long
}

class SigrunKlientImpl(
    val httpClient: HttpClient,
    val url: String,
    val featureToggleService: FeatureToggleService,
) : SigrunKlient {
    private val sikkerlogg = sikkerlogger()

    override suspend fun hentPensjonsgivendeInntekt(
        ident: String,
        inntektsaar: Int,
    ): PensjonsgivendeInntektAarResponse {
        if (featureToggleService.isEnabled(EtteroppgjoerToggles.ETTEROPPGJOER_STUB_PGI, false)) {
            return PensjonsgivendeInntektAarResponse.stub(ident, inntektsaar)
        }

        return try {
            val response =
                httpClient.post("$url/api/v1/pensjonsgivendeinntektforfolketrygden") {
                    expectSuccess = false
                    retry {
                        retryOnServerErrors(maxRetries = 2)
                        retryOnExceptionIf { _, cause -> cause !is ResponseException && cause !is CancellationException }
                    }
                    navConsumerId("etterlatte-behandling")
                    accept(ContentType.Application.Json)
                    contentType(ContentType.Application.Json)
                    setBody(PensjonsgivendeInntektRequest(inntektsaar, ident))
                }

            when (response.status) {
                HttpStatusCode.OK -> response.body<PensjonsgivendeInntektAarResponse>()
                HttpStatusCode.NotFound -> throw NotFoundException("Fant ikke PGI hos Skatt for inntektsår=$inntektsaar")
                else -> throw IllegalStateException("Sigrun svarte med status ${response.status.value}")
            }
        } catch (e: NotFoundException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            sikkerlogg.error("Kall mot Sigrun for henting av PensjonsgivendeInntekt feilet for ident=$ident", e)
            throw InternfeilException("Kall mot Sigrun for henting av PensjonsgivendeInntekt feilet. Se sikkerlogg", e)
        }
    }

    override suspend fun hentHendelsesliste(
        antall: Int,
        sekvensnummerStart: Long,
        brukAktoerId: Boolean,
    ): HendelseslisteFraSkatt {
        if (featureToggleService.isEnabled(EtteroppgjoerToggles.ETTEROPPGJOER_STUB_HENDELSER, false)) {
            return HendelseslisteFraSkatt.stub(sekvensnummerStart, antall)
        }

        return retry {
            httpClient.get("$url/api/v1/pensjonsgivendeinntektforfolketrygden/hendelser") {
                url {
                    parameters.append("fraSekvensnummer", sekvensnummerStart.toString())
                    parameters.append("antall", antall.toString())
                }
                navConsumerId("etterlatte-behandling")
                accept(ContentType.Application.Json)
                contentType(ContentType.Application.Json)
                setBody(body)

                headers.append("bruk-aktoerid", brukAktoerId.toString())
            }
        }.let {
            when (it) {
                is RetryResult.Success -> {
                    val body = it.content.body<String>()
                    try {
                        return@let objectMapper.readValue(body)
                    } catch (e: Exception) {
                        sikkerlogg.error("Feilet i JSON-parsing. body: $body", e)
                        throw InternfeilException("Feilet i JSON-parsing. Se sikkerlogg")
                    }
                }

                is RetryResult.Failure -> {
                    sikkerlogg.error("Kall mot Sigrun for henting av Hendelsesliste feilet.", it.samlaExceptions())
                    throw InternfeilException("Kall mot Sigrun for henting av Hendelsesliste feilet. Se sikkerlogg")
                }
            }
        }
    }

    override suspend fun hentSekvensnummerForLesingFraDato(dato: LocalDate): Long {
        if (featureToggleService.isEnabled(EtteroppgjoerToggles.ETTEROPPGJOER_STUB_HENDELSER, false)) {
            return 1
        }

        return retry {
            httpClient.get("$url/api/v1/pensjonsgivendeinntektforfolketrygden/hendelser/start") {
                url {
                    parameters.append("dato", DateTimeFormatter.ISO_LOCAL_DATE.withZone(norskTidssone).format(dato))
                }
                navConsumerId("etterlatte-behandling")
                accept(ContentType.Application.Json)
                contentType(ContentType.Application.Json)
                setBody(body)

                headers.append("bruk-aktoerid", "false")
            }
        }.let {
            when (it) {
                is RetryResult.Success -> {
                    it.content.body<HendelserSekvensnummerFraSkatt>().sekvensnummer
                }

                is RetryResult.Failure -> {
                    sikkerlogg.error("Kall mot Sigrun for henting av sekvensnummer feilet", it.samlaExceptions())
                    throw InternfeilException("Kall mot Sigrun for henting av sekvensnummer feilet")
                }
            }
        }
    }
}

data class PensjonsgivendeInntektAarResponse(
    val inntektsaar: Int,
    val norskPersonidentifikator: String,
    val pensjonsgivendeInntekt: List<PensjonsgivendeInntektResponse>,
) {
    companion object {
        fun stub(
            ident: String,
            inntektsaar: Int,
        ) = PensjonsgivendeInntektAarResponse(
            inntektsaar,
            ident,
            listOf(
                PensjonsgivendeInntektResponse("FASTLAND", 4000, 5000, 500),
                PensjonsgivendeInntektResponse("SVALBARD", 3100, 3200, 200),
            ),
        )
    }
}

data class PensjonsgivendeInntektResponse(
    val skatteordning: String,
    val pensjonsgivendeInntektAvLoennsinntekt: Int?,
    val pensjonsgivendeInntektAvNaeringsinntekt: Int?,
    val pensjonsgivendeInntektAvNaeringsinntektFraFiskeFangstEllerFamiliebarnehage: Int?,
)

data class PensjonsgivendeInntektRequest(
    val inntektsaar: Int,
    val personident: String,
) {
    @Suppress("unused")
    val rettighetspakke = SigrunRettighetspakke.OMSTILLINGSSTOENAD.rettighetspakke
}
