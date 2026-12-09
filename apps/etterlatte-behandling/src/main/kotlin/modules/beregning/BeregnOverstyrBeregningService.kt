package no.nav.etterlatte.modules.beregning

import no.nav.etterlatte.beregning.grunnlag.GrunnlagMedPeriode
import no.nav.etterlatte.beregning.grunnlag.OverstyrBeregningGrunnlag
import no.nav.etterlatte.beregning.grunnlag.OverstyrBeregningGrunnlagData
import no.nav.etterlatte.beregning.grunnlag.PeriodisertBeregningGrunnlag
import no.nav.etterlatte.beregning.grunnlag.mapVerdier
import no.nav.etterlatte.inTransactionIfNeeded
import no.nav.etterlatte.libs.common.IntBroek
import no.nav.etterlatte.libs.common.Regelverk
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.DetaljertBehandling
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.behandling.virkningstidspunkt
import no.nav.etterlatte.libs.common.beregning.BeregningsMetode
import no.nav.etterlatte.libs.common.beregning.Beregningsperiode
import no.nav.etterlatte.libs.common.beregning.Beregningstype
import no.nav.etterlatte.libs.common.feilhaandtering.InternfeilException
import no.nav.etterlatte.libs.common.feilhaandtering.krevIkkeNull
import no.nav.etterlatte.libs.common.grunnlag.Grunnlag
import no.nav.etterlatte.libs.common.grunnlag.Grunnlagsopplysning
import no.nav.etterlatte.libs.common.objectMapper
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingUtfall
import no.nav.etterlatte.libs.ktor.token.BrukerTokenInfo
import no.nav.etterlatte.libs.regler.FaktumNode
import no.nav.etterlatte.libs.regler.RegelPeriode
import no.nav.etterlatte.libs.regler.RegelkjoeringResultat
import no.nav.etterlatte.libs.regler.eksekver
import no.nav.etterlatte.libs.regler.finnAnvendteRegler
import no.nav.etterlatte.modules.beregning.grunnlag.BeregningsGrunnlagService
import no.nav.etterlatte.modules.beregning.regler.finnAnvendtGrunnbeloep
import no.nav.etterlatte.modules.beregning.regler.overstyr.PeriodisertOverstyrGrunnlag
import no.nav.etterlatte.modules.beregning.regler.overstyr.beregnOverstyrRegel
import no.nav.etterlatte.modules.beregning.regler.overstyr.grunnbeloep
import no.nav.etterlatte.modules.grunnlag.GrunnlagService
import no.nav.etterlatte.modules.vilkaarsvurdering.service.VilkaarsvurderingService
import org.slf4j.LoggerFactory
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

