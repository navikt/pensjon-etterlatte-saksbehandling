package no.nav.etterlatte.behandling.forlengetoms

import no.nav.etterlatte.behandling.BehandlingService
import no.nav.etterlatte.behandling.VirkningstidspunktRequest
import no.nav.etterlatte.behandling.domain.Behandling
import no.nav.etterlatte.behandling.domain.Revurdering
import no.nav.etterlatte.behandling.revurdering.RevurderingInfoMedBegrunnelse
import no.nav.etterlatte.behandling.revurdering.RevurderingService
import no.nav.etterlatte.behandling.revurdering.RevurderingToggle
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleService
import no.nav.etterlatte.libs.common.behandling.BehandlingStatus
import no.nav.etterlatte.libs.common.behandling.JaNei
import no.nav.etterlatte.libs.common.behandling.RevurderingInfo
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.behandling.Virkningstidspunkt
import no.nav.etterlatte.libs.common.feilhaandtering.IkkeFunnetException
import no.nav.etterlatte.libs.common.feilhaandtering.UgyldigForespoerselException
import no.nav.etterlatte.libs.common.grunnlag.Grunnlagsopplysning
import no.nav.etterlatte.libs.common.tidspunkt.toLocalDatetimeUTC
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingDto
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingResultat
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingUtfall
import no.nav.etterlatte.libs.ktor.token.BrukerTokenInfo
import no.nav.etterlatte.modules.vilkaarsvurdering.service.VilkaarsvurderingService
import java.time.YearMonth
import java.util.UUID

