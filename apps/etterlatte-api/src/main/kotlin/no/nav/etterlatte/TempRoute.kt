package no.nav.etterlatte.behandling.sak

import com.typesafe.config.Config
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import no.nav.etterlatte.AuthorizationPlugin
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.person.Folkeregisteridentifikator
import no.nav.etterlatte.libs.ktor.route.FoedselsnummerDTO
import no.nav.etterlatte.libs.ktor.token.Issuer
import no.nav.etterlatte.samordning.vedtak.MaskinportenTpContext
import no.nav.etterlatte.samordning.vedtak.SamordningVedtakService
import no.nav.etterlatte.samordning.vedtak.Tjenestepensjonnummer
import java.time.LocalDate

private fun generateGjennyRoller(config: Config): Set<String> =
    setOf(
        config.getString("roller.gjenny-saksbehandler"),
    )

fun Route.tempRoute(
    samordningVedtakService: SamordningVedtakService,
    config: Config,
) {
    route("api/temp") {
        install(AuthorizationPlugin) {
            accessPolicyRolesEllerAdGrupper = generateGjennyRoller(config)
            issuers = setOf(Issuer.AZURE.issuerName)
        }

        post("/vedtaksliste") {
            val req = call.receive<FoedselsnummerDTO>()
            call.respond(
                samordningVedtakService.hentVedtaksliste(
                    fomDato = LocalDate.of(2000, 1, 1),
                    tomDato = null,
                    sakType = SakType.OMSTILLINGSSTOENAD,
                    fnr = Folkeregisteridentifikator.of(req.foedselsnummer),
                    context = MaskinportenTpContext(Tjenestepensjonnummer("123"), req.orgnr ?: ""),
                ),
            )
        }
    }
}
