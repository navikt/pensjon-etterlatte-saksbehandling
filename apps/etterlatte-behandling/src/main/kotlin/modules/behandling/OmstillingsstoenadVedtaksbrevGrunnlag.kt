package no.nav.etterlatte.modules.behandling

import no.nav.etterlatte.brev.behandling.Avdoed
import no.nav.etterlatte.brev.behandling.Avkortingsinfo
import no.nav.etterlatte.brev.behandling.Innsender
import no.nav.etterlatte.brev.behandling.Soeker
import no.nav.etterlatte.brev.behandling.mapInnsender
import no.nav.etterlatte.brev.behandling.mapSoeker
import no.nav.etterlatte.brev.behandling.mapSpraak
import no.nav.etterlatte.brev.model.EtterbetalingDTO
import no.nav.etterlatte.brev.model.FeilutbetalingType
import no.nav.etterlatte.brev.model.OmstillingsstoenadBeregningsperiode
import no.nav.etterlatte.brev.model.Spraak
import no.nav.etterlatte.libs.common.behandling.BrevutfallDto
import no.nav.etterlatte.libs.common.behandling.Klage
import no.nav.etterlatte.libs.common.feilhaandtering.krevIkkeNull
import no.nav.etterlatte.libs.common.grunnlag.Grunnlag
import no.nav.etterlatte.libs.common.kodeverk.LandDto
import no.nav.etterlatte.libs.common.person.Verge
import no.nav.etterlatte.libs.common.sak.Sak
import no.nav.etterlatte.libs.common.trygdetid.TrygdetidDto
import no.nav.etterlatte.modules.brev.hentVergeForSak
import java.time.LocalDate

internal data class OmstillingsstoenadVedtaksbrevGrunnlag(
    val virkningsdato: LocalDate,
    val alleLand: List<LandDto>,
    val sak: Sak,
    val grunnlag: Grunnlag,
    val avdoede: List<Avdoed>,
    val omsRettUtenTidsbegrensning: Boolean,
    val klage: Klage?,
    val etterbetaling: EtterbetalingDTO?,
    val brevutfall: BrevutfallDto?,
    val saksbehandlerIdent: String,
    val attestantIdent: String?,
) {
    fun innsender(): Innsender? = grunnlag.mapInnsender()

    fun soeker(): Soeker = grunnlag.mapSoeker(null)

    fun spraak(): Spraak = grunnlag.mapSpraak()

    fun verge(): Verge? = hentVergeForSak(sak.sakType, brevutfall, grunnlag)

    fun feilutbetalingFraBrevutfall(): FeilutbetalingType =
        krevIkkeNull(
            brevutfall
                ?.feilutbetaling
                ?.valg
                ?.let(FeilutbetalingType::fromFeilutbetalingValg),
        ) { "Feilutbetaling mangler i brevutfall" }
}

internal data class OmstillingsstoenadVedtaksbrevGrunnlagForLoependeYtelse(
    val avkortingsinfo: Avkortingsinfo,
    val beregningsperioder: List<OmstillingsstoenadBeregningsperiode>,
    val trygdetid: TrygdetidDto,
)
