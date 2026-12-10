package no.nav.etterlatte.modules.trygdetid

import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.libs.common.toJsonNode
import no.nav.etterlatte.libs.regler.FaktumNode
import no.nav.etterlatte.libs.regler.KonstantGrunnlag
import no.nav.etterlatte.libs.regler.RegelPeriode
import no.nav.etterlatte.libs.regler.RegelkjoeringResultat
import no.nav.etterlatte.libs.regler.eksekver
import no.nav.etterlatte.modules.trygdetid.regler.TrygdetidGrunnlagMedAvdoedGrunnlag
import no.nav.etterlatte.modules.trygdetid.regler.TrygdetidPeriodeGrunnlag
import no.nav.etterlatte.modules.trygdetid.regler.TrygdetidPeriodeMedPoengaar
import no.nav.etterlatte.modules.trygdetid.regler.beregnDetaljertBeregnetTrygdetidMedYrkesskade
import no.nav.etterlatte.modules.trygdetid.regler.beregnTrygdetidForPeriode
import org.slf4j.LoggerFactory
import java.time.LocalDate

object TrygdetidBeregningService {
    private val logger = LoggerFactory.getLogger(TrygdetidBeregningService::class.java)

    fun beregnTrygdetid(
        trygdetidGrunnlag: List<TrygdetidGrunnlag>,
        foedselsDato: LocalDate,
        doedsDato: LocalDate,
        norskPoengaar: Int?,
        yrkesskade: Boolean,
        nordiskKonvensjon: Boolean,
    ): DetaljertBeregnetTrygdetid? {
        logger.info("Beregner antall år trygdetid")

        val beregnetTrygdetidListe = trygdetidGrunnlag.mapNotNull { it.beregnetTrygdetid }

        // Hvis vi ikke har noe grunnlag eller overstyring av poengår eller yrkesskade har vi ikke
        // noen trygdetid å beregne
        if (beregnetTrygdetidListe.isEmpty() && norskPoengaar == null && !yrkesskade) {
            logger.info("Har ingen perioder med beregnet trygdetidsgrunnlag og ingen overstyrt poengår.")
            return null
        }

        val grunnlag =
            TrygdetidGrunnlagMedAvdoedGrunnlag(
                trygdetidGrunnlagListe =
                    FaktumNode(
                        verdi = trygdetidGrunnlag,
                        kilde = "System",
                        beskrivelse = "Trygdetidsperioder",
                    ),
                foedselsDato =
                    FaktumNode(
                        verdi = foedselsDato,
                        kilde = "System",
                        beskrivelse = "Fødselsdato",
                    ),
                doedsDato =
                    FaktumNode(
                        verdi = doedsDato,
                        kilde = "System",
                        beskrivelse = "Dødsdato",
                    ),
                norskPoengaar =
                    FaktumNode(
                        verdi = norskPoengaar,
                        kilde = "System",
                        beskrivelse = "Norske poengår",
                    ),
                yrkesskade =
                    FaktumNode(
                        verdi = yrkesskade,
                        kilde = "System",
                        beskrivelse = "Yrkesskade",
                    ),
                nordiskKonvensjon =
                    FaktumNode(
                        verdi = nordiskKonvensjon,
                        kilde = "System",
                        beskrivelse = "Nordisk konvensjon",
                    ),
            )

        val resultat =
            beregnDetaljertBeregnetTrygdetidMedYrkesskade.eksekver(
                KonstantGrunnlag(grunnlag),
                RegelPeriode(LocalDate.now()),
            )
        return when (resultat) {
            is RegelkjoeringResultat.Suksess -> {
                val periodisertResultat = resultat.periodiserteResultater.first().resultat
                val detaljertTrygdetidVerdi = periodisertResultat.verdi

                logger.info("Beregning fullførte med resultat: $detaljertTrygdetidVerdi")
                DetaljertBeregnetTrygdetid(
                    resultat = detaljertTrygdetidVerdi,
                    tidspunkt = Tidspunkt(periodisertResultat.opprettet),
                    regelResultat = periodisertResultat.toJsonNode(),
                )
            }

            is RegelkjoeringResultat.UgyldigPeriode -> {
                throw Exception("En feil oppstod under regelkjøring")
            }
        }
    }

    fun beregnTrygdetidGrunnlag(trygdetidGrunnlag: TrygdetidGrunnlag): BeregnetTrygdetidGrunnlag? {
        logger.info("Beregner trygdetid for trygdetidsgrunnlag ${trygdetidGrunnlag.id}")

        val grunnlag =
            TrygdetidPeriodeGrunnlag(
                periode =
                    FaktumNode(
                        verdi =
                            TrygdetidPeriodeMedPoengaar(
                                fra = trygdetidGrunnlag.periode.fra,
                                til = trygdetidGrunnlag.periode.til,
                                poengInnAar = trygdetidGrunnlag.poengInnAar,
                                poengUtAar = trygdetidGrunnlag.poengUtAar,
                            ),
                        kilde = trygdetidGrunnlag.kilde,
                        beskrivelse = "Periode (med poeng aar) for trygdetidsperiode",
                    ),
            )

        val resultat = beregnTrygdetidForPeriode.eksekver(KonstantGrunnlag(grunnlag), RegelPeriode(LocalDate.now()))
        return when (resultat) {
            is RegelkjoeringResultat.Suksess -> {
                val periodisertResultat = resultat.periodiserteResultater.first().resultat
                val periodeTrygdetid = periodisertResultat.verdi

                logger.info("Beregning fullførte med resultat: $periodeTrygdetid")

                BeregnetTrygdetidGrunnlag(
                    verdi = periodeTrygdetid,
                    tidspunkt = Tidspunkt(periodisertResultat.opprettet),
                    regelResultat = periodisertResultat.toJsonNode(),
                )
            }

            is RegelkjoeringResultat.UgyldigPeriode -> {
                throw Exception("En feil oppstod under regelkjøring")
            }
        }
    }
}
