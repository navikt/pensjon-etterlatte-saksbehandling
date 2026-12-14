package no.nav.etterlatte.libs.common.revurdering

import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.sak.SakId
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

data class AutomatiskRevurderingRequest(
    val sakId: SakId,
    val fraDato: LocalDate,
    val revurderingAarsak: Revurderingaarsak,
    val oppgavefrist: LocalDate? = null,
    val mottattDato: LocalDateTime? = null,
)

data class AutomatiskRevurderingResponse(
    val behandlingId: UUID,
    val forrigeBehandlingId: UUID,
    val sakType: SakType,
)

enum class TreAarsOpphoerKonflikt(
    val merknad: String,
) {
    FORLENGET_OMS_DEKKER_OPPHOERSMAANED("Forlenget omstillingsstønad gjelder i opphørsmåneden."),
    FORLENGET_OMS_STARTER_ETTER_OPPHOERSMAANED(
        "Vurder opphør av ordinær omstillingsstønad manuelt. Det finnes et vedtak om forlenget omstillingsstønad som starter senere.",
    ),
    INGEN_LOEPENDE_YTELSE("Omstillingsstønaden løper ikke i opphørsmåneden."),
    RETT_UTEN_TIDSBEGRENSNING("Det er innvilget rett til omstillingsstønad uten tidsbegrensning."),
}

const val TRE_AARS_OPPHOER_AVBRUTT = "TRE_AARS_OPPHOER_AVBRUTT"
