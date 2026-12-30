package no.nav.etterlatte.modules.beregning.avkorting

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.behandling.randomSakId
import no.nav.etterlatte.foerstegangsbehandling
import no.nav.etterlatte.funksjonsbrytere.DummyFeatureToggleService
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleService
import no.nav.etterlatte.libs.common.behandling.BehandlingStatus
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.beregning.AvkortingFrontendDto
import no.nav.etterlatte.libs.common.beregning.AvkortingGrunnlagLagreDto
import no.nav.etterlatte.libs.common.feilhaandtering.InternfeilException
import no.nav.etterlatte.libs.common.feilhaandtering.ManglerTilgang
import no.nav.etterlatte.libs.common.feilhaandtering.UgyldigForespoerselException
import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.libs.common.vedtak.Periode
import no.nav.etterlatte.libs.ktor.route.BehandlingTilgangsSjekk
import no.nav.etterlatte.libs.ktor.token.HardkodaSystembruker
import no.nav.etterlatte.libs.testdata.behandling.VirkningstidspunktTestData
import no.nav.etterlatte.modules.behandling.BehandlingService
import no.nav.etterlatte.modules.behandling.BehandlingStatusService
import no.nav.etterlatte.modules.behandling.domain.TilstandException
import no.nav.etterlatte.modules.beregning.Beregning
import no.nav.etterlatte.modules.beregning.BeregningService
import no.nav.etterlatte.modules.beregning.BeregningTestKontekst
import no.nav.etterlatte.modules.beregning.regler.aarsoppgjoer
import no.nav.etterlatte.modules.beregning.regler.avkortinggrunnlagLagreDto
import no.nav.etterlatte.modules.beregning.regler.behandling
import no.nav.etterlatte.modules.beregning.regler.bruker
import no.nav.etterlatte.modules.beregning.sanksjon.SanksjonService
import no.nav.etterlatte.modules.grunnlag.aldersovergang.AldersovergangService
import no.nav.etterlatte.modules.vedtaksvurdering.InnvilgetPeriode
import no.nav.etterlatte.modules.vedtaksvurdering.service.VedtaksvurderingService
import no.nav.etterlatte.modules.vedtaksvurdering.toVedtakSammendragDto
import no.nav.etterlatte.modules.vedtaksvurdering.vedtak
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.time.Month
import java.time.Year
import java.time.YearMonth
import java.util.UUID

@ExtendWith(BeregningTestKontekst::class)
internal class AvkortingServiceTest {
    private val behandlingStatusService: BehandlingStatusService = mockk()
    private val behandlingTilgangsSjekk: BehandlingTilgangsSjekk = mockk()
    private val behandlingService: BehandlingService = mockk()
    private val avkortingRepository: AvkortingRepository = mockk()
    private val beregningService: BeregningService = mockk()
    private val sanksjonService: SanksjonService = mockk()
    private val aldersovergangService: AldersovergangService = mockk()
    private val vedtaksvurderingService: VedtaksvurderingService = mockk()
    private val avkortingReparerAarsoppgjoeret: AvkortingReparerAarsoppgjoeret = mockk()

    private val featureToggleService: FeatureToggleService = DummyFeatureToggleService()

    private val service =
        AvkortingService(
            behandlingService,
            avkortingRepository,
            beregningService,
            sanksjonService,
            aldersovergangService,
            vedtaksvurderingService,
            avkortingReparerAarsoppgjoeret,
            featureToggleService,
            behandlingStatusService,
            behandlingTilgangsSjekk,
        )

    @BeforeEach
    fun beforeEach() {
        clearAllMocks()
        coEvery { behandlingTilgangsSjekk.harTilgangTilBehandling(any(), any(), any()) } returns true
        coEvery { behandlingStatusService.settAvkortet(any(), any(), any()) } returns Unit
        every { sanksjonService.hentSanksjon(any()) } returns emptyList()
        coEvery { vedtaksvurderingService.hentInnvilgedePerioder(any<SakId>()) } returns
            listOf(
                InnvilgetPeriode(
                    Periode(YearMonth.of(1960, 1), null),
                    listOf(vedtak()),
                ),
            )
    }

    @AfterEach
    fun afterEach() {
        confirmVerified(
            behandlingStatusService,
            behandlingTilgangsSjekk,
            behandlingService,
            avkortingRepository,
            beregningService,
            sanksjonService,
            aldersovergangService,
            vedtaksvurderingService,
            avkortingReparerAarsoppgjoeret
        )
        clearAllMocks()
        unmockkObject(AvkortingMapper, AvkortingValider)
    }

    @Test
    fun `skal kreve skrivetilgang foer statussjekken ved reberegning`() =
        runBlocking<Unit> {
            val behandlingId = UUID.randomUUID()
            coEvery { behandlingTilgangsSjekk.harTilgangTilBehandling(behandlingId, true, bruker) } returns false

            assertThrows<ManglerTilgang> { service.tilstandssjekk(behandlingId, bruker) }

            verify(exactly = 0) { behandlingStatusService.settAvkortet(any(), any(), any()) }
            coVerify(exactly = 1) { behandlingTilgangsSjekk.harTilgangTilBehandling(behandlingId, true, bruker) }
            verify(exactly = 0) {
                avkortingRepository.lagreAvkorting(any(), any(), any())
                behandlingStatusService.settAvkortet(any(), any(), false)
            }
        }

    @Test
    fun `skal tillate statussjekk for systembruker`() =
        runBlocking<Unit> {
            val behandlingId = UUID.randomUUID()
            val systembruker = HardkodaSystembruker.etteroppgjoer

            service.tilstandssjekk(behandlingId, systembruker)

            verify(exactly = 1) { behandlingStatusService.settAvkortet(behandlingId, systembruker, true) }
            coVerify(exactly = 0) { behandlingTilgangsSjekk.harTilgangTilBehandling(any(), any(), any()) }
        }

    @Test
    fun `skal viderefoere tekniske feil fra statussjekken`() =
        runBlocking<Unit> {
            val behandlingId = UUID.randomUUID()
            val feil = IllegalStateException("Databasen er utilgjengelig")
            every { behandlingStatusService.settAvkortet(behandlingId, bruker, true) } throws feil

            assertThrows<IllegalStateException> {
                service.tilstandssjekk(behandlingId, bruker)
            } shouldBeSameInstanceAs feil

            verify(exactly = 1) { behandlingStatusService.settAvkortet(behandlingId, bruker, true) }
            coVerifyOrder {
                behandlingTilgangsSjekk.harTilgangTilBehandling(behandlingId, true, bruker)
                behandlingStatusService.settAvkortet(behandlingId, bruker, true)
            }
        }

