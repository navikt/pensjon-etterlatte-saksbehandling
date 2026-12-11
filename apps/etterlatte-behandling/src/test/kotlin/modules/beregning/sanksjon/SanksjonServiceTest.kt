package no.nav.etterlatte.modules.beregning.sanksjon

import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.behandling.randomSakId
import no.nav.etterlatte.behandling.sakId1
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleService
import no.nav.etterlatte.libs.common.behandling.BehandlingStatus
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.beregning.Sanksjon
import no.nav.etterlatte.libs.common.beregning.SanksjonType
import no.nav.etterlatte.libs.common.feilhaandtering.UgyldigForespoerselException
import no.nav.etterlatte.libs.testdata.behandling.VirkningstidspunktTestData
import no.nav.etterlatte.modules.behandling.BehandlingService
import no.nav.etterlatte.modules.behandling.BehandlingStatusService
import no.nav.etterlatte.modules.behandling.domain.Behandling
import no.nav.etterlatte.modules.behandling.domain.TilstandException
import no.nav.etterlatte.modules.beregning.BeregningTestKontekst
import no.nav.etterlatte.modules.beregning.regler.STANDARDSAK
import no.nav.etterlatte.modules.beregning.regler.behandling
import no.nav.etterlatte.modules.beregning.regler.bruker
import no.nav.etterlatte.modules.beregning.regler.lagreSanksjon
import no.nav.etterlatte.modules.beregning.regler.sanksjon
import no.nav.etterlatte.modules.beregning.sanksjon.SanksjonEndresFoerVirkException
import no.nav.etterlatte.modules.beregning.sanksjon.SanksjonRepository
import no.nav.etterlatte.modules.beregning.sanksjon.SanksjonService
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.util.UUID

