package no.nav.etterlatte.modules.behandling.revurdering

import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.SystemUser
import no.nav.etterlatte.behandling.randomSakId
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.revurdering.AutomatiskRevurderingRequest
import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.libs.common.vedtak.LoependeYtelseDTO
import no.nav.etterlatte.libs.ktor.token.Systembruker
import no.nav.etterlatte.modules.behandling.BehandlingService
import no.nav.etterlatte.modules.behandling.beregning.BeregningKlientIntern
import no.nav.etterlatte.modules.behandling.domain.Behandling
import no.nav.etterlatte.modules.behandling.klienter.VedtakInternalService
import no.nav.etterlatte.modules.behandling.revurdering.AutomatiskRevurderingService
import no.nav.etterlatte.modules.behandling.revurdering.OmregningAvSakUnderSamordning
import no.nav.etterlatte.modules.behandling.revurdering.OmregningKreverLoependeVedtak
import no.nav.etterlatte.modules.behandling.revurdering.OmregningOverstyrtBeregning
import no.nav.etterlatte.nyKontekstMedBruker
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDate
import java.util.UUID

class AutomatiskRevurderingServiceTest {
    val forrigeBehandlingId = UUID.randomUUID()

    val vedtakInternalService = mockk<VedtakInternalService>()

    val beregningKlient =
        mockk<BeregningKlientIntern> {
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
            vedtakInternalService = vedtakInternalService,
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
    fun `Opprettelse under feil`() {
        val vedtak =
            LoependeYtelseDTO(
                erLoepende = true,
                underSamordning = false,
                dato = LocalDate.now(),
                sisteLoependeBehandlingId = forrigeBehandlingId,
            )
        coEvery { vedtakInternalService.sakHarLopendeVedtakPaaDato(any(), any(), any()) } returns vedtak
        every { behandlingService.hentSisteIverksatteBehandling(any()) } returns mockBehandling

        val request =
            AutomatiskRevurderingRequest(
                randomSakId(),
                LocalDate.now(),
                Revurderingaarsak.OMREGNING,
            )
        runBlocking {
            service.oppprettRevurderingOgOppfoelging(request, systembruker)
        }
    }

    @Test
    fun `Omregning skal feile hvis ikke løpende ytelse`() {
        val vedtak =
            LoependeYtelseDTO(
                erLoepende = false,
                underSamordning = false,
                dato = LocalDate.now(),
                sisteLoependeBehandlingId = forrigeBehandlingId,
            )
        coEvery { vedtakInternalService.sakHarLopendeVedtakPaaDato(any(), any(), any()) } returns vedtak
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
            LoependeYtelseDTO(
                erLoepende = true,
                underSamordning = true,
                dato = LocalDate.now(),
                sisteLoependeBehandlingId = forrigeBehandlingId,
            )
        coEvery { vedtakInternalService.sakHarLopendeVedtakPaaDato(any(), any(), any()) } returns vedtak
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
            LoependeYtelseDTO(
                erLoepende = true,
                underSamordning = false,
                dato = LocalDate.now(),
                sisteLoependeBehandlingId = forrigeBehandlingId,
            )
        coEvery { vedtakInternalService.sakHarLopendeVedtakPaaDato(any(), any(), any()) } returns vedtak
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
