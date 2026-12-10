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
import no.nav.etterlatte.libs.common.feilhaandtering.krevIkkeNull
import no.nav.etterlatte.libs.common.grunnlag.Grunnlagsopplysning
import no.nav.etterlatte.libs.common.tidspunkt.toLocalDatetimeUTC
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingDto
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingResultat
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingUtfall
import no.nav.etterlatte.libs.ktor.token.BrukerTokenInfo
import no.nav.etterlatte.vilkaarsvurdering.service.VilkaarsvurderingService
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

    suspend fun lagreVurdering(
        behandlingId: UUID,
        request: LagreForlengetOmsVurdering,
        brukerTokenInfo: BrukerTokenInfo,
    ): LagretForlengetOmsVurdering {
        val behandling =
            behandlingService.hentBehandling(behandlingId)
                ?: throw IkkeFunnetException("BEHANDLING_IKKE_FUNNET", "Fant ikke behandling $behandlingId")
        validerForlengetOms(behandling)
        behandling.tilOpprettet()
        val vilkaarsvurdering =
            vilkaarsvurderingService.hentVilkaarsvurdering(behandlingId)
                ?: throw UgyldigForlengetOmsVurdering("Vilkårene må vurderes før vurderingen av aktivitet kan lagres.")
        if (behandling.status != BehandlingStatus.OPPRETTET || vilkaarsvurdering.resultat != null) {
            throw UgyldigForlengetOmsVurdering("Velg «Rediger vurdering» før vurderingen av aktivitet endres.")
        }
        if (vilkaarsvurdering.vilkaar.any { it.vurdering == null }) {
            throw UgyldigForlengetOmsVurdering("Alle vilkår må vurderes før vurderingen av aktivitet kan lagres.")
        }
        request.valider()
        val fom = krevIkkeNull(request.fom) { "Fra og med-måned mangler etter validering" }
        val periode =
            if (request.utfall == ForlengetOmsUtfall.INNVILGELSE) {
                val tom = krevIkkeNull(request.tom) { "Til og med-måned mangler etter validering" }
                val periode = RevurderingInfo.ForlengetOms(fom = fom, tom = tom)
                revurderingService.lagreRevurderingInfo(
                    behandlingId,
                    RevurderingInfoMedBegrunnelse(periode, null),
                    brukerTokenInfo.ident(),
                )
                periode
            } else {
                revurderingService.slettForlengetOmsPeriode(behandlingId, brukerTokenInfo.ident())
                null
            }
        // Perioden må være lagret før sjekken, fordi virkningstidspunkt ikke kan være etter opphøret den gir.
        val virkningstidspunktRequest = VirkningstidspunktRequest(fom.toString(), VIRKNINGSTIDSPUNKT_BEGRUNNELSE)
        if (!behandlingService.erGyldigVirkningstidspunkt(behandlingId, virkningstidspunktRequest, overstyr = false)) {
            throw UgyldigForlengetOmsVurdering("Fra og med-måneden er ikke et gyldig virkningstidspunkt.")
        }
        val kilde = Grunnlagsopplysning.Saksbehandler.create(brukerTokenInfo.ident())
        val aktivitetOgUtfall = dao.lagreVurdering(behandlingId, request.aktivitet, request.begrunnelse, request.utfall, kilde)
        // oppdaterVirkningstidspunkt sletter avkorting for OMS, slik som når virkningstidspunkt settes i revurderingsoversikten.
        val virkningstidspunkt =
            behandlingService.oppdaterVirkningstidspunkt(behandlingId, fom, brukerTokenInfo, VIRKNINGSTIDSPUNKT_BEGRUNNELSE)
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
                    kommentar = request.begrunnelse,
                    tidspunkt = kilde.tidspunkt.toLocalDatetimeUTC(),
                    saksbehandler = kilde.ident,
                ),
            )
        return LagretForlengetOmsVurdering(
            vurdering = aktivitetOgUtfall,
            vilkaarsvurdering = oppdatertVilkaarsvurdering.toDto(grunnlagsversjon),
            periode = periode,
            virkningstidspunkt = virkningstidspunkt,
        )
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

data class LagreForlengetOmsVurdering(
    val aktivitet: ForlengetOmsAktivitet,
    val begrunnelse: String,
    val utfall: ForlengetOmsUtfall,
    val fom: YearMonth? = null,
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
                if (utfall == ForlengetOmsUtfall.INNVILGELSE && aktivitet.studererMinst50Prosent == JaNei.NEI) {
                    throw UgyldigForlengetOmsVurdering("Personen må studere minst 50 prosent for å få stønad.")
                }
            }

            is ForlengetOmsAktivitet.ArbeidsrettetTiltak -> {
                if (aktivitet.tiltak.isBlank()) {
                    throw UgyldigForlengetOmsVurdering("Oppgi hvilket tiltak bruker deltar i.")
                }
            }

            ForlengetOmsAktivitet.IngenAktivitet -> {
                if (utfall != ForlengetOmsUtfall.AVSLAG) {
                    throw UgyldigForlengetOmsVurdering(
                        "Forlenget OMS kan bare avslås når bruker verken tar utdanning eller deltar i tiltak.",
                    )
                }
            }
        }
        if (fom == null) {
            throw UgyldigForlengetOmsVurdering("Oppgi fra og med-måned. Den blir virkningstidspunktet.")
        }
        if (utfall == ForlengetOmsUtfall.INNVILGELSE && (tom == null || tom < fom)) {
            throw UgyldigForlengetOmsVurdering("Innvilgelse krever en gyldig fra og med- og til og med-måned.")
        }
    }
}

data class LagretForlengetOmsVurdering(
    val vurdering: AktivitetOgUtfall,
    val vilkaarsvurdering: VilkaarsvurderingDto,
    val periode: RevurderingInfo.ForlengetOms?,
    val virkningstidspunkt: Virkningstidspunkt,
)

class UgyldigForlengetOmsVurdering(
    melding: String,
) : UgyldigForespoerselException("UGYLDIG_FORLENGET_OMS_VURDERING", melding)
