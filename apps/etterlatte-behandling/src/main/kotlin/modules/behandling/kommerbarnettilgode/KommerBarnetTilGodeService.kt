package no.nav.etterlatte.modules.behandling.kommerbarnettilgode

import no.nav.etterlatte.libs.common.behandling.KommerBarnetTilgode
import no.nav.etterlatte.modules.behandling.BehandlingDao
import java.util.UUID

class KommerBarnetTilGodeService(
    private val kommerBarnetTilGodeDao: KommerBarnetTilGodeDao,
    private val behandlingDao: BehandlingDao,
) {
    fun lagreKommerBarnetTilgode(kommerBarnetTilgode: KommerBarnetTilgode) {
        kommerBarnetTilgode.behandlingId?.let {
            behandlingDao
                .hentBehandling(it)
                ?.tilOpprettet()
                ?.also { kommerBarnetTilGodeDao.lagreKommerBarnetTilGode(kommerBarnetTilgode) }
                ?.also { behandling -> behandlingDao.lagreStatus(behandling) }
        }
    }

    fun hentKommerBarnetTilGode(behandlingId: UUID) = kommerBarnetTilGodeDao.hentKommerBarnetTilGode(behandlingId)
}
