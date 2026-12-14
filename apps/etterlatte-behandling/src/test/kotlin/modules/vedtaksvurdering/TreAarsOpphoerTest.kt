package no.nav.etterlatte.modules.vedtaksvurdering

import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.RevurderingInfo
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.revurdering.TreAarsOpphoerKonflikt
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.libs.common.toJsonNode
import no.nav.etterlatte.libs.common.vedtak.VedtakStatus
import no.nav.etterlatte.libs.common.vedtak.VedtakType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.YearMonth
import java.time.temporal.ChronoUnit

class TreAarsOpphoerTest {
    private val februar = YearMonth.of(2027, 2)
    private val juni = februar.plusMonths(4)
    private val attestering = Tidspunkt.now()

    @Test
    fun `ordinær OMS gir ingen konflikt`() {
        assertEquals(null, konflikt(vedtak(1, februar.minusYears(3), VedtakType.INNVILGELSE)))
    }

    @Test
    fun `iverksatt forlengelse som dekker februar stopper treårsopphør også etter regulering`() {
        val forlengelse = forlengelse()
        val regulering = vedtak(2, februar, VedtakType.ENDRING, opphoer = juni.plusMonths(1))

        assertEquals(TreAarsOpphoerKonflikt.FORLENGET_OMS_DEKKER_OPPHOERSMAANED, konflikt(forlengelse))
        assertEquals(TreAarsOpphoerKonflikt.FORLENGET_OMS_DEKKER_OPPHOERSMAANED, konflikt(forlengelse, regulering))
    }

    @Test
    fun `senere forlengelse krever manuell vurdering av opphøret`() {
        assertEquals(
            TreAarsOpphoerKonflikt.FORLENGET_OMS_STARTER_ETTER_OPPHOERSMAANED,
            konflikt(forlengelse(fom = februar.plusMonths(1))),
        )
    }

    @Test
    fun `avsluttet forlengelse stopper ikke jobben`() {
        assertEquals(null, konflikt(forlengelse(), vedtak(2, februar, VedtakType.OPPHOER)))
        assertEquals(null, konflikt(forlengelse(fom = februar.minusMonths(4), tom = februar.minusMonths(1))))
    }

    @Test
    fun `nyere innvilgelse som erstatter forlengelsen stopper ikke jobben`() {
        assertEquals(null, konflikt(forlengelse(), vedtak(2, februar, VedtakType.INNVILGELSE)))
    }

    @Test
    fun `avslag på forlengelse stopper ikke jobben og fjerner ikke et tidligere innvilget vedtak`() {
        val avslag = avslagPaaForlengelse()
        assertEquals(null, konflikt(avslag))
        assertEquals(TreAarsOpphoerKonflikt.FORLENGET_OMS_DEKKER_OPPHOERSMAANED, konflikt(forlengelse(), avslag))
    }

    @Test
    fun `treårsopphør finner ordinær OMS som løpende og bruker innvilgelsen som kilde etter avslag på forlengelse`() {
        val innvilgelse = vedtak(1, februar.minusYears(3), VedtakType.INNVILGELSE)
        val avslag = avslagPaaForlengelse()
        val tidslinje = Vedtakstidslinje(listOf(innvilgelse, avslag))

        val loepende = tidslinje.harLoependeVedtakForTreAarsOpphoer(februar.atDay(1))

        assertTrue(loepende.erLoepende)
        assertEquals(innvilgelse.behandlingId, loepende.behandlingId)
        assertEquals(innvilgelse.behandlingId, loepende.sisteLoependeBehandlingId)
        assertFalse(tidslinje.harLoependeVedtakPaaEllerEtter(februar.atDay(1)).erLoepende)
        assertEquals(listOf(avslag.id), tidslinje.sammenstill(februar).map { it.id })
    }

    @Test
    fun `et reelt opphør består selv om et nyere avslag på forlengelse ignoreres`() {
        val innvilgelse = vedtak(1, februar.minusYears(3), VedtakType.INNVILGELSE)
        val opphoer = vedtak(2, februar, VedtakType.OPPHOER)
        val tidslinje = Vedtakstidslinje(listOf(innvilgelse, opphoer, avslagPaaForlengelse()))

        val loepende = tidslinje.harLoependeVedtakForTreAarsOpphoer(februar.atDay(1))

        assertFalse(loepende.erLoepende)
        assertEquals(null, loepende.sisteLoependeBehandlingId)
    }

    @Test
    fun `treårsopphør endrer ikke vurderingen av andre avslag`() {
        val innvilgelse = vedtak(1, februar.minusYears(3), VedtakType.INNVILGELSE)
        val avslag = vedtak(2, februar, VedtakType.AVSLAG)
        val tidslinje = Vedtakstidslinje(listOf(innvilgelse, avslag))

        assertFalse(tidslinje.harLoependeVedtakForTreAarsOpphoer(februar.atDay(1)).erLoepende)
    }

    private fun konflikt(vararg vedtak: Vedtak) = Vedtakstidslinje(vedtak.toList()).finnTreAarsOpphoerKonflikt(februar)

    private fun avslagPaaForlengelse() = lagAvslagPaaForlengetOmsVedtak(februar, attestering.plus(3, ChronoUnit.DAYS))

    private fun forlengelse(
        fom: YearMonth = februar,
        tom: YearMonth = juni,
    ) = lagForlengetOmsVedtak(fom, tom, attestering.plus(1, ChronoUnit.DAYS))

    private fun vedtak(
        id: Long,
        periode: YearMonth,
        type: VedtakType,
        opphoer: YearMonth? = null,
    ) = lagVedtak(
        id = id,
        virkningsDato = periode.atDay(1),
        behandlingType = BehandlingType.REVURDERING,
        vedtakStatus = VedtakStatus.IVERKSATT,
        vedtakType = type,
        datoAttestert = attestering.plus(id, ChronoUnit.DAYS),
        opphoerFraOgMed = opphoer,
    ).copy(sakType = SakType.OMSTILLINGSSTOENAD)
}

internal fun lagAvslagPaaForlengetOmsVedtak(
    virkningsmaaned: YearMonth,
    attestering: Tidspunkt,
): Vedtak {
    val vedtak =
        lagVedtak(
            id = 3,
            virkningsDato = virkningsmaaned.atDay(1),
            behandlingType = BehandlingType.REVURDERING,
            vedtakStatus = VedtakStatus.IVERKSATT,
            vedtakType = VedtakType.AVSLAG,
            datoAttestert = attestering,
        )
    return vedtak.copy(
        sakType = SakType.OMSTILLINGSSTOENAD,
        innhold = (vedtak.innhold as VedtakInnhold.Behandling).copy(revurderingAarsak = Revurderingaarsak.FORLENGET_OMS),
    )
}

internal fun lagForlengetOmsVedtak(
    fom: YearMonth,
    tom: YearMonth,
    attestering: Tidspunkt,
): Vedtak {
    val vedtak =
        lagVedtak(
            id = 1,
            virkningsDato = fom.atDay(1),
            behandlingType = BehandlingType.REVURDERING,
            vedtakStatus = VedtakStatus.IVERKSATT,
            datoAttestert = attestering,
            opphoerFraOgMed = tom.plusMonths(1),
        )
    return vedtak.copy(
        sakType = SakType.OMSTILLINGSSTOENAD,
        innhold =
            (vedtak.innhold as VedtakInnhold.Behandling).copy(
                revurderingAarsak = Revurderingaarsak.FORLENGET_OMS,
                revurderingInfo = RevurderingInfo.ForlengetOms(fom, tom).toJsonNode(),
            ),
    )
}
