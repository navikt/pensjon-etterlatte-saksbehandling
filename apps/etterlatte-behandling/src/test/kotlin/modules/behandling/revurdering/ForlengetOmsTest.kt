package no.nav.etterlatte.modules.behandling.revurdering

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.etterlatte.behandling.sakId1
import no.nav.etterlatte.foerstegangsbehandling
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleService
import no.nav.etterlatte.libs.common.behandling.BehandlingStatus
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.RevurderingInfo
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.feilhaandtering.UgyldigForespoerselException
import no.nav.etterlatte.libs.testdata.behandling.VirkningstidspunktTestData
import no.nav.etterlatte.modules.behandling.BehandlingDao
import no.nav.etterlatte.modules.behandling.domain.TilstandException
import no.nav.etterlatte.revurdering
import org.junit.jupiter.api.Test
import java.time.YearMonth

class ForlengetOmsTest {
    private val fom = YearMonth.of(2027, 1)
    private val tom = YearMonth.of(2027, 12)

    @Test
    fun `perioden kan vaere en enkelt maaned`() {
        behandling(RevurderingInfo.ForlengetOms(fom, fom), fom.plusMonths(1)).validerForlengetOmsPeriode()
    }

    @Test
    fun `perioden maa starte paa virkningstidspunktet`() {
        listOf(fom.minusMonths(1), fom.plusMonths(1)).forEach { valgtFom ->
            shouldThrow<UgyldigForespoerselException> {
                behandling(RevurderingInfo.ForlengetOms(valgtFom, tom)).validerForlengetOmsPeriode()
            }
        }
    }

    @Test
    fun `virkningstidspunkt kan ikke settes direkte paa forlenget omstillingsstønad`() {
        shouldThrow<UgyldigForespoerselException> {
            behandling(null).sjekkAtVirkningstidspunktKanSettesDirekte()
        }.code shouldBe "FORLENGET_OMS_VIRKNINGSTIDSPUNKT_FRA_AKTIVITET"
        Revurderingaarsak.entries.filter { it != Revurderingaarsak.FORLENGET_OMS }.forEach { aarsak ->
            revurdering(sakId = sakId1, sakType = SakType.OMSTILLINGSSTOENAD, revurderingAarsak = aarsak)
                .sjekkAtVirkningstidspunktKanSettesDirekte()
        }
        foerstegangsbehandling(sakId = sakId1, sakType = SakType.OMSTILLINGSSTOENAD)
            .sjekkAtVirkningstidspunktKanSettesDirekte()
    }

    @Test
    fun `manglende periode og perioder som ikke samsvarer med behandlingen avvises`() {
        val ugyldigePerioder =
            listOf(
                null,
                RevurderingInfo.ForlengetOms(fom, fom.minusMonths(1)),
                RevurderingInfo.ForlengetOms(fom, tom.minusMonths(1)),
            )

        ugyldigePerioder.forEach { periode ->
            shouldThrow<UgyldigForespoerselException> {
                behandling(periode).validerForlengetOmsPeriode()
            }
        }
        shouldThrow<UgyldigForespoerselException> {
            behandling(RevurderingInfo.ForlengetOms(fom, tom), null).validerForlengetOmsPeriode()
        }
    }

    @Test
    fun `lagrer eksplisitt periode og foerste maaned uten stoenad i samme operasjon`() {
        val behandling = behandling(null, null)
        val behandlingDao = mockk<BehandlingDao>(relaxed = true)
        val revurderingDao = mockk<RevurderingDao>(relaxed = true)
        every { behandlingDao.hentBehandling(behandling.id) } returns behandling
        val service = service(behandlingDao, revurderingDao)
        val info = RevurderingInfoMedBegrunnelse(RevurderingInfo.ForlengetOms(fom.minusMonths(1), tom), null)

        service.lagreRevurderingInfo(behandling.id, info, "Z123456")

        verify { behandlingDao.lagreOpphoerFom(behandling.id, tom.plusMonths(1)) }
        verify { revurderingDao.lagreRevurderingInfo(behandling.id, info, any()) }
    }

