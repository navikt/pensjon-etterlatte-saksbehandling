package no.nav.etterlatte.behandling.revurdering

import no.nav.etterlatte.behandling.domain.Behandling
import no.nav.etterlatte.behandling.domain.Revurdering
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.RevurderingInfo
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.feilhaandtering.UgyldigForespoerselException

class ForlengetOmsUnderUtvikling :
    UgyldigForespoerselException(
        "FORLENGET_OMS_UNDER_UTVIKLING",
        "Forlenget omstillingsstønad kan ikke ferdigstilles før nye aktivitets- og vilkårsregler og vedtaksbrev er på plass.",
    )

/**
 * Forlenget omstillingsstønad er den eneste behandlingen som kan mangle virkningstidspunkt, og bare mens vilkår og aktivitet vurderes.
 * Virkningstidspunkt kreves når utfallet lagres, både ved innvilgelse og avslag.
 */
fun Behandling.kanMangleVirkningstidspunkt(): Boolean =
    sak.sakType == SakType.OMSTILLINGSSTOENAD &&
        type == BehandlingType.REVURDERING &&
        revurderingsaarsak() == Revurderingaarsak.FORLENGET_OMS

fun Behandling.validerForlengetOmsPeriode() {
    if (this !is Revurdering || revurderingsaarsak != Revurderingaarsak.FORLENGET_OMS) {
        return
    }

    val periode = revurderingInfo?.revurderingInfo as? RevurderingInfo.ForlengetOms
    if (periode == null ||
        periode.tom < periode.fom ||
        virkningstidspunkt?.dato != periode.fom ||
        opphoerFraOgMed != periode.tom.plusMonths(1)
    ) {
        throw UgyldigForespoerselException(
            "UGYLDIG_FORLENGET_OMS_PERIODE",
            "Forlenget omstillingsstønad må ha en gyldig lagret periode som starter på virkningstidspunktet, " +
                "og opphør fra måneden etter siste stønadsmåned.",
        )
    }
}

fun Behandling.sjekkAtVirkningstidspunktKanSettesDirekte() {
    if (revurderingsaarsak() == Revurderingaarsak.FORLENGET_OMS) {
        throw UgyldigForespoerselException(
            "FORLENGET_OMS_VIRKNINGSTIDSPUNKT_FRA_AKTIVITET",
            "Virkningstidspunkt for forlenget omstillingsstønad settes fra fra og med-måneden i vurderingen av aktivitet.",
        )
    }
}
