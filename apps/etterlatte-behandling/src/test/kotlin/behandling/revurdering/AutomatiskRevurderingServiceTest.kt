package behandling.revurdering

import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.SystemUser
import no.nav.etterlatte.behandling.BehandlingService
import no.nav.etterlatte.behandling.domain.Behandling
import no.nav.etterlatte.behandling.klienter.BeregningKlient
import no.nav.etterlatte.behandling.randomSakId
import no.nav.etterlatte.behandling.revurdering.AutomatiskRevurderingService
import no.nav.etterlatte.behandling.revurdering.OmregningAvSakUnderSamordning
import no.nav.etterlatte.behandling.revurdering.OmregningKreverLoependeVedtak
import no.nav.etterlatte.behandling.revurdering.OmregningOverstyrtBeregning
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.feilhaandtering.ForespoerselException
import no.nav.etterlatte.libs.common.revurdering.AutomatiskRevurderingRequest
import no.nav.etterlatte.libs.common.revurdering.TreAarsOpphoerKonflikt
import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.libs.common.vedtak.VedtakStatus
import no.nav.etterlatte.libs.ktor.token.Systembruker
import no.nav.etterlatte.modules.vedtaksvurdering.LoependeYtelse
import no.nav.etterlatte.modules.vedtaksvurdering.Vedtakstidslinje
import no.nav.etterlatte.modules.vedtaksvurdering.lagAvslagPaaForlengetOmsVedtak
import no.nav.etterlatte.modules.vedtaksvurdering.lagForlengetOmsVedtak
import no.nav.etterlatte.modules.vedtaksvurdering.lagVedtak
import no.nav.etterlatte.modules.vedtaksvurdering.service.VedtaksvurderingService
import no.nav.etterlatte.modules.vilkaarsvurdering.service.VilkaarsvurderingService
import no.nav.etterlatte.nyKontekstMedBruker
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.UUID

class AutomatiskRevurderingServiceTest {
    val forrigeBehandlingId = UUID.randomUUID()

    val vedtakstidslinje = mockk<Vedtakstidslinje>()
    val vedtaksvurderingService =
        mockk<VedtaksvurderingService> {
            every { hentVedtakstidslinje(any()) } returns vedtakstidslinje
        }
    val vilkaarsvurderingService =
        mockk<VilkaarsvurderingService> {
            every { harRettUtenTidsbegrensning(any()) } returns false
        }

    val beregningKlient =
        mockk<BeregningKlient> {
            coEvery { harOverstyrt(any(), any()) } returns false
        }

    val mockBehandling =
        mockk<Behandling> {
            every { id } returns forrigeBehandlingId
            every { utlandstilknytning } returns mockk()
            every { boddEllerArbeidetUtlandet } returns mockk()
            every { opphoerFraOgMed } returns null
        }

    val behandlingService =
        mockk<BehandlingService> {
            every { hentBehandling(any()) } returns mockBehandling
        }

    val service =
        AutomatiskRevurderingService(
            revurderingService =
                mockk {
                    every {
                        opprettRevurdering(
                            sakId = any(),
                            persongalleri = any(),
                            forrigeBehandling = any(),
                            mottattDato = any(),
                            prosessType = any(),
                            kilde = any(),
                            revurderingAarsak = any(),
                            virkningstidspunkt = any(),
                            begrunnelse = any(),
                            saksbehandlerIdent = any(),
                            frist = any(),
                            opprinnelse = any(),
                        )
                    } returns
                        mockk {
                            every { leggInnGrunnlag } returns {}
                            every { opprettOgTildelOppgave } returns {}
                            every { sendMeldingForHendelse } returns {}
                            every { behandlingId() } returns UUID.randomUUID()
                            every { sakType() } returns mockk()
                        }
                },
            behandlingService = behandlingService,
            grunnlagService =
                mockk {
                    every { hentPersongalleri(any<SakId>()) } returns mockk()
                },
            vedtaksvurderingService = vedtaksvurderingService,
            vilkaarsvurderingService = vilkaarsvurderingService,
            beregningKlient = beregningKlient,
        )

    val systembruker = mockk<Systembruker>()
    val user =
        mockk<SystemUser> {
            every { brukerTokenInfo } returns systembruker
        }

    @BeforeEach
    fun setup() {
        nyKontekstMedBruker(user.also { every { it.name() } returns this::class.java.simpleName })
    }

