package no.nav.etterlatte.behandling.vedtaksvurdering

import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.asContextElement
import no.nav.etterlatte.Context
import no.nav.etterlatte.DatabaseContextTest
import no.nav.etterlatte.Kontekst
import no.nav.etterlatte.behandling.randomSakId
import no.nav.etterlatte.behandling.vedtaksvurdering.routes.samordningSystembrukerVedtakRoute
import no.nav.etterlatte.behandling.vedtaksvurdering.service.VedtakSamordningService
import no.nav.etterlatte.ktor.runServer
import no.nav.etterlatte.ktor.startRandomPort
import no.nav.etterlatte.ktor.token.issueSystembrukerToken
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.person.Folkeregisteridentifikator
import no.nav.etterlatte.libs.common.sak.VedtakSak
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.libs.common.vedtak.Attestasjon
import no.nav.etterlatte.libs.common.vedtak.Behandling
import no.nav.etterlatte.libs.common.vedtak.VedtakFattet
import no.nav.etterlatte.libs.common.vedtak.VedtakSamordningDto
import no.nav.etterlatte.libs.common.vedtak.VedtakStatus
import no.nav.etterlatte.libs.common.vedtak.VedtakType
import no.nav.etterlatte.libs.ktor.route.FoedselsnummerDTO
import no.nav.etterlatte.nyKontekstMedBrukerOgDatabaseContext
import no.nav.security.mock.oauth2.MockOAuth2Server
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.UUID.randomUUID

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SamordningsvedtakRouteTest {
    private val mockOAuth2Server = MockOAuth2Server()
    private val vedtakSamordningService: VedtakSamordningService = mockk()
    private lateinit var context: Context

    @BeforeAll
    fun before() {
        mockOAuth2Server.startRandomPort()
    }

    @BeforeEach
    fun setup() {
        nyKontekstMedBrukerOgDatabaseContext(mockk(relaxed = true), DatabaseContextTest(mockk(relaxed = true)))
        context = Kontekst.get()
    }

    @AfterEach
    fun afterEach() {
        clearAllMocks()
    }

    @AfterAll
    fun after() {
        mockOAuth2Server.shutdown()
    }

    @Test
    fun `skal returnere vedtak naar token har noedvendig gruppe og vedtak eksisterer`() {
        coEvery { vedtakSamordningService.hentVedtak(1234) } returns
            samordningVedtak()

        withTestApplication { client ->
            val response =
                client.get("/api/samordning/vedtak/1234") {
                    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    header(HttpHeaders.Authorization, "Bearer ${token(listOf("dummy", "samordning-read"))}")
                }

            response.status shouldBe HttpStatusCode.OK
            coVerify { vedtakSamordningService.hentVedtak(1234) }
        }
    }

    @Test
    fun `Kan returnere vedtaksliste for sakid i body`() {
        val fomDate = LocalDate.now()
        val fnr = Folkeregisteridentifikator.of(FNR_2)
        coEvery { vedtakSamordningService.hentVedtaksliste(fnr = fnr, sakType = SakType.OMSTILLINGSSTOENAD, fomDato = fomDate) } returns
            listOf(samordningVedtak())
        withTestApplication { client ->
            val response =
                client.post("/api/samordning/vedtak?sakstype=${SakType.OMSTILLINGSSTOENAD}&fomDato=$fomDate") {
                    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    header(HttpHeaders.Authorization, "Bearer ${token(listOf("dummy", "samordning-read"))}")
                    setBody(FoedselsnummerDTO(fnr.value))
                }

            response.status shouldBe HttpStatusCode.OK
            coVerify { vedtakSamordningService.hentVedtaksliste(sakType = SakType.OMSTILLINGSSTOENAD, fomDato = fomDate, fnr = fnr) }
        }
    }

    private fun withTestApplication(function: suspend (HttpClient) -> Unit) {
        testApplication(Kontekst.asContextElement(context)) {
            val client =
                runServer(mockOAuth2Server) {
                    samordningSystembrukerVedtakRoute(vedtakSamordningService)
                }

            function.invoke(client)
        }
    }

    private fun token(roles: List<String>): String = mockOAuth2Server.issueSystembrukerToken(mittsystem = "pensjon-pen", roles = roles)
}

private fun samordningVedtak() =
    VedtakSamordningDto(
        vedtakId = 123456L,
        fnr = FNR_2,
        status = VedtakStatus.IVERKSATT,
        virkningstidspunkt = YearMonth.of(2024, Month.JANUARY),
        sak = VedtakSak(FNR_2, SakType.OMSTILLINGSSTOENAD, id = randomSakId()),
        behandling = Behandling(BehandlingType.REVURDERING, id = UUID.randomUUID()),
        type = VedtakType.ENDRING,
        vedtakFattet = VedtakFattet("SBH", ENHET_1, Tidspunkt.now().minus(2, ChronoUnit.DAYS)),
        attestasjon = Attestasjon("SBH", ENHET_1, Tidspunkt.now().minus(1, ChronoUnit.DAYS)),
        beregning = null,
        perioder = emptyList(),
    )
