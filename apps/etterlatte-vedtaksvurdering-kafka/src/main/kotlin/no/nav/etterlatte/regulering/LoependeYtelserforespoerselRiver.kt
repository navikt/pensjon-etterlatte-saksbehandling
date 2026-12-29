package no.nav.etterlatte.regulering

import com.github.navikt.tbd_libs.rapids_and_rivers.JsonMessage
import com.github.navikt.tbd_libs.rapids_and_rivers_api.MessageContext
import com.github.navikt.tbd_libs.rapids_and_rivers_api.RapidsConnection
import no.nav.etterlatte.klienter.BeregningKlient
import no.nav.etterlatte.libs.common.rapidsandrivers.setEventNameForHendelseType
import no.nav.etterlatte.omregning.OmregningDataPacket
import no.nav.etterlatte.omregning.OmregningHendelseType
import no.nav.etterlatte.omregning.omregningData
import no.nav.etterlatte.rapidsandrivers.AAPNE_BEHANDLINGER_KEY
import no.nav.etterlatte.rapidsandrivers.DATO_KEY
import no.nav.etterlatte.rapidsandrivers.Kontekst
import no.nav.etterlatte.rapidsandrivers.ListenerMedLoggingOgFeilhaandtering
import no.nav.etterlatte.rapidsandrivers.ReguleringHendelseType
import no.nav.etterlatte.rapidsandrivers.TILBAKESTILTE_BEHANDLINGER_KEY
import no.nav.etterlatte.rapidsandrivers.aapneBehandlinger
import no.nav.etterlatte.rapidsandrivers.dato
import no.nav.etterlatte.rapidsandrivers.tilbakestilteBehandlinger
import no.nav.etterlatte.vedtaksvurdering.VedtakService
import org.slf4j.LoggerFactory

internal class LoependeYtelserforespoerselRiver(
    rapidsConnection: RapidsConnection,
    private val vedtak: VedtakService,
    private val beregningKlient: BeregningKlient,
) : ListenerMedLoggingOgFeilhaandtering() {
    private val logger = LoggerFactory.getLogger(this::class.java)

    init {
        initialiserRiver(rapidsConnection, ReguleringHendelseType.SAK_FUNNET) {
            validate { it.requireKey(OmregningDataPacket.KEY) }
            validate { it.requireKey(OmregningDataPacket.SAK_ID) }
            validate { it.requireKey(DATO_KEY) }
            validate { it.requireKey(TILBAKESTILTE_BEHANDLINGER_KEY) }
            validate { it.interestedIn(AAPNE_BEHANDLINGER_KEY) }
        }
    }

    override fun kontekst() = Kontekst.REGULERING

    override fun haandterPakke(
        packet: JsonMessage,
        context: MessageContext,
    ) {
        val omregningData = packet.omregningData

        val sakId = omregningData.sakId
        logger.info("Leser reguleringsfoerespoersel for sak $sakId")

        val reguleringsdato = packet.dato

        val tilbakestilteBehandlinger = packet.tilbakestilteBehandlinger
        tilbakestilteBehandlinger.forEach {
            try {
                vedtak.tilbakestillVedtak(it)
                logger.info("Tilbakestilt vedtak for behandling $it")
            } catch (e: Exception) {
                logger.error("Tilbakestilling av vedtak feilet for behandling $it", e)
            }
        }

        val respons = vedtak.harLoependeYtelserFra(sakId, reguleringsdato)
        if (respons.underSamordning) {
            throw SakErUnderSamordning()
        }

        omregningData.endreFraDato(respons.dato)
        packet.omregningData = omregningData
        if (respons.erLoepende && !respons.harAktivSanksjon) {
            sjekkAtAapenBehandlingIkkeHarOverstyrtBeregning(packet)
            packet.setEventNameForHendelseType(OmregningHendelseType.KLAR_FOR_OMREGNING)
            context.publish(packet.toJson())
            logger.info("Grunnbeløpsreguleringmelding ble sendt for sak $sakId. Dato=${respons.dato}")
        } else {
            packet.setEventNameForHendelseType(ReguleringHendelseType.YTELSE_IKKE_LOEPENDE)
            context.publish(packet.toJson())
            logger.info("Grunnbeløpsreguleringmelding ble ikke sendt for sak $sakId. Dato=${respons.dato}")
        }
    }

    private fun sjekkAtAapenBehandlingIkkeHarOverstyrtBeregning(packet: JsonMessage) {
        val aapenBehandling = packet.aapneBehandlinger.firstOrNull() ?: return
        if (beregningKlient.harOverstyrtBeregning(aapenBehandling)) {
            throw KanIkkeRegulereSakMedAapenBehandlingOverstyrtBeregning()
        }
    }
}

class SakErUnderSamordning : Exception("Sak er under samordning og kan ikke reguleres")

class KanIkkeRegulereSakMedAapenBehandlingOverstyrtBeregning :
    Exception("Kan ikke regulere sak med åpen behandling som er overstyrt beregning")