    @Test
    fun `ugyldig periode lagres ikke`() {
        val behandling = behandling(null, null)
        val behandlingDao = mockk<BehandlingDao>(relaxed = true)
        val revurderingDao = mockk<RevurderingDao>(relaxed = true)
        every { behandlingDao.hentBehandling(behandling.id) } returns behandling

        shouldThrow<UgyldigForespoerselException> {
            service(behandlingDao, revurderingDao).lagreRevurderingInfo(
                behandling.id,
                RevurderingInfoMedBegrunnelse(RevurderingInfo.ForlengetOms(fom, fom.minusMonths(1)), null),
                "Z123456",
            )
        }

        verify(exactly = 0) { behandlingDao.lagreOpphoerFom(any(), any()) }
        verify(exactly = 0) { revurderingDao.lagreRevurderingInfo(any(), any(), any()) }
    }

    @Test
    fun `perioden kan ikke endres etter at utfallet er vurdert`() {
        val behandling = behandling(RevurderingInfo.ForlengetOms(fom, tom)).tilVilkaarsvurdert()
        val behandlingDao = mockk<BehandlingDao>(relaxed = true)
        val revurderingDao = mockk<RevurderingDao>(relaxed = true)
        every { behandlingDao.hentBehandling(behandling.id) } returns behandling

        shouldThrow<UgyldigForespoerselException> {
            service(behandlingDao, revurderingDao).lagreRevurderingInfo(
                behandling.id,
                RevurderingInfoMedBegrunnelse(RevurderingInfo.ForlengetOms(fom, tom.plusMonths(1)), null),
                "Z123456",
            )
        }

        verify(exactly = 0) { behandlingDao.lagreOpphoerFom(any(), any()) }
        verify(exactly = 0) { revurderingDao.lagreRevurderingInfo(any(), any(), any()) }
    }

    @Test
    fun `forlenget omstillingsstønad kan ikke lagres naar toggle er av`() {
        val behandling = behandling(null, null)
        val behandlingDao = mockk<BehandlingDao>(relaxed = true)
        val revurderingDao = mockk<RevurderingDao>(relaxed = true)
        every { behandlingDao.hentBehandling(behandling.id) } returns behandling

        shouldThrow<RevurderingaarsakIkkeStoettet> {
            service(behandlingDao, revurderingDao, forlengetOmsAktivert = false).lagreRevurderingInfo(
                behandling.id,
                RevurderingInfoMedBegrunnelse(RevurderingInfo.ForlengetOms(fom, tom), null),
                "Z123456",
            )
        }

        verify(exactly = 0) { behandlingDao.lagreOpphoerFom(any(), any()) }
        verify(exactly = 0) { revurderingDao.lagreRevurderingInfo(any(), any(), any()) }
    }

    @Test
    fun `ordinaer revurderingsinfo lagres som foer uavhengig av toggle`() {
        listOf(false, true).forEach { forlengetOmsAktivert ->
            val behandling = revurdering(sakId = sakId1, revurderingAarsak = Revurderingaarsak.ANNEN)
            val behandlingDao = mockk<BehandlingDao>(relaxed = true)
            val revurderingDao = mockk<RevurderingDao>(relaxed = true)
            every { behandlingDao.hentBehandling(behandling.id) } returns behandling
            val info = RevurderingInfoMedBegrunnelse(RevurderingInfo.RevurderingAarsakAnnen("Begrunnelse"), null)

            service(behandlingDao, revurderingDao, forlengetOmsAktivert).lagreRevurderingInfo(
                behandling.id,
                info,
                "Z123456",
            )

            verify(exactly = 0) { behandlingDao.lagreOpphoerFom(any(), any()) }
            verify(exactly = 1) { revurderingDao.lagreRevurderingInfo(behandling.id, info, any()) }
        }
    }

    @Test
    fun `periode for forlenget omstillingsstønad kan ikke lagres paa en annen revurderingsaarsak`() {
        listOf(false, true).forEach { forlengetOmsAktivert ->
            val behandling = revurdering(sakId = sakId1, revurderingAarsak = Revurderingaarsak.ANNEN)
            val behandlingDao = mockk<BehandlingDao>(relaxed = true)
            val revurderingDao = mockk<RevurderingDao>(relaxed = true)
            every { behandlingDao.hentBehandling(behandling.id) } returns behandling

            shouldThrow<UgyldigForespoerselException> {
                service(behandlingDao, revurderingDao, forlengetOmsAktivert).lagreRevurderingInfo(
                    behandling.id,
                    RevurderingInfoMedBegrunnelse(RevurderingInfo.ForlengetOms(fom, tom), null),
                    "Z123456",
                )
            }

            verify(exactly = 0) { behandlingDao.lagreOpphoerFom(any(), any()) }
            verify(exactly = 0) { revurderingDao.lagreRevurderingInfo(any(), any(), any()) }
        }
    }