@ExtendWith(BeregningTestKontekst::class)
internal class SanksjonServiceTest {
    private val behandlingStatusService = mockk<BehandlingStatusService>()
    private val sanksjonRepository: SanksjonRepository = mockk()
    private val behandlingService: BehandlingService = mockk()
    private val featureToggleService: FeatureToggleService =
        mockk {
            every { isEnabled(any(), any(), any()) } returnsArgument 1
        }
    private val service =
        SanksjonService(
            sanksjonRepository = sanksjonRepository,
            behandlingService = behandlingService,
            featureToggleService = featureToggleService,
            behandlingStatusService = behandlingStatusService,
        )
    private val sakId = STANDARDSAK

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `skal beholde statusfeilen for sanksjoner uten aa lagre`(brukNyeRegler: Boolean) =
        runBlocking<Unit> {
            val behandlingId = UUID.randomUUID()
            val feil = TilstandException.UgyldigTilstand("Ugyldig status")
            every { featureToggleService.isEnabled(any(), any(), any()) } returns brukNyeRegler
            every { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns
                behandling(id = behandlingId, status = BehandlingStatus.BEREGNET)
            every { behandlingStatusService.settTrygdetidOppdatert(behandlingId, bruker, false) } throws feil
            every { behandlingStatusService.settBeregnet(behandlingId, bruker, false) } throws feil

            val resultat =
                assertThrows<BehandlingKanIkkeEndres> {
                    service.opprettEllerOppdaterSanksjon(behandlingId, lagreSanksjon(), bruker)
                }

            resultat.cause shouldBeSameInstanceAs feil
            verify(exactly = 0) {
                sanksjonRepository.opprettSanksjon(any(), any(), any(), any())
                sanksjonRepository.oppdaterSanksjon(any(), any())
            }
        }

    @Test
    fun `skal viderefoere tekniske feil uten aa lagre sanksjoner`() =
        runBlocking<Unit> {
            val behandlingId = UUID.randomUUID()
            val feil = IllegalStateException("Databasen er utilgjengelig")
            every { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns
                behandling(id = behandlingId, status = BehandlingStatus.BEREGNET)
            every { behandlingStatusService.settBeregnet(behandlingId, bruker, false) } throws feil

            assertThrows<IllegalStateException> {
                service.opprettEllerOppdaterSanksjon(behandlingId, lagreSanksjon(), bruker)
            } shouldBeSameInstanceAs feil

            verify(exactly = 0) {
                sanksjonRepository.opprettSanksjon(any(), any(), any(), any())
                sanksjonRepository.oppdaterSanksjon(any(), any())
            }
        }

    @Nested
    inner class HentSanksjon {
        @Test
        fun `Skal returnere tom liste hvis det ikke finnes sanksjoner`() {
            val behandlingId = UUID.randomUUID()
            every { sanksjonRepository.hentSanksjon(behandlingId) } returns emptyList()

            service.hentSanksjon(behandlingId) shouldBe emptyList()

            coVerify {
                sanksjonRepository.hentSanksjon(behandlingId)
            }
        }

        @Test
        fun `Skal returnere liste med Sanksjon hvis det finnes sanksjoner`() {
            val behandlingId = UUID.randomUUID()
            val sanksjon = mockk<Sanksjon>()

            every { sanksjonRepository.hentSanksjon(behandlingId) } returns listOf(sanksjon)

            service.hentSanksjon(behandlingId) shouldBe listOf(sanksjon)

            coVerify {
                sanksjonRepository.hentSanksjon(behandlingId)
            }
        }
    }

    @Nested
    inner class OpprettEllerOppdaterSanksjon {
        @Test
        fun `Skal opprette en sanksjon`() {
            val behandlingId = UUID.randomUUID()
            val sanksjon = lagreSanksjon()

            val behandling =
                behandling(
                    id = behandlingId,
                    behandlingType = BehandlingType.FØRSTEGANGSBEHANDLING,
                    status = BehandlingStatus.BEREGNET,
                )

            every { sanksjonRepository.opprettSanksjon(behandlingId, sakId, bruker.ident, sanksjon) } returns Unit
            coEvery { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling
            coEvery { behandlingStatusService.settBeregnet(behandlingId, any(), any()) } returns Unit

            runBlocking {
                service.opprettEllerOppdaterSanksjon(behandlingId, sanksjon, bruker) shouldBe Unit
            }

            coVerify {
                sanksjonRepository.opprettSanksjon(behandlingId, sakId, bruker.ident, sanksjon)
            }
        }

        @Test
        fun `Skal oppdatere en sanksjon`() {
            val behandlingId = UUID.randomUUID()
            val sanksjon = lagreSanksjon(id = UUID.randomUUID())

            val behandling =
                behandling(
                    id = behandlingId,
                    behandlingType = BehandlingType.FØRSTEGANGSBEHANDLING,
                    status = BehandlingStatus.BEREGNET,
                )

            every { sanksjonRepository.oppdaterSanksjon(sanksjon, bruker.ident) } returns Unit
            every { sanksjonRepository.hentSanksjonMedId(sanksjon.id!!) } returns
                sanksjon(id = sanksjon.id, behandlingId = behandlingId)
            coEvery { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling
            coEvery { behandlingStatusService.settBeregnet(behandlingId, any(), any()) } returns Unit

            runBlocking {
                service.opprettEllerOppdaterSanksjon(behandlingId, sanksjon, bruker) shouldBe Unit
            }

            coVerify {
                sanksjonRepository.oppdaterSanksjon(sanksjon, bruker.ident)
            }
        }

        @ParameterizedTest
        @ValueSource(ints = [0, 1, 2])
        fun `skal avvise oppdatering naar sanksjonen ikke tilhoerer behandlingen`(variant: Int) {
            val behandlingId = UUID.randomUUID()
            val sanksjonId = UUID.randomUUID()
            val endring = lagreSanksjon(id = sanksjonId)
            every { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns
                behandling(id = behandlingId, status = BehandlingStatus.BEREGNET)
            every { sanksjonRepository.hentSanksjonMedId(sanksjonId) } returns
                when (variant) {
                    0 -> null
                    1 -> sanksjon(id = sanksjonId, behandlingId = UUID.randomUUID())
                    else -> sanksjon(id = sanksjonId, behandlingId = UUID.randomUUID(), sakId = randomSakId())
                }

            val feil =
                assertThrows<SanksjonTilhoererIkkeBehandlingException> {
                    service.opprettEllerOppdaterSanksjon(behandlingId, endring, bruker)
                }

            feil.code shouldBe "SANKSJON_TILHOERER_IKKE_BEHANDLING"
            verify(exactly = 0) {
                sanksjonRepository.opprettSanksjon(any(), any(), any(), any())
                sanksjonRepository.oppdaterSanksjon(any(), any())
                behandlingStatusService.settBeregnet(any(), any(), any())
                behandlingStatusService.settTrygdetidOppdatert(any(), any(), any())
            }
        }

        @ParameterizedTest
        @ValueSource(strings = ["ATTESTERT", "IVERKSATT"])
        fun `skal ikke oppdatere sanksjon i attestert eller iverksatt behandling`(status: String) {
            val behandlingId = UUID.randomUUID()
            val endring = lagreSanksjon(id = UUID.randomUUID())
            every { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns
                behandling(id = behandlingId, status = BehandlingStatus.valueOf(status))

            assertThrows<BehandlingKanIkkeEndres> {
                service.opprettEllerOppdaterSanksjon(behandlingId, endring, bruker)
            }

            verify(exactly = 0) {
                sanksjonRepository.hentSanksjonMedId(any())
                sanksjonRepository.oppdaterSanksjon(any(), any())
                behandlingStatusService.settBeregnet(any(), any(), any())
                behandlingStatusService.settTrygdetidOppdatert(any(), any(), any())
            }
        }

        @Test
        fun `Feil sak id skal gi feilmelding`() {
            val behandlingId = UUID.randomUUID()
            val sanksjon = lagreSanksjon(sakId = randomSakId())

            val behandling =
                behandling(
                    id = behandlingId,
                    behandlingType = BehandlingType.FØRSTEGANGSBEHANDLING,
                    status = BehandlingStatus.BEREGNET,
                )

            every { sanksjonRepository.opprettSanksjon(behandlingId, sakId, bruker.ident, sanksjon) } returns Unit
            coEvery { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling

            runBlocking {
                assertThrows<Exception> {
                    service.opprettEllerOppdaterSanksjon(behandlingId, sanksjon, bruker) shouldBe Unit
                }
            }
        }

        @Test
        fun `Til og med kan ikke være før fra og med`() {
            val behandlingId = UUID.randomUUID()
            val sanksjon =
                lagreSanksjon(
                    fom = LocalDate.of(2024, 2, 1),
                    tom = LocalDate.of(2024, 1, 1),
                )

            val behandling =
                behandling(
                    id = behandlingId,
                    behandlingType = BehandlingType.FØRSTEGANGSBEHANDLING,
                    status = BehandlingStatus.BEREGNET,
                )

            every { sanksjonRepository.opprettSanksjon(behandlingId, sakId, bruker.ident, sanksjon) } returns Unit
            coEvery { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling

            runBlocking {
                assertThrows<Exception> {
                    service.opprettEllerOppdaterSanksjon(behandlingId, sanksjon, bruker) shouldBe Unit
                }
            }
        }

        @Test
        fun `Fra og med kan ikke være før virkningstidspunkt`() {
            val behandlingId = UUID.randomUUID()
            val sanksjon = lagreSanksjon()

            val behandling =
                behandling(
                    id = behandlingId,
                    behandlingType = BehandlingType.FØRSTEGANGSBEHANDLING,
                    status = BehandlingStatus.BEREGNET,
                    virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(YearMonth.of(2024, 3)),
                )

            every { sanksjonRepository.opprettSanksjon(behandlingId, sakId, bruker.ident, sanksjon) } returns Unit
            coEvery { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling

            runBlocking {
                assertThrows<Exception> {
                    service.opprettEllerOppdaterSanksjon(behandlingId, sanksjon, bruker) shouldBe Unit
                }
            }
        }

        @Test
        fun `opprett eller lagre sanksjon håndterer rare datoer innenfor måneder`() {
            val behandlingId = UUID.randomUUID()
            val forrigeBehandling = UUID.randomUUID()
            val sanksjon =
                lagreSanksjon(
                    fom = LocalDate.of(2024, Month.AUGUST, 5),
                    tom = LocalDate.of(2024, Month.AUGUST, 1),
                )

            val behandling =
                behandling(
                    id = behandlingId,
                    sak = sakId,
                    behandlingType = BehandlingType.REVURDERING,
                    status = BehandlingStatus.BEREGNET,
                    virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(YearMonth.of(2024, 3)),
                )

            every { sanksjonRepository.opprettSanksjon(behandlingId, sakId, bruker.ident, sanksjon) } returns Unit
            coEvery { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling
            coEvery { behandlingStatusService.settBeregnet(behandlingId, bruker, any()) } returns Unit
            coEvery { behandlingService.hentSisteIverksatteBehandling(sakId) } returns
                mockk<Behandling> { every { id } returns forrigeBehandling }
            every { sanksjonRepository.hentSanksjon(behandlingId) } returns emptyList()
            every { sanksjonRepository.hentSanksjon(forrigeBehandling) } returns
                listOf(
                    sanksjon(
                        fom = YearMonth.from(sanksjon.fom),
                        tom = null,
                    ),
                )

            assertDoesNotThrow {
                runBlocking { service.opprettEllerOppdaterSanksjon(behandlingId, sanksjon, bruker) }
            }
        }

        @Test
        fun `for revurderinger skal endringer av sanksjoner som starter før virk tillates kun hvis de er lik fram til virk`() {
            val behandlingId = UUID.randomUUID()
            val sakId = sakId1
            val behandling =
                behandling(
                    id = behandlingId,
                    sak = sakId,
                    behandlingType = BehandlingType.REVURDERING,
                    status = BehandlingStatus.BEREGNET,
                    virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(YearMonth.of(2024, 3)),
                )

            val forrigeBehandlingId = UUID.randomUUID()
            val forrigeBehandling =
                mockk<Behandling> { every { id } returns forrigeBehandlingId }

            val tidligereSanksjon =
                listOf(
                    sanksjon(
                        behandlingId = forrigeBehandlingId,
                        sakId = sakId,
                        fom = YearMonth.of(2024, 1),
                        tom = null,
                        type = SanksjonType.STANS,
                    ),
                )
            val eksisterendeSanksjoner =
                tidligereSanksjon.map {
                    it.copy(
                        behandlingId = behandlingId,
                        id = UUID.randomUUID(),
                    )
                }
            val lagreSanksjonGyldig =
                lagreSanksjon(
                    id = eksisterendeSanksjoner.first().id,
                    sakId = sakId,
                    fom = YearMonth.of(2024, 1).atDay(1),
                    tom = YearMonth.of(2024, 2).atEndOfMonth(),
                    beskrivelse = "De har nå oppfylt kriteriene, og ytelsen startes igjen",
                    type = SanksjonType.STANS,
                )

            every { sanksjonRepository.hentSanksjon(forrigeBehandlingId) } returns tidligereSanksjon
            every { sanksjonRepository.hentSanksjon(behandlingId) } returns eksisterendeSanksjoner
            every { sanksjonRepository.hentSanksjonMedId(eksisterendeSanksjoner.first().id!!) } returns eksisterendeSanksjoner.first()
            every { sanksjonRepository.oppdaterSanksjon(any(), any()) } just runs
            coEvery { behandlingService.hentSisteIverksatteBehandling(sakId) } returns forrigeBehandling

            coEvery { behandlingService.hentDetaljertBehandling(behandlingId, any()) } returns behandling
            coEvery { behandlingStatusService.settBeregnet(any(), any(), any()) } returns Unit

            assertDoesNotThrow {
                runBlocking {
                    service.opprettEllerOppdaterSanksjon(behandlingId, lagreSanksjonGyldig, bruker)
                }
            }

            val ugyldigSanksjonEndreType =
                lagreSanksjon(
                    id = eksisterendeSanksjoner.first().id,
                    sakId = sakId,
                    fom = YearMonth.of(2024, 1).atDay(1),
                    tom = null,
                    type = SanksjonType.BORTFALL,
                )

            val ugyldigNySanksjon =
                lagreSanksjon(
                    id = null,
                    sakId = sakId,
                    fom = YearMonth.of(2024, 1).atDay(1),
                    tom = null,
                    type = SanksjonType.STANS,
                )

            val ugyldigEndringSanksjonStoppesForTidlig =
                lagreSanksjonGyldig.copy(
                    tom = YearMonth.of(2024, 1).atEndOfMonth(),
                )

            assertThrows<SanksjonEndresFoerVirkException> {
                runBlocking {
                    service.opprettEllerOppdaterSanksjon(behandlingId, ugyldigSanksjonEndreType, bruker)
                }
            }
            assertThrows<SanksjonEndresFoerVirkException> {
                runBlocking {
                    service.opprettEllerOppdaterSanksjon(behandlingId, ugyldigNySanksjon, bruker)
                }
            }
            assertThrows<SanksjonEndresFoerVirkException> {
                runBlocking {
                    service.opprettEllerOppdaterSanksjon(behandlingId, ugyldigEndringSanksjonStoppesForTidlig, bruker)
                }
            }
        }

        @Test
        fun `Virkningstidspunkt må være satt`() {
            val behandlingId = UUID.randomUUID()
            val sanksjon = lagreSanksjon()

            val behandling =
                behandling(
                    id = behandlingId,
                    behandlingType = BehandlingType.FØRSTEGANGSBEHANDLING,
                    status = BehandlingStatus.BEREGNET,
                    virkningstidspunkt = null,
                )

            every { sanksjonRepository.opprettSanksjon(behandlingId, sakId, bruker.ident, sanksjon) } returns Unit
            coEvery { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling

            runBlocking {
                assertThrows<Exception> {
                    service.opprettEllerOppdaterSanksjon(behandlingId, sanksjon, bruker) shouldBe Unit
                }
            }
        }
    }

    @Nested
    inner class SlettSanksjon {
        @Test
        fun `Skal returnere 1 hvis en sanksjon slettes`() {
            val behandlingId = UUID.randomUUID()
            val sanksjonId = UUID.randomUUID()

            val behandling =
                behandling(
                    id = behandlingId,
                    behandlingType = BehandlingType.FØRSTEGANGSBEHANDLING,
                    status = BehandlingStatus.BEREGNET,
                    virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(YearMonth.of(2024, 3)),
                )

            every { sanksjonRepository.slettSanksjon(sanksjonId) } returns 1
            every { sanksjonRepository.hentSanksjonMedId(sanksjonId) } returns
                sanksjon(
                    id = sanksjonId,
                    behandlingId = behandlingId,
                    fom = behandling.virkningstidspunkt!!.dato,
                    tom = null,
                )
            coEvery { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling
            coEvery { behandlingStatusService.settBeregnet(behandlingId, any(), any()) } returns Unit

            runBlocking {
                service.slettSanksjon(behandlingId, sanksjonId, bruker) shouldBe Unit
            }

            coVerify {
                sanksjonRepository.slettSanksjon(sanksjonId)
            }
        }

        @Test
        fun `skal ikke kunne slette sanksjon med fom foer virkningstidspunkt`() {
            val behandlingId = UUID.randomUUID()
            val sanksjonId = UUID.randomUUID()
            val virkningstidspunkt = YearMonth.of(2024, 2)

            val behandling =
                behandling(
                    id = behandlingId,
                    behandlingType = BehandlingType.REVURDERING,
                    status = BehandlingStatus.BEREGNET,
                    virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(virkningstidspunkt),
                )

            every { sanksjonRepository.hentSanksjonMedId(sanksjonId) } returns
                sanksjon(
                    id = sanksjonId,
                    behandlingId = behandlingId,
                    fom = virkningstidspunkt.minusMonths(1),
                    tom = null,
                )
            every { sanksjonRepository.slettSanksjon(sanksjonId) } returns 1
            coEvery { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling
            coEvery { behandlingStatusService.settBeregnet(behandlingId, any(), any()) } returns Unit

            assertThrows<SanksjonEndresFoerVirkException> {
                runBlocking {
                    service.slettSanksjon(behandlingId, sanksjonId, bruker)
                }
            }
        }

        @Test
        fun `skal ikke kunne slette en sanksjon som ikke hører til angitt behandlingId`() {
            val behandlingId = UUID.randomUUID()
            val sanksjonId = UUID.randomUUID()
            val virkningstidspunkt = YearMonth.of(2024, 2)

            val behandling =
                behandling(
                    id = behandlingId,
                    behandlingType = BehandlingType.REVURDERING,
                    status = BehandlingStatus.BEREGNET,
                    virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(virkningstidspunkt),
                )

            every { sanksjonRepository.hentSanksjonMedId(sanksjonId) } returns
                sanksjon(
                    id = sanksjonId,
                    behandlingId = UUID.randomUUID(),
                    fom = virkningstidspunkt,
                    tom = null,
                )
            every { sanksjonRepository.slettSanksjon(sanksjonId) } returns 1
            coEvery { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling
            coEvery { behandlingStatusService.settBeregnet(behandlingId, any(), any()) } returns Unit

            assertThrows<UgyldigForespoerselException> {
                runBlocking {
                    service.slettSanksjon(behandlingId, sanksjonId, bruker)
                }
            }
        }
    }

    @Nested
    inner class KopierSanksjon {
        @Test
        fun `skal kopiere februar-sanksjon fra oppgitt kilde selv om siste iverksatte er opphoer fra mars`() {
            val behandlingId = UUID.randomUUID()
            val forrigeBehandlingId = UUID.randomUUID()
            val opphoerBehandlingId = UUID.randomUUID()
            val sanksjon =
                sanksjon(
                    behandlingId = forrigeBehandlingId,
                    fom = YearMonth.of(2026, 2),
                    tom = YearMonth.of(2026, 2),
                )
            val behandling =
                behandling(
                    id = behandlingId,
                    behandlingType = BehandlingType.REVURDERING,
                    status = BehandlingStatus.BEREGNET,
                )

            every { sanksjonRepository.hentSanksjon(behandlingId) } returns emptyList()
            every { sanksjonRepository.hentSanksjon(forrigeBehandlingId) } returns listOf(sanksjon)
            every { sanksjonRepository.hentSanksjon(opphoerBehandlingId) } returns emptyList()
            every { sanksjonRepository.opprettSanksjonFraKopi(behandlingId, sanksjon.sakId, sanksjon) } just runs
            coEvery { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling
            coEvery {
                behandlingService.hentSisteIverksatteBehandling(behandling.sak)
            } returns mockk<Behandling> { every { id } returns opphoerBehandlingId }

            runBlocking {
                service.kopierSanksjon(behandlingId, forrigeBehandlingId, bruker)
            }

            verify(exactly = 1) {
                sanksjonRepository.opprettSanksjonFraKopi(behandlingId, sanksjon.sakId, sanksjon)
            }
            verify(exactly = 0) { sanksjonRepository.hentSanksjon(opphoerBehandlingId) }
            coVerify(exactly = 0) { behandlingService.hentSisteIverksatteBehandling(any()) }
        }

        @Test
        fun `skal ikke kopiere sanksjoner hvis behandlingen allerede har sanksjoner`() {
            val behandlingId = UUID.randomUUID()
            val forrigeBehandlingId = UUID.randomUUID()
            val sanksjonerIBehandling = listOf(sanksjon(behandlingId = behandlingId))
            val sanksjonerForrige = listOf(sanksjon(behandlingId = forrigeBehandlingId))

            val behandling =
                behandling(
                    id = behandlingId,
                    behandlingType = BehandlingType.REVURDERING,
                    status = BehandlingStatus.BEREGNET,
                )

            every { sanksjonRepository.hentSanksjon(behandlingId) } returns sanksjonerIBehandling
            every { sanksjonRepository.hentSanksjon(forrigeBehandlingId) } returns sanksjonerForrige
            coEvery { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling

            runBlocking { service.kopierSanksjon(behandlingId, forrigeBehandlingId, bruker) }

            // Vi oppretter ingen sanksjoner, siden behandlingen har allerede sanksjoner lagt inn
            verify(exactly = 0) {
                sanksjonRepository.opprettSanksjonFraKopi(any(), any(), any())
            }
        }
    }
}
