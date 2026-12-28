package no.nav.etterlatte.omregning

import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.inntektsjustering.MottattInntektsjustering
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

data class OmregningBeregningRequest(
    val forrigeBehandlingId: UUID,
    val sakType: SakType,
    val fraDato: LocalDate,
    val revurderingaarsak: Revurderingaarsak,
    val inntektsjustering: MottattInntektsjustering? = null,
)

data class OmregningBeregningResultat(
    val kontrolltall: OmregningKontrolltall?,
)

/*
 * Tallene legges på «beregna»-meldingen og lagres når kjøringen er fullført.
 * Avkorting er bare satt for omstillingsstønad.
 */
data class OmregningKontrolltall(
    val beloepFoer: Int,
    val beloepEtter: Int,
    val grunnbeloepFoer: Int,
    val grunnbeloepEtter: Int,
    val omregningsfaktor: BigDecimal,
    val avkortingFoer: Int?,
    val avkortingEtter: Int?,
)