    @Nested
    inner class HentAvkortingFrontendDto {
        @Test
        fun `Foerstegangsbehandling skal returnere null hvis avkorting ikke finnes`() {
            val behandlingId = UUID.randomUUID()
            val behandling =
                behandling(
                    id = behandlingId,
                    behandlingType = BehandlingType.FØRSTEGANGSBEHANDLING,
                    status = BehandlingStatus.BEREGNET,
                )
            every { avkortingRepository.hentAvkorting(behandlingId) } returns null
            coEvery { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling

            runBlocking {
                service.hentOpprettEllerReberegnAvkorting(behandlingId, bruker) shouldBe null
            }

            coVerify {
                avkortingRepository.hentAvkorting(behandlingId)
                behandlingService.hentDetaljertBehandling(behandlingId, bruker)
                behandling.behandlingType
            }
        }

        @Test
        fun `Foerstegangsbehandling skal hente avkorting hvis finnes fra foer`() {
            val behandlingId = UUID.randomUUID()
            val behandling =
                behandling(
                    id = behandlingId,
                    behandlingType = BehandlingType.FØRSTEGANGSBEHANDLING,
                    status = BehandlingStatus.AVKORTET,
                )
            val avkorting = mockk<Avkorting>(relaxed = true)
            val avkortingFrontend = mockk<AvkortingFrontendDto>()
            val beregning = mockk<Beregning>()

            coEvery { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling
            coEvery { behandlingTilgangsSjekk.harTilgangTilBehandling(behandlingId, true, bruker) } returns false
            every { avkortingRepository.hentAvkorting(behandlingId) } returns avkorting
            every { beregningService.hentBeregningNonnull(behandlingId) } returns beregning
            mockkObject(AvkortingMapper)
            every { AvkortingMapper.avkortingForFrontend(any(), any(), any()) } returns avkortingFrontend
            mockkObject(AvkortingValider)
            every {
                AvkortingValider.paakrevdeInntekterForBeregningAvAvkorting(
                    any(),
                    any(),
                    any(),
                    any(),
                    any(),
                )
            } returns emptyList()
            runBlocking {
                service.hentOpprettEllerReberegnAvkorting(behandlingId, bruker) shouldBeSameInstanceAs avkortingFrontend
            }
            verify(atLeast = 1) {
                avkorting.aarsoppgjoer
                sanksjonService.hentSanksjon(behandlingId)
            }
            coVerify {
                beregningService.hentBeregningNonnull(behandlingId)
                behandlingService.hentDetaljertBehandling(behandlingId, bruker)
                avkortingRepository.hentAvkorting(behandlingId)
                AvkortingMapper.avkortingForFrontend(avkorting, behandling)
                AvkortingValider.paakrevdeInntekterForBeregningAvAvkorting(
                    avkorting,
                    beregning,
                    behandlingType = BehandlingType.FØRSTEGANGSBEHANDLING,
                    any(),
                    any(),
                )
            }
        }

        @ParameterizedTest
        @ValueSource(booleans = [true, false])
        fun `skal ikke lagre avkorting naar mapping eller statusoppdatering feiler`(feilIMapping: Boolean) =
            runBlocking<Unit> {
                val behandling = behandling(status = BehandlingStatus.BEREGNET)
                val behandlingId = behandling.id
                val avkorting = mockk<Avkorting>(relaxed = true)
                val beregnetAvkorting = mockk<Avkorting>()
                val beregning = mockk<Beregning>()
                val feil = TilstandException.UgyldigTilstand("Statusendringen feilet")
                every { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling
                every { avkortingRepository.hentAvkorting(behandlingId) } returns avkorting
                every { beregningService.hentBeregningNonnull(behandlingId) } returns beregning
                every { avkorting.beregnAvkorting(any(), beregning, any(), any(), any()) } returns beregnetAvkorting
                every { avkortingRepository.lagreAvkorting(behandlingId, behandling.sak, beregnetAvkorting) } returns Unit
                every { behandlingStatusService.settAvkortet(behandlingId, bruker, false) } throws feil
                mockkObject(AvkortingMapper)
                every { AvkortingMapper.avkortingForFrontend(any(), any(), any()) } answers {
                    if (feilIMapping) throw feil
                    mockk()
                }
                mockkObject(AvkortingValider)
                every { AvkortingValider.paakrevdeInntekterForBeregningAvAvkorting(any(), any(), any(), any(), any()) } returns emptyList()

                assertThrows<TilstandException.UgyldigTilstand> {
                    service.hentOpprettEllerReberegnAvkorting(behandlingId, bruker)
                } shouldBeSameInstanceAs feil

                coVerify {
                    behandlingService.hentDetaljertBehandling(behandlingId, bruker)
                    avkortingRepository.hentAvkorting(behandlingId)
                    beregningService.hentBeregningNonnull(behandlingId)
                    avkorting.aarsoppgjoer
                    avkorting.beregnAvkorting(any(), beregning, any(), any(), any())
                    AvkortingMapper.avkortingForFrontend(beregnetAvkorting, behandling)
                    behandlingStatusService.settAvkortet(behandlingId, bruker, true)
                    behandlingTilgangsSjekk.harTilgangTilBehandling(behandlingId, true, bruker)
                    sanksjonService.hentSanksjon(behandlingId)
                    AvkortingValider.paakrevdeInntekterForBeregningAvAvkorting(any(), any(), any(), any(), any())
                }
                verify(exactly = 0) { avkortingRepository.lagreAvkorting(any(), any(), any()) }
                verify(exactly = if (feilIMapping) 0 else 1) { behandlingStatusService.settAvkortet(behandlingId, bruker, false) }
            }

        @Test
        fun `Foerstegangsbehandling skal reberegne avkorting hvis beregning er beregnet paa nytt`() {
            val behandlingId = UUID.randomUUID()
            val sakId = randomSakId()
            val behandling =
                behandling(
                    id = behandlingId,
                    sak = sakId,
                    behandlingType = BehandlingType.FØRSTEGANGSBEHANDLING,
                    status = BehandlingStatus.BEREGNET,
                    virkningstidspunkt =
                        VirkningstidspunktTestData.virkningstidsunkt(
                            YearMonth.of(
                                Year.now().value,
                                1,
                            ),
                        ),
                )
            val eksisterendeAvkorting = mockk<Avkorting>(relaxed = true)
            val beregning = mockk<Beregning>()
            val reberegnetAvkorting = mockk<Avkorting>(relaxed = true)
            val avkortingFrontend = mockk<AvkortingFrontendDto>()

            coEvery { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling
            every { avkortingRepository.hentAvkorting(behandlingId) } returns eksisterendeAvkorting
            every { beregningService.hentBeregningNonnull(any()) } returns beregning
            every {
                eksisterendeAvkorting.beregnAvkorting(
                    any(),
                    any(),
                    any(),
                    any(),
                    any(),
                )
            } returns reberegnetAvkorting
            every { avkortingRepository.lagreAvkorting(any(), any(), any()) } returns Unit
            every { sanksjonService.hentSanksjon(behandlingId) } returns emptyList()
            coEvery { behandlingStatusService.settAvkortet(any(), any(), any()) } returns Unit
            mockkObject(AvkortingMapper)
            every { AvkortingMapper.avkortingForFrontend(any(), any(), any()) } returns avkortingFrontend
            mockkObject(AvkortingValider)
            every {
                AvkortingValider.paakrevdeInntekterForBeregningAvAvkorting(
                    any(),
                    any(),
                    any(),
                    any(),
                    any(),
                )
            } returns emptyList()

            runBlocking {
                service.hentOpprettEllerReberegnAvkorting(behandlingId, bruker) shouldBeSameInstanceAs avkortingFrontend
            }
            coVerifyOrder {
                AvkortingMapper.avkortingForFrontend(reberegnetAvkorting, behandling)
                behandlingStatusService.settAvkortet(behandlingId, bruker, false)
                avkortingRepository.lagreAvkorting(behandlingId, sakId, reberegnetAvkorting)
            }
            coVerify(exactly = 1) {
                behandlingStatusService.settAvkortet(behandlingId, bruker, true)
                behandlingTilgangsSjekk.harTilgangTilBehandling(behandlingId, true, bruker)
                eksisterendeAvkorting.beregnAvkorting(any(), beregning, any(), any(), any())
                avkortingRepository.lagreAvkorting(behandlingId, sakId, reberegnetAvkorting)
                behandlingStatusService.settAvkortet(behandlingId, bruker, false)
                AvkortingMapper.avkortingForFrontend(reberegnetAvkorting, behandling)
                avkortingRepository.hentAvkorting(behandlingId)
                AvkortingValider.paakrevdeInntekterForBeregningAvAvkorting(
                    eksisterendeAvkorting,
                    beregning,
                    BehandlingType.FØRSTEGANGSBEHANDLING,
                    any(),
                    any(),
                )
            }
            coVerify(exactly = 2) {
                beregningService.hentBeregningNonnull(behandlingId)
                behandlingService.hentDetaljertBehandling(behandlingId, bruker)
                sanksjonService.hentSanksjon(behandlingId)
            }
            verify {
                eksisterendeAvkorting.aarsoppgjoer
            }
        }

        @Test
        fun `Revurdering skal returnere eksisterende avkorting hvis allerede beregnet`() {
            val behandlingId = UUID.randomUUID()
            val behandlingStatusEtterBeregnet = BehandlingStatus.AVKORTET
            val behandling =
                behandling(
                    id = behandlingId,
                    status = behandlingStatusEtterBeregnet,
                    behandlingType = BehandlingType.REVURDERING,
                    sak = randomSakId(),
                    virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(YearMonth.of(2024, 1)),
                )
            val forrigeBehandlingId = UUID.randomUUID()
            val eksisterendeAvkorting = mockk<Avkorting>(relaxed = true)
            val beregning =
                mockk<Beregning> {
                    every { beregningsperioder } returns emptyList()
                }
            val forrigeAvkorting = mockk<Avkorting>(relaxed = true)
            val avkortingFrontend = mockk<AvkortingFrontendDto>()
            val alleVedtak =
                listOf(
                    vedtakSammendragDto(behandlingId = forrigeBehandlingId),
                )

            coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns behandling
            coEvery { vedtaksvurderingService.hentIverksatteVedtakISak(any()) } returns alleVedtak

            every {
                avkortingReparerAarsoppgjoeret.hentAvkortingMedReparertAarsoppgjoer(
                    any(),
                    any(),
                    any(),
                )
            } returns forrigeAvkorting
            every { avkortingRepository.hentAvkorting(behandlingId) } returns eksisterendeAvkorting
            every { avkortingRepository.hentAvkorting(forrigeBehandlingId) } returns forrigeAvkorting
            every { beregningService.hentBeregningNonnull(behandlingId) } returns beregning
            mockkObject(AvkortingMapper)
            every { AvkortingMapper.avkortingForFrontend(any(), any(), any()) } returns avkortingFrontend
            mockkObject(AvkortingValider)
            every {
                AvkortingValider.paakrevdeInntekterForBeregningAvAvkorting(
                    any(),
                    any(),
                    any(),
                    any(),
                    any(),
                )
            } returns emptyList()

            runBlocking {
                service.hentOpprettEllerReberegnAvkorting(behandlingId, bruker)
            }

            verify(atLeast = 1) {
                eksisterendeAvkorting.aarsoppgjoer
                forrigeAvkorting.aarsoppgjoer
            }
            coVerify(exactly = 1) {
                avkortingRepository.hentAvkorting(behandlingId)
                vedtaksvurderingService.hentIverksatteVedtakISak(behandling.sak)
                avkortingReparerAarsoppgjoeret.hentAvkortingMedReparertAarsoppgjoer(
                    forrigeAvkorting,
                    any(),
                    any(),
                )
                avkortingRepository.hentAvkorting(forrigeBehandlingId)
                beregningService.hentBeregningNonnull(behandlingId)
                AvkortingMapper.avkortingForFrontend(eksisterendeAvkorting, behandling, forrigeAvkorting)
                AvkortingValider.paakrevdeInntekterForBeregningAvAvkorting(
                    eksisterendeAvkorting,
                    beregning,
                    BehandlingType.REVURDERING,
                    any(),
                    any(),
                )
                vedtaksvurderingService.hentInnvilgedePerioder(behandling.sak)
                sanksjonService.hentSanksjon(behandlingId)
            }

            coVerify(exactly = 2) {
                behandlingService.hentDetaljertBehandling(behandlingId, bruker)
            }
        }

        @Test
        fun `Revurdering skal opprette ny avkorting ved aa kopiere tidligere hvis avkorting ikke finnes fra foer`() {
            val behandlingId = UUID.randomUUID()
            val sakId = randomSakId()
            val behandling =
                behandling(
                    id = behandlingId,
                    sak = sakId,
                    behandlingType = BehandlingType.REVURDERING,
                    virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(YearMonth.of(2024, 1)),
                )
            val forrigeBehandlingId = UUID.randomUUID()
            val forrigeAvkorting =
                mockk<Avkorting> {
                    every { aarsoppgjoer } returns listOf(aarsoppgjoer(2024))
                }
            val kopiertAvkorting = mockk<Avkorting>(relaxed = true)
            val beregning = mockk<Beregning>()
            val beregnetAvkorting = mockk<Avkorting>(relaxed = true)
            val avkortingFrontend = mockk<AvkortingFrontendDto>()
            val alleVedtak =
                listOf(
                    vedtakSammendragDto(behandlingId = forrigeBehandlingId),
                )

            coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns behandling
            coEvery { vedtaksvurderingService.hentIverksatteVedtakISak(any()) } returns alleVedtak
            every {
                avkortingReparerAarsoppgjoeret.hentAvkortingMedReparertAarsoppgjoer(
                    any(),
                    any(),
                    any(),
                )
            } returns forrigeAvkorting
            every { avkortingRepository.hentAvkorting(forrigeBehandlingId) } returns forrigeAvkorting
            every { avkortingRepository.hentAvkorting(behandlingId) } returns null
            every { beregningService.hentBeregningNonnull(any()) } returns beregning
            every { sanksjonService.hentSanksjon(behandlingId) } returns emptyList()
            every { forrigeAvkorting.kopierAvkorting() } returns kopiertAvkorting
            every { kopiertAvkorting.beregnAvkorting(any(), any(), any(), any(), any()) } returns beregnetAvkorting
            every { avkortingRepository.lagreAvkorting(any(), any(), any()) } returns Unit
            coEvery { behandlingStatusService.settAvkortet(any(), any(), any()) } returns Unit
            mockkObject(AvkortingMapper)
            every { AvkortingMapper.avkortingForFrontend(any(), any(), any()) } returns avkortingFrontend
            mockkObject(AvkortingValider)
            every {
                AvkortingValider.paakrevdeInntekterForBeregningAvAvkorting(
                    any(),
                    any(),
                    any(),
                    any(),
                    any(),
                )
            } returns emptyList()

            runBlocking {
                service.hentOpprettEllerReberegnAvkorting(behandlingId, bruker)
            }

            coVerify(exactly = 1) {
                behandlingStatusService.settAvkortet(behandlingId, bruker, true)
                behandlingTilgangsSjekk.harTilgangTilBehandling(behandlingId, true, bruker)
                vedtaksvurderingService.hentIverksatteVedtakISak(behandling.sak)
                avkortingReparerAarsoppgjoeret.hentAvkortingMedReparertAarsoppgjoer(
                    forrigeAvkorting,
                    any(),
                    any(),
                )
                avkortingRepository.hentAvkorting(forrigeBehandlingId)
                forrigeAvkorting.kopierAvkorting()
                kopiertAvkorting.beregnAvkorting(any(), beregning, any(), any(), any())
                avkortingRepository.lagreAvkorting(behandlingId, sakId, beregnetAvkorting)
                behandlingStatusService.settAvkortet(behandlingId, bruker, false)
                AvkortingMapper.avkortingForFrontend(beregnetAvkorting, behandling, forrigeAvkorting)
                avkortingRepository.hentAvkorting(behandlingId)
                AvkortingValider.paakrevdeInntekterForBeregningAvAvkorting(
                    forrigeAvkorting,
                    beregning,
                    BehandlingType.REVURDERING,
                    any(),
                    any(),
                )
                vedtaksvurderingService.hentInnvilgedePerioder(sakId)
            }
            coVerify(exactly = 2) {
                sanksjonService.hentSanksjon(behandlingId)
                beregningService.hentBeregningNonnull(behandlingId)
                behandlingService.hentDetaljertBehandling(behandlingId, bruker)
            }
            verify {
                forrigeAvkorting.aarsoppgjoer
            }
        }

        @Test
        fun `Revurdering skal reberegne avkorting hvis beregning er beregnet paa nytt`() {
            val behandlingId = UUID.randomUUID()
            val sakId = randomSakId()
            val behandlingBeregnetStatus = BehandlingStatus.BEREGNET
            val behandling =
                behandling(
                    id = behandlingId,
                    sak = sakId,
                    status = behandlingBeregnetStatus,
                    behandlingType = BehandlingType.REVURDERING,
                    virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(YearMonth.of(2024, 1)),
                )
            val forrigeBehandlingId = UUID.randomUUID()
            val eksisterendeAvkorting = mockk<Avkorting>(relaxed = true)
            val forrigeAvkorting = mockk<Avkorting>(relaxed = true)
            val beregning = mockk<Beregning>()
            val reberegnetAvkorting = mockk<Avkorting>(relaxed = true)
            val avkortingFrontend = mockk<AvkortingFrontendDto>()
            val alleVedtak =
                listOf(
                    vedtakSammendragDto(behandlingId = forrigeBehandlingId),
                )

            coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns behandling
            coEvery { vedtaksvurderingService.hentIverksatteVedtakISak(any()) } returns alleVedtak
            every {
                avkortingReparerAarsoppgjoeret.hentAvkortingMedReparertAarsoppgjoer(
                    any(),
                    any(),
                    any(),
                )
            } returns forrigeAvkorting
            every { avkortingRepository.hentAvkorting(behandlingId) } returns eksisterendeAvkorting
            every { avkortingRepository.hentAvkorting(forrigeBehandlingId) } returns forrigeAvkorting
            every { beregningService.hentBeregningNonnull(any()) } returns beregning
            every { sanksjonService.hentSanksjon(behandlingId) } returns emptyList()
            every {
                eksisterendeAvkorting.beregnAvkorting(
                    any(),
                    any(),
                    any(),
                    any(),
                    any(),
                )
            } returns reberegnetAvkorting
            every { avkortingRepository.lagreAvkorting(any(), any(), any()) } returns Unit
            coEvery { behandlingStatusService.settAvkortet(any(), any(), any()) } returns Unit
            mockkObject(AvkortingMapper)
            every { AvkortingMapper.avkortingForFrontend(any(), any(), any()) } returns avkortingFrontend
            mockkObject(AvkortingValider)
            every {
                AvkortingValider.paakrevdeInntekterForBeregningAvAvkorting(
                    any(),
                    any(),
                    any(),
                    any(),
                    any(),
                )
            } returns emptyList()

            runBlocking {
                service.hentOpprettEllerReberegnAvkorting(behandlingId, bruker)
            }

            verify(atLeast = 1) {
                eksisterendeAvkorting.aarsoppgjoer
                forrigeAvkorting.aarsoppgjoer
            }
            coVerify(exactly = 1) {
                behandlingStatusService.settAvkortet(behandlingId, bruker, true)
                behandlingTilgangsSjekk.harTilgangTilBehandling(behandlingId, true, bruker)
                vedtaksvurderingService.hentIverksatteVedtakISak(behandling.sak)
                avkortingReparerAarsoppgjoeret.hentAvkortingMedReparertAarsoppgjoer(
                    forrigeAvkorting,
                    alleVedtak.map { it.toVedtakSammendragDto() },
                    any(),
                )
                avkortingRepository.hentAvkorting(forrigeBehandlingId)
                eksisterendeAvkorting.beregnAvkorting(any(), beregning, any(), any(), any())
                avkortingRepository.lagreAvkorting(behandlingId, sakId, reberegnetAvkorting)
                behandlingStatusService.settAvkortet(behandlingId, bruker, false)
                AvkortingMapper.avkortingForFrontend(reberegnetAvkorting, behandling, forrigeAvkorting)
                avkortingRepository.hentAvkorting(behandlingId)
                AvkortingValider.paakrevdeInntekterForBeregningAvAvkorting(
                    eksisterendeAvkorting,
                    beregning,
                    BehandlingType.REVURDERING,
                    any(),
                    any(),
                )
                vedtaksvurderingService.hentInnvilgedePerioder(sakId)
            }
            coVerify(exactly = 2) {
                beregningService.hentBeregningNonnull(behandlingId)
                behandlingService.hentDetaljertBehandling(behandlingId, bruker)
                sanksjonService.hentSanksjon(behandlingId)
            }
            verify {
                eksisterendeAvkorting.aarsoppgjoer
            }
        }
    }

    @Nested
    inner class LagreAvkorting {
        val endretGrunnlag = mockk<AvkortingGrunnlagLagreDto>()
        val beregning = mockk<Beregning>()
        val eksisterendeAvkorting = mockk<Avkorting>(relaxed = true)
        val beregnetAvkorting = mockk<Avkorting>(relaxed = true)
        val avkortingFrontend = mockk<AvkortingFrontendDto>()

        @Test
        fun `skal gi internfeil uten aa lagre naar aldersovergang mangler`() =
            runBlocking<Unit> {
                val behandling = behandling()
                val behandlingId = behandling.id
                every { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling
                every { avkortingRepository.hentAvkorting(behandlingId) } returns eksisterendeAvkorting
                every { beregningService.hentBeregningNonnull(behandlingId) } returns beregning
                mockkObject(AvkortingValider)
                every { AvkortingValider.validerInntekter(any(), any(), any(), any(), any(), any(), any()) } returns Unit
                every { aldersovergangService.aldersovergangMaaned(behandling.sak, behandling.sakType) } returns null

                val feil =
                    assertThrows<InternfeilException> {
                        service.beregnAvkortingMedNyeGrunnlag(behandlingId, listOf(endretGrunnlag), bruker)
                    }

                feil.somJsonRespons().status shouldBe 500
                feil.detail shouldBe "Mangler måned for aldersovergang for sakId=${behandling.sak} sakType=${behandling.sakType}"
                coVerify {
                    behandlingTilgangsSjekk.harTilgangTilBehandling(behandlingId, true, bruker)
                    behandlingStatusService.settAvkortet(behandlingId, bruker, true)
                    behandlingService.hentDetaljertBehandling(behandlingId, bruker)
                    avkortingRepository.hentAvkorting(behandlingId)
                    beregningService.hentBeregningNonnull(behandlingId)
                    sanksjonService.hentSanksjon(behandlingId)
                    vedtaksvurderingService.hentInnvilgedePerioder(behandling.sak)
                    AvkortingValider.validerInntekter(any(), any(), any(), any(), any(), any(), any())
                    aldersovergangService.aldersovergangMaaned(behandling.sak, behandling.sakType)
                }
                verify(exactly = 0) { avkortingRepository.lagreAvkorting(any(), any(), any()) }
                verify(exactly = 0) { behandlingStatusService.settAvkortet(any(), any(), false) }
            }

        @Test
        fun `Skal beregne og lagre avkorting for førstegangsbehandling`() {
            val behandlingId = UUID.randomUUID()
            val sakId = randomSakId()
            val behandling =
                behandling(
                    id = behandlingId,
                    sak = sakId,
                    behandlingType = BehandlingType.FØRSTEGANGSBEHANDLING,
                    virkningstidspunkt =
                        VirkningstidspunktTestData.virkningstidsunkt(
                            YearMonth.of(
                                Year.now().value,
                                1,
                            ),
                        ),
                )

            every { avkortingRepository.hentAvkorting(any()) } returns eksisterendeAvkorting
            coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns behandling
            mockkObject(AvkortingValider)
            every { AvkortingValider.validerInntekter(any(), any(), any(), any(), any(), any(), any()) } returns Unit
            every { beregningService.hentBeregningNonnull(any()) } returns beregning
            every { sanksjonService.hentSanksjon(behandlingId) } returns emptyList()
            coEvery { aldersovergangService.aldersovergangMaaned(any(), any()) } returns YearMonth.of(1900, 1)
            every { endretGrunnlag.fom } returns YearMonth.of(2024, 1)
            every {
                eksisterendeAvkorting.beregnAvkortingMedNyeGrunnlag(
                    any(),
                    any(),
                    any(),
                    any(),
                    any(),
                    any(),
                )
            } returns beregnetAvkorting
            every { avkortingRepository.lagreAvkorting(any(), any(), any()) } returns Unit
            coEvery { behandlingStatusService.settAvkortet(any(), any(), any()) } returns Unit
            mockkObject(AvkortingMapper)
            every { AvkortingMapper.avkortingForFrontend(any(), any(), any()) } returns avkortingFrontend

            runBlocking {
                service.beregnAvkortingMedNyeGrunnlag(
                    behandlingId,
                    listOf(endretGrunnlag),
                    bruker,
                ) shouldBeSameInstanceAs avkortingFrontend
            }

            coVerify(exactly = 1) {
                behandlingStatusService.settAvkortet(behandlingId, bruker, true)
                behandlingTilgangsSjekk.harTilgangTilBehandling(behandlingId, true, bruker)
                behandlingService.hentDetaljertBehandling(behandlingId, bruker)
                AvkortingValider.validerInntekter(
                    behandling = behandling,
                    beregning = beregning,
                    eksisterendeAvkorting = eksisterendeAvkorting,
                    nyeGrunnlag = listOf(endretGrunnlag),
                    any(),
                    any(),
                    any(),
                )
                beregningService.hentBeregningNonnull(behandlingId)
                sanksjonService.hentSanksjon(behandlingId)
                aldersovergangService.aldersovergangMaaned(behandling.sak, SakType.OMSTILLINGSSTOENAD)
                endretGrunnlag.fom
                eksisterendeAvkorting.beregnAvkortingMedNyeGrunnlag(
                    listOf(
                        endretGrunnlag,
                    ),
                    bruker,
                    beregning,
                    any(),
                    any(),
                    any(),
                )
                avkortingRepository.lagreAvkorting(behandlingId, sakId, beregnetAvkorting)
                behandlingStatusService.settAvkortet(behandlingId, bruker, false)
                AvkortingMapper.avkortingForFrontend(beregnetAvkorting, behandling)
                vedtaksvurderingService.hentInnvilgedePerioder(sakId)
            }
            coVerify(exactly = 1) {
                avkortingRepository.hentAvkorting(behandlingId)
            }
        }

        @Test
        fun `Lagre avkorting for revurdering henter og legger til avkorting fra forrige vedtak`() {
            val revurderingId = UUID.randomUUID()
            val sakId = randomSakId()
            val revurdering =
                behandling(
                    id = revurderingId,
                    sak = sakId,
                    behandlingType = BehandlingType.REVURDERING,
                    virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(YearMonth.of(2024, 3)),
                )
            val forrigeBehandling = UUID.randomUUID()
            val forrigeAvkorting = mockk<Avkorting>(relaxed = true)
            val alleVedtak =
                listOf(
                    vedtakSammendragDto(behandlingId = forrigeBehandling),
                )

            every { avkortingRepository.hentAvkorting(revurderingId) } returns eksisterendeAvkorting
            coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns revurdering
            mockkObject(AvkortingValider)
            every { AvkortingValider.validerInntekter(any(), any(), any(), any(), any(), any(), any()) } returns Unit
            every { beregningService.hentBeregningNonnull(any()) } returns beregning
            every { sanksjonService.hentSanksjon(revurderingId) } returns emptyList()
            coEvery { aldersovergangService.aldersovergangMaaned(any(), any()) } returns YearMonth.of(1900, 1)
            every { endretGrunnlag.fom } returns YearMonth.of(2024, 1)
            every {
                eksisterendeAvkorting.beregnAvkortingMedNyeGrunnlag(any(), any(), any(), any(), any(), any())
            } returns beregnetAvkorting
            every { avkortingRepository.lagreAvkorting(any(), any(), any()) } returns Unit
            coEvery { vedtaksvurderingService.hentIverksatteVedtakISak(any()) } returns alleVedtak
            every {
                avkortingReparerAarsoppgjoeret.hentAvkortingMedReparertAarsoppgjoer(
                    any(),
                    any(),
                    any(),
                )
            } returns forrigeAvkorting
            every { avkortingRepository.hentAvkorting(forrigeBehandling) } returns forrigeAvkorting
            coEvery { behandlingStatusService.settAvkortet(any(), any(), any()) } returns Unit
            mockkObject(AvkortingMapper)
            every { AvkortingMapper.avkortingForFrontend(any(), any(), any()) } returns avkortingFrontend

            runBlocking {
                service.beregnAvkortingMedNyeGrunnlag(
                    revurderingId,
                    listOf(endretGrunnlag),
                    bruker,
                ) shouldBeSameInstanceAs avkortingFrontend
            }

            verify(atLeast = 1) { forrigeAvkorting.aarsoppgjoer }
            coVerify(exactly = 1) {
                behandlingStatusService.settAvkortet(revurderingId, bruker, true)
                behandlingTilgangsSjekk.harTilgangTilBehandling(revurderingId, true, bruker)
                behandlingService.hentDetaljertBehandling(revurderingId, bruker)
                AvkortingValider.validerInntekter(
                    behandling = revurdering,
                    beregning = beregning,
                    eksisterendeAvkorting = eksisterendeAvkorting,
                    nyeGrunnlag = listOf(endretGrunnlag),
                    sanksjoner = emptyList(),
                    krevInntektForNesteAar = true,
                    eksisterendeOpphoerFom = null,
                )
                beregningService.hentBeregningNonnull(revurderingId)
                sanksjonService.hentSanksjon(revurderingId)
                aldersovergangService.aldersovergangMaaned(sakId, SakType.OMSTILLINGSSTOENAD)
                endretGrunnlag.fom
                eksisterendeAvkorting.beregnAvkortingMedNyeGrunnlag(
                    listOf(
                        endretGrunnlag,
                    ),
                    bruker,
                    beregning,
                    any(),
                    any(),
                    any(),
                )
                avkortingRepository.lagreAvkorting(revurderingId, sakId, beregnetAvkorting)
                avkortingReparerAarsoppgjoeret.hentAvkortingMedReparertAarsoppgjoer(
                    forrigeAvkorting,
                    alleVedtak.map { it.toVedtakSammendragDto() },
                    any(),
                )
                avkortingRepository.hentAvkorting(forrigeBehandling)
                behandlingStatusService.settAvkortet(revurderingId, bruker, false)
                AvkortingMapper.avkortingForFrontend(beregnetAvkorting, revurdering, forrigeAvkorting)
                avkortingRepository.hentAvkorting(revurderingId)
                vedtaksvurderingService.hentIverksatteVedtakISak(sakId)
            }
            coVerify(exactly = 2) {
                vedtaksvurderingService.hentInnvilgedePerioder(sakId)
            }
        }

        @Test
        fun `Skal feile ved lagring av avkortinggrunnlag hvis behandling er i feil tilstand`() {
            val behandlingId = UUID.randomUUID()
            coEvery { behandlingStatusService.settAvkortet(behandlingId, bruker, true) } throws
                TilstandException.UgyldigTilstand("Ugyldig status")

            runBlocking {
                assertThrows<AvkortingBehandlingFeilStatus> {
                    service.beregnAvkortingMedNyeGrunnlag(
                        behandlingId,
                        listOf(avkortinggrunnlagLagreDto(fom = YearMonth.of(2024, 1))),
                        bruker,
                    )
                }
            }

            coVerify {
                behandlingTilgangsSjekk.harTilgangTilBehandling(behandlingId, true, bruker)
                behandlingStatusService.settAvkortet(behandlingId, bruker, true)
            }
        }

        @Test
        fun `Skal beregne og lagre avkorting me opphør grunnet aldersovergang`() {
            val behandlingId = UUID.randomUUID()
            val sakId = randomSakId()
            val behandling =
                behandling(
                    id = behandlingId,
                    sak = sakId,
                    behandlingType = BehandlingType.FØRSTEGANGSBEHANDLING,
                    virkningstidspunkt =
                        VirkningstidspunktTestData.virkningstidsunkt(
                            YearMonth.of(
                                Year.now().value,
                                1,
                            ),
                        ),
                )
            val foedselsdato67aar = YearMonth.of(2024, 6)

            every { avkortingRepository.hentAvkorting(any()) } returns eksisterendeAvkorting
            coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns behandling
            mockkObject(AvkortingValider)
            every { AvkortingValider.validerInntekter(any(), any(), any(), any(), any(), any(), any()) } returns Unit
            every { beregningService.hentBeregningNonnull(any()) } returns beregning
            every { sanksjonService.hentSanksjon(behandlingId) } returns emptyList()
            coEvery { aldersovergangService.aldersovergangMaaned(any(), any()) } returns foedselsdato67aar
            every { endretGrunnlag.fom } returns YearMonth.of(2024, 1)
            every {
                eksisterendeAvkorting.beregnAvkortingMedNyeGrunnlag(any(), any(), any(), any(), any(), any(), any())
            } returns beregnetAvkorting
            every { avkortingRepository.lagreAvkorting(any(), any(), any()) } returns Unit
            coEvery { behandlingStatusService.settAvkortet(any(), any(), any()) } returns Unit
            mockkObject(AvkortingMapper)
            every { AvkortingMapper.avkortingForFrontend(any(), any(), any()) } returns avkortingFrontend

            runBlocking {
                service.beregnAvkortingMedNyeGrunnlag(
                    behandlingId,
                    listOf(endretGrunnlag),
                    bruker,
                ) shouldBeSameInstanceAs avkortingFrontend
            }

            coVerify(exactly = 1) {
                behandlingStatusService.settAvkortet(behandlingId, bruker, true)
                behandlingTilgangsSjekk.harTilgangTilBehandling(behandlingId, true, bruker)
                behandlingService.hentDetaljertBehandling(behandlingId, bruker)
                AvkortingValider.validerInntekter(
                    behandling = behandling,
                    beregning = beregning,
                    eksisterendeAvkorting = eksisterendeAvkorting,
                    nyeGrunnlag = listOf(endretGrunnlag),
                    sanksjoner = emptyList(),
                    krevInntektForNesteAar = true,
                    eksisterendeOpphoerFom = null,
                )
                beregningService.hentBeregningNonnull(behandlingId)
                sanksjonService.hentSanksjon(behandlingId)
                aldersovergangService.aldersovergangMaaned(behandling.sak, SakType.OMSTILLINGSSTOENAD)
                endretGrunnlag.fom
                eksisterendeAvkorting.beregnAvkortingMedNyeGrunnlag(
                    listOf(endretGrunnlag),
                    bruker,
                    beregning,
                    emptyList(),
                    null,
                    any(),
                    foedselsdato67aar,
                )
                avkortingRepository.lagreAvkorting(behandlingId, sakId, beregnetAvkorting)
                behandlingStatusService.settAvkortet(behandlingId, bruker, false)
                AvkortingMapper.avkortingForFrontend(beregnetAvkorting, behandling)
                vedtaksvurderingService.hentInnvilgedePerioder(sakId)
            }
            coVerify(exactly = 1) {
                avkortingRepository.hentAvkorting(behandlingId)
            }

        }
    }

    @Test
    fun `hvis virk for ny behandling er i et nytt aar maa den vaere i januar`() {
        val behandling = behandling()
        val forrigeBehandlingId = UUID.randomUUID()
        coEvery { vedtaksvurderingService.hentIverksatteVedtakISak(any()) } returns
            listOf(
                vedtak(behandlingId = forrigeBehandlingId, virkningstidspunkt = YearMonth.of(2026, 2)),
            )
        every { avkortingRepository.hentAvkorting(forrigeBehandlingId) } returns
            Avkorting(listOf(aarsoppgjoer(2025)))

        shouldThrow<NyeAarMedInntektMaaStarteIJanuar> {
            runBlocking {
                service.hentAvkortingForrigeBehandling(
                    behandling = behandling,
                    virkningstidspunkt = YearMonth.now(),
                )
            }
        }

        coVerify {
            avkortingRepository.hentAvkorting(forrigeBehandlingId)
            vedtaksvurderingService.hentIverksatteVedtakISak(behandling.sak)
            vedtaksvurderingService.hentInnvilgedePerioder(behandling.sak)
        }
    }

    @Test
    fun `opphørt sak som starter opp igjen midt i et nytt år kaster ikke feil`() {
        val behandling = behandling()
        val forrigeBehandlingId = UUID.randomUUID()
        val forrigeAvkorting = Avkorting(listOf(aarsoppgjoer(2025)))
        val reparertAvkorting = mockk<Avkorting>()

        coEvery { vedtaksvurderingService.hentIverksatteVedtakISak(any()) } returns
            listOf(
                vedtak(behandlingId = forrigeBehandlingId, virkningstidspunkt = YearMonth.of(2025, Month.JANUARY)),
            )
        every { avkortingRepository.hentAvkorting(forrigeBehandlingId) } returns forrigeAvkorting
        // Saken var opphørt etter november 2025 (tom = november) → eksisterendeOpphoerFom = desember 2025
        coEvery { vedtaksvurderingService.hentInnvilgedePerioder(any<SakId>()) } returns
            listOf(
                InnvilgetPeriode(
                    Periode(YearMonth.of(2025, Month.JANUARY), YearMonth.of(2025, Month.NOVEMBER)),
                    listOf(vedtak()),
                ),
            )
        every {
            avkortingReparerAarsoppgjoeret.hentAvkortingMedReparertAarsoppgjoer(any(), any(), any())
        } returns reparertAvkorting
        // virk = mars 2026 > desember 2025 (opphoerFom) → skal ikke kaste NyeAarMedInntektMaaStarteIJanuar
        val result =
            runBlocking {
                service.hentAvkortingForrigeBehandling(
                    behandling = behandling,
                    virkningstidspunkt = YearMonth.of(2026, Month.MARCH),
                )
            }

        result shouldBeSameInstanceAs reparertAvkorting

        coVerify {
            avkortingRepository.hentAvkorting(forrigeBehandlingId)
            vedtaksvurderingService.hentIverksatteVedtakISak(behandling.sak)
            vedtaksvurderingService.hentInnvilgedePerioder(behandling.sak)
            avkortingReparerAarsoppgjoeret.hentAvkortingMedReparertAarsoppgjoer(
                forrigeAvkorting,
                any(),
                any(),
            )
        }
    }

    @Nested
    inner class HentManglendeInntektsaar {
        @Test
        fun `Returnerer ekstra år når virk er bakover for tidligste fom i aarsoppgjoer`() {
            val behandlingId = UUID.randomUUID()
            val avkorting =
                Avkorting(
                    aarsoppgjoer =
                        listOf(
                            aarsoppgjoer(aar = 2025, fom = YearMonth.of(2025, 3)),
                        ),
                )
            val behandling =
                behandling(
                    id = behandlingId,
                    behandlingType = BehandlingType.REVURDERING,
                    virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(YearMonth.of(2025, 1)),
                )
            val beregning = mockk<Beregning>()

            coEvery { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling
            every { beregningService.hentBeregningNonnull(behandlingId) } returns beregning
            mockkObject(AvkortingValider)
            every {
                AvkortingValider.paakrevdeInntekterForBeregningAvAvkorting(any(), any(), any(), any(), any(), any(), any())
            } returns emptyList()
            val result =
                runBlocking {
                    service.manglendeInntektsaar(behandlingId, avkorting, bruker)
                }

            result shouldBe listOf(2025)

            coVerify {
                behandlingService.hentDetaljertBehandling(behandlingId, bruker)
                beregningService.hentBeregningNonnull(behandlingId)
                sanksjonService.hentSanksjon(behandlingId)
                AvkortingValider.paakrevdeInntekterForBeregningAvAvkorting(
                    avkorting,
                    beregning,
                    BehandlingType.REVURDERING,
                    any(),
                    any(),
                    any(),
                    any(),
                )
            }
        }

        @Test
        fun `Returnerer ikke ekstra år når tidligste fom er januar`() {
            val behandlingId = UUID.randomUUID()
            val avkorting =
                Avkorting(
                    aarsoppgjoer =
                        listOf(
                            aarsoppgjoer(aar = 2025, fom = YearMonth.of(2025, 1)),
                        ),
                )
            val behandling =
                behandling(
                    id = behandlingId,
                    behandlingType = BehandlingType.REVURDERING,
                    virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(YearMonth.of(2025, 1)),
                )
            val beregning = mockk<Beregning>()

            coEvery { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling
            every { beregningService.hentBeregningNonnull(behandlingId) } returns beregning
            mockkObject(AvkortingValider)
            every {
                AvkortingValider.paakrevdeInntekterForBeregningAvAvkorting(any(), any(), any(), any(), any(), any(), any())
            } returns emptyList()
            val result =
                runBlocking {
                    service.manglendeInntektsaar(behandlingId, avkorting, bruker)
                }

            result shouldBe emptyList()

            coVerify {
                behandlingService.hentDetaljertBehandling(behandlingId, bruker)
                beregningService.hentBeregningNonnull(behandlingId)
                sanksjonService.hentSanksjon(behandlingId)
                AvkortingValider.paakrevdeInntekterForBeregningAvAvkorting(
                    avkorting,
                    beregning,
                    BehandlingType.REVURDERING,
                    any(),
                    any(),
                    any(),
                    any(),
                )
            }
        }

        @Test
        fun `Returnerer ikke ekstra år når virk er etter tidligste fom i aarsoppgjoer`() {
            val behandlingId = UUID.randomUUID()
            val avkorting =
                Avkorting(
                    aarsoppgjoer =
                        listOf(
                            aarsoppgjoer(aar = 2025, fom = YearMonth.of(2025, 3)),
                        ),
                )
            val behandling =
                behandling(
                    id = behandlingId,
                    behandlingType = BehandlingType.REVURDERING,
                    virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(YearMonth.of(2025, 5)),
                )
            val beregning = mockk<Beregning>()

            coEvery { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling
            every { beregningService.hentBeregningNonnull(behandlingId) } returns beregning
            mockkObject(AvkortingValider)
            every {
                AvkortingValider.paakrevdeInntekterForBeregningAvAvkorting(any(), any(), any(), any(), any(), any(), any())
            } returns emptyList()
            val result =
                runBlocking {
                    service.manglendeInntektsaar(behandlingId, avkorting, bruker)
                }

            result shouldBe emptyList()

            coVerify {
                behandlingService.hentDetaljertBehandling(behandlingId, bruker)
                beregningService.hentBeregningNonnull(behandlingId)
                sanksjonService.hentSanksjon(behandlingId)
                AvkortingValider.paakrevdeInntekterForBeregningAvAvkorting(
                    avkorting,
                    beregning,
                    BehandlingType.REVURDERING,
                    any(),
                    any(),
                    any(),
                    any(),
                )
            }
        }
    }

    @Nested
    inner class KopierAvkorting {

        @Test
        fun `skal kopiere avkorting mellom behandlinger i samme sak`() {
            val sakId = randomSakId()
            val behandlingId = UUID.randomUUID()
            val forrigeBehandlingId = UUID.randomUUID()
            val virkningstidspunkt = YearMonth.of(2024, 1)
            val systembruker = HardkodaSystembruker.etteroppgjoer
            val behandling =
                behandling(
                    id = behandlingId,
                    sak = sakId,
                    behandlingType = BehandlingType.REVURDERING,
                    virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(virkningstidspunkt),
                )
            val forrigeAvkorting = mockk<Avkorting>()
            val kopiertAvkorting = mockk<Avkorting>()
            val beregnetAvkorting = mockk<Avkorting>()
            val beregning = mockk<Beregning>()

            every { behandlingService.hentDetaljertBehandling(behandlingId, systembruker) } returns behandling
            every { behandlingService.hentBehandling(forrigeBehandlingId) } returns
                    foerstegangsbehandling(id = forrigeBehandlingId, sakId = sakId, status = BehandlingStatus.IVERKSATT)
            every { avkortingRepository.hentAvkorting(forrigeBehandlingId) } returns forrigeAvkorting
            every { forrigeAvkorting.aarsoppgjoer } returns listOf(aarsoppgjoer(virkningstidspunkt.year))
            every { forrigeAvkorting.kopierAvkorting(behandling.opphoerFraOgMed) } returns kopiertAvkorting
            every { beregningService.hentBeregningNonnull(behandlingId) } returns beregning
            every {
                kopiertAvkorting.beregnAvkorting(
                    virkningstidspunkt,
                    beregning,
                    emptyList(),
                    behandling.opphoerFraOgMed,
                    any()
                )
            } returns beregnetAvkorting
            every { avkortingRepository.lagreAvkorting(behandlingId, sakId, beregnetAvkorting) } returns Unit

            runBlocking {
                service.kopierAvkorting(
                    behandlingId,
                    forrigeBehandlingId,
                    systembruker
                ) shouldBeSameInstanceAs beregnetAvkorting
            }

            verify(exactly = 1) {
                behandlingService.hentDetaljertBehandling(behandlingId, systembruker)
                behandlingService.hentBehandling(forrigeBehandlingId)
                avkortingRepository.hentAvkorting(forrigeBehandlingId)
                beregningService.hentBeregningNonnull(behandlingId)
                sanksjonService.hentSanksjon(behandlingId)
                behandlingStatusService.settAvkortet(behandlingId, systembruker, false)
                avkortingRepository.lagreAvkorting(behandlingId, sakId, beregnetAvkorting)
            }
            verify(exactly = 2) {
                behandlingStatusService.settAvkortet(behandlingId, systembruker, true)
            }
        }

        @Test
        fun `skal ikke tillate kildebehandling fra annen sak`() {
            coEvery { behandlingStatusService.settAvkortet(any(), any(), any()) } returns Unit
            val maalBehandling = UUID.randomUUID()
            val kildeBehandling = UUID.randomUUID()
            every { behandlingService.hentDetaljertBehandling(maalBehandling, any()) } returns behandling(
                sak = SakId(9)
            )
            every { behandlingService.hentBehandling(kildeBehandling) } returns foerstegangsbehandling(
                sakId = SakId(43)
            )
            shouldThrow<UgyldigForespoerselException> {
                runBlocking {
                    service.kopierAvkorting(
                        behandlingId = maalBehandling,
                        forrigeBehandlingId = kildeBehandling,
                        brukerTokenInfo = bruker)
                }
            }
            coVerify(exactly = 1) {
                behandlingTilgangsSjekk.harTilgangTilBehandling(maalBehandling, true, bruker)
                behandlingStatusService.settAvkortet(any(), any(), true)
                behandlingService.hentDetaljertBehandling(maalBehandling, any())
                behandlingService.hentBehandling(kildeBehandling)
            }
        }
    }

    companion object {
        fun vedtakSammendragDto(behandlingId: UUID) = vedtak(behandlingId = behandlingId)
    }
}
