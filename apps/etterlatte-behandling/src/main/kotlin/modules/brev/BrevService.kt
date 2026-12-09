package no.nav.etterlatte.modules.brev

import io.ktor.client.call.body
import io.ktor.client.plugins.ResponseException
import no.nav.etterlatte.brev.BrevPayload
import no.nav.etterlatte.brev.Brevtype
import no.nav.etterlatte.brev.model.Brev
import no.nav.etterlatte.brev.model.BrevID
import no.nav.etterlatte.brev.model.Pdf
import no.nav.etterlatte.funksjonsbrytere.FeatureToggle
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleService
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.feilhaandtering.ExceptionResponse
import no.nav.etterlatte.libs.common.feilhaandtering.ForespoerselException
import no.nav.etterlatte.libs.common.feilhaandtering.InternfeilException
import no.nav.etterlatte.libs.common.feilhaandtering.UgyldigForespoerselException
import no.nav.etterlatte.libs.common.feilhaandtering.krevIkkeNull
import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.libs.common.vedtak.VedtakStatus
import no.nav.etterlatte.libs.common.vedtak.VedtakType
import no.nav.etterlatte.libs.ktor.token.BrukerTokenInfo
import no.nav.etterlatte.libs.ktor.token.HardkodaSystembruker
import no.nav.etterlatte.libs.ktor.token.Saksbehandler
import no.nav.etterlatte.modules.behandling.BehandlingService
import no.nav.etterlatte.modules.behandling.VedtaksbrevService
import no.nav.etterlatte.modules.behandling.etteroppgjoer.brev.EtteroppgjoerForbehandlingBrevService
import no.nav.etterlatte.modules.behandling.etteroppgjoer.brev.EtteroppgjoerRevurderingBrevService
import no.nav.etterlatte.modules.behandling.klienter.BrevApiKlient
import no.nav.etterlatte.modules.behandling.klienter.VedtakInternalService
import no.nav.etterlatte.modules.behandling.revurdering.ForlengetOmsUnderUtvikling
import no.nav.etterlatte.modules.behandling.vedtaksbehandling.BehandlingMedBrevService
import no.nav.etterlatte.modules.behandling.vedtaksbehandling.BehandlingMedBrevType
import org.slf4j.LoggerFactory
import java.util.UUID

