package no.nav.etterlatte.modules.beregning.avkorting

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.withContext
import no.nav.etterlatte.BehandlingIntegrationTest
import no.nav.etterlatte.Kontekst
import no.nav.etterlatte.common.DatabaseContext
import no.nav.etterlatte.common.Enheter
import no.nav.etterlatte.defaultPersongalleriGydligeFnr
import no.nav.etterlatte.inTransactionIfNeeded
import no.nav.etterlatte.ktor.runServerWithModule
import no.nav.etterlatte.lagContext
import no.nav.etterlatte.libs.common.behandling.BehandlingStatus
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.beregning.AvkortingDto
import no.nav.etterlatte.libs.common.beregning.ForventetInntektDto
import no.nav.etterlatte.libs.testdata.behandling.VirkningstidspunktTestData
import no.nav.etterlatte.mockSaksbehandler
import no.nav.etterlatte.module
import no.nav.etterlatte.modules.beregning.regler.aarsoppgjoer
import no.nav.etterlatte.modules.beregning.regler.avkortinggrunnlag
import no.nav.etterlatte.modules.beregning.regler.beregning
import no.nav.etterlatte.modules.beregning.regler.beregningsperiode
import no.nav.etterlatte.opprettBehandling
import no.nav.etterlatte.soeker
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.YearMonth
import java.util.UUID

internal class AvkortingRouteIntegrationTest : BehandlingIntegrationTest() {

    private val routeBasePath = "/api/beregning/avkorting"

    @BeforeEach
    fun start() {
        startServer(
            grunnlagService =
                mockk(relaxed = true) {
                    every { hentPersongalleri(any<UUID>()) } returns defaultPersongalleriGydligeFnr
                },
        )
    }

    @AfterEach
    fun shutdown() = afterAll()

    @Test
    fun `systembruker kan kopiere avkorting mellom behandlinger i samme sak`() {
        testApplication {
            val client = runServerWithModule(mockOAuth2Server) { module(applicationContext) }
            val kontekst = lagContext(mockSaksbehandler(), DatabaseContext(applicationContext.dataSource))
            val fom = YearMonth.of(2024, 1)
            val (kilde, maal) =
                withContext(Kontekst.asContextElement(kontekst)) {
                    inTransactionIfNeeded {
                        val sak =
                            applicationContext.sakSkrivDao.opprettSak(
                                soeker,
                                SakType.OMSTILLINGSSTOENAD,
                                Enheter.defaultEnhet.enhetNr,
                            )
                        val kilde = opprettBehandling(BehandlingType.FØRSTEGANGSBEHANDLING, sak.id, BehandlingStatus.IVERKSATT)
                        val maal =
                            opprettBehandling(
                                BehandlingType.REVURDERING,
                                sak.id,
                                BehandlingStatus.BEREGNET,
                                virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(fom),
                                revurderingAarsak = Revurderingaarsak.REGULERING,
                                relatertBehandlingId = kilde.id,
                            )
                        applicationContext.behandlingDao.opprettBehandling(kilde)
                        applicationContext.behandlingDao.opprettBehandling(maal)
                        kilde to maal
                    }
                }
            val inntekt = avkortinggrunnlag(inntektTom = 300_000)
            val repositories = applicationContext.beregningRepositoryModule
            repositories.avkortingRepository.lagreAvkorting(
                kilde.id,
                kilde.sakId,
                Avkorting(listOf(aarsoppgjoer(inntektsavkorting = listOf(Inntektsavkorting(inntekt))))),
            )
            repositories.beregningRepository.lagreEllerOppdaterBeregning(
                beregning(beregninger = listOf(beregningsperiode(datoFOM = fom, datoTOM = fom.plusMonths(11))))
                    .copy(behandlingId = maal.id),
            )

            val response =
                client.post("$routeBasePath/${maal.id}/med/${kilde.id}") {
                    addAuthToken(systemBruker)
                }

            response.status shouldBe HttpStatusCode.OK
            val lagret = requireNotNull(repositories.avkortingRepository.hentAvkorting(maal.id)).toDto()
            response.body<AvkortingDto>() shouldBe lagret
            val kopiertInntekt = lagret.avkortingGrunnlag.single() as ForventetInntektDto
            kopiertInntekt.inntektTom shouldBe inntekt.inntektTom
            kopiertInntekt.id shouldNotBe inntekt.id
            lagret.avkortetYtelse.isNotEmpty() shouldBe true
            applicationContext.behandlingDao.hentBehandling(maal.id)?.status shouldBe BehandlingStatus.AVKORTET
        }
    }
}
