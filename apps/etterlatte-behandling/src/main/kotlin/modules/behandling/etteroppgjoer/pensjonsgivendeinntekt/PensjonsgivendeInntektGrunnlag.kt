package no.nav.etterlatte.modules.behandling.etteroppgjoer.pensjonsgivendeinntekt

import no.nav.etterlatte.libs.regler.FaktumNode
import no.nav.etterlatte.modules.behandling.etteroppgjoer.sigrun.PensjonsgivendeInntektAarResponse

class PensjonsgivendeInntektGrunnlag(
    val pensjonsgivendeInntektAarResponse: FaktumNode<PensjonsgivendeInntektAarResponse>,
    val aar: FaktumNode<Int>,
)
