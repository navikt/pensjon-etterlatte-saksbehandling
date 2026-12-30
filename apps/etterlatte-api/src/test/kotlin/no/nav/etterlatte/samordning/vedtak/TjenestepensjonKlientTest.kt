@file:Suppress("UastIncorrectHttpHeaderInspection")

package no.nav.etterlatte.samordning.vedtak

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.fullPath
import io.ktor.http.headersOf
import io.ktor.serialization.jackson3.JacksonConverter
import io.mockk.clearAllMocks
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.libs.common.objectMapper
import no.nav.etterlatte.libs.common.person.Folkeregisteridentifikator
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.fail
import tools.jackson.databind.exc.MismatchedInputException

class TjenestepensjonKlientTest {
    private val responseHeaders = headersOf("Content-Type" to listOf(ContentType.Application.Json.toString()))
    private val tpKlient by lazy { TjenestepensjonKlient(mockk(relaxed = true), httpClient) }
    private val orgnr = "012345678"
    private val fnr = "16508201382"
    private val tpNummer = Tjenestepensjonnummer("123")
    private lateinit var httpClient: HttpClient

    @BeforeEach
    fun setupDefaults() {
        clearAllMocks()
    }

    @Test
    fun `har ikke TP-forhold`() {
        gittAtHttpClientSvarer("{\"forhold\": false}")

        runBlocking {
            tpKlient.harTpForhold(Folkeregisteridentifikator.of(fnr), tpNummer, orgnr)
        } shouldBe false
    }

    @Test
    fun `har TP-forhold`() {
        gittAtHttpClientSvarer("{\"forhold\": true}")

        runBlocking {
            tpKlient.harTpForhold(Folkeregisteridentifikator.of(fnr), tpNummer, orgnr)
        } shouldBe true
    }

    @Test
    fun `ugyldig respons`() {
        gittAtHttpClientSvarer("{\"foo\": \"bar\"}")

        shouldThrow<MismatchedInputException> {
            runBlocking {
                tpKlient.harTpForhold(Folkeregisteridentifikator.of(fnr), tpNummer, orgnr)
            }
        }
    }

    @Test
    fun `tp sier 404`() {
        gittAtHttpClientGir404()

        shouldThrow<TjenestepensjonIkkeFunnetException> {
            runBlocking {
                tpKlient.harTpForhold(Folkeregisteridentifikator.of(fnr), tpNummer, orgnr)
            }
        }
    }

    private fun gittAtHttpClientSvarer(respons: String) {
        httpClient =
            createHttpClient { request ->
                if (request.url.fullPath == "/api/tjenestepensjon/hasForhold?orgnr=$orgnr") {
                    respond(respons, headers = responseHeaders)
                } else {
                    fail("Requesten (${request.url.fullPath}) er ikke gyldig")
                }
            }
    }

    private fun gittAtHttpClientGir404() {
        httpClient =
            createHttpClient { request ->
                if (request.url.fullPath == "/api/tjenestepensjon/hasForhold?orgnr=$orgnr") {
                    respond("whatever", status = HttpStatusCode.NotFound)
                } else {
                    fail("Requesten (${request.url.fullPath}) er ikke gyldig")
                }
            }
    }


    private fun createHttpClient(handler: MockRequestHandler): HttpClient {
        val httpClient =
            HttpClient(MockEngine) {
                expectSuccess = true
                engine {
                    addHandler(handler)
                }
                install(ContentNegotiation) { register(ContentType.Application.Json, JacksonConverter(objectMapper)) }
            }
        return httpClient
    }
}
