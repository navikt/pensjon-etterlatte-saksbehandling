package no.nav.etterlatte

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.application.log
import io.ktor.server.auth.AuthenticationChecked
import io.ktor.server.auth.principal
import no.nav.etterlatte.libs.common.feilhaandtering.ForespoerselException
import no.nav.etterlatte.libs.common.logging.getCorrelationId
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.libs.ktor.token.Issuer
import no.nav.etterlatte.libs.ktor.token.Saksbehandler
import no.nav.etterlatte.libs.ktor.token.Systembruker
import no.nav.etterlatte.libs.ktor.token.brukerTokenInfo
import no.nav.security.token.support.v3.TokenValidationContextPrincipal

/**
 * Basically straight outta the ktor docs.
 * Denne er kun for bruk internt i nav.
 *
 * Er issuers satt, avvises token fra andre utstedere med 401. Rollesjekken gjelder Azure-token;
 * TokenX-token slipper gjennom rollesjekken bare der ruten eksplisitt har TokenX i issuers, og må da
 * autoriseres av selvbetjeningAuthorizationPlugin på samme rute.
 * Er issuers tom, kjøres rollesjekken for alle token.
 */
val AuthorizationPlugin =
    createRouteScopedPlugin(
        name = "AuthorizationPlugin",
        createConfiguration = ::PluginConfiguration,
    ) {
        val rolesOrGroups = pluginConfig.accessPolicyRolesEllerAdGrupper
        pluginConfig.apply {
            on(AuthenticationChecked) { call ->
                // If no principal, probably not passed authentication (expired token etc)
                val principal = call.principal<TokenValidationContextPrincipal>() ?: return@on
                val tokenUtstedere = principal.context.issuers

                // Token fra en utsteder ruten ikke er konfigurert for skal avvises, ikke slippes forbi.
                // Alle rutene i appen ligger under samme authenticate-blokk, som godtar alle utstederne
                // i application.conf, så dette er eneste sted bindingen mellom rute og utsteder håndheves.
                if (issuers.isNotEmpty() && tokenUtstedere.intersect(issuers).isEmpty()) {
                    application.log.info(
                        "Request avslått pga utsteder som ikke er tillatt på ruten (gyldige: $issuers). " +
                            "Token kom fra $tokenUtstedere",
                    )
                    throw ForespoerselException(
                        status = HttpStatusCode.Unauthorized.value,
                        code = "GE-VALIDATE-ISSUER",
                        detail = "Utsteder er ikke tillatt på dette endepunktet",
                        meta =
                            mapOf(
                                "correlation-id" to getCorrelationId(),
                                "tidspunkt" to Tidspunkt.now(),
                            ),
                    )
                }

                // Rollesjekken gjelder Azure-token. TokenX-token på ruter som eksplisitt tillater TokenX
                // autoriseres av selvbetjeningAuthorizationPlugin (fnr i body må være lik subject).
                if (issuers.isNotEmpty() && !tokenUtstedere.contains(Issuer.AZURE.issuerName)) {
                    return@on
                }

                val rollerEllerGrupper =
                    when (call.brukerTokenInfo) {
                        // saksbehandler token har ikke roles-claims se https://nav-it.slack.com/archives/C9P60F4F3/p1721289988497649?thread_ts=1721285263.277479&cid=C9P60F4F3
                        is Saksbehandler -> (call.brukerTokenInfo as Saksbehandler).groups

                        is Systembruker -> (call.brukerTokenInfo as Systembruker).roller
                    }

                if (rollerEllerGrupper.intersect(rolesOrGroups).isEmpty()) {
                    application.log.info(
                        "Request avslått pga manglende rolle (gyldige: $rolesOrGroups)." +
                            "Brukeren sendte med $rollerEllerGrupper",
                    )
                    throw ForespoerselException(
                        status = HttpStatusCode.Unauthorized.value,
                        code = "GE-VALIDATE-ACCESS-ROLE",
                        detail = "Har ikke påkrevd rolle",
                        meta =
                            mapOf(
                                "correlation-id" to getCorrelationId(),
                                "tidspunkt" to Tidspunkt.now(),
                            ),
                    )
                }
            }
        }
    }

class PluginConfiguration {
    var accessPolicyRolesEllerAdGrupper: Set<String> = emptySet()
    var issuers: Set<String> = emptySet()
}