    @Test
    fun `kun revurdering av omstillingsstoenad med aarsak forlenget omstillingsstønad kan mangle virkningstidspunkt`() {
        val alleBehandlinger =
            SakType.entries.flatMap { sakType ->
                val revurderinger =
                    Revurderingaarsak.entries.map { aarsak ->
                        revurdering(sakId = sakId1, sakType = sakType, revurderingAarsak = aarsak)
                    }
                revurderinger + foerstegangsbehandling(sakId = sakId1, sakType = sakType)
            }

        val behandlingerSomKanMangleVirkningstidspunkt =
            alleBehandlinger
                .filter { it.kanMangleVirkningstidspunkt() }
                .map { Triple(it.sak.sakType, it.type, it.revurderingsaarsak()) }

        val forlengetOms =
            Triple(SakType.OMSTILLINGSSTOENAD, BehandlingType.REVURDERING, Revurderingaarsak.FORLENGET_OMS)
        behandlingerSomKanMangleVirkningstidspunkt shouldBe listOf(forlengetOms)
    }

    @Test
    fun `forlenget omstillingsstønad kan vilkaarsvurderes uten virkningstidspunkt, men vedtak krever virkningstidspunkt`() {
        val vilkaarsvurdert =
            revurdering(
                sakId = sakId1,
                sakType = SakType.OMSTILLINGSSTOENAD,
                revurderingAarsak = Revurderingaarsak.FORLENGET_OMS,
                virkningstidspunkt = null,
            ).tilVilkaarsvurdert()

        vilkaarsvurdert.status shouldBe BehandlingStatus.VILKAARSVURDERT
        shouldThrow<TilstandException.IkkeFyltUt> { vilkaarsvurdert.tilFattetVedtakIkkeOppfyltVilkaar() }
    }

    @Test
    fun `andre manuelle revurderinger kan ikke vilkaarsvurderes uten virkningstidspunkt`() {
        SakType.entries.forEach { sakType ->
            Revurderingaarsak.entries
                .filterNot { sakType == SakType.OMSTILLINGSSTOENAD && it == Revurderingaarsak.FORLENGET_OMS }
                .forEach { aarsak ->
                    withClue("Revurdering $sakType med årsak $aarsak") {
                        shouldThrow<TilstandException.IkkeFyltUt> {
                            revurdering(
                                sakId = sakId1,
                                sakType = sakType,
                                revurderingAarsak = aarsak,
                            ).tilVilkaarsvurdert()
                        }
                    }
                }
        }
    }

    private fun behandling(
        periode: RevurderingInfo.ForlengetOms?,
        opphoerFom: YearMonth? = tom.plusMonths(1),
    ) = revurdering(
        sakId = sakId1,
        sakType = SakType.OMSTILLINGSSTOENAD,
        status = BehandlingStatus.OPPRETTET,
        revurderingAarsak = Revurderingaarsak.FORLENGET_OMS,
        virkningstidspunkt = VirkningstidspunktTestData.virkningstidsunkt(fom),
        revurderingInfo = RevurderingInfoMedBegrunnelse(periode, null),
        opphoerFraOgMed = opphoerFom,
    )

    private fun service(
        behandlingDao: BehandlingDao,
        revurderingDao: RevurderingDao,
        forlengetOmsAktivert: Boolean = true,
    ) = RevurderingService(
        oppgaveService = mockk(),
        grunnlagService = mockk(),
        behandlingHendelser = mockk(),
        behandlingDao = behandlingDao,
        hendelseDao = mockk(),
        kommerBarnetTilGodeService = mockk(),
        revurderingDao = revurderingDao,
        aktivitetspliktDao = mockk(),
        aktivitetspliktKopierService = mockk(),
        featureToggleService =
            mockk<FeatureToggleService> {
                every { isEnabled(RevurderingToggle.FORLENGET_OMS, false) } returns forlengetOmsAktivert
            },
    )
}
