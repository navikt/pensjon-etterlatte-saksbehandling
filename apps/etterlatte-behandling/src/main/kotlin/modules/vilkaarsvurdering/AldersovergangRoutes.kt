package no.nav.etterlatte.modules.vilkaarsvurdering

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import no.nav.etterlatte.inTransaction
import no.nav.etterlatte.libs.ktor.route.BEHANDLINGID_CALL_PARAMETER
import no.nav.etterlatte.libs.ktor.route.behandlingId
import no.nav.etterlatte.libs.ktor.token.brukerTokenInfo
import no.nav.etterlatte.modules.vilkaarsvurdering.service.AldersovergangService
import no.nav.etterlatte.tilgangsstyring.kunSkrivetilgang
import org.slf4j.LoggerFactory
import java.util.UUID

fun Route.aldersovergang(aldersovergangService: AldersovergangService) {
    route("/api/vilkaarsvurdering/aldersovergang") {
        val logger = LoggerFactory.getLogger("AldersovergangRoute")

        post("/{$BEHANDLINGID_CALL_PARAMETER}") {
            kunSkrivetilgang {
                val loependeBehandlingId =
                    call.request.queryParameters["fra"]?.let { UUID.fromString(it) }
                        ?: throw IllegalArgumentException("Mangler query parameter 'fra'")

                logger.info("Behandler aldersovergang [behandlingId=$behandlingId, løpende behandlingId=$loependeBehandlingId]")
                val vilkaarsvurdering =
                    inTransaction {
                        aldersovergangService.behandleOpphoerAldersovergang(
                            behandlingId = behandlingId,
                            loependeBehandlingId = loependeBehandlingId,
                            brukerTokenInfo = call.brukerTokenInfo,
                        )
                    }

                call.respond(HttpStatusCode.OK, mapOf("vilkaarsvurderingid" to vilkaarsvurdering.id))
            }
        }
    }
}