class ForlengetOmsService(
    private val dao: ForlengetOmsDao,
    private val behandlingService: BehandlingService,
    private val revurderingService: RevurderingService,
    private val vilkaarsvurderingService: VilkaarsvurderingService,
    private val featureToggleService: FeatureToggleService,
) {
    fun hentAktivitetOgUtfall(behandlingId: UUID): AktivitetOgUtfall? {
        val behandling =
            behandlingService.hentBehandling(behandlingId)
                ?: throw IkkeFunnetException("BEHANDLING_IKKE_FUNNET", "Fant ikke behandling $behandlingId")
        validerForlengetOms(behandling)
        return dao.hentAktivitetOgUtfall(behandlingId)
    }

    /**
     * Lagrer vurderingen av aktivitet og fra og med-måneden som virkningstidspunkt.
     * Til og med-måneden lagres som periode for en eventuell innvilgelse.
     */
    suspend fun lagreAktivitet(
        behandlingId: UUID,
        request: LagreForlengetOmsAktivitet,
        brukerTokenInfo: BrukerTokenInfo,
    ): LagretForlengetOmsAktivitet {
        val behandling = hentRedigerbarForlengetOms(behandlingId)
        request.valider()
        val periode =
            if (request.tom != null) {
                RevurderingInfo.ForlengetOms(fom = request.fom, tom = request.tom).also {
                    revurderingService.lagreRevurderingInfo(
                        behandlingId,
                        RevurderingInfoMedBegrunnelse(it, null),
                        brukerTokenInfo.ident(),
                    )
                }
            } else {
                revurderingService.slettForlengetOmsPeriode(behandlingId, brukerTokenInfo.ident())
                null
            }
        // Perioden må være lagret før sjekken, fordi virkningstidspunktet ikke kan være etter opphøret den gir.
        val virkningstidspunktRequest = VirkningstidspunktRequest(request.fom.toString(), VIRKNINGSTIDSPUNKT_BEGRUNNELSE)
        if (!behandlingService.erGyldigVirkningstidspunkt(behandlingId, virkningstidspunktRequest, overstyr = false)) {
            throw UgyldigForlengetOmsVurdering("Fra og med-måneden er ikke et gyldig virkningstidspunkt.")
        }
        val kilde = Grunnlagsopplysning.Saksbehandler.create(brukerTokenInfo.ident())
        val vurdering = dao.lagreAktivitet(behandlingId, request.aktivitet, request.begrunnelse, kilde)
        // Oppdatering av virkningstidspunkt sletter avkorting for OMS, så det gjøres bare når måneden er endret.
        val virkningstidspunkt =
            behandling.virkningstidspunkt?.takeIf { it.dato == request.fom }
                ?: behandlingService.oppdaterVirkningstidspunkt(
                    behandlingId,
                    request.fom,
                    brukerTokenInfo,
                    VIRKNINGSTIDSPUNKT_BEGRUNNELSE,
                )
        return LagretForlengetOmsAktivitet(vurdering = vurdering, periode = periode, virkningstidspunkt = virkningstidspunkt)
    }

    fun lagreUtfall(
        behandlingId: UUID,
        request: LagreForlengetOmsUtfall,
        brukerTokenInfo: BrukerTokenInfo,
    ): LagretForlengetOmsVurdering {
        val behandling = hentRedigerbarForlengetOms(behandlingId)
        val vilkaarsvurdering =
            vilkaarsvurderingService.hentVilkaarsvurdering(behandlingId)
                ?: throw UgyldigForlengetOmsVurdering("Vilkårene må vurderes før utfallet kan lagres.")
        if (vilkaarsvurdering.vilkaar.any { it.vurdering == null }) {
            throw UgyldigForlengetOmsVurdering("Alle vilkår må vurderes før utfallet kan lagres.")
        }
        val aktivitet =
            dao.hentAktivitetOgUtfall(behandlingId)
                ?: throw UgyldigForlengetOmsVurdering("Lagre vurderingen av aktivitet før utfallet lagres.")
        if (behandling.virkningstidspunkt == null) {
            throw UgyldigForlengetOmsVurdering("Lagre vurderingen av aktivitet med fra og med-måned før utfallet lagres.")
        }
        validerUtfall(aktivitet.aktivitet, request.utfall)
        val periode =
            if (request.utfall == ForlengetOmsUtfall.INNVILGELSE) {
                (behandling as Revurdering).revurderingInfo?.revurderingInfo as? RevurderingInfo.ForlengetOms
                    ?: throw UgyldigForlengetOmsVurdering(
                        "Innvilgelse krever til og med-måned. Lagre vurderingen av aktivitet med til dato.",
                    )
            } else {
                revurderingService.slettForlengetOmsPeriode(behandlingId, brukerTokenInfo.ident())
                null
            }
        val kilde = Grunnlagsopplysning.Saksbehandler.create(brukerTokenInfo.ident())
        val aktivitetOgUtfall = dao.lagreUtfall(behandlingId, request.utfall, kilde)
        val (oppdatertVilkaarsvurdering, grunnlagsversjon) =
            vilkaarsvurderingService.oppdaterTotalVurdering(
                behandlingId,
                brukerTokenInfo,
                VilkaarsvurderingResultat(
                    utfall =
                        when (request.utfall) {
                            ForlengetOmsUtfall.INNVILGELSE -> VilkaarsvurderingUtfall.OPPFYLT
                            ForlengetOmsUtfall.AVSLAG -> VilkaarsvurderingUtfall.IKKE_OPPFYLT
                        },
                    kommentar = aktivitetOgUtfall.begrunnelse,
                    tidspunkt = kilde.tidspunkt.toLocalDatetimeUTC(),
                    saksbehandler = kilde.ident,
                ),
            )
        return LagretForlengetOmsVurdering(
            vurdering = aktivitetOgUtfall,
            vilkaarsvurdering = oppdatertVilkaarsvurdering.toDto(grunnlagsversjon),
            periode = periode,
        )
    }

    private fun hentRedigerbarForlengetOms(behandlingId: UUID): Behandling {
        val behandling =
            behandlingService.hentBehandling(behandlingId)
                ?: throw IkkeFunnetException("BEHANDLING_IKKE_FUNNET", "Fant ikke behandling $behandlingId")
        validerForlengetOms(behandling)
        behandling.tilOpprettet()
        val vilkaarsvurdering = vilkaarsvurderingService.hentVilkaarsvurdering(behandlingId)
        if (behandling.status != BehandlingStatus.OPPRETTET || vilkaarsvurdering?.resultat != null) {
            throw UgyldigForlengetOmsVurdering("Velg «Rediger vurdering» før vurderingen av aktivitet endres.")
        }
        return behandling
    }

    private fun validerUtfall(
        aktivitet: ForlengetOmsAktivitet,
        utfall: ForlengetOmsUtfall,
    ) {
        if (utfall != ForlengetOmsUtfall.INNVILGELSE) return
        when (aktivitet) {
            is ForlengetOmsAktivitet.Utdanning -> {
                if (aktivitet.studererMinst50Prosent == JaNei.NEI) {
                    throw UgyldigForlengetOmsVurdering("Personen må studere minst 50 prosent for å få stønad.")
                }
            }

            is ForlengetOmsAktivitet.ArbeidsrettetTiltak -> {}

            ForlengetOmsAktivitet.IngenAktivitet -> {
                throw UgyldigForlengetOmsVurdering(
                    "Forlenget OMS kan bare avslås når bruker verken tar utdanning eller deltar i tiltak.",
                )
            }
        }
    }

    private fun validerForlengetOms(behandling: Behandling) {
        if (!featureToggleService.isEnabled(RevurderingToggle.FORLENGET_OMS, false)) {
            throw UgyldigForlengetOmsVurdering("Forlenget OMS er ikke aktivert.")
        }
        if (behandling !is Revurdering ||
            behandling.revurderingsaarsak != Revurderingaarsak.FORLENGET_OMS ||
            behandling.sak.sakType != SakType.OMSTILLINGSSTOENAD
        ) {
            throw UgyldigForlengetOmsVurdering("Vurdering av aktivitet gjelder bare revurdering for forlenget OMS.")
        }
    }

    private companion object {
        const val VIRKNINGSTIDSPUNKT_BEGRUNNELSE =
            "Fra og med-måneden i vurderingen av aktivitet for forlenget omstillingsstønad."
    }
}

