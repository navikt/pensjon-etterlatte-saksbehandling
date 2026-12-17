package no.nav.etterlatte.brukerdialog.soeknad

import com.github.navikt.tbd_libs.rapids_and_rivers.JsonMessage
import com.github.navikt.tbd_libs.rapids_and_rivers_api.MessageContext
import com.github.navikt.tbd_libs.rapids_and_rivers_api.RapidsConnection
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.ServerResponseException
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.brukerdialog.soeknad.client.BehandlingClient
import no.nav.etterlatte.brukerdialog.soeknad.journalfoering.JournalfoerSoeknadService
import no.nav.etterlatte.brukerdialog.soeknad.journalfoering.OpprettJournalpostResponse
import no.nav.etterlatte.libs.common.behandling.BehandlingStatus
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.event.FordelerFordelt
import no.nav.etterlatte.libs.common.event.GyldigSoeknadVurdert
import no.nav.etterlatte.libs.common.event.SoeknadInnsendt
import no.nav.etterlatte.libs.common.event.SoeknadInnsendtHendelseType
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.InnsendtSoeknad
import no.nav.etterlatte.libs.common.innsendtsoeknad.common.SoeknadType
import no.nav.etterlatte.libs.common.logging.getCorrelationId
import no.nav.etterlatte.libs.common.objectMapper
import no.nav.etterlatte.libs.common.oppgave.NyOppgaveDto
import no.nav.etterlatte.libs.common.oppgave.OppgaveKilde
import no.nav.etterlatte.libs.common.oppgave.OppgaveType
import no.nav.etterlatte.libs.common.person.Folkeregisteridentifikator
import no.nav.etterlatte.libs.common.rapidsandrivers.correlationId
import no.nav.etterlatte.libs.common.sak.Sak
import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.rapidsandrivers.ListenerMedLogging
import no.nav.etterlatte.rapidsandrivers.sikkerLogg
import org.slf4j.LoggerFactory
import tools.jackson.databind.DatabindException
import tools.jackson.module.kotlin.treeToValue

