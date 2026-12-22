package no.nav.etterlatte.modules.behandling.jobs.etteroppgjoer

import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.Context
import no.nav.etterlatte.Kontekst
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleService
import no.nav.etterlatte.inTransaction
import no.nav.etterlatte.libs.common.behandling.etteroppgjoer.EtteroppgjoerHendelser
import no.nav.etterlatte.libs.ktor.token.HardkodaSystembruker
import no.nav.etterlatte.modules.behandling.etteroppgjoer.Etteroppgjoer
import no.nav.etterlatte.modules.behandling.etteroppgjoer.EtteroppgjoerService
import no.nav.etterlatte.modules.behandling.etteroppgjoer.EtteroppgjoerStatus
import no.nav.etterlatte.modules.behandling.etteroppgjoer.EtteroppgjoerToggles
import no.nav.etterlatte.modules.behandling.etteroppgjoer.oppgave.EtteroppgjoerOppgaveService
import no.nav.etterlatte.modules.behandling.klienter.VedtakInternalService
import org.slf4j.LoggerFactory
import java.time.LocalDate
import java.time.Month

/**
 * Oppretter etteroppgjør når skatteoppgjør ikke har kommet inn via normal hendelsesflyt i [LesSkatteoppgjoerHendelserJobService].
 *
 * Alle skal ha mottatt skatteoppgjør innen 1. Desember. For de sakene som ikke har mottatt skatteoppgjør skal vi alikevell opprette
 * etteroppgjør og oppgave for opprettelse av forbehandling, slik at de kommer med i det ordinære etteroppgjørsarbeidet.
 *
 * TL;DR Jobbe skal kun kjøres etter 1. Desember for å fange opp manglende etteroppgjør
 */
class OppdaterSkatteoppgjoerIkkeMottattJobService(
    private val featureToggleService: FeatureToggleService,
    private val etteroppgjoerOppgaveService: EtteroppgjoerOppgaveService,
    private val etteroppgjoerService: EtteroppgjoerService,
    private val vedtakInternalService: VedtakInternalService,
) {
    private val logger = LoggerFactory.getLogger(this::class.java)

    fun startKjoering(jobContext: Context) {
        Kontekst.set(jobContext)

        if (LocalDate.now().month != Month.DECEMBER) {
            logger.info("Periodisk jobb for å oppdatere saker med skatteoppgjør ikke mottatt kan kun kjøres i desember")
            return
        }

        if (!featureToggleService.isEnabled(EtteroppgjoerToggles.OPPDATER_SKATTEOPPGJOER_IKKE_MOTTATT, false)) {
            logger.info("Periodisk jobb for å oppdatere saker med skatteoppgjør ikke mottatt er deaktivert")
            return
        }

        logger.info("Starter jobb for å oppdatere saker med skatteoppgjør ikke mottatt")
        runBlocking {
            finnOgOpprettManglendeEtteroppgjoer()
            oppdaterSkatteoppgjoerIkkeMottatt()
        }
    }

    private fun finnOgOpprettManglendeEtteroppgjoer() {
        val etteroppgjoersAar = LocalDate.now().year - 1
        val relevanteSaker =
            inTransaction {
                runBlocking {
                    vedtakInternalService.hentSakerMedUtbetalingForInntektsaar(
                        etteroppgjoersAar,
                        HardkodaSystembruker.etteroppgjoer,
                    )
                }
            }

        relevanteSaker.forEach { sakId ->
            val etteroppgjoer =
                runCatching {
                    inTransaction {
                        etteroppgjoerService.hentEtteroppgjoerForInntektsaar(sakId, etteroppgjoersAar)
                    }
                }.getOrNull()

            if (etteroppgjoer == null) {
                logger.info(
                    "Sak med id $sakId har utbetaling for inntektsår $etteroppgjoersAar men mangler etteroppgjør. Oppretter Etteroppgjoer for $etteroppgjoersAar.",
                )
                try {
                    inTransaction {
                        etteroppgjoerService.opprettNyttEtteroppgjoer(sakId, etteroppgjoersAar)
                    }
                } catch (e: Exception) {
                    logger.error("Kunne ikke opprette etteroppgjør for sak med id: $sakId for inntektsaar $etteroppgjoersAar", e)
                }
            }
        }
    }

    private fun oppdaterSkatteoppgjoerIkkeMottatt() {
        val relevanteEtteroppgjoer: List<Etteroppgjoer> =
            inTransaction {
                etteroppgjoerService.hentEtteroppgjoerSomVenterPaaSkatteoppgjoer(
                    antall = 200,
                )
            }

        relevanteEtteroppgjoer.map { etteroppgjoer ->
            try {
                inTransaction {
                    etteroppgjoerService.oppdaterEtteroppgjoerStatus(
                        etteroppgjoer.sakId,
                        etteroppgjoer.inntektsaar,
                        EtteroppgjoerStatus.MANGLER_SKATTEOPPGJOER,
                        EtteroppgjoerHendelser.MANGLER_SKATTEOPPGJOER,
                    )
                    etteroppgjoerOppgaveService.opprettOppgaveForOpprettForbehandling(
                        sakId = etteroppgjoer.sakId,
                        inntektsAar = etteroppgjoer.inntektsaar,
                    )
                }
            } catch (e: Error) {
                logger.error(
                    "Kunne ikke opprette etteroppgjør forbehandling for sak med id: ${etteroppgjoer.sakId} for inntektsaar ${etteroppgjoer.inntektsaar}",
                    e,
                )
            }
        }

        logger.info(
            "Opprettet ${relevanteEtteroppgjoer.size} oppgaver for opprettelse av forbehandling hvor vi ikke har mottatt skatteoppgjør",
        )
    }
}