    @Test
    fun `treårsopphør opprettes med ordinær innvilgelse som kilde etter avslag på forlengelse`() {
        val opphoersmaaned = YearMonth.of(2027, 2)
        val request =
            AutomatiskRevurderingRequest(
                randomSakId(),
                opphoersmaaned.atDay(1),
                Revurderingaarsak.OPPHOER_3_AAR_ETTER_DOEDSFALL,
            )
        val attestering = Tidspunkt.now()
        val innvilgelse =
            lagVedtak(
                id = 1,
                virkningsDato = opphoersmaaned.minusYears(3).atDay(1),
                behandlingId = forrigeBehandlingId,
                vedtakStatus = VedtakStatus.IVERKSATT,
                datoAttestert = attestering,
            ).copy(sakType = SakType.OMSTILLINGSSTOENAD)
        val avslag = lagAvslagPaaForlengetOmsVedtak(opphoersmaaned, attestering.plus(1, ChronoUnit.DAYS))
        every { vedtaksvurderingService.hentVedtakstidslinje(request.sakId) } returns Vedtakstidslinje(listOf(innvilgelse, avslag))
        every { behandlingService.hentSisteIverksatteBehandling(request.sakId, krevIverksattForlengetOms = true) } returns mockBehandling

        val response = runBlocking { service.oppprettRevurderingOgOppfoelging(request, systembruker) }

        assertEquals(forrigeBehandlingId, response.forrigeBehandlingId)
        verify(exactly = 1) { vedtaksvurderingService.hentVedtakstidslinje(request.sakId) }
        verify(exactly = 1) { behandlingService.hentBehandling(forrigeBehandlingId) }
    }

    @Test
    fun `treårsopphør stoppes før opprettelse når iverksatt forlengelse dekker opphørsmåneden`() {
        val opphoersmaaned = YearMonth.of(2027, 2)
        val request =
            AutomatiskRevurderingRequest(
                randomSakId(),
                opphoersmaaned.atDay(1),
                Revurderingaarsak.OPPHOER_3_AAR_ETTER_DOEDSFALL,
            )
        val forlengelse = lagForlengetOmsVedtak(opphoersmaaned, opphoersmaaned.plusMonths(4), Tidspunkt.now())
        every { vedtaksvurderingService.hentVedtakstidslinje(request.sakId) } returns Vedtakstidslinje(listOf(forlengelse))

        val feil =
            assertThrows<ForespoerselException> { runBlocking { service.oppprettRevurderingOgOppfoelging(request, systembruker) } }

        assertEquals(409, feil.status)
        assertEquals(TreAarsOpphoerKonflikt.FORLENGET_OMS_DEKKER_OPPHOERSMAANED.name, feil.code)
        verify(exactly = 0) { behandlingService.hentSisteIverksatteBehandling(any(), any()) }
    }

    @Test
    fun `treårsopphør uten løpende ytelse eller forlengelse stoppes før opprettelse`() {
        val request =
            AutomatiskRevurderingRequest(
                randomSakId(),
                LocalDate.of(2027, 2, 1),
                Revurderingaarsak.OPPHOER_3_AAR_ETTER_DOEDSFALL,
            )
        every { vedtaksvurderingService.hentVedtakstidslinje(request.sakId) } returns Vedtakstidslinje(emptyList())

        val feil =
            assertThrows<ForespoerselException> { runBlocking { service.oppprettRevurderingOgOppfoelging(request, systembruker) } }

        assertEquals(409, feil.status)
        assertEquals(TreAarsOpphoerKonflikt.INGEN_LOEPENDE_YTELSE.name, feil.code)
        verify(exactly = 1) { vedtaksvurderingService.hentVedtakstidslinje(request.sakId) }
        verify(exactly = 0) { behandlingService.hentSisteIverksatteBehandling(any(), any()) }
    }

    @ParameterizedTest
    @EnumSource(VedtakStatus::class, names = ["FATTET_VEDTAK", "ATTESTERT", "TIL_SAMORDNING", "SAMORDNET"])
    fun `treårsopphør opprettes med ordinær innvilgelse som kilde når forlengelsen ikke er iverksatt`(status: VedtakStatus) {
        val opphoersmaaned = YearMonth.of(2027, 2)
        val request =
            AutomatiskRevurderingRequest(
                randomSakId(),
                opphoersmaaned.atDay(1),
                Revurderingaarsak.OPPHOER_3_AAR_ETTER_DOEDSFALL,
            )
        val attestering = Tidspunkt.now()
        val innvilgelse =
            lagVedtak(
                id = 2,
                virkningsDato = opphoersmaaned.minusYears(3).atDay(1),
                behandlingId = forrigeBehandlingId,
                vedtakStatus = VedtakStatus.IVERKSATT,
                datoAttestert = attestering,
            ).copy(sakType = SakType.OMSTILLINGSSTOENAD)
        val forlengelse =
            lagForlengetOmsVedtak(opphoersmaaned, opphoersmaaned.plusMonths(4), attestering.plus(1, ChronoUnit.DAYS))
                .let { it.copy(status = status, attestasjon = it.attestasjon.takeUnless { status == VedtakStatus.FATTET_VEDTAK }) }
        every { vedtaksvurderingService.hentVedtakstidslinje(request.sakId) } returns
            Vedtakstidslinje(listOf(innvilgelse, forlengelse))
        every { behandlingService.hentSisteIverksatteBehandling(request.sakId, krevIverksattForlengetOms = true) } returns mockBehandling

        val response = runBlocking { service.oppprettRevurderingOgOppfoelging(request, systembruker) }

        assertEquals(forrigeBehandlingId, response.forrigeBehandlingId)
        verify(exactly = 1) { behandlingService.hentBehandling(forrigeBehandlingId) }
        verify(exactly = 0) { behandlingService.hentBehandling(forlengelse.behandlingId!!) }
    }

