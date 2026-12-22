package no.nav.etterlatte.modules.beregning

import no.nav.etterlatte.inTransactionIfNeeded
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.DetaljertBehandling
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.beregning.OverstyrBeregningDTO
import no.nav.etterlatte.libs.common.feilhaandtering.InternfeilException
import no.nav.etterlatte.libs.common.feilhaandtering.UgyldigForespoerselException
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.libs.ktor.token.BrukerTokenInfo
import no.nav.etterlatte.modules.behandling.BehandlingService
import no.nav.etterlatte.modules.behandling.BehandlingStatusService
import no.nav.etterlatte.modules.behandling.domain.Behandling.BehandlingStoetterIkkeStatusEndringException
import no.nav.etterlatte.modules.behandling.domain.TilstandException
import org.slf4j.LoggerFactory
import java.time.LocalDate
import java.util.UUID

class BeregningService(
    private val beregningRepository: BeregningRepositoryOperasjoner,
    private val behandlingService: BehandlingService,
    private val beregnBarnepensjonService: BeregnBarnepensjonService,
    private val beregnOmstillingsstoenadService: BeregnOmstillingsstoenadService,
    private val beregnOverstyrBeregningService: BeregnOverstyrBeregningService,
    private val behandlingStatusService: BehandlingStatusService,
) {
    private val logger = LoggerFactory.getLogger(BeregningService::class.java)

    fun hentBeregning(
        behandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
    ) = hentBeregning(behandlingId).berikMedOverstyrBeregning(brukerTokenInfo)

    fun hentBeregningNonnull(behandlingId: UUID): Beregning =
        hentBeregning(behandlingId) ?: throw Exception("Mangler beregning for behandlingId=$behandlingId")

    suspend fun opprettBeregning(
        behandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
    ): Beregning {
        logger.info("Oppretter beregning for behandlingId=$behandlingId")
        try {
            inTransactionIfNeeded { behandlingStatusService.settBeregnet(behandlingId, brukerTokenInfo, dryRun = true) }
        } catch (e: Exception) {
            throw when (e) {
                is TilstandException.UgyldigTilstand,
                is TilstandException.IkkeFyltUt,
                is TilstandException.KanIkkeRedigere,
                is BehandlingStoetterIkkeStatusEndringException,
                -> IllegalStateException("Kan ikke beregne behandlingId=$behandlingId, behandling er i feil tilstand", e)

                else -> e
            }
        }
        val behandling =
            inTransactionIfNeeded { behandlingService.hentDetaljertBehandling(behandlingId, brukerTokenInfo) }
                ?: throw InternfeilException("Klarte ikke hente behandling med behandlingId=$behandlingId")

        val overstyrBeregning = hentOverstyrBeregning(behandling)

        val beregning =
            if (overstyrBeregning != null) {
                beregnOverstyrBeregningService.beregn(behandling, overstyrBeregning, brukerTokenInfo)
            } else {
                when (behandling.sakType) {
                    SakType.BARNEPENSJON -> {
                        beregnBarnepensjonService.beregn(
                            behandling,
                            brukerTokenInfo,
                            tilDato = behandling.opphoerFraOgMed?.minusMonths(1)?.atEndOfMonth(),
                        )
                    }

                    SakType.OMSTILLINGSSTOENAD -> {
                        beregnOmstillingsstoenadService.beregn(
                            behandling,
                            brukerTokenInfo,
                            tilDato = behandling.opphoerFraOgMed?.minusMonths(1)?.atEndOfMonth(),
                        )
                    }
                }
            }

        return inTransactionIfNeeded {
            behandlingStatusService.settBeregnet(behandlingId, brukerTokenInfo, dryRun = false)
            beregningRepository.lagreEllerOppdaterBeregning(beregning).copy(overstyrBeregning = overstyrBeregning)
        }
    }

    fun hentOverstyrBeregning(behandling: DetaljertBehandling): OverstyrBeregning? =
        beregningRepository.hentOverstyrBeregning(behandling.sak)

    fun hentOverstyrBeregningPaaBehandlingId(
        behandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
    ): OverstyrBeregning? {
        val behandling =
            inTransactionIfNeeded { behandlingService.hentDetaljertBehandling(behandlingId, brukerTokenInfo) }
                ?: throw InternfeilException("Klarte ikke hente behandling med behandlingId=$behandlingId")

        return beregningRepository.hentOverstyrBeregning(behandling.sak)
    }

    fun opprettOverstyrBeregning(
        behandlingId: UUID,
        overstyrBeregning: OverstyrBeregningDTO,
        brukerTokenInfo: BrukerTokenInfo,
    ): OverstyrBeregning? {
        val behandling =
            inTransactionIfNeeded { behandlingService.hentDetaljertBehandling(behandlingId, brukerTokenInfo) }
                ?: throw InternfeilException("Klarte ikke hente behandling med behandlingId=$behandlingId")

        if (behandling.behandlingType === BehandlingType.REVURDERING) {
            validerFoersteVirke(behandling)
        }

        validerStatusForOverstyrtBeregning(behandlingId, brukerTokenInfo)
        return hentOverstyrBeregning(behandling).takeIf { it != null } ?: run {
            inTransactionIfNeeded {
                behandlingStatusService.settTrygdetidOppdatert(behandlingId, brukerTokenInfo, dryRun = false)
                beregningRepository.opprettOverstyrBeregning(
                    OverstyrBeregning(
                        behandling.sak,
                        overstyrBeregning.beskrivelse,
                        Tidspunkt.now(),
                        kategori = overstyrBeregning.kategori,
                    ),
                )
            }
        }
    }

    fun deaktiverOverstyrtberegning(
        behandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
    ) {
        validerStatusForOverstyrtBeregning(behandlingId, brukerTokenInfo)
        val behandling =
            inTransactionIfNeeded { behandlingService.hentDetaljertBehandling(behandlingId, brukerTokenInfo) }
                ?: throw InternfeilException("Klarte ikke hente behandling med behandlingId=$behandlingId")

        if (behandling.behandlingType === BehandlingType.REVURDERING) {
            validerFoersteVirke(behandling)
        }

        inTransactionIfNeeded {
            behandlingStatusService.settTrygdetidOppdatert(behandlingId, brukerTokenInfo, dryRun = false)
            beregningRepository.deaktiverOverstyrtBeregning(behandling.sak)
            beregningRepository.slettOverstyrtBeregningsgrunnlag(behandling.id)
        }
    }

    private fun hentBeregning(behandlingId: UUID): Beregning? {
        logger.info("Henter beregning for behandlingId=$behandlingId")
        return beregningRepository.hent(behandlingId)
    }

    private fun Beregning?.berikMedOverstyrBeregning(brukerTokenInfo: BrukerTokenInfo) =
        this?.copy(overstyrBeregning = hentOverstyrBeregningPaaBehandlingId(behandlingId, brukerTokenInfo))

    private fun validerStatusForOverstyrtBeregning(
        behandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
    ) {
        try {
            inTransactionIfNeeded {
                behandlingStatusService.settTrygdetidOppdatert(behandlingId, brukerTokenInfo, dryRun = true)
            }
        } catch (e: Exception) {
            throw when (e) {
                is TilstandException.UgyldigTilstand,
                is TilstandException.IkkeFyltUt,
                is TilstandException.KanIkkeRedigere,
                is BehandlingStoetterIkkeStatusEndringException,
                -> KanIkkeEndreOverstyrtBeregningGrunnetStatus(behandlingId, e)

                else -> e
            }
        }
    }

    private fun validerFoersteVirke(behandling: DetaljertBehandling) {
        val foersteVirk =
            inTransactionIfNeeded { behandlingService.hentFoerstegangsbehandling(behandling.sak).virkningstidspunkt?.dato }
                ?: throw InternfeilException("Klarte ikke hente første virkningstidspunkt for sakId=${behandling.sak}")
        if (foersteVirk != behandling.virkningstidspunkt?.dato) {
            throw KanIkkeAktivereOverstyrtBeregningGrunnetVirkningsdato()
        }
    }
}

