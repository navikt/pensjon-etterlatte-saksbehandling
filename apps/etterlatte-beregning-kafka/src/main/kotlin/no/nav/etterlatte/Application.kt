package no.nav.etterlatte

import no.nav.etterlatte.beregningkafka.AppBuilder
import no.nav.etterlatte.beregningkafka.OmregningHendelserBeregningRiver
import rapidsandrivers.initRogR

fun main() =
    initRogR("beregning-kafka", null) { rapidsConnection, miljoevariabler ->
        val beregningService = AppBuilder(miljoevariabler).createBeregningService()
        OmregningHendelserBeregningRiver(
            rapidsConnection,
            beregningService,
        )
    }
