package no.nav.etterlatte.vedtak

import com.typesafe.config.Config
import com.typesafe.config.ConfigFactory
import io.kotest.matchers.shouldBe
import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.confirmVerified
import io.mockk.mockk
import no.nav.etterlatte.ktor.runServerWithConfig
import no.nav.etterlatte.ktor.startRandomPort
import no.nav.etterlatte.libs.common.feilhaandtering.ExceptionResponse
import no.nav.etterlatte.libs.common.toJson
import no.nav.etterlatte.libs.ktor.route.FoedselsnummerDTO
import no.nav.etterlatte.libs.ktor.token.APP
import no.nav.etterlatte.libs.ktor.token.Claims
import no.nav.etterlatte.libs.ktor.token.Issuer
import no.nav.etterlatte.libs.ktor.token.tokenMedClaims
import no.nav.security.mock.oauth2.MockOAuth2Server
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class VedtakRouteTest {
    private val mockOAuth2Server = MockOAuth2Server()
    private val vedtakService = mockk<VedtakService>()
    private val fnr = "26430489347"
    private lateinit var config: Config

    @BeforeAll
    fun before() {
        mockOAuth2Server.startRandomPort()
        config =
            config(
                mockOAuth2Server.config.httpServer.port(),
                Issuer.AZURE.issuerName,
                Issuer.MASKINPORTEN.issuerName,
            )
    }

    @AfterEach
    fun afterEach() {
        confirmVerified()
        clearAllMocks()
    }

    @AfterAll
    fun after() {
        mockOAuth2Server.shutdown()
    }

    @Test
    fun `skal gi 401 for maskinporten-token`() {
        testApplication {
            val client = runServerWithConfig(applicationConfig = config) { vedtakRoute(vedtakService) }

            val response =
                client.post("/api/v1/vedtak") {
                    contentType(ContentType.Application.Json)
                    header(
                        HttpHeaders.Authorization,
                        "Bearer ${maskinportenToken("nav:etterlatteytelser:vedtaksinformasjon.read")}",
                    )
                    setBody(FoedselsnummerDTO(fnr).toJson())
                }

            response.status shouldBe HttpStatusCode.Unauthorized
            response.body<ExceptionResponse>().code shouldBe "GE-VALIDATE-ISSUER"
            coVerify(exactly = 0) { vedtakService.hentVedtak(any()) }
        }
    }

    @Test
    fun `skal gi 200 for azure-token med rollen les-oms-vedtak`() {
        coEvery { vedtakService.hentVedtak(any()) } returns VedtakTilPerson(emptyList())

        testApplication {
            val client = runServerWithConfig(applicationConfig = config) { vedtakRoute(vedtakService) }

            val response =
                client.post("/api/v1/vedtak") {
                    contentType(ContentType.Application.Json)
                    header(HttpHeaders.Authorization, "Bearer ${azureSystembrukerToken("les-oms-vedtak")}")
                    setBody(FoedselsnummerDTO(fnr).toJson())
                }

            response.status shouldBe HttpStatusCode.OK
            coVerify { vedtakService.hentVedtak(any()) }
        }
    }

    private fun maskinportenToken(scope: String): String =
        mockOAuth2Server
            .issueToken(
                issuerId = Issuer.MASKINPORTEN.issuerName,
                claims =
                    mapOf(
                        "consumer" to mapOf("ID" to "0192:0123456789"),
                        "scope" to scope,
                    ),
            ).serialize()

    private fun azureSystembrukerToken(role: String): String {
        val claimSet =
            tokenMedClaims(
                mapOf(
                    Claims.idtyp to APP,
                    Claims.azp_name to "cluster:appname:dev",
                    Claims.roles to listOf(role),
                ),
            )

        return mockOAuth2Server
            .issueToken(
                issuerId = Issuer.AZURE.issuerName,
                claims = claimSet.allClaims,
            ).serialize()
    }
}

private fun config(
    port: Int,
    vararg issuerIds: String,
) = ConfigFactory.parseMap(
    mapOf(
        "no.nav.security.jwt.issuers" to
            issuerIds.map { issuerId ->
                mapOf(
                    "discoveryurl" to "http://localhost:$port/$issuerId/.well-known/openid-configuration",
                    "issuer_name" to issuerId,
                    "validation.optional_claims" to "aud,nbf,sub",
                )
            },
        "roller" to
            emptyMap<String, String>(),
    ),
)
