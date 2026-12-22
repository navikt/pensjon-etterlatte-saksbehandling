package no.nav.etterlatte.modules.behandling.klienter

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.ints.shouldBeExactly
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.fullPath
import io.ktor.http.headersOf
import io.ktor.serialization.jackson3.jackson
import no.nav.etterlatte.common.Enheter
import no.nav.etterlatte.modules.behandling.domain.ArbeidsFordelingEnhet
import no.nav.etterlatte.modules.behandling.domain.ArbeidsFordelingRequest
import org.junit.jupiter.api.Test

class Norg2KlientTest {
    private val defaultHeaders = headersOf("Content-Type" to listOf(ContentType.Application.Json.toString()))

    @Test
    fun `hent best skal returnere en liste av enheter`() {
        val forventet =
            """
            [
                {
                  "enhetId": 100000589,
                  "navn": "NAV Familie- og pensjonsytelser Steinkjer",
                  "enhetNr": "4817",
                  "antallRessurser": 0,
                  "status": "Aktiv",
                  "orgNivaa": "SPESEN",
                  "type": "FPY",
                  "organisasjonsnummer": null,
                  "underEtableringDato": "1970-01-01",
                  "aktiveringsdato": "1970-01-01",
                  "underAvviklingDato": null,
                  "nedleggelsesdato": null,
                  "oppgavebehandler": true,
                  "versjon": 2,
                  "sosialeTjenester": null,
                  "kanalstrategi": null,
                  "orgNrTilKommunaltNavKontor": null
                }
            ]
            """.trimIndent()

        val klient = mockHttpClient(forventet)

        val norg2Klient: Norg2Klient = Norg2KlientImpl(klient, "")

        val resultat = norg2Klient.hentArbeidsfordelingForOmraadeOgTema(ArbeidsFordelingRequest("EYB", "0301"))

        resultat.size shouldBeExactly 1

        resultat shouldContainExactly listOf(ArbeidsFordelingEnhet(Enheter.STEINKJER.navn, Enheter.STEINKJER.enhetNr))
    }

    private fun mockHttpClient(jsonRespons: String): HttpClient {
        val httpClient =
            HttpClient(MockEngine) {
                engine {
                    addHandler { request ->
                        when (request.url.fullPath) {
                            "/arbeidsfordeling/enheter/bestmatch" -> {
                                respond(
                                    jsonRespons,
                                    HttpStatusCode.OK,
                                    defaultHeaders,
                                )
                            }

                            else -> {
                                error("Unhandled ${request.url.fullPath}")
                            }
                        }
                    }
                }
                expectSuccess = true
                install(ContentNegotiation) {
                    jackson { }
                }
            }

        return httpClient
    }
}
