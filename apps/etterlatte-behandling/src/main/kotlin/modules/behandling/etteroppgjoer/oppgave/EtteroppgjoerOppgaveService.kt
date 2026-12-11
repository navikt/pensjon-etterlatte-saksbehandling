package no.nav.etterlatte.modules.behandling.etteroppgjoer.oppgave

import no.nav.etterlatte.libs.common.feilhaandtering.IkkeTillattException
import no.nav.etterlatte.libs.common.feilhaandtering.InternfeilException
import no.nav.etterlatte.libs.common.feilhaandtering.UgyldigForespoerselException
import no.nav.etterlatte.libs.common.oppgave.OppgaveKilde
import no.nav.etterlatte.libs.common.oppgave.OppgaveType
import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.libs.ktor.token.BrukerTokenInfo
import no.nav.etterlatte.logger
import no.nav.etterlatte.modules.behandling.etteroppgjoer.forbehandling.EtteroppgjoerForbehandling
import no.nav.etterlatte.modules.oppgave.OppgaveService
import java.util.UUID

class EtteroppgjoerOppgaveService(
    private val oppgaveService: OppgaveService,
) {
    fun opprettOppgaveForOpprettForbehandling(
        sakId: SakId,
        merknad: String? = null,
        inntektsAar: Int,
        opprettetManuelt: Boolean? = false,
    ) {
        // Samme oppgave brukes for oppretting og behandling av forbehandling.
        // En tom referanse betyr at oppgaven gjelder oppretting.
        // Når forbehandling opprettes, settes referansen til forbehandlingId.
        val eksisterendeOppgaver =
            oppgaveService
                .hentOppgaverForSakAvType(sakId, listOf(OppgaveType.ETTEROPPGJOER))
                .filter { it.erIkkeAvsluttet() && it.referanse.isEmpty() }

        when {
            eksisterendeOppgaver.size > 2 -> {
                throw InternfeilException(
                    "For mange oppgaver for opprette forbehandling i sak=$sakId: " +
                        "fant ${eksisterendeOppgaver.size}, forventet maks 1. Må undersøke hvorfor vi fortsetter å opprette.",
                )
            }

            eksisterendeOppgaver.isNotEmpty() -> {
                if (opprettetManuelt == true) {
                    // Hvis oppgaven prøves å opprettes manuelt skal vi rapportere tilbake feil i saksbehandlingsløsningen
                    throw InternfeilException(
                        "Det eksisterer allerede en oppgave for opprette forbehandling i " +
                            "sak=$sakId, hopper over opprettelse",
                    )
                } else {
                    logger.info(
                        "Det eksisterer allerede en oppgave for opprette forbehandling i sak=$sakId, " +
                            "hopper over opprettelse",
                    )
                }
                return
            }

            else -> {
                val default = "Etteroppgjøret for $inntektsAar er klart til behandling"
                oppgaveService.opprettOppgave(
                    referanse = "",
                    sakId = sakId,
                    kilde = OppgaveKilde.HENDELSE,
                    type = OppgaveType.ETTEROPPGJOER,
                    merknad = merknad ?: default,
                    gjelderAar = inntektsAar,
                )
            }
        }
    }

    fun sjekkAtOppgavenErTildeltSaksbehandler(
        forbehandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
    ) {
        val oppgave =
            oppgaveService
                .hentOppgaverForReferanse(forbehandlingId.toString())
                .firstOrNull { it.erIkkeAvsluttet() }
                ?: throw InternfeilException("Fant ingen oppgaver under behandling for forbehandlingId=$forbehandlingId")

        if (oppgave.saksbehandler?.ident != brukerTokenInfo.ident()) {
            throw IkkeTillattException(
                "IKKE_TILGANG_TIL_BEHANDLING",
                "Saksbehandler ${brukerTokenInfo.ident()} er ikke tildelt oppgaveId=${oppgave.id}",
            )
        }

        if (oppgave.erAvsluttet()) {
            throw UgyldigForespoerselException(
                "OPPGAVE_AVSLUTTET",
                "Oppgaven tilknyttet forbehandlingId=$forbehandlingId er avsluttet og kan ikke behandles",
            )
        }
    }

    fun ferdigstillForbehandlingOppgave(
        forbehandling: EtteroppgjoerForbehandling,
        brukerTokenInfo: BrukerTokenInfo,
    ) {
        sjekkAtOppgavenErTildeltSaksbehandler(forbehandling.id, brukerTokenInfo)

        oppgaveService.ferdigstillOppgaveUnderBehandling(
            forbehandling.id.toString(),
            OppgaveType.ETTEROPPGJOER,
            brukerTokenInfo,
        )
    }

    fun opprettVurderKonsekvensOppgaveForFerdigstiltEtteroppgjoer(
        sakId: SakId,
        inntektsAar: Int,
    ) {
        oppgaveService.opprettOppgave(
            referanse = "",
            sakId = sakId,
            kilde = OppgaveKilde.HENDELSE,
            type = OppgaveType.ETTEROPPGJOER_OPPRETT_REVURDERING,
            merknad =
                "Nye inntektsopplysninger fra skatt på ferdigstilt etteroppgjør $inntektsAar - vurder " +
                    "om det har betydning for stønaden",
            gjelderAar = inntektsAar,
        )
    }
}
