package no.nav.etterlatte.modules.beregning.omregning

import io.ktor.http.HttpStatusCode
import no.nav.etterlatte.grunnbeloep.Grunnbeloep
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.beregning.AvkortetYtelseDto
import no.nav.etterlatte.libs.common.beregning.AvkortingDto
import no.nav.etterlatte.libs.common.beregning.BeregningDTO
import no.nav.etterlatte.libs.common.beregning.Beregningsperiode
import no.nav.etterlatte.libs.common.beregning.MottattInntektsjusteringAvkortigRequest
import no.nav.etterlatte.libs.common.feilhaandtering.ForespoerselException
import no.nav.etterlatte.libs.common.feilhaandtering.krevIkkeNull
import no.nav.etterlatte.libs.ktor.token.BrukerTokenInfo
import no.nav.etterlatte.modules.beregning.BeregningService
import no.nav.etterlatte.modules.beregning.avkorting.AvkortingService
import no.nav.etterlatte.modules.beregning.avkorting.inntektsjustering.AarligInntektsjusteringService
import no.nav.etterlatte.modules.beregning.avkorting.inntektsjustering.MottattInntektsjusteringService
import no.nav.etterlatte.modules.beregning.grunnbeloep.GrunnbeloepService
import no.nav.etterlatte.modules.beregning.grunnlag.BeregningsGrunnlagService
import no.nav.etterlatte.omregning.OmregningBeregningRequest
import no.nav.etterlatte.omregning.OmregningBeregningResultat
import no.nav.etterlatte.omregning.OmregningKontrolltall
import org.slf4j.LoggerFactory
import tidspunkt.erEtter
import tidspunkt.erFoerEllerPaa
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID
import kotlin.math.abs

/*
 * Beregner en automatisk revurdering i omregningsløpet (regulering, årlig inntektsjustering,
 * mottatt inntektsjustering og vanlig omregning), og regner ut kontrolltallene før og etter.
 * Hvert steg er idempotent på samme måte som da stegene var separate REST-kall fra beregning-kafka.
 */
