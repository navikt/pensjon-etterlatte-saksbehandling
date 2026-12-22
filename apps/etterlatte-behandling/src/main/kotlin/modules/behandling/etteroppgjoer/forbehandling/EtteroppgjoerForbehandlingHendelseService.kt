package no.nav.etterlatte.modules.behandling.etteroppgjoer.forbehandling

import no.nav.etterlatte.kafka.JsonMessage
import no.nav.etterlatte.kafka.KafkaProdusent
import no.nav.etterlatte.libs.common.behandling.Utlandstilknytning
import no.nav.etterlatte.libs.common.behandling.UtlandstilknytningType
import no.nav.etterlatte.libs.common.behandling.etteroppgjoer.ETTEROPPGJOER_RESULTAT_RIVER_KEY
import no.nav.etterlatte.libs.common.behandling.etteroppgjoer.ETTEROPPGJOER_STATISTIKK_RIVER_KEY
import no.nav.etterlatte.libs.common.behandling.etteroppgjoer.EtteroppgjoerForbehandlingHendelser
import no.nav.etterlatte.libs.common.behandling.etteroppgjoer.EtteroppgjoerForbehandlingStatistikkDto
import no.nav.etterlatte.libs.common.behandling.etteroppgjoer.SummerteInntekterAOrdningenStatistikkDto
import no.nav.etterlatte.libs.common.behandling.etteroppgjoer.SummertePensjonsgivendeInntekterStatistikkDto
import no.nav.etterlatte.libs.common.beregning.BeregnetEtteroppgjoerResultatDto
import no.nav.etterlatte.libs.common.logging.getCorrelationId
import no.nav.etterlatte.libs.common.rapidsandrivers.CORRELATION_ID_KEY
import no.nav.etterlatte.libs.common.rapidsandrivers.TEKNISK_TID_KEY
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.modules.behandling.etteroppgjoer.inntektskomponent.SummerteInntekterAOrdningen
import no.nav.etterlatte.modules.behandling.etteroppgjoer.pensjonsgivendeinntekt.SummertePensjonsgivendeInntekter
import no.nav.etterlatte.modules.behandling.hendelse.HendelseDao
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.time.LocalDateTime

class EtteroppgjoerForbehandlingHendelseService(
    private val rapidPubliserer: KafkaProdusent<String, String>,
    private val hendelseDao: HendelseDao,
    private val etteroppgjoerForbehandlingDao: EtteroppgjoerForbehandlingDao,
) {
    private val logger: Logger = LoggerFactory.getLogger(EtteroppgjoerForbehandlingHendelseService::class.java)

    fun registrerOgSendHendelse(
        etteroppgjoerForbehandling: EtteroppgjoerForbehandling,
        etteroppgjoerResultat: BeregnetEtteroppgjoerResultatDto? = null,
        hendelseType: EtteroppgjoerForbehandlingHendelser,
        saksbehandler: String? = null,
        utlandstilknytning: Utlandstilknytning? = null,
    ) {
        hendelseDao.etteroppgjoerForbehandlingHendelse(
            forbehandlingId = etteroppgjoerForbehandling.id,
            sakId = etteroppgjoerForbehandling.sak.id,
            hendelseType = hendelseType,
            inntruffet = Tidspunkt.now(),
            saksbehandler = saksbehandler,
            kommentar = null,
            begrunnelse = null,
        )

        sendKafkaMelding(
            etteroppgjoerForbehandling = etteroppgjoerForbehandling,
            hendelseType = hendelseType,
            etteroppgjoerResultat = etteroppgjoerResultat,
            summerteInntekter =
                etteroppgjoerForbehandlingDao
                    .hentSummertAInntekt(etteroppgjoerForbehandling.id),
            pensjonsgivendeInntekt =
                etteroppgjoerForbehandlingDao
                    .hentPensjonsgivendeInntekt(etteroppgjoerForbehandling.id),
            utlandstilknytningType = utlandstilknytning?.type,
            saksbehandler = saksbehandler,
        )
    }

    private fun sendKafkaMelding(
        etteroppgjoerForbehandling: EtteroppgjoerForbehandling,
        hendelseType: EtteroppgjoerForbehandlingHendelser,
        etteroppgjoerResultat: BeregnetEtteroppgjoerResultatDto?,
        summerteInntekter: SummerteInntekterAOrdningen?,
        pensjonsgivendeInntekt: SummertePensjonsgivendeInntekter?,
        utlandstilknytningType: UtlandstilknytningType?,
        saksbehandler: String?,
    ) {
        val correlationId = getCorrelationId()
        val standardfelter =
            mapOf(
                CORRELATION_ID_KEY to correlationId,
                TEKNISK_TID_KEY to LocalDateTime.now(),
                ETTEROPPGJOER_STATISTIKK_RIVER_KEY to
                    EtteroppgjoerForbehandlingStatistikkDto(
                        forbehandling = etteroppgjoerForbehandling.tilDto(),
                        utlandstilknytningType = utlandstilknytningType,
                        saksbehandler = saksbehandler,
                        summerteInntekter =
                            summerteInntekter?.let {
                                SummerteInntekterAOrdningenStatistikkDto(
                                    afp = summerteInntekter.afp,
                                    loenn = summerteInntekter.loenn,
                                    oms = summerteInntekter.oms,
                                    tidspunktBeregnet = summerteInntekter.tidspunktBeregnet,
                                )
                            },
                        pensjonsgivendeInntekt =
                            pensjonsgivendeInntekt?.let {
                                SummertePensjonsgivendeInntekterStatistikkDto(
                                    loensinntekt = it.loensinntekt,
                                    naeringsinntekt = it.naeringsinntekt,
                                )
                            },
                        tilknyttetRevurdering = etteroppgjoerForbehandling.erRevurdering(),
                        opphoerSkyldesDoedsfallIEtteroppgjoersaar =
                            etteroppgjoerForbehandling.opphoerSkyldesDoedsfallIEtteroppgjoersaar,
                    ),
            )
        val meldingMap =
            when (etteroppgjoerResultat) {
                null -> {
                    standardfelter
                }

                else -> {
                    standardfelter +
                        mapOf(
                            ETTEROPPGJOER_RESULTAT_RIVER_KEY to etteroppgjoerResultat,
                        )
                }
            }

        rapidPubliserer
            .publiser(
                noekkel = etteroppgjoerForbehandling.id.toString(),
                verdi =
                    JsonMessage
                        .newMessage(
                            eventName = hendelseType.lagEventnameForType(),
                            map = meldingMap,
                        ).toJson(),
            ).also { (partition, offset) ->
                logger.info(
                    "Sendte ${hendelseType.lagEventnameForType()}-melding for forbehandling med id=" +
                        "${etteroppgjoerForbehandling.id}, partition: $partition, offset: $offset, " +
                        "correlationId: $correlationId.",
                )
            }
    }
}