class KanIkkeAktivereOverstyrtBeregningGrunnetVirkningsdato :
    UgyldigForespoerselException(
        code = "UGYLDIG_FOERSTE_VIRKNINGSTIDSPUNKT",
        detail = "For å legge til eller fjerne overstyre beregning må behandlingen revurderes fra sakens første virkningstidspunkt",
    )

class KanIkkeEndreOverstyrtBeregningGrunnetStatus(
    behandlingId: UUID,
    cause: Throwable,
) : UgyldigForespoerselException(
        code = "UGYLDIG_STATUS_BEHANDLING",
        detail = "Behandlingen kan ikke endre overstyrt beregning da den har feil status",
        meta = mapOf("behandlingId" to behandlingId),
        cause = cause,
    )

class TrygdetidMangler(
    behandlingId: UUID,
) : UgyldigForespoerselException(
        code = "TRYGDETID_MANGLER",
        detail = "Trygdetid ikke satt for behandling $behandlingId",
    )

class ForeldreloesTrygdetid(
    behandlingId: UUID,
) : UgyldigForespoerselException(
        code = "FORELDRELOES_TRYGDETID",
        detail = "Flere avdødes trygdetid er ikke støttet for behandling $behandlingId",
    )

class BeregningsgrunnlagMangler(
    behandlingId: UUID,
) : UgyldigForespoerselException(
        code = "BEREGNINGSGRUNNLAG_MANGLER",
        detail =
            "Behandling med id: $behandlingId mangler beregningsgrunnlag, " +
                "sett trygdetid metode i beregningen ovenfor.",
    )

class AnvendtGrunnbeloepIkkeFunnet :
    UgyldigForespoerselException(
        code = "ANVENDT_GRUNNBELOEP_IKKE_FUNNET",
        detail = "Anvendt grunnbeløp ikke funnet for perioden",
    )

class AnvendtTrygdetidIkkeFunnet(
    fom: LocalDate,
    tom: LocalDate?,
) : UgyldigForespoerselException(
        code = "ANVENDT_TRYGDETID_IKKE_FUNNET",
        detail = "Anvendt trygdetid ikke funnet for perioden $fom - $tom",
    )

class TrygdetidIkkeOpprettet :
    UgyldigForespoerselException(
        code = "MÅ_FASTSETTE_TRYGDETID",
        detail = "Mangler trygdetid, gå tilbake til trygdetidsiden for å opprette dette",
    )
