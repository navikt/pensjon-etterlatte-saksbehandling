package no.nav.etterlatte.modules.beregning

import no.nav.etterlatte.Kontekst
import no.nav.etterlatte.inTransactionIfNeeded
import no.nav.etterlatte.libs.ktor.route.BehandlingTilgangsSjekk
import no.nav.etterlatte.libs.ktor.token.Saksbehandler
import no.nav.etterlatte.modules.sak.TilgangServiceSjekker
import java.util.UUID

class BeregningTilgangService(
    private val tilgangService: TilgangServiceSjekker,
) : BehandlingTilgangsSjekk {
    override suspend fun harTilgangTilBehandling(
        behandlingId: UUID,
        skrivetilgang: Boolean,
        bruker: Saksbehandler,
    ): Boolean =
        inTransactionIfNeeded {
            val kontekst = Kontekst.get()
            val saksbehandler = kontekst.appUserAsSaksbehandler()
            if (skrivetilgang) {
                val enhet = kontekst.sakTilgangDao.hentSakMedGraderingOgSkjermingPaaBehandling(behandlingId)?.enhetNr
                if (enhet == null || enhet !in saksbehandler.hentEnheterMedSkrivetilgang()) {
                    return@inTransactionIfNeeded false
                }
            }
            tilgangService.harTilgangTilBehandling(behandlingId, saksbehandler.saksbehandlerMedRoller)
        }
}
