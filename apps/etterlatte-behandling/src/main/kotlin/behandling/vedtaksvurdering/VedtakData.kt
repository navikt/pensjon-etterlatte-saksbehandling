package no.nav.etterlatte.behandling.vedtaksvurdering

import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.DetaljertBehandling
import no.nav.etterlatte.libs.common.behandling.RevurderingInfo
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.beregning.AvkortingDto
import no.nav.etterlatte.libs.common.beregning.BeregnetEtteroppgjoerResultatDto
import no.nav.etterlatte.libs.common.beregning.BeregningDTO
import no.nav.etterlatte.libs.common.sak.Sak
import no.nav.etterlatte.libs.common.trygdetid.TrygdetidDto
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingDto
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingUtfall
import java.time.YearMonth
import java.util.UUID

data class VedtakData(
    val detaljertBehandling: DetaljertBehandling,
    val vilkaarsvurdering: VilkaarsvurderingDto? = null,
    val beregningOgAvkorting: BeregningOgAvkorting? = null,
    val sak: Sak,
    val trygdetid: List<TrygdetidDto>,
    val etteroppgjoerResultat: BeregnetEtteroppgjoerResultatDto? = null,
)

data class BeregningOgAvkorting(
    val beregning: BeregningDTO,
    val avkorting: AvkortingDto? = null,
)

data class EksterneVedtaksdata(
    val vilkaarsvurderingUtfall: VilkaarsvurderingUtfall?,
    val beregningOgAvkorting: BeregningOgAvkorting?,
    val etteroppgjoerResultat: BeregnetEtteroppgjoerResultatDto?,
    val behandlingsopplysninger: BehandlingsopplysningerForVedtak,
    val vedtakVedHenting: Vedtak? = null,
)

data class BehandlingsopplysningerForVedtak(
    val behandlingType: BehandlingType,
    val virkningstidspunkt: YearMonth?,
    val opphoerFraOgMed: YearMonth?,
    val revurderingsaarsak: Revurderingaarsak?,
    val revurderingInfo: RevurderingInfo?,
    val relatertBehandlingId: UUID?,
) {
    companion object {
        fun fra(behandling: DetaljertBehandling) =
            BehandlingsopplysningerForVedtak(
                behandlingType = behandling.behandlingType,
                virkningstidspunkt = behandling.virkningstidspunkt?.dato,
                opphoerFraOgMed = behandling.opphoerFraOgMed,
                revurderingsaarsak = behandling.revurderingsaarsak,
                revurderingInfo = behandling.revurderingInfo,
                relatertBehandlingId = behandling.relatertBehandlingId,
            )
    }
}
