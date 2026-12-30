package no.nav.etterlatte.beregningkafka

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.jackson3.JacksonConverter
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.EnvKey.BEHANDLING_AZURE_SCOPE
import no.nav.etterlatte.EnvKey.BEHANDLING_URL
import no.nav.etterlatte.libs.common.EnvEnum
import no.nav.etterlatte.libs.common.Miljoevariabler
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.objectMapper
import no.nav.etterlatte.libs.ktor.AzureEnums.AZURE_APP_CLIENT_ID
import no.nav.etterlatte.libs.ktor.AzureEnums.AZURE_APP_JWK
import no.nav.etterlatte.libs.ktor.AzureEnums.AZURE_APP_WELL_KNOWN_URL
import no.nav.etterlatte.libs.ktor.httpClientClientCredentials
import no.nav.etterlatte.omregning.OmregningBeregningRequest
import no.nav.etterlatte.omregning.OmregningBeregningResultat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.util.UUID

internal class AppBuilderTest {
    @AfterEach
    fun ryddOpp() {
        unmockkStatic(::httpClientClientCredentials)
    }

    @Test
    fun `riveren bruker behandling og tilhoerende scope`() {
        val app = "behandling"
        val scope = "api://$app/.default"
        val engine =
            MockEngine {
                respond(
                    content = """{"kontrolltall":null}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        HttpClient(engine) {
            install(HttpTimeout)
            install(ContentNegotiation) {
                register(ContentType.Application.Json, JacksonConverter(objectMapper))
            }
        }.use { httpClient ->
            mockkStatic(::httpClientClientCredentials)
            every { httpClientClientCredentials("client", "jwk", "well-known", scope, true) } returns httpClient
            val env =
                Miljoevariabler.httpClient(
                    buildMap<EnvEnum, String> {
                        put(AZURE_APP_CLIENT_ID, "client")
                        put(AZURE_APP_JWK, "jwk")
                        put(AZURE_APP_WELL_KNOWN_URL, "well-known")
                        put(BEHANDLING_AZURE_SCOPE, scope)
                        put(BEHANDLING_URL, "http://$app")
                    },
                )
            val service = AppBuilder(env).createBeregningService()
            val behandlingId = UUID.randomUUID()

            val resultat =
                runBlocking {
                    service.beregnOmregning(
                        behandlingId,
                        OmregningBeregningRequest(
                            forrigeBehandlingId = UUID.randomUUID(),
                            sakType = SakType.BARNEPENSJON,
                            fraDato = LocalDate.of(2025, 5, 1),
                            revurderingaarsak = Revurderingaarsak.REGULERING,
                        ),
                    )
                }

            assertEquals(OmregningBeregningResultat(kontrolltall = null), resultat)
            assertEquals(
                listOf("POST /api/beregning/omregning/$behandlingId"),
                engine.requestHistory.map { "${it.method.value} ${it.url.encodedPath}" },
            )
            assertEquals(setOf(app), engine.requestHistory.map { it.url.host }.toSet())
            assertEquals(
                60_000L,
                engine.requestHistory
                    .single()
                    .getCapabilityOrNull(HttpTimeoutCapability)
                    ?.requestTimeoutMillis,
            )
            verify(exactly = 1) { httpClientClientCredentials("client", "jwk", "well-known", scope, true) }
        }
    }
}