class OmregningBeregningService(
    private val beregningsGrunnlagService: BeregningsGrunnlagService,
    private val beregningService: BeregningService,
    private val avkortingService: AvkortingService,
    private val aarligInntektsjusteringService: AarligInntektsjusteringService,
    private val mottattInntektsjusteringService: MottattInntektsjusteringService,
    private val grunnbeloepService: GrunnbeloepService,
) {
    private val logger = LoggerFactory.getLogger(this::class.java)

    suspend fun beregnOmregning(
        behandlingId: UUID,
        request: OmregningBeregningRequest,
        brukerTokenInfo: BrukerTokenInfo,
    ): OmregningBeregningResultat {
        logger.info("Beregner omregning for behandlingId=$behandlingId (${request.revurderingaarsak})")
        val beregningOgAvkorting = beregn(behandlingId, request, brukerTokenInfo)

        val kontrolltall =
            if (request.revurderingaarsak in aarsakerMedKontrolltall) {
                utledKontrolltall(beregningOgAvkorting, request.fraDato)
            } else {
                null
            }
        return OmregningBeregningResultat(kontrolltall = kontrolltall)
    }

    internal suspend fun beregn(
        behandlingId: UUID,
        request: OmregningBeregningRequest,
        brukerTokenInfo: BrukerTokenInfo,
    ): BeregningOgAvkorting {
        val forrigeBehandlingId = request.forrigeBehandlingId
        val revurderingaarsak = request.revurderingaarsak

        beregningsGrunnlagService.dupliserBeregningsGrunnlag(behandlingId, forrigeBehandlingId, brukerTokenInfo)
        if (revurderingaarsak == Revurderingaarsak.REGULERING) {
            beregningsGrunnlagService.tilpassOverstyrtBeregningsgrunnlagForRegulering(behandlingId, brukerTokenInfo)
        }

        val beregning = beregningService.opprettBeregning(behandlingId, brukerTokenInfo).toDTO()
        val forrigeBeregning =
            krevIkkeNull(beregningService.hentBeregning(forrigeBehandlingId, brukerTokenInfo)?.toDTO()) {
                "Forrige behandling $forrigeBehandlingId mangler beregning"
            }

        if (revurderingaarsak == Revurderingaarsak.REGULERING) {
            val grunnbeloep = grunnbeloepService.hentGrunnbeloep(YearMonth.now())
            verifiserToleransegrenser(ny = beregning, gammel = forrigeBeregning, g = grunnbeloep, behandlingId = behandlingId)
        }

        if (request.sakType != SakType.OMSTILLINGSSTOENAD) {
            return BeregningOgAvkorting(
                beregning = beregning,
                forrigeBeregning = forrigeBeregning,
                avkorting = null,
                forrigeAvkorting = null,
            )
        }

        val avkorting =
            when (revurderingaarsak) {
                Revurderingaarsak.AARLIG_INNTEKTSJUSTERING -> {
                    aarligInntektsjusteringService
                        .kopierAarligInntektsjustering(
                            aar = request.fraDato.year,
                            behandlingId = behandlingId,
                            forrigeBehandlingId = forrigeBehandlingId,
                            brukerTokenInfo = brukerTokenInfo,
                        ).toDto()
                }

                Revurderingaarsak.INNTEKTSENDRING -> {
                    val inntektsjustering =
                        krevIkkeNull(request.inntektsjustering) {
                            "Mangler mottatt inntektsjustering for behandling $behandlingId"
                        }
                    mottattInntektsjusteringService
                        .opprettAvkortingMedBrukeroppgittInntekt(
                            MottattInntektsjusteringAvkortigRequest(
                                behandlingId = behandlingId,
                                virkningstidspunkt = YearMonth.from(request.fraDato),
                                mottattInntektsjustering = inntektsjustering,
                            ),
                            brukerTokenInfo,
                        ).toDto()
                }

                else -> {
                    avkortingService.kopierAvkorting(behandlingId, forrigeBehandlingId, brukerTokenInfo).toDto()
                }
            }

        return BeregningOgAvkorting(
            beregning = beregning,
            forrigeBeregning = forrigeBeregning,
            avkorting = avkorting,
            forrigeAvkorting = avkortingService.hentFullfoertAvkorting(forrigeBehandlingId, brukerTokenInfo),
        )
    }

    internal fun utledKontrolltall(
        beregning: BeregningOgAvkorting,
        dato: LocalDate,
    ): OmregningKontrolltall {
        val forrigePeriode =
            beregning.forrigeBeregning.beregningsperioder.paaDato(dato)
                ?: beregning.forrigeBeregning.beregningsperioder
                    .minByOrNull { it.datoFOM }
                    ?.takeIf { it.datoFOM.atDay(1) > dato }
        val forrige =
            krevIkkeNull(forrigePeriode) {
                "Forrige beregning mangler beregningsperiode på dato $dato, og har heller ikke en senere beregningsperiode"
            }
        val naavaerende =
            krevIkkeNull(beregning.beregning.beregningsperioder.paaDato(dato)) {
                "Beregning mangler beregningsperiode på dato $dato"
            }
        val omregningsfaktor =
            if (forrige.utbetaltBeloep > 0) {
                BigDecimal(naavaerende.utbetaltBeloep).divide(BigDecimal(forrige.utbetaltBeloep), 14, RoundingMode.HALF_UP)
            } else {
                BigDecimal.ONE
            }

        var avkortingFoer: Int? = null
        var avkortingEtter: Int? = null
        if (beregning.forrigeAvkorting != null) {
            val forrigeAvkortetYtelse =
                beregning.forrigeAvkorting.avkortetYtelse.paaDato(dato)
                    ?: beregning.forrigeAvkorting.avkortetYtelse.naermesteEtterDato(dato)
            avkortingFoer =
                krevIkkeNull(forrigeAvkortetYtelse) {
                    "Forrige beregning mangler avkortingsperiode på dato $dato, og har heller ikke en senere avkortingsperiode"
                }.avkortingsbeloep
            avkortingEtter =
                krevIkkeNull(beregning.avkorting?.avkortetYtelse?.paaDato(dato)) {
                    "Vi har en tidligere avkorting men har ikke nåværende avkorting"
                }.avkortingsbeloep
        }

        return OmregningKontrolltall(
            beloepFoer = forrige.utbetaltBeloep,
            beloepEtter = naavaerende.utbetaltBeloep,
            grunnbeloepFoer = forrige.grunnbelop,
            grunnbeloepEtter = naavaerende.grunnbelop,
            omregningsfaktor = omregningsfaktor,
            avkortingFoer = avkortingFoer,
            avkortingEtter = avkortingEtter,
        )
    }

    private fun verifiserToleransegrenser(
        ny: BeregningDTO,
        gammel: BeregningDTO,
        g: Grunnbeloep,
        behandlingId: UUID,
    ) {
        val dato =
            ny.beregningsperioder
                .first()
                .datoFOM
                .atDay(1)
        val sistePeriodeNy =
            krevIkkeNull(ny.beregningsperioder.paaDato(dato)) {
                "Fant ingen beregningsperiode på dato $dato"
            }
        val nyttBeloep = sistePeriodeNy.utbetaltBeloep
        val sistePeriodeGammel = gammel.beregningsperioder.paaDato(dato)
        val gammeltBeloep = sistePeriodeGammel?.utbetaltBeloep
        if (gammeltBeloep == null) {
            logger.debug(
                "Gammelt beløp er null på {} for beregning {}, avbryter toleransegrensesjekk",
                dato,
                gammel.beregningId,
            )
            return
        }
        if (nyttBeloep < gammeltBeloep) {
            throw MindreEnnForrigeBehandling(ny.behandlingId)
        }
        if (gammeltBeloep == 0) {
            logger.warn("Gammelt beløp er 0. Nytt beløp er $nyttBeloep for behandling $behandlingId")
            return
        }
        val endring =
            if (gammeltBeloep > 0) {
                BigDecimal(nyttBeloep).divide(BigDecimal(gammeltBeloep), 2, RoundingMode.HALF_UP)
            } else {
                BigDecimal.ONE
            }
        if (endring >= BigDecimal(1.50)) {
            throw ForStorOekning(ny.behandlingId, endring)
        }
        if (sistePeriodeNy.grunnbelop == sistePeriodeGammel.grunnbelop) {
            logger.debug("Grunnbeløpet er det samme for gammel og ny beregning for behandling {}.", behandlingId)
            return
        }
        verifiserFaktoromregning(g, gammeltBeloep, nyttBeloep, behandlingId)
    }

    private fun verifiserFaktoromregning(
        g: Grunnbeloep,
        gammeltBeloep: Int,
        nyttBeloep: Int,
        behandlingId: UUID,
    ) {
        val omregningsfaktor =
            krevIkkeNull(g.omregningsfaktor) {
                "Grunnbeløp for ${g.dato} mangler omregningsfaktor"
            }
        val forventaNyttBeloep = omregningsfaktor.times(gammeltBeloep.toBigDecimal()).setScale(0, RoundingMode.HALF_UP)
        if (abs(nyttBeloep - forventaNyttBeloep.toInt()) > 1) {
            logger.warn(
                "Noe skurrer for regulering i behandling $behandlingId. " +
                    "Nytt beløp er $nyttBeloep, forventa nytt beløp var $forventaNyttBeloep, " +
                    "omregningsfaktor er $omregningsfaktor",
            )
        }
    }

    private fun List<Beregningsperiode>.paaDato(dato: LocalDate) =
        filter { it.datoFOM.erFoerEllerPaa(dato) }
            .firstOrNull { it.datoTOM.erEtter(dato) }

    private fun List<AvkortetYtelseDto>.paaDato(dato: LocalDate) =
        filter { it.fom.erFoerEllerPaa(dato) }
            .firstOrNull { it.tom.erEtter(dato) }

    private fun List<AvkortetYtelseDto>.naermesteEtterDato(dato: LocalDate): AvkortetYtelseDto? =
        this
            .minByOrNull { it.fom }
            ?.takeIf { it.fom.atDay(1) > dato }

    companion object {
        private val aarsakerMedKontrolltall =
            setOf(
                Revurderingaarsak.REGULERING,
                Revurderingaarsak.AARLIG_INNTEKTSJUSTERING,
                Revurderingaarsak.INNTEKTSENDRING,
            )
    }
}

data class BeregningOgAvkorting(
    val beregning: BeregningDTO,
    val forrigeBeregning: BeregningDTO,
    val avkorting: AvkortingDto?,
    val forrigeAvkorting: AvkortingDto?,
)

class MindreEnnForrigeBehandling(
    behandlingId: UUID,
) : ForespoerselException(
        code = "OMREGNING_UTENFOR_TOLERANSEGRENSE_MINDRE",
        detail = "Ny beregning for behandling $behandlingId gir lavere sum enn forrige beregning. Skal ikke skje under omregning.",
        status = HttpStatusCode.ExpectationFailed.value,
    )

class ForStorOekning(
    behandlingId: UUID,
    endring: BigDecimal,
) : ForespoerselException(
        code = "OMREGNING_UTENFOR_TOLERANSEGRENSE_FOR_STOR_OEKNING",
        detail = "Ny beregning for behandling $behandlingId gir for stor økning fra forrige omregning. Endringa var $endring",
        status = HttpStatusCode.ExpectationFailed.value,
    )
