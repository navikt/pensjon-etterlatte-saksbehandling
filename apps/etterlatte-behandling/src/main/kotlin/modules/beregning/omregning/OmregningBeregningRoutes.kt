package no.nav.etterlatte.modules.beregning.omregning

import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import no.nav.etterlatte.libs.ktor.route.BEHANDLINGID_CALL_PARAMETER
import no.nav.etterlatte.libs.ktor.route.behandlingId
import no.nav.etterlatte.libs.ktor.route.kunSystembruker
import no.nav.etterlatte.omregning.OmregningBeregningRequest
import org.slf4j.LoggerFactory

fun Route.omregningBeregning(omregningBeregningService: OmregningBeregningService) {
    val logger = LoggerFactory.getLogger("OmregningBeregningRoute")

    route("/api/beregning/omregning/{$BEHANDLINGID_CALL_PARAMETER}") {
        post {
            kunSystembruker { systembruker ->
                val request = call.receive<OmregningBeregningRequest>()
                logger.info("Beregner omregning for behandlingId=$behandlingId")
                val resultat = omregningBeregningService.beregnOmregning(behandlingId, request, systembruker)
                call.respond(resultat)
            }
        }
    }
}