internal class NySoeknadRiver(
    rapidsConnection: RapidsConnection,
    private val behandlingKlient: BehandlingClient,
    private val journalfoerSoeknadService: JournalfoerSoeknadService,
) : ListenerMedLogging() {
    private val logger = LoggerFactory.getLogger(this::class.java)

    init {
        initialiserRiver(rapidsConnection, SoeknadInnsendtHendelseType.EVENT_NAME_INNSENDT) {
            precondition { it.forbid(SoeknadInnsendt.dokarkivReturKey) }
            precondition { it.forbid(GyldigSoeknadVurdert.sakIdKey) }
            precondition { it.forbid(FordelerFordelt.soeknadFordeltKey) }
            validate { it.requireKey(SoeknadInnsendt.skjemaInfoTypeKey) }
            validate { it.requireKey(SoeknadInnsendt.skjemaInfoKey) }
            validate { it.requireKey(SoeknadInnsendt.templateKey) }
            validate { it.requireKey(SoeknadInnsendt.lagretSoeknadIdKey) }
            validate { it.requireKey(SoeknadInnsendt.hendelseGyldigTilKey) }
            validate { it.requireKey(SoeknadInnsendt.fnrSoekerKey) }
        }
    }

    override fun haandterPakke(
        packet: JsonMessage,
        context: MessageContext,
    ) {
        val soeknadId = packet.soeknadId()

        try {
            logger.info("Ny søknad mottatt (id=$soeknadId)")

            val soeknad = packet.soeknad()
            val soekerFnr = packet[SoeknadInnsendt.fnrSoekerKey].textValue()

            val sakType =
                when (soeknad.type) {
                    SoeknadType.BARNEPENSJON -> SakType.BARNEPENSJON
                    SoeknadType.OMSTILLINGSSTOENAD, SoeknadType.FORLENGET_OMSTILLINGSSTOENAD -> SakType.OMSTILLINGSSTOENAD
                }

            if (!Folkeregisteridentifikator.isValid(soekerFnr)) {
                logger.info("Søkeren på søknad=$soeknadId har ugyldig fødselsnummer – sendes til manuell behandling")
                journalfoerSoeknadService.opprettJournalpostForUkjent(soeknadId, sakType, soeknad)?.also {
                    logger.info("Journalførte søknaden på ukjent bruker (journalpostId=${it.journalpostId})")
                    context.publish(packet.oppdaterMed(null, false, it).toJson())
                }
                return
            }

            val sak = finnEllerOpprettSak(soekerFnr, sakType)

            if (sak == null) {
                logger.warn("Kan ikke journalføre søknad (id=$soeknadId) uten sak. Retry kjøres automatisk...")
                return
            }

            val journalpostResponse = journalfoerSoeknadService.opprettJournalpost(soeknadId, sak, soeknad)
            if (journalpostResponse == null) {
                logger.warn("Kan ikke fortsette uten respons fra dokarkiv. Retry kjøres automatisk...")
                return // Avbryt behandling av søknad
            }

            if (soeknad.type == SoeknadType.FORLENGET_OMSTILLINGSSTOENAD) {
                // Behandlingsløpet for forlenget omstillingsstønad er ikke avklart ennå. Søknaden mangler bl.a. avdød,
                // så vi kan ikke opprette behandling fra den. Saksbehandler får en oppgave og håndterer den manuelt.
                opprettOppgave(
                    sakId = sak.id,
                    journalpostId = journalpostResponse.journalpostId,
                    merknad = "Søknad om forlengelse av omstillingsstønad mottatt. Søknaden må behandles manuelt.",
                    oppgaveType = OppgaveType.JOURNALFOERING,
                )
                context.publish(packet.oppdaterMed(sak.id, false, journalpostResponse).toJson())
                return
            }

            val harBehandlingUnderArbeid =
                behandlingKlient
                    .hentSakMedBehandlinger(sak.id)
                    .behandlinger
                    .any { it.status in BehandlingStatus.underBehandling() }

            if (harBehandlingUnderArbeid) {
                // Opprett oppgave for tilleggsinformasjon
                // Sett fordelt til false slik at det ikke opprettes ny behandling.
                opprettOppgave(
                    sakId = sak.id,
                    journalpostId = journalpostResponse.journalpostId,
                    merknad = "Ny søknad mottatt mens førstegangsbehandling pågår. Kontroller innholdet og vurder konsekvens.",
                    oppgaveType = OppgaveType.TILLEGGSINFORMASJON,
                )
                context.publish(packet.oppdaterMed(sak.id, false, journalpostResponse).toJson())
            } else {
                context.publish(packet.oppdaterMed(sak.id, true, journalpostResponse).toJson())
            }
        } catch (e: DatabindException) {
            sikkerLogg.error("Feil under deserialisering", e)
            logger.error("Feil under deserialisering av søknad (id=$soeknadId). Se sikkerlogg for detaljer.")
            throw e
        } catch (e: Exception) {
            logger.error("Uhåndtert feilsituasjon soeknadId: $soeknadId", e)
            throw e
        }
    }

    /**
     * Oppretter en oppgave i stedet for ny behandling. Brukes når det allerede finnes en pågående behandling,
     * slik at vi unngår duplikate behandlinger i tilfeller der sluttbruker bruker ny søknad for å sende
     * tilleggsinformasjon, og for søknadstyper som ikke skal gi automatisk behandling.
     **/
    private fun opprettOppgave(
        sakId: SakId,
        journalpostId: String,
        oppgaveType: OppgaveType,
        merknad: String,
    ) {
        val oppgaverForReferanse = behandlingKlient.finnOppgaverForReferanse(journalpostId)
        if (oppgaverForReferanse.isEmpty()) {
            val nyOppgaveDto =
                NyOppgaveDto(
                    oppgaveKilde = OppgaveKilde.BRUKERDIALOG,
                    oppgaveType = oppgaveType,
                    merknad = merknad,
                    referanse = journalpostId,
                )
            behandlingKlient
                .opprettOppgave(sakId, nyOppgaveDto)
                .also { logger.info("Opprettet ny oppgave $oppgaveType for sak=$sakId") }
        } else {
            logger.info(
                "Oppretter ikke tilleggsinformasjon for åpen behandling i sakid=$sakId for journalpost=$journalpostId da den har en behandling under behandling",
            )
        }
    }

    private fun finnEllerOpprettSak(
        fnr: String,
        sakType: SakType,
    ): Sak? =
        try {
            logger.info("Henter/oppretter sak ($sakType) i Gjenny")

            runBlocking {
                behandlingKlient.finnEllerOpprettSak(fnr, sakType)
            }
        } catch (e: ResponseException) {
            logger.error("Avbrutt fordeling - kunne ikke hente eller opprette sak: ${e.message}")

            // Svelg slik at Innsendt søknad vil retrye
            null
        } catch (e: ServerResponseException) {
            logger.error("Avbrutt fordeling - kunne ikke hente eller opprette sak: ${e.message}")

            // Svelg slik at Innsendt søknad vil retrye
            null
        }

    private fun JsonMessage.oppdaterMed(
        sakId: SakId?,
        soeknadFordelt: Boolean,
        journalpostResponse: OpprettJournalpostResponse,
    ): JsonMessage =
        this.apply {
            correlationId = getCorrelationId()

            if (sakId != null) {
                this[GyldigSoeknadVurdert.sakIdKey] = sakId
            }

            this[FordelerFordelt.soeknadFordeltKey] = soeknadFordelt
            this[GyldigSoeknadVurdert.dokarkivReturKey] = journalpostResponse
        }

    private fun JsonMessage.soeknad() = objectMapper.treeToValue<InnsendtSoeknad>(this[SoeknadInnsendt.skjemaInfoKey])

    private fun JsonMessage.soeknadId(): Long {
        val node = get(SoeknadInnsendt.lagretSoeknadIdKey)
        return if (node.isNumber) {
            node.longValue()
        } else {
            System.currentTimeMillis() // Slik at det gjøres en ny fordeling for testdata-søknader
        }
    }
}
