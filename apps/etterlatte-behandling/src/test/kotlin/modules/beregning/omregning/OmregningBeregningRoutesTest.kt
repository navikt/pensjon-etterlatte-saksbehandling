package no.nav.etterlatte.modules.beregning.omregning

import io.kotest.matchers.shouldBe
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import no.nav.etterlatte.attachMockContext
import no.nav.etterlatte.ktor.runServer
import no.nav.etterlatte.ktor.startRandomPort
import no.nav.etterlatte.ktor.token.issueSaksbehandlerToken
import no.nav.etterlatte.ktor.token.issueSystembrukerToken
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.objectMapper
import no.nav.etterlatte.libs.common.toJson
import no.nav.etterlatte.omregning.OmregningBeregningRequest
import no.nav.etterlatte.omregning.OmregningBeregningResultat
import no.nav.etterlatte.omregning.OmregningKontrolltall
import no.nav.security.mock.oauth2.MockOAuth2Server
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OmregningBeregningRoutesTest {
    private val mockOAuth2Server = MockOAuth2Server()
    private val omregningBeregningService = mockk<OmregningBeregningService>()

    private val request =
        OmregningBeregningRequest(
            forrigeBehandlingId = UUID.randomUUID(),
            sakType = SakType.OMSTILLINGSSTOENAD,
            fraDato = LocalDate.of(2025, 5, 1),
            revurderingaarsak = Revurderingaarsak.REGULERING,
        )

    @BeforeAll
    fun beforeAll() {
        mockOAuth2Server.startRandomPort()
    }

    @BeforeEach
    fun beforeEach() {
        clearMocks(omregningBeregningService)
    }

    @AfterAll
    fun afterAll() {
        mockOAuth2Server.shutdown()
    }

    @Test
    fun `systembruker faar beregnet omregning og kontrolltall tilbake`() {
        val behandlingId = UUID.randomUUID()
        val resultat =
            OmregningBeregningResultat(
                kontrolltall =
                    OmregningKontrolltall(
                        beloepFoer = 1000,
                        beloepEtter = 1050,
                        grunnbeloepFoer = 118620,
                        grunnbeloepEtter = 124028,
                        omregningsfaktor = BigDecimal("1.05"),
                        avkortingFoer = 200,
                        avkortingEtter = 210,
                    ),
            )
        coEvery { omregningBeregningService.beregnOmregning(behandlingId, request, any()) } returns resultat

        testApplication {
            val response =
                client.post("/api/beregning/omregning/$behandlingId") {
                    header(HttpHeaders.Authorization, "Bearer ${mockOAuth2Server.issueSystembrukerToken()}")
                    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    setBody(request.toJson())
                }

            response.status shouldBe HttpStatusCode.OK
            objectMapper.readValue(response.bodyAsText(), OmregningBeregningResultat::class.java) shouldBe resultat
        }
        coVerify(exactly = 1) { omregningBeregningService.beregnOmregning(behandlingId, request, any()) }
    }

    @Test
    fun `saksbehandler faar ikke beregne omregning`() {
        testApplication {
            val response =
                client.post("/api/beregning/omregning/${UUID.randomUUID()}") {
                    header(HttpHeaders.Authorization, "Bearer ${mockOAuth2Server.issueSaksbehandlerToken()}")
                    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    setBody(request.toJson())
                }

            response.status shouldBe HttpStatusCode.NotFound
        }
        coVerify(exactly = 0) { omregningBeregningService.beregnOmregning(any(), any(), any()) }
    }

    private fun testApplication(block: suspend ApplicationTestBuilder.() -> Unit) {
        io.ktor.server.testing.testApplication {
            runServer(mockOAuth2Server) {
                attachMockContext()
                omregningBeregning(omregningBeregningService)
            }
            block(this)
        }
    }
}
