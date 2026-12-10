package no.nav.etterlatte.modules.grunnlag

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.headers
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.mockk.Runs
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import no.nav.etterlatte.attachMockContext
import no.nav.etterlatte.behandling.randomSakId
import no.nav.etterlatte.ktor.runServer
import no.nav.etterlatte.ktor.startRandomPort
import no.nav.etterlatte.ktor.token.issueSaksbehandlerToken
import no.nav.etterlatte.ktor.token.issueSystembrukerToken
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.grunnlag.Grunnlagsopplysning
import no.nav.etterlatte.libs.common.grunnlag.NyeSaksopplysninger
import no.nav.etterlatte.libs.common.grunnlag.OppdaterGrunnlagRequest
import no.nav.etterlatte.libs.common.grunnlag.Opplysningsbehov
import no.nav.etterlatte.libs.common.grunnlag.opplysningstyper.Opplysningstype
import no.nav.etterlatte.libs.common.objectMapper
import no.nav.etterlatte.libs.common.serialize
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.libs.common.toJsonNode
import no.nav.etterlatte.libs.testdata.grunnlag.GrunnlagTestData
import no.nav.etterlatte.mockSaksbehandler
import no.nav.security.mock.oauth2.MockOAuth2Server
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import tools.jackson.databind.JsonNode
import java.util.UUID

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class BehandlingGrunnlagRoutesKtTest {
    private val grunnlagService = mockk<GrunnlagService>()
    private val mockOAuth2Server = MockOAuth2Server()

    @BeforeAll
    fun before() {
        mockOAuth2Server.startRandomPort()
    }

    @AfterEach
    fun afterEach() {
        confirmVerified(grunnlagService)
        clearAllMocks()
    }

    @AfterAll
    fun after() {
        mockOAuth2Server.shutdown()
    }

    @Test
    fun `returnerer 401 uten gyldig token`() {
        val behandlingId = UUID.randomUUID()

        testApplication {
            val response = createHttpClient().get("api/grunnlag/behandling/$behandlingId")

            assertEquals(HttpStatusCode.Unauthorized, response.status)
        }
    }

    @Test
    fun `returnerer 404 hvis grunnlag ikke finnes`() {
        val behandlingId = UUID.randomUUID()

        every { grunnlagService.hentOpplysningsgrunnlag(any()) } returns null

        testApplication {
            runServer(mockOAuth2Server, "api/grunnlag") {
                behandlingGrunnlagRoute(
                    grunnlagService,
                )
            }

            val response =
                client.get("api/grunnlag/behandling/$behandlingId") {
                    headers {
                        append(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                        append(HttpHeaders.Authorization, "Bearer ${mockOAuth2Server.issueSaksbehandlerToken()}")
                    }
                }

            assertEquals(HttpStatusCode.NotFound, response.status)
        }

        verify(exactly = 1) { grunnlagService.hentOpplysningsgrunnlag(any()) }
    }

    @Test
    fun `Hent grunnlag for behandling`() {
        val behandlingId = UUID.randomUUID()
        val testData = GrunnlagTestData().hentOpplysningsgrunnlag()

        every { grunnlagService.hentOpplysningsgrunnlag(any<UUID>()) } returns testData

        testApplication {
            val response =
                createHttpClient().get("api/grunnlag/behandling/$behandlingId") {
                    headers {
                        append(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                        append(HttpHeaders.Authorization, "Bearer ${mockOAuth2Server.issueSaksbehandlerToken()}")
                    }
                }

            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals(serialize(testData), response.body<String>())
        }

        verify(exactly = 1) { grunnlagService.hentOpplysningsgrunnlag(any()) }
    }

    @ParameterizedTest
    @EnumSource(Opplysningstype::class)
    fun `Hent grunnlag av type for behandling`(type: Opplysningstype) {
        val behandlingId = UUID.randomUUID()

        val opplysning =
            Grunnlagsopplysning(
                id = UUID.randomUUID(),
                kilde = Grunnlagsopplysning.Pdl(Tidspunkt.now(), null, null),
                opplysningType = type,
                meta = objectMapper.createObjectNode(),
                opplysning = """{}""".toJsonNode(),
            )

        every { grunnlagService.hentGrunnlagAvType(any<UUID>(), any<Opplysningstype>()) } returns opplysning

        testApplication {
            val response =
                createHttpClient().get("api/grunnlag/behandling/$behandlingId/$type") {
                    headers {
                        append(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                        append(HttpHeaders.Authorization, "Bearer ${mockOAuth2Server.issueSaksbehandlerToken()}")
                    }
                }

            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals(serialize(opplysning), response.body<String>())
        }

        verify(exactly = 1) { grunnlagService.hentGrunnlagAvType(behandlingId, type) }
    }

    @Test
    fun `Hent historisk foreldreansvar for behandling`() {
        val behandlingId = UUID.randomUUID()

        val opplysning =
            Grunnlagsopplysning(
                id = UUID.randomUUID(),
                kilde = Grunnlagsopplysning.Pdl(Tidspunkt.now(), null, null),
                opplysningType = Opplysningstype.HISTORISK_FORELDREANSVAR,
                meta = objectMapper.createObjectNode(),
                opplysning = """{}""".toJsonNode(),
            )

        coEvery { grunnlagService.hentHistoriskForeldreansvar(any<UUID>()) } returns opplysning

        testApplication {
            val response =
                createHttpClient().get(
                    "api/grunnlag/behandling/$behandlingId/revurdering/${Opplysningstype.HISTORISK_FORELDREANSVAR}",
                ) {
                    headers {
                        append(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                        append(HttpHeaders.Authorization, "Bearer ${mockOAuth2Server.issueSaksbehandlerToken()}")
                    }
                }

            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals(serialize(opplysning), response.body<String>())
        }

        coVerify(exactly = 1) { grunnlagService.hentHistoriskForeldreansvar(behandlingId) }
    }

    @Test
    fun `Teste endepunkt for lagring av nye saksopplysninger`() {
        val sakId = randomSakId()
        val behandlingId = UUID.randomUUID()
        val opplysninger =
            listOf(
                lagGrunnlagsopplysning(
                    opplysningstype = Opplysningstype.SPRAAK,
                    kilde = Grunnlagsopplysning.Privatperson("fnr", Tidspunkt.now()),
                    verdi = "nb".toJsonNode(),
                ),
            )

        every { grunnlagService.lagreNyeSaksopplysninger(any(), any(), any()) } just Runs

        testApplication {
            val actualResponse =
                createHttpClient().post("api/grunnlag/behandling/$behandlingId/nye-opplysninger") {
                    contentType(ContentType.Application.Json)
                    setBody(NyeSaksopplysninger(sakId, opplysninger))
                    headers {
                        append(HttpHeaders.Authorization, "Bearer ${mockOAuth2Server.issueSaksbehandlerToken()}")
                    }
                }

            assertEquals(HttpStatusCode.OK, actualResponse.status)
        }

        val opplysningerSlot = slot<List<Grunnlagsopplysning<JsonNode>>>()

        coVerify(exactly = 1) {
            grunnlagService.lagreNyeSaksopplysninger(
                sakId,
                behandlingId,
                capture(opplysningerSlot),
            )
        }

        val faktiskOpplysning = opplysningerSlot.captured.single()

        assertEquals(serialize(opplysninger.single()), serialize(faktiskOpplysning))
    }

    @Test
    fun `skal gi 403 ved lagring av nye saksopplysninger naar saksbehandler mangler skrivetilgang`() {
        val behandlingId = UUID.randomUUID()

        testApplication {
            val actualResponse =
                runServer(mockOAuth2Server, "api/grunnlag") {
                    attachMockContext(mockSaksbehandler("Leser", enheter = emptyList()))
                    behandlingGrunnlagRoute(grunnlagService)
                }.post("api/grunnlag/behandling/$behandlingId/nye-opplysninger") {
                    contentType(ContentType.Application.Json)
                    setBody(NyeSaksopplysninger(randomSakId(), emptyList()))
                    headers {
                        append(HttpHeaders.Authorization, "Bearer ${mockOAuth2Server.issueSaksbehandlerToken()}")
                    }
                }

            assertEquals(HttpStatusCode.Forbidden, actualResponse.status)
        }

        coVerify(exactly = 0) { grunnlagService.lagreNyeSaksopplysninger(any(), any(), any()) }
    }

    @Test
    fun `Teste endepunkt for oppretting av grunnlag`() {
        val sakId = randomSakId()
        val behandlingId = UUID.randomUUID()
        val persongalleri = GrunnlagTestData().hentPersonGalleri()
        val opplysningsbehov =
            Opplysningsbehov(
                sakId,
                SakType.BARNEPENSJON,
                persongalleri,
                Grunnlagsopplysning.Saksbehandler.create("ident"),
            )

        coEvery { grunnlagService.opprettGrunnlag(any(), any()) } just Runs

        testApplication {
            val actualResponse =
                createHttpClient().post("api/grunnlag/behandling/$behandlingId/opprett-grunnlag") {
                    contentType(ContentType.Application.Json)
                    setBody(opplysningsbehov)
                    headers {
                        append(HttpHeaders.Authorization, "Bearer ${mockOAuth2Server.issueSystembrukerToken()}")
                    }
                }

            assertEquals(HttpStatusCode.OK, actualResponse.status)
        }

        val behovSlot = slot<Opplysningsbehov>()
        coVerify(exactly = 1) {
            grunnlagService.opprettGrunnlag(
                behandlingId,
                capture(behovSlot),
            )
        }

        assertEquals(opplysningsbehov, behovSlot.captured)
    }

    @Test
    fun `Teste endepunkt for oppdatering av grunnlag`() {
        val sakId = randomSakId()
        val behandlingId = UUID.randomUUID()

        coEvery { grunnlagService.oppdaterGrunnlag(any(), any(), any()) } just Runs

        val request = OppdaterGrunnlagRequest(sakId, SakType.BARNEPENSJON)
        testApplication {
            val actualResponse =
                createHttpClient().post("api/grunnlag/behandling/$behandlingId/oppdater-grunnlag") {
                    contentType(ContentType.Application.Json)
                    setBody(request)
                    headers {
                        append(HttpHeaders.Authorization, "Bearer ${mockOAuth2Server.issueSystembrukerToken()}")
                    }
                }

            assertEquals(HttpStatusCode.OK, actualResponse.status)
        }

        coVerify(exactly = 1) {
            grunnlagService.oppdaterGrunnlag(
                behandlingId,
                sakId,
                SakType.BARNEPENSJON,
            )
        }
    }

    private fun ApplicationTestBuilder.createHttpClient(): HttpClient =
        runServer(mockOAuth2Server, "api/grunnlag") {
            attachMockContext(mockSaksbehandler())
            behandlingGrunnlagRoute(grunnlagService)
        }
}