    @Test
    fun `treårsopphør sjekker rett uten tidsbegrensning på fersk løpende behandling`() {
        val request =
            AutomatiskRevurderingRequest(
                randomSakId(),
                LocalDate.of(2027, 2, 1),
                Revurderingaarsak.OPPHOER_3_AAR_ETTER_DOEDSFALL,
            )
        every { vedtakstidslinje.harLoependeVedtakForTreAarsOpphoer(request.fraDato) } returns
            LoependeYtelse(
                erLoepende = true,
                underSamordning = false,
                dato = request.fraDato,
                behandlingId = forrigeBehandlingId,
            )
        every { vilkaarsvurderingService.harRettUtenTidsbegrensning(forrigeBehandlingId) } returns true

        val feil =
            assertThrows<ForespoerselException> { runBlocking { service.oppprettRevurderingOgOppfoelging(request, systembruker) } }

        assertEquals(409, feil.status)
        assertEquals(TreAarsOpphoerKonflikt.RETT_UTEN_TIDSBEGRENSNING.name, feil.code)
        verify(exactly = 0) { behandlingService.hentSisteIverksatteBehandling(any(), any()) }
    }

    @Test
    fun `Omregning skal feile hvis ikke løpende ytelse`() {
        val vedtak =
            LoependeYtelse(
                erLoepende = false,
                underSamordning = false,
                dato = LocalDate.now(),
                sisteLoependeBehandlingId = forrigeBehandlingId,
            )
        every { vedtakstidslinje.harLoependeVedtakPaaEllerEtter(any()) } returns vedtak
        every { behandlingService.hentSisteIverksatteBehandling(any()) } returns mockBehandling

        val request =
            AutomatiskRevurderingRequest(
                randomSakId(),
                LocalDate.now(),
                Revurderingaarsak.OMREGNING,
            )
        assertThrows<OmregningKreverLoependeVedtak> {
            runBlocking {
                service.oppprettRevurderingOgOppfoelging(request, systembruker)
            }
        }
    }

    @Test
    fun `Omregning skal feile hvis under samordning`() {
        val vedtak =
            LoependeYtelse(
                erLoepende = true,
                underSamordning = true,
                dato = LocalDate.now(),
                sisteLoependeBehandlingId = forrigeBehandlingId,
            )
        every { vedtakstidslinje.harLoependeVedtakPaaEllerEtter(any()) } returns vedtak
        every { behandlingService.hentSisteIverksatteBehandling(any()) } returns mockBehandling

        val request =
            AutomatiskRevurderingRequest(
                randomSakId(),
                LocalDate.now(),
                Revurderingaarsak.OMREGNING,
            )
        assertThrows<OmregningAvSakUnderSamordning> {
            runBlocking {
                service.oppprettRevurderingOgOppfoelging(request, systembruker)
            }
        }
    }

    @Test
    fun `Omregning skal feile hvis aktiv overstyrt beregning`() {
        val vedtak =
            LoependeYtelse(
                erLoepende = true,
                underSamordning = false,
                dato = LocalDate.now(),
                sisteLoependeBehandlingId = forrigeBehandlingId,
            )
        every { vedtakstidslinje.harLoependeVedtakPaaEllerEtter(any()) } returns vedtak
        coEvery { beregningKlient.harOverstyrt(any(), any()) } returns true
        every { behandlingService.hentSisteIverksatteBehandling(any()) } returns mockBehandling

        val request =
            AutomatiskRevurderingRequest(
                randomSakId(),
                LocalDate.now(),
                Revurderingaarsak.OMREGNING,
            )
        assertThrows<OmregningOverstyrtBeregning> {
            runBlocking {
                service.oppprettRevurderingOgOppfoelging(request, systembruker)
            }
        }
    }
}