class BeregnOverstyrBeregningService(
    private val grunnlagService: GrunnlagService,
    private val beregningsGrunnlagService: BeregningsGrunnlagService,
    private val vilkaarsvurderingService: VilkaarsvurderingService,
) {
    private val logger = LoggerFactory.getLogger(BeregnOverstyrBeregningService::class.java)

    fun beregn(
        behandling: DetaljertBehandling,
        overstyrBeregning: OverstyrBeregning,
        brukerTokenInfo: BrukerTokenInfo,
    ): Beregning {
        val grunnlag =
            grunnlagService.hentOpplysningsgrunnlag(behandling.id)
                ?: throw InternfeilException("Mangler opplysningsgrunnlag for behandlingId=${behandling.id}")
        val behandlingType = behandling.behandlingType
        val virkningstidspunkt = behandling.virkningstidspunkt().dato

        val beregningsGrunnlag =
            krevIkkeNull(
                beregningsGrunnlagService.hentOverstyrBeregningGrunnlag(behandling.id),
            ) { "Behandling ${behandling.id} mangler overstyr beregningsgrunnlag" }

        beregningsGrunnlagService.sjekkOmOverstyrtGrunnlagErLiktFoerVirk(
            behandling.id,
            virkningstidspunkt,
            brukerTokenInfo,
        )

        val beregningsType =
            when (behandling.sakType) {
                SakType.BARNEPENSJON -> Beregningstype.BP
                SakType.OMSTILLINGSSTOENAD -> Beregningstype.OMS
            }

        val overstyrGrunnlag =
            opprettOverstyrGrunnlag(
                beregningsGrunnlag,
                virkningstidspunkt.atDay(1),
                behandling.opphoerFraOgMed?.minusMonths(1)?.atEndOfMonth(),
            )

        return when (behandlingType) {
            BehandlingType.FØRSTEGANGSBEHANDLING -> {
                beregnOverstyr(
                    behandlingId = behandling.id,
                    beregningsType = beregningsType,
                    grunnlag = grunnlag,
                    beregningsGrunnlag = overstyrGrunnlag,
                    virkningstidspunkt = virkningstidspunkt,
                    overstyrBeregning = overstyrBeregning,
                    opphoerFraOgMed = behandling.opphoerFraOgMed,
                )
            }

            BehandlingType.REVURDERING -> {
                val vilkaarsvurdering =
                    inTransactionIfNeeded { vilkaarsvurderingService.hentVilkaarsvurderingDto(behandling.id) }
                        ?: throw InternfeilException("Mangler vilkårsvurdering for behandlingId=${behandling.id}")
                val vilkaarsvurderingUtfall =
                    vilkaarsvurdering.resultat?.utfall
                        ?: throw RuntimeException("Forventa å ha resultat for behandling ${behandling.id}")

                when (vilkaarsvurderingUtfall) {
                    VilkaarsvurderingUtfall.OPPFYLT -> {
                        beregnOverstyr(
                            behandlingId = behandling.id,
                            beregningsType = beregningsType,
                            grunnlag = grunnlag,
                            beregningsGrunnlag = overstyrGrunnlag,
                            virkningstidspunkt = virkningstidspunkt,
                            overstyrBeregning = overstyrBeregning,
                            opphoerFraOgMed = behandling.opphoerFraOgMed,
                        )
                    }

                    VilkaarsvurderingUtfall.IKKE_OPPFYLT -> {
                        beregnOverstyr(
                            behandlingId = behandling.id,
                            beregningsType = beregningsType,
                            grunnlag = grunnlag,
                            beregningsGrunnlag = opprettOverstyrGrunnlagOpphoer(beregningsGrunnlag, virkningstidspunkt.atDay(1)),
                            virkningstidspunkt = virkningstidspunkt,
                            overstyrBeregning = overstyrBeregning,
                            opphoerFraOgMed = behandling.opphoerFraOgMed,
                        )
                    }
                }
            }
        }
    }

    private fun opprettOverstyrGrunnlag(
        beregningsGrunnlag: OverstyrBeregningGrunnlag,
        fom: LocalDate,
        tom: LocalDate?,
    ) = PeriodisertOverstyrGrunnlag(
        overstyrGrunnlag =
            PeriodisertBeregningGrunnlag.lagKomplettPeriodisertGrunnlag(
                perioder =
                    beregningsGrunnlag.perioder.mapVerdier { overstyrBeregningGrunnlag ->
                        FaktumNode(
                            verdi = overstyrBeregningGrunnlag,
                            kilde = beregningsGrunnlag.kilde,
                            beskrivelse = "Overstyr beregning grunnlag",
                        )
                    },
                virkFom = fom,
                tom = tom,
            ),
    )

    private fun opprettOverstyrGrunnlagOpphoer(
        beregningsGrunnlag: OverstyrBeregningGrunnlag,
        fom: LocalDate,
    ) = opprettOverstyrGrunnlag(
        OverstyrBeregningGrunnlag(
            perioder =
                listOf(
                    GrunnlagMedPeriode(
                        data =
                            OverstyrBeregningGrunnlagData(
                                utbetaltBeloep = 0,
                                trygdetid = 0,
                                foreldreloessats = null,
                                trygdetidForIdent = null,
                                prorataBroekTeller = null,
                                prorataBroekNevner = null,
                                beskrivelse = "Overstyr beregning grunnlag",
                                aarsak = null,
                            ),
                        fom = fom,
                        tom = null,
                    ),
                ),
            kilde = beregningsGrunnlag.kilde,
        ),
        fom,
        null,
    )

    private fun beregnOverstyr(
        behandlingId: UUID,
        beregningsType: Beregningstype,
        grunnlag: Grunnlag,
        beregningsGrunnlag: PeriodisertOverstyrGrunnlag,
        virkningstidspunkt: YearMonth,
        overstyrBeregning: OverstyrBeregning,
        opphoerFraOgMed: YearMonth?,
    ): Beregning {
        val resultat =
            beregnOverstyrRegel.eksekver(
                grunnlag = beregningsGrunnlag,
                periode = RegelPeriode(virkningstidspunkt.atDay(1), opphoerFraOgMed?.minusMonths(1)?.atEndOfMonth()),
            )

        val beregnetDato = Tidspunkt.now()

        return when (resultat) {
            is RegelkjoeringResultat.Suksess -> {
                Beregning(
                    beregningId = UUID.randomUUID(),
                    behandlingId = behandlingId,
                    type = beregningsType,
                    beregnetDato = beregnetDato,
                    grunnlagMetadata = grunnlag.metadata,
                    beregningsperioder =
                        resultat.periodiserteResultater.map { periodisertResultat ->
                            logger.info(
                                "Beregnet overstyr for periode fra={} til={} og beløp={} med regler={}",
                                periodisertResultat.periode.fraDato,
                                periodisertResultat.periode.tilDato,
                                periodisertResultat.resultat.verdi,
                                periodisertResultat.resultat
                                    .finnAnvendteRegler()
                                    .map { "${it.regelReferanse.id} (${it.beskrivelse})" }
                                    .toSet(),
                            )

                            val grunnbeloep =
                                krevIkkeNull(periodisertResultat.resultat.finnAnvendtGrunnbeloep(grunnbeloep)) {
                                    "Anvendt grunnbeløp ikke funnet for perioden"
                                }

                            val broek =
                                IntBroek.fra(
                                    Pair(
                                        periodisertResultat.resultat.verdi.prorataBroekTeller
                                            ?.toInt(),
                                        periodisertResultat.resultat.verdi.prorataBroekNevner
                                            ?.toInt(),
                                    ),
                                )

                            val broekVerdi = broek?.let { it.teller.toDouble() / it.nevner.toDouble() } ?: 1.0

                            val trygdetid = (periodisertResultat.resultat.verdi.trygdetid * broekVerdi).toInt()

                            Beregningsperiode(
                                datoFOM = YearMonth.from(periodisertResultat.periode.fraDato),
                                datoTOM = periodisertResultat.periode.tilDato?.let { YearMonth.from(it) },
                                utbetaltBeloep =
                                    periodisertResultat.resultat.verdi.utbetaltBeloep
                                        .toInt(),
                                harForeldreloessats = periodisertResultat.resultat.verdi.foreldreloessats,
                                institusjonsopphold = null,
                                grunnbelop = grunnbeloep.grunnbeloep,
                                trygdetid = trygdetid,
                                trygdetidForIdent = periodisertResultat.resultat.verdi.trygdetidForIdent,
                                beregningsMetode =
                                    when (broek) {
                                        null -> BeregningsMetode.NASJONAL
                                        else -> BeregningsMetode.PRORATA
                                    },
                                samletNorskTrygdetid =
                                    periodisertResultat.resultat.verdi.trygdetid
                                        .takeIf { broek == null }
                                        ?.toInt(),
                                samletTeoretiskTrygdetid =
                                    periodisertResultat.resultat.verdi.trygdetid
                                        .takeIf { broek != null }
                                        ?.toInt(),
                                broek = broek,
                                regelverk = Regelverk.fraDato(periodisertResultat.periode.fraDato),
                                regelResultat = objectMapper.valueToTree(periodisertResultat),
                                regelVersjon = periodisertResultat.reglerVersjon,
                                kilde =
                                    Grunnlagsopplysning.RegelKilde(
                                        navn = beregnOverstyrRegel.regelReferanse.id,
                                        ts = beregnetDato,
                                        versjon = periodisertResultat.reglerVersjon,
                                    ),
                            )
                        },
                    overstyrBeregning = overstyrBeregning,
                )
            }

            is RegelkjoeringResultat.UgyldigPeriode -> {
                throw RuntimeException(
                    "Ugyldig regler for periode: ${resultat.ugyldigeReglerForPeriode}",
                )
            }
        }
    }
}
