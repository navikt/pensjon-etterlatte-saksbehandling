package no.nav.etterlatte.oppgave

import com.typesafe.config.Config
import com.typesafe.config.ConfigFactory
import io.kotest.matchers.shouldBe
import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.etterlatte.ktor.runServerWithConfig
import no.nav.etterlatte.ktor.startRandomPort
import no.nav.etterlatte.ktor.token.CLIENT_ID
import no.nav.etterlatte.ktor.token.issueSystembrukerToken
import no.nav.etterlatte.libs.common.feilhaandtering.ExceptionResponse
import no.nav.etterlatte.libs.common.oppgave.OppgaveIntern
import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.libs.ktor.token.Issuer
import no.nav.security.mock.oauth2.MockOAuth2Server
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.util.UUID

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OppgaveRouteTest {
    private val mockOAuth2Server = MockOAuth2Server()
    private val oppgaveService = mockk<OppgaveService>()
    private lateinit var config: Config

    @BeforeAll
    fun before() {
        mockOAuth2Server.startRandomPort()
        config = config(mockOAuth2Server.config.httpServer.port())
    }

    @AfterEach
    fun afterEach() {
        try {
            confirmVerified()
        } finally {
            clearAllMocks()
        }
    }

    @AfterAll
    fun after() {
        mockOAuth2Server.shutdown()
    }

    private val requestBody = """{"sakId": 12, "journalpostId": "123456789", "beskrivelse": "Test"}"""

    @Test
    fun `skal gi 401 for maskinporten-token mot journalfoering`() {
        testApplication {
            val client = oppgaveApi()
            val response =
                client.post("/api/v1/oppgave/journalfoering") {
                    contentType(ContentType.Application.Json)
                    setBody(requestBody)
                    header(HttpHeaders.Authorization, "Bearer ${maskinportenToken()}")
                }

            response.status shouldBe HttpStatusCode.Unauthorized
            response.body<ExceptionResponse>().code shouldBe "GE-VALIDATE-ISSUER"
            coVerify(exactly = 0) { oppgaveService.opprettOppgave(any(), any()) }
        }
    }

    @Test
    fun `skal gi 401 for azure-token uten rollen opprett-jfr-oppgave`() {
        testApplication {
            val client = oppgaveApi()
            val response =
                client.post("/api/v1/oppgave/journalfoering") {
                    contentType(ContentType.Application.Json)
                    setBody(requestBody)
                    header(HttpHeaders.Authorization, "Bearer ${azureSystembrukerToken("les-oms-sak")}")
                }

            response.status shouldBe HttpStatusCode.Unauthorized
            response.body<ExceptionResponse>().code shouldBe "GE-VALIDATE-ACCESS-ROLE"
            coVerify(exactly = 0) { oppgaveService.opprettOppgave(any(), any()) }
        }
    }

    @Test
    fun `skal gi 200 for azure-token med rollen opprett-jfr-oppgave`() {
        val oppgaveId = UUID.randomUUID()
        val oppgave =
            mockk<OppgaveIntern> {
                every { id } returns oppgaveId
            }
        coEvery { oppgaveService.opprettOppgave(SakId(12), any()) } returns oppgave

        testApplication {
            val client = oppgaveApi()
            val response =
                client.post("/api/v1/oppgave/journalfoering") {
                    contentType(ContentType.Application.Json)
                    setBody(requestBody)
                    header(HttpHeaders.Authorization, "Bearer ${azureSystembrukerToken("opprett-jfr-oppgave")}")
                }

            response.status shouldBe HttpStatusCode.OK
            response.bodyAsText() shouldBe oppgaveId.toString()
            coVerify(exactly = 1) { oppgaveService.opprettOppgave(SakId(12), any()) }
            verify(exactly = 1) { oppgave.id }
        }
    }

    private fun ApplicationTestBuilder.oppgaveApi() =
        runServerWithConfig(applicationConfig = config) {
            oppgaveRoute(oppgaveService)
        }

    private fun maskinportenToken(): String =
        mockOAuth2Server
            .issueToken(
                issuerId = Issuer.MASKINPORTEN.issuerName,
                claims =
                    mapOf(
                        "consumer" to mapOf("ID" to "0192:0123456789"),
                        "scope" to "nav:etterlatteytelser:vedtaksinformasjon.read",
                    ),
            ).serialize()

    private fun azureSystembrukerToken(role: String): String =
        mockOAuth2Server.issueSystembrukerToken(
            mittsystem = "cluster:appname:dev",
            roles = listOf(role),
        )
}

private fun config(port: Int): Config =
    ConfigFactory.parseMap(
        mapOf(
            "no.nav.security.jwt.issuers" to
                listOf(Issuer.AZURE.issuerName, Issuer.MASKINPORTEN.issuerName).map { issuerId ->
                    val utsteder =
                        mapOf(
                            "discoveryurl" to "http://localhost:$port/$issuerId/.well-known/openid-configuration",
                            "issuer_name" to issuerId,
                        )
                    if (issuerId == Issuer.MASKINPORTEN.issuerName) {
                        utsteder + ("validation.optional_claims" to "aud,nbf,sub")
                    } else {
                        utsteder + ("accepted_audience" to CLIENT_ID)
                    }
                },
            "roller" to emptyMap<String, String>(),
        ),
    )
