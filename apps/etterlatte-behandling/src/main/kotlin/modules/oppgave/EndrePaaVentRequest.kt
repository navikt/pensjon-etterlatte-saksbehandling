package no.nav.etterlatte.modules.oppgave

import no.nav.etterlatte.libs.common.behandling.PaaVentAarsak

data class EndrePaaVentRequest(
    val aarsak: PaaVentAarsak? = null,
    val merknad: String,
    val paaVent: Boolean,
)
