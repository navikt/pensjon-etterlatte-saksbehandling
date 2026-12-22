package no.nav.etterlatte.grunnlagsendring

import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.Kontekst
import no.nav.etterlatte.SystemUser
import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.modules.behandling.BehandlingService
import no.nav.etterlatte.modules.behandling.domain.GrunnlagsendringsType
import no.nav.etterlatte.modules.behandling.klienter.VedtakInternalService
import org.slf4j.LoggerFactory
import java.time.LocalDate

class KunSystembrukerException(
    msg: String,
) : Exception(msg)

class GrunnlagsendringsHendelseFilter(
    val vedtakInternalService: VedtakInternalService,
    val behandlingService: BehandlingService,
) {
    private val logger = LoggerFactory.getLogger(this::class.java)

    fun hendelseErRelevantForSak(
        sakId: SakId,
        grunnlagendringType: GrunnlagsendringsType,
    ): Boolean {
        val behandlingerForSak = behandlingService.hentBehandlingerForSak(sakId)
        val harAapenBehandling = behandlingerForSak.any { it.status.aapenBehandling() }
        if (harAapenBehandling) {
            return true
        } else {
            val appUser = Kontekst.get().AppUser
            if (appUser is SystemUser) {
                val loependeYtelseDTO =
                    runBlocking {
                        vedtakInternalService.sakHarLopendeVedtakPaaDato(
                            sakId,
                            LocalDate.now(),
                            appUser.brukerTokenInfo,
                        )
                    }
                if (!loependeYtelseDTO.erLoepende) {
                    logger.info("Grunnlagsendring av type $grunnlagendringType i sak $sakId er ikke relevant fordi ytelsen ikke er løpende")
                }
                return loependeYtelseDTO.erLoepende
            } else {
                throw KunSystembrukerException("Hendelser kan kun utføres av systembruker")
            }
        }
    }
}