data class LagreForlengetOmsAktivitet(
    val aktivitet: ForlengetOmsAktivitet,
    val begrunnelse: String,
    val fom: YearMonth,
    val tom: YearMonth? = null,
) {
    fun valider() {
        if (begrunnelse.isBlank()) {
            throw UgyldigForlengetOmsVurdering("Oppgi en begrunnelse.")
        }
        when (val aktivitet = aktivitet) {
            is ForlengetOmsAktivitet.Utdanning -> {
                if (aktivitet.skole.isBlank() || aktivitet.studium.isBlank()) {
                    throw UgyldigForlengetOmsVurdering(
                        "Oppgi hvilken skole bruker skal studere ved og hva bruker skal studere.",
                    )
                }
            }

            is ForlengetOmsAktivitet.ArbeidsrettetTiltak -> {
                if (aktivitet.tiltak.isBlank()) {
                    throw UgyldigForlengetOmsVurdering("Oppgi hvilket tiltak bruker deltar i.")
                }
            }

            ForlengetOmsAktivitet.IngenAktivitet -> {
                if (tom != null) {
                    throw UgyldigForlengetOmsVurdering("Til og med-måned kan bare oppgis når bruker er i aktivitet.")
                }
            }
        }
        if (tom != null && tom < fom) {
            throw UgyldigForlengetOmsVurdering("Til og med-måneden må være lik eller etter fra og med-måneden.")
        }
    }
}

data class LagretForlengetOmsAktivitet(
    val vurdering: AktivitetOgUtfall,
    val periode: RevurderingInfo.ForlengetOms?,
    val virkningstidspunkt: Virkningstidspunkt,
)

data class LagreForlengetOmsUtfall(
    val utfall: ForlengetOmsUtfall,
)

data class LagretForlengetOmsVurdering(
    val vurdering: AktivitetOgUtfall,
    val vilkaarsvurdering: VilkaarsvurderingDto,
    val periode: RevurderingInfo.ForlengetOms?,
)

class UgyldigForlengetOmsVurdering(
    melding: String,
) : UgyldigForespoerselException("UGYLDIG_FORLENGET_OMS_VURDERING", melding)
