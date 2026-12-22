package no.nav.etterlatte.modules.behandling.aktivitetsplikt.vurdering

data class AktivitetspliktAktivitetsgradOgUnntak(
    val aktivitetsgrad: LagreAktivitetspliktAktivitetsgrad,
    val unntak: LagreAktivitetspliktUnntak? = null,
)
