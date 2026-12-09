package no.nav.etterlatte.modules.grunnlag

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import no.nav.etterlatte.libs.common.grunnlag.NyePersonopplysninger
import no.nav.etterlatte.libs.ktor.route.BEHANDLINGID_CALL_PARAMETER
import no.nav.etterlatte.libs.ktor.route.behandlingId
import no.nav.etterlatte.modules.sak.TilgangServiceSjekker
import no.nav.etterlatte.tilgangsstyring.kunSkrivetilgang
import no.nav.etterlatte.tilgangsstyring.withFoedselsnummerInternal

fun Route.personRoute(
    grunnlagService: GrunnlagService,
    tilgangService: TilgangServiceSjekker,
) {
    route("/person") {
        post("/saker") {
            withFoedselsnummerInternal(tilgangService) { fnr ->
                val saksliste = grunnlagService.hentAlleSakerForFnr(fnr)
                call.respond(saksliste)
            }
        }

        post("/roller") {
            withFoedselsnummerInternal(tilgangService) { fnr ->
                val personMedSakOgRoller = grunnlagService.hentSakerOgRoller(fnr)
                call.respond(personMedSakOgRoller)
            }
        }

        post("/behandling/{$BEHANDLINGID_CALL_PARAMETER}/nye-opplysninger") {
            kunSkrivetilgang {
                val nyePersonopplysninger = call.receive<NyePersonopplysninger>()

                grunnlagService.lagreNyePersonopplysninger(
                    sakId = nyePersonopplysninger.sakId,
                    behandlingId = behandlingId,
                    fnr = nyePersonopplysninger.fnr,
                    nyeOpplysninger = nyePersonopplysninger.opplysninger,
                )

                call.respond(HttpStatusCode.OK)
            }
        }
    }
}
