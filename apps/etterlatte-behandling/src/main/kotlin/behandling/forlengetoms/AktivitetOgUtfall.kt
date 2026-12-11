package no.nav.etterlatte.behandling.forlengetoms

import com.fasterxml.jackson.annotation.JsonTypeInfo
import com.fasterxml.jackson.annotation.JsonTypeName
import no.nav.etterlatte.libs.common.behandling.JaNei
import no.nav.etterlatte.libs.common.grunnlag.Grunnlagsopplysning
import java.time.YearMonth
import java.util.UUID

data class AktivitetOgUtfall(
    val behandlingId: UUID,
    val aktivitet: ForlengetOmsAktivitet,
    val begrunnelse: String,
    val utfall: ForlengetOmsUtfall?,
    val vedtaksperiodeBegrunnelse: String?,
    val opprettet: Grunnlagsopplysning.Saksbehandler,
    val endret: Grunnlagsopplysning.Saksbehandler,
)

/**
 * Perioden (fom/tom) for utdanning og tiltak beskriver aktiviteten. Den styrer ikke virkningstidspunkt eller opphør;
 * det gjør vedtaksperioden som lagres sammen med utfallet. Periodene er nullable fordi tidligere lagrede vurderinger
 * mangler dem.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
sealed class ForlengetOmsAktivitet {
    @JsonTypeName("UTDANNING")
    data class Utdanning(
        val skole: String,
        val studium: String,
        val studererMinst50Prosent: JaNei,
        val fom: YearMonth? = null,
        val tom: YearMonth? = null,
    ) : ForlengetOmsAktivitet()

    @JsonTypeName("ARBEIDSRETTET_TILTAK")
    data class ArbeidsrettetTiltak(
        val tiltak: String,
        val omfang: Tiltaksomfang,
        val aktivitetsplan: JaNei,
        val fom: YearMonth? = null,
        val tom: YearMonth? = null,
    ) : ForlengetOmsAktivitet()

    @JsonTypeName("NEI")
    data object IngenAktivitet : ForlengetOmsAktivitet()
}

enum class Tiltaksomfang {
    HELTID,
    DELTID,
}

enum class ForlengetOmsUtfall {
    INNVILGELSE,
    AVSLAG,
}
