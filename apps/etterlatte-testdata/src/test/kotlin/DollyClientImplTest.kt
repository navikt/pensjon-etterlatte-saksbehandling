package no.nav.etterlatte.dolly

import com.typesafe.config.ConfigFactory
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.jackson3.JacksonConverter
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.libs.common.objectMapper
import no.nav.etterlatte.testdata.dolly.DollyClientImpl
import no.nav.etterlatte.testdata.dolly.DollyTilgang
import org.junit.jupiter.api.Test

class DollyClientImplTest {
    @Test
    fun `sender token og Nav-Ident til Dolly`() {
        val mockEngine =
            MockEngine {
                respond(
                    content = """{"brukerId": "bruker-1"}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            }
        val httpClient =
            HttpClient(mockEngine) {
                install(ContentNegotiation) {
                    register(ContentType.Application.Json, JacksonConverter(objectMapper))
                }
            }
        val dollyClient =
            DollyClientImpl(
                ConfigFactory.parseMap(mapOf("dolly.resource.url" to "http://dolly")),
                httpClient,
            )

        runBlocking { dollyClient.hentDollyBruker("bruker-1", DollyTilgang("token", "Z123456")) }

        val request = mockEngine.requestHistory.single()
        request.headers["Nav-Ident"] shouldBe "Z123456"
        request.headers[HttpHeaders.Authorization] shouldBe "Bearer token"
    }
}