class BrevService(
    private val behandlingMedBrevService: BehandlingMedBrevService,
    private val behandlingService: BehandlingService,
    private val brevApiKlient: BrevApiKlient, // Gammel løsning (brev-api bygger brevdata)
    private val vedtakInternalService: VedtakInternalService,
    private val tilbakekrevingBrevService: TilbakekrevingBrevService,
    private val klageAvvistBrevService: KlageAvvistBrevService,
    private val etteroppgjoerForbehandlingBrevService: EtteroppgjoerForbehandlingBrevService,
    private val etteroppgjoerRevurderingBrevService: EtteroppgjoerRevurderingBrevService,
    private val vedtaksbrevService: VedtaksbrevService,
    private val featureToggleService: FeatureToggleService,
) {
    private val logger = LoggerFactory.getLogger(this::class.java)

    suspend fun opprettStrukturertBrev(
        behandlingId: UUID,
        sakId: SakId,
        bruker: BrukerTokenInfo,
    ): Brev {
        if (bruker is Saksbehandler) {
            val kanRedigeres = behandlingMedBrevService.erBehandlingRedigerbar(behandlingId)
            if (!kanRedigeres) {
                throw KanIkkeOppretteVedtaksbrev(behandlingId)
            }
        }

        val behandlingMedBrevType = behandlingMedBrevService.hentBehandlingMedBrev(behandlingId).type
        return when (behandlingMedBrevType) {
            BehandlingMedBrevType.TILBAKEKREVING -> {
                tilbakekrevingBrevService.opprettVedtaksbrev(behandlingId, sakId, bruker)
            }

            BehandlingMedBrevType.KLAGE -> {
                if (klageNyBrevflytErAktivert()) {
                    klageAvvistBrevService.opprettVedtaksbrev(behandlingId, sakId, bruker)
                } else {
                    videresendInterneFeil {
                        brevApiKlient.opprettVedtaksbrev(behandlingId, sakId, bruker)
                    }
                }
            }

            BehandlingMedBrevType.ETTEROPPGJOER -> {
                etteroppgjoerForbehandlingBrevService.opprettVarselBrev(behandlingId, bruker)
            }

            BehandlingMedBrevType.BEHANDLING -> {
                if (isRevurderingEtteroppgjoerVedtak(behandlingId)) {
                    etteroppgjoerRevurderingBrevService.opprettVedtaksbrev(behandlingId, sakId, bruker)
                } else if (erVedtaksbrevPaaNyBrevflyt(behandlingId, bruker)) {
                    vedtaksbrevService.opprettVedtaksbrev(behandlingId, bruker)
                } else {
                    videresendInterneFeil {
                        brevApiKlient.opprettVedtaksbrev(behandlingId, sakId, bruker)
                    }
                }
            }

            else -> {
                videresendInterneFeil {
                    logger.info("Har ikke håndtering for $behandlingMedBrevType i sak $sakId, sender videre til brev for gammel brevflyt.")
                    brevApiKlient.opprettVedtaksbrev(behandlingId, sakId, bruker)
                }
            }
        }
    }

    private suspend fun erVedtaksbrevPaaNyBrevflyt(
        behandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
    ): Boolean {
        val behandling = behandlingService.hentBehandling(behandlingId)
        if (behandling?.revurderingsaarsak() == Revurderingaarsak.FORLENGET_OMS) {
            throw ForlengetOmsUnderUtvikling()
        }
        val vedtak = vedtakInternalService.hentVedtak(behandlingId, brukerTokenInfo)
        if (behandling?.sak?.sakType != SakType.OMSTILLINGSSTOENAD) {
            return false
        }

        return when (behandling?.type) {
            BehandlingType.FØRSTEGANGSBEHANDLING -> {
                vedtak?.type == VedtakType.INNVILGELSE
            }

            else -> {
                // revurdering
                (behandling.revurderingsaarsak() == Revurderingaarsak.NY_SOEKNAD && vedtak?.type != VedtakType.AVSLAG) ||
                    (
                        omsRevurderingNyBrevflytErAktivert() &&
                            vedtak?.type in listOf(VedtakType.ENDRING, VedtakType.OPPHOER)
                    )
            }
        }
    }

    private fun isRevurderingEtteroppgjoerVedtak(behandlingId: UUID): Boolean {
        val behandling = behandlingService.hentBehandling(behandlingId)
        return behandling?.revurderingsaarsak() == Revurderingaarsak.ETTEROPPGJOER
    }

    suspend fun genererPdf(
        brevID: BrevID,
        behandlingId: UUID,
        sakId: SakId,
        bruker: BrukerTokenInfo,
        harSkrivetilgang: Boolean,
    ): Pdf {
        val brev = brevApiKlient.hentBrev(sakId, brevID, bruker)
        if (!brev.kanEndres()) {
            return videresendInterneFeil {
                brevApiKlient.hentPdf(sakId, brevID, bruker)
                    ?: throw InternfeilException("Kunne ikke lese ut lagret PDF, brevId=$brevID, sakId=$sakId")
            }
        }

        val behandlingMedBrevType = behandlingMedBrevService.hentBehandlingMedBrev(behandlingId).type

        val skalLagrePdf =
            if (!harSkrivetilgang) {
                logger.info(
                    "Bruker har ikke skrivetilgang. Genererer PDF for visning uten å lagre (behandlingId=$behandlingId)",
                )
                false
            } else if (behandlingMedBrevType.harVedtaksbrev) {
                val vedtak =
                    vedtakInternalService.hentVedtak(behandlingId, bruker)
                        ?: throw InternfeilException("Mangler vedtak for behandling (id=$behandlingId)")
                val saksbehandlerident: String = vedtak.vedtakFattet?.ansvarligSaksbehandler ?: bruker.ident()

                if (vedtak.status != VedtakStatus.FATTET_VEDTAK) {
                    logger.info("Vedtak status er ${vedtak.status}. Avventer ferdigstilling av brev (behandlingId=$behandlingId)")
                    false
                } else if (bruker.erSammePerson(saksbehandlerident)) {
                    logger.warn(
                        "Kan ikke ferdigstille/låse brev når saksbehandler ($saksbehandlerident)" +
                            " og attestant (${bruker.ident()}) er samme person.",
                    )
                    false
                } else {
                    true
                }
            } else {
                // TODO: se på statusen for behandlingstypen EO (og andre) her
                false
            }

        return when (behandlingMedBrevType) {
            BehandlingMedBrevType.TILBAKEKREVING -> {
                tilbakekrevingBrevService.genererPdf(brevID, behandlingId, sakId, bruker, skalLagrePdf)
            }

            BehandlingMedBrevType.KLAGE -> {
                if (klageNyBrevflytErAktivert()) {
                    klageAvvistBrevService.genererPdf(brevID, behandlingId, sakId, bruker, skalLagrePdf)
                } else {
                    videresendInterneFeil {
                        brevApiKlient.genererPdf(brevID, behandlingId, bruker)
                    }
                }
            }

            BehandlingMedBrevType.ETTEROPPGJOER -> {
                etteroppgjoerForbehandlingBrevService.genererPdf(brevID, behandlingId, bruker)
            }

            BehandlingMedBrevType.BEHANDLING -> {
                if (isRevurderingEtteroppgjoerVedtak(behandlingId)) {
                    etteroppgjoerRevurderingBrevService.genererPdf(brevID, behandlingId, sakId, bruker, skalLagrePdf)
                } else if (erVedtaksbrevPaaNyBrevflyt(behandlingId, bruker)) {
                    vedtaksbrevService.genererPdf(brevID, behandlingId, bruker, skalLagrePdf)
                } else {
                    videresendInterneFeil {
                        brevApiKlient.genererPdf(brevID, behandlingId, bruker)
                    }
                }
            }

            else -> {
                videresendInterneFeil {
                    brevApiKlient.genererPdf(brevID, behandlingId, bruker)
                }
            }
        }
    }

    suspend fun ferdigstillStrukturertBrev(
        behandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
    ) {
        val behandlingMedBrevType = behandlingMedBrevService.hentBehandlingMedBrev(behandlingId).type
        if (behandlingMedBrevType.harVedtaksbrev) {
            val vedtakDto =
                krevIkkeNull(vedtakInternalService.hentVedtak(behandlingId, brukerTokenInfo)) {
                    "Fant ikke vedtak for behandling (id=$behandlingId)"
                }
            val saksbehandlerIdent = vedtakDto.vedtakFattet?.ansvarligSaksbehandler ?: brukerTokenInfo.ident()

            if (vedtakDto.status != VedtakStatus.FATTET_VEDTAK) {
                throw IllegalStateException(
                    "Vedtak status er ${vedtakDto.status}. Avventer ferdigstilling av brev (behandlingId=$behandlingId)",
                )
            }
            if (brukerTokenInfo.erSammePerson(saksbehandlerIdent)) {
                throw SaksbehandlerOgAttestantSammePerson(saksbehandlerIdent, brukerTokenInfo.ident())
            }
        }

        when (behandlingMedBrevType) {
            BehandlingMedBrevType.TILBAKEKREVING -> {
                videresendInterneFeil {
                    tilbakekrevingBrevService.ferdigstillVedtaksbrev(behandlingId, brukerTokenInfo)
                }
            }

            BehandlingMedBrevType.KLAGE -> {
                videresendInterneFeil {
                    if (klageNyBrevflytErAktivert()) {
                        klageAvvistBrevService.ferdigstillVedtaksbrev(behandlingId, brukerTokenInfo)
                    } else {
                        brevApiKlient.ferdigstillVedtaksbrev(behandlingId, brukerTokenInfo)
                    }
                }
            }

            BehandlingMedBrevType.ETTEROPPGJOER -> {
                etteroppgjoerForbehandlingBrevService.ferdigstillForbehandlingMedBrev(
                    behandlingId,
                    brukerTokenInfo,
                )
            }

            BehandlingMedBrevType.BEHANDLING -> {
                if (isRevurderingEtteroppgjoerVedtak(behandlingId)) {
                    etteroppgjoerRevurderingBrevService.ferdigstillVedtaksbrev(behandlingId, brukerTokenInfo)
                } else if (erVedtaksbrevPaaNyBrevflyt(behandlingId, brukerTokenInfo)) {
                    vedtaksbrevService.ferdigstillVedtaksbrev(behandlingId, brukerTokenInfo)
                } else {
                    videresendInterneFeil {
                        brevApiKlient.ferdigstillVedtaksbrev(behandlingId, brukerTokenInfo)
                    }
                }
            }

            else -> {
                videresendInterneFeil {
                    brevApiKlient.ferdigstillVedtaksbrev(behandlingId, brukerTokenInfo)
                }
            }
        }
    }

    suspend fun tilbakestillStrukturertBrev(
        brevID: BrevID,
        behandlingId: UUID,
        sakId: SakId,
        brevType: Brevtype,
        bruker: BrukerTokenInfo,
    ): BrevPayload {
        if (bruker is Saksbehandler) {
            val kanRedigeres = behandlingMedBrevService.erBehandlingRedigerbar(behandlingId)
            if (!kanRedigeres) {
                throw KanIkkeOppretteVedtaksbrev(behandlingId)
            }
        }
        val behandlingMedBrevType = behandlingMedBrevService.hentBehandlingMedBrev(behandlingId).type
        return when (behandlingMedBrevType) {
            BehandlingMedBrevType.TILBAKEKREVING -> {
                tilbakekrevingBrevService.tilbakestillVedtaksbrev(brevID, behandlingId, sakId, bruker)
            }

            BehandlingMedBrevType.KLAGE -> {
                if (klageNyBrevflytErAktivert()) {
                    klageAvvistBrevService.tilbakestillVedtaksbrev(brevID, behandlingId, sakId, bruker)
                } else {
                    videresendInterneFeil {
                        brevApiKlient.tilbakestillVedtaksbrev(brevID, behandlingId, sakId, brevType, bruker)
                    }
                }
            }

            BehandlingMedBrevType.ETTEROPPGJOER -> {
                etteroppgjoerForbehandlingBrevService.tilbakestillVarselBrev(
                    brevId = brevID,
                    forbehandlingId = behandlingId,
                    brukerTokenInfo = bruker,
                )
            }

            BehandlingMedBrevType.BEHANDLING -> {
                if (isRevurderingEtteroppgjoerVedtak(behandlingId)) {
                    etteroppgjoerRevurderingBrevService.tilbakestillVedtaksbrev(brevID, behandlingId, sakId, bruker)
                } else if (brevType == Brevtype.VEDTAK && erVedtaksbrevPaaNyBrevflyt(behandlingId, bruker)) {
                    vedtaksbrevService.tilbakestillVedtaksbrev(brevID, behandlingId, bruker)
                } else {
                    videresendInterneFeil {
                        brevApiKlient.tilbakestillVedtaksbrev(brevID, behandlingId, sakId, brevType, bruker)
                    }
                }
            }

            else -> {
                videresendInterneFeil {
                    brevApiKlient.tilbakestillVedtaksbrev(brevID, behandlingId, sakId, brevType, bruker)
                }
            }
        }
    }

    suspend fun fjernFerdigstillingVedtaksbrevVedAttesteringsfeil(
        behandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
    ) {
        val vedtak =
            vedtakInternalService.hentVedtak(behandlingId, brukerTokenInfo)
                ?: throw InternfeilException("Fant ikke vedtak for behandling (id=$behandlingId)")

        if (vedtak.status != VedtakStatus.FATTET_VEDTAK) {
            logger.info(
                "Fjerner ikke ferdigstilling av vedtaksbrev for behandling=$behandlingId " +
                    "fordi vedtakstatus er ${vedtak.status}",
            )
            return
        }

        videresendInterneFeil {
            brevApiKlient.fjernFerdigstillingVedtaksbrev(
                behandlingId = behandlingId,
                bruker = brukerTokenInfo,
            )
        }
    }

    /**
     * Videresender interne feil fra endepunkt som kalles -- hvis vi ser at feilen kan leses som en exceptionResponse.
     * Burde brukes med omhu, siden det at en app responderer med 404 f.eks. på at noe ikke fins kan fremdeles
     * være en internfeil i appen som kaller det.
     *
     * Men for de kallene som blir "proxyet" rett til brev-api er det bedre å få med riktig feilmelding ut til
     * saksbehandler, siden logikken og feilmeldingene kommer fra brev-api.
     */
    private suspend fun <T> videresendInterneFeil(eksterntKall: suspend () -> T): T {
        try {
            return eksterntKall()
        } catch (responseException: ResponseException) {
            val exceptionResponse =
                try {
                    responseException.response.body<ExceptionResponse>()
                } catch (internException: Exception) {
                    logger.info(
                        "Kunne ikke parse ut feil som en ExceptionResponse, så vi fikk ikke feilmelding i body. " +
                            "Kaster opprinnelig exception videre",
                        internException,
                    )
                    throw responseException
                }
            when (exceptionResponse.status) {
                // ForespoerselException
                in 400..499 -> {
                    val videresendtForespoerselException =
                        ForespoerselException(
                            status = exceptionResponse.status,
                            code = exceptionResponse.code ?: "UKJENT_FEIL",
                            detail = exceptionResponse.detail,
                            cause = responseException,
                        )
                    logger.warn(
                        "Mottok forespørselexception, som propageres videre",
                        videresendtForespoerselException,
                    )
                    throw videresendtForespoerselException
                }

                // InternfeilException
                in 500..599 -> {
                    val videresendtInternfeilException =
                        InternfeilException(
                            detail = exceptionResponse.detail,
                            cause = responseException,
                        )
                    logger.warn("Mottok internfeil, som propageres videre", videresendtInternfeilException)
                    throw videresendtInternfeilException
                }

                // Ukjent feilmelding, bare kast original feilmelding videre
                else -> {
                    throw responseException
                }
            }
        }
    }

    suspend fun hentStrukturertBrev(
        behandlingId: UUID,
        bruker: BrukerTokenInfo,
    ): Brev? {
        val vedtaksbehandlingType = behandlingMedBrevService.hentBehandlingMedBrev(behandlingId).type
        return when (vedtaksbehandlingType) {
            BehandlingMedBrevType.TILBAKEKREVING -> {
                tilbakekrevingBrevService.hentVedtaksbrev(behandlingId, bruker)
            }

            BehandlingMedBrevType.KLAGE -> {
                klageAvvistBrevService.hentVedtaksbrev(behandlingId, bruker)
            }

            BehandlingMedBrevType.ETTEROPPGJOER -> {
                etteroppgjoerForbehandlingBrevService.hentVarselBrev(behandlingId, bruker)
            }

            BehandlingMedBrevType.BEHANDLING -> {
                if (isRevurderingEtteroppgjoerVedtak(behandlingId)) {
                    etteroppgjoerRevurderingBrevService.hentVedtaksbrev(behandlingId, bruker)
                } else if (erVedtaksbrevPaaNyBrevflyt(behandlingId, bruker)) {
                    vedtaksbrevService.hentVedtaksbrev(behandlingId, bruker)
                } else {
                    videresendInterneFeil {
                        brevApiKlient.hentVedtaksbrev(behandlingId, bruker)
                    }
                }
            }

            else -> {
                videresendInterneFeil {
                    brevApiKlient.hentVedtaksbrev(behandlingId, bruker)
                }
            }
        }
    }

    private fun klageNyBrevflytErAktivert(): Boolean = featureToggleService.isEnabled(NyBrevflytToggles.KLAGE, false)

    private fun omsRevurderingNyBrevflytErAktivert(): Boolean = featureToggleService.isEnabled(NyBrevflytToggles.OMS_REVURDERING, false)
}

enum class NyBrevflytToggles(
    private val unleashId: String,
) : FeatureToggle {
    KLAGE("avvist-klage-ny-brevflyt"),
    OMS_REVURDERING("oms-revurdering-ny-brevflyt"),
    ;

    override fun key(): String = unleashId
}

class KanIkkeOppretteVedtaksbrev(
    behandlingId: UUID,
) : UgyldigForespoerselException(
        code = "KAN_IKKE_ENDRE_VEDTAKSBREV",
        detail = "Statusen til behandlingen tillater ikke at det opprettes vedtaksbrev",
        meta = mapOf("behandlingId" to behandlingId),
    )

class SaksbehandlerOgAttestantSammePerson(
    saksbehandler: String,
    attestant: String,
) : UgyldigForespoerselException(
        code = "SAKSBEHANDLER_OG_ATTESTANT_SAMME_PERSON",
        detail = "Kan ikke ferdigstille vedtaksbrevet når saksbehandler ($saksbehandler) og attestant ($attestant) er samme person.",
        meta = mapOf("saksbehandler" to saksbehandler, "attestant" to attestant),
    )
