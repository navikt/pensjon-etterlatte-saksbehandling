package no.nav.etterlatte.beregningkafka

import com.github.navikt.tbd_libs.rapids_and_rivers.JsonMessage
import com.github.navikt.tbd_libs.rapids_and_rivers_api.MessageContext
import com.github.navikt.tbd_libs.rapids_and_rivers_api.RapidsConnection
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.rapidsandrivers.setEventNameForHendelseType
import no.nav.etterlatte.omregning.OmregningBeregningRequest
import no.nav.etterlatte.omregning.OmregningDataPacket
import no.nav.etterlatte.omregning.OmregningHendelseType
import no.nav.etterlatte.omregning.OmregningKontrolltall
import no.nav.etterlatte.omregning.omregningData
import no.nav.etterlatte.rapidsandrivers.BEREGNING_KEY
import no.nav.etterlatte.rapidsandrivers.HENDELSE_DATA_KEY
import no.nav.etterlatte.rapidsandrivers.Kontekst
import no.nav.etterlatte.rapidsandrivers.ListenerMedLoggingOgFeilhaandtering
import no.nav.etterlatte.rapidsandrivers.ReguleringEvents
import org.slf4j.LoggerFactory

internal class OmregningHendelserBeregningRiver(
    rapidsConnection: RapidsConnection,
    private val beregningService: BeregningService,
) : ListenerMedLoggingOgFeilhaandtering() {
    private val logger = LoggerFactory.getLogger(this::class.java)

    init {
        initialiserRiver(rapidsConnection, OmregningHendelseType.TRYGDETID_KOPIERT) {
            precondition { it.forbid(BEREGNING_KEY) }
            validate { it.requireKey(HENDELSE_DATA_KEY) }
            validate { it.requireKey(OmregningDataPacket.BEHANDLING_ID) }
            validate { it.requireKey(OmregningDataPacket.FORRIGE_BEHANDLING_ID) }
            validate { it.requireKey(OmregningDataPacket.SAK_TYPE) }
            validate { it.requireKey(OmregningDataPacket.FRA_DATO) }
            validate { it.interestedIn(OmregningDataPacket.INNTEKTSJUSTERING) }
        }
    }

    override fun kontekst() = Kontekst.OMREGNING

    override fun haandterPakke(
        packet: JsonMessage,
        context: MessageContext,
    ) {
        logger.info("Mottatt omregninghendelse")
        val omregningData = packet.omregningData
        val request =
            OmregningBeregningRequest(
                forrigeBehandlingId = omregningData.hentForrigeBehandlingid(),
                sakType = omregningData.hentSakType(),
                fraDato = omregningData.hentFraDato(),
                revurderingaarsak = omregningData.revurderingaarsak,
                inntektsjustering =
                    if (omregningData.revurderingaarsak == Revurderingaarsak.INNTEKTSENDRING) {
                        omregningData.hentInntektsjustering()
                    } else {
                        null
                    },
            )
        val resultat = runBlocking { beregningService.beregnOmregning(omregningData.hentBehandlingId(), request) }
        resultat.kontrolltall?.let { leggPaaKontrolltall(it, packet) }

        packet.setEventNameForHendelseType(OmregningHendelseType.BEREGNA)
        context.publish(packet.toJson())
        logger.info("Publiserte oppdatert omregningshendelse")
    }

    private fun leggPaaKontrolltall(
        kontrolltall: OmregningKontrolltall,
        packet: JsonMessage,
    ) {
        packet[ReguleringEvents.BEREGNING_BELOEP_FOER] = kontrolltall.beloepFoer
        packet[ReguleringEvents.BEREGNING_G_FOER] = kontrolltall.grunnbeloepFoer
        packet[ReguleringEvents.BEREGNING_BELOEP_ETTER] = kontrolltall.beloepEtter
        packet[ReguleringEvents.BEREGNING_G_ETTER] = kontrolltall.grunnbeloepEtter
        packet[ReguleringEvents.BEREGNING_BRUKT_OMREGNINGSFAKTOR] = kontrolltall.omregningsfaktor
        kontrolltall.avkortingFoer?.let { packet[ReguleringEvents.AVKORTING_FOER] = it }
        kontrolltall.avkortingEtter?.let { packet[ReguleringEvents.AVKORTING_ETTER] = it }
    }
}
