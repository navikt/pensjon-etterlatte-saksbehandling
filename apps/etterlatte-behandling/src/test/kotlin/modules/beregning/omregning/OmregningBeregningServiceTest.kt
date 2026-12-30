package no.nav.etterlatte.modules.beregning.omregning

import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.behandling.randomSakId
import no.nav.etterlatte.grunnbeloep.Grunnbeloep
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.beregning.AvkortetYtelseDto
import no.nav.etterlatte.libs.common.beregning.AvkortingDto
import no.nav.etterlatte.libs.common.beregning.Beregningsperiode
import no.nav.etterlatte.libs.common.beregning.Beregningstype
import no.nav.etterlatte.libs.common.beregning.MottattInntektsjusteringAvkortigRequest
import no.nav.etterlatte.libs.common.grunnlag.Metadata
import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.libs.inntektsjustering.MottattInntektsjustering
import no.nav.etterlatte.libs.ktor.token.HardkodaSystembruker
import no.nav.etterlatte.modules.beregning.Beregning
import no.nav.etterlatte.modules.beregning.BeregningService
import no.nav.etterlatte.modules.beregning.avkorting.Avkorting
import no.nav.etterlatte.modules.beregning.avkorting.AvkortingService
import no.nav.etterlatte.modules.beregning.avkorting.inntektsjustering.AarligInntektsjusteringService
import no.nav.etterlatte.modules.beregning.avkorting.inntektsjustering.MottattInntektsjusteringService
import no.nav.etterlatte.modules.beregning.grunnbeloep.GrunnbeloepService
import no.nav.etterlatte.modules.beregning.grunnlag.BeregningsGrunnlagService
import no.nav.etterlatte.omregning.OmregningBeregningRequest
import no.nav.etterlatte.omregning.OmregningKontrolltall
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Month
import java.time.YearMonth
import java.util.UUID

class OmregningBeregningServiceTest {
    private val beregningsGrunnlagService = mockk<BeregningsGrunnlagService>()
    private val beregningService = mockk<BeregningService>()
    private val avkortingService = mockk<AvkortingService>()
    private val aarligInntektsjusteringService = mockk<AarligInntektsjusteringService>()
    private val mottattInntektsjusteringService = mockk<MottattInntektsjusteringService>()
    private val grunnbeloepService = mockk<GrunnbeloepService>()
    private val bruker = HardkodaSystembruker.omregning

    private val service =
        OmregningBeregningService(
            beregningsGrunnlagService = beregningsGrunnlagService,
            beregningService = beregningService,
            avkortingService = avkortingService,
            aarligInntektsjusteringService = aarligInntektsjusteringService,
            mottattInntektsjusteringService = mottattInntektsjusteringService,
            grunnbeloepService = grunnbeloepService,
        )

    private val nyBehandling = UUID.randomUUID()
    private val gammelBehandling = UUID.randomUUID()

    @Test
    fun `verifiserer naar alt er ok`() {
        mockBeregning(gammelSum = 500, gammelG = 1000, nySum = 600, nyG = 1100)

        runBlocking { service.beregn(nyBehandling, reguleringBp(), bruker) }

        verify(exactly = 1) {
            beregningsGrunnlagService.dupliserBeregningsGrunnlag(nyBehandling, gammelBehandling, bruker)
            beregningsGrunnlagService.tilpassOverstyrtBeregningsgrunnlagForRegulering(nyBehandling, bruker)
        }
    }

    @Test
    fun `feiler naar ny beregning er lavere enn gammel`() {
        mockBeregning(gammelSum = 1000, gammelG = 1000, nySum = 500, nyG = 1100)

        assertThrows<MindreEnnForrigeBehandling> {
            runBlocking { service.beregn(nyBehandling, reguleringBp(), bruker) }
        }
    }

    @Test
    fun `forrige beregning er revurdering fram i tid fra 1 juli, men ny er fra 1 mai, og vi har dermed ikke overlapp paa periode`() {
        mockBeregning(
            gammelSum = 500,
            gammelG = 1000,
            nySum = 600,
            nyG = 1100,
            gammelFom = YearMonth.of(2024, Month.JULY),
        )

        runBlocking { service.beregn(nyBehandling, reguleringBp(), bruker) }
    }

    @Test
    fun `ny beregning skal ikke kunne vaere mer enn X prosent hoeyere enn gammel`() {
        mockBeregning(gammelSum = 1000, gammelG = 1000, nySum = 1500, nyG = 1100)

        assertThrows<ForStorOekning> {
            runBlocking { service.beregn(nyBehandling, reguleringBp(), bruker) }
        }
    }

    @Test
    fun `skal hente beregningsperiode i framtiden fra forrige beregning hvis vi ikke har en naavaerende`() {
        val omregningFom = YearMonth.of(2024, Month.MAY)
        mockBeregning(
            gammelSum = 1000,
            gammelG = 1000,
            nySum = 1100,
            nyG = 1100,
            gammelFom = omregningFom.plusMonths(1),
        )

        val resultat =
            runBlocking {
                service.beregnOmregning(nyBehandling, reguleringBp(fraDato = omregningFom.atDay(1)), bruker)
            }

        resultat.kontrolltall shouldBe
            OmregningKontrolltall(
                beloepFoer = 1000,
                beloepEtter = 1100,
                grunnbeloepFoer = 1000,
                grunnbeloepEtter = 1100,
                omregningsfaktor = BigDecimal("1.10000000000000"),
                avkortingFoer = null,
                avkortingEtter = null,
            )
    }

    @Test
    fun `skal runde av endringstallet for aa unngaa ArithmeticException`() {
        mockBeregning(gammelSum = 7784, gammelG = 1000, nySum = 7875, nyG = 1100, omregningsfaktor = BigDecimal("1.01169"))

        runBlocking { service.beregn(nyBehandling, reguleringBp(), bruker) }
    }

    @Test
    fun `barnepensjon uten avkorting gir kontrolltall uten avkorting og kaller ikke avkorting`() {
        mockBeregning(gammelSum = 1000, gammelG = 1000, nySum = 1100, nyG = 1100)

        val resultat =
            runBlocking {
                service.beregnOmregning(nyBehandling, reguleringBp(fraDato = LocalDate.of(2024, Month.MARCH, 1)), bruker)
            }

        resultat.kontrolltall?.beloepFoer shouldBe 1000
        resultat.kontrolltall?.beloepEtter shouldBe 1100
        resultat.kontrolltall?.avkortingFoer shouldBe null
        resultat.kontrolltall?.avkortingEtter shouldBe null
        coVerify(exactly = 0) {
            avkortingService.kopierAvkorting(any(), any(), any())
            avkortingService.hentFullfoertAvkorting(any(), any())
            aarligInntektsjusteringService.kopierAarligInntektsjustering(any(), any(), any(), any())
            mottattInntektsjusteringService.opprettAvkortingMedBrukeroppgittInntekt(any(), any())
        }
    }

    @Test
    fun `aarlig inntektsjustering for omstillingsstoenad kopierer inntekt for nytt aar og gir avkorting foer og etter`() {
        mockBeregning(gammelSum = 1000, gammelG = 1000, nySum = 1000, nyG = 1000)
        val fraDato = LocalDate.of(2025, Month.JANUARY, 1)
        coEvery {
            aarligInntektsjusteringService.kopierAarligInntektsjustering(2025, nyBehandling, gammelBehandling, bruker)
        } returns avkorting(avkortingsbeloep = 300)
        every { avkortingService.hentFullfoertAvkorting(gammelBehandling, bruker) } returns avkortingDto(avkortingsbeloep = 200)

        val resultat =
            runBlocking {
                service.beregnOmregning(
                    nyBehandling,
                    oms(Revurderingaarsak.AARLIG_INNTEKTSJUSTERING, fraDato),
                    bruker,
                )
            }

        resultat.kontrolltall?.avkortingFoer shouldBe 200
        resultat.kontrolltall?.avkortingEtter shouldBe 300
        coVerify(exactly = 1) {
            aarligInntektsjusteringService.kopierAarligInntektsjustering(2025, nyBehandling, gammelBehandling, bruker)
        }
        coVerify(exactly = 0) {
            avkortingService.kopierAvkorting(any(), any(), any())
            mottattInntektsjusteringService.opprettAvkortingMedBrukeroppgittInntekt(any(), any())
        }
        verify(exactly = 0) { grunnbeloepService.hentGrunnbeloep(any()) }
    }

    @Test
    fun `mottatt inntektsjustering for omstillingsstoenad bruker inntekten fra bruker`() {
        mockBeregning(gammelSum = 1000, gammelG = 1000, nySum = 1000, nyG = 1000)
        val fraDato = LocalDate.of(2025, Month.MARCH, 1)
        val inntektsjustering = mottattInntektsjustering()
        val forventetRequest =
            MottattInntektsjusteringAvkortigRequest(
                behandlingId = nyBehandling,
                virkningstidspunkt = YearMonth.of(2025, Month.MARCH),
                mottattInntektsjustering = inntektsjustering,
            )
        coEvery {
            mottattInntektsjusteringService.opprettAvkortingMedBrukeroppgittInntekt(forventetRequest, bruker)
        } returns avkorting(avkortingsbeloep = 400, fom = YearMonth.of(2025, Month.MARCH))
        every { avkortingService.hentFullfoertAvkorting(gammelBehandling, bruker) } returns avkortingDto(avkortingsbeloep = 250)

        val resultat =
            runBlocking {
                service.beregnOmregning(
                    nyBehandling,
                    oms(Revurderingaarsak.INNTEKTSENDRING, fraDato, inntektsjustering),
                    bruker,
                )
            }

        resultat.kontrolltall?.avkortingFoer shouldBe 250
        resultat.kontrolltall?.avkortingEtter shouldBe 400
        coVerify(exactly = 1) {
            mottattInntektsjusteringService.opprettAvkortingMedBrukeroppgittInntekt(forventetRequest, bruker)
        }
        coVerify(exactly = 0) {
            avkortingService.kopierAvkorting(any(), any(), any())
            aarligInntektsjusteringService.kopierAarligInntektsjustering(any(), any(), any(), any())
        }
    }

    @Test
    fun `regulering av omstillingsstoenad kopierer avkorting og gir kontrolltall med avkorting foer og etter`() {
        // G 2024 er 124 028 og G 2025 er 130 160. Beløpet er 2,25 G per måned, regulert med omregningsfaktoren.
        mockBeregning(
            gammelSum = 23255,
            gammelG = 124028,
            nySum = 24405,
            nyG = 130160,
            omregningsfaktor = BigDecimal("1.049440"),
        )
        coEvery { avkortingService.kopierAvkorting(nyBehandling, gammelBehandling, bruker) } returns avkorting(avkortingsbeloep = 210)
        every { avkortingService.hentFullfoertAvkorting(gammelBehandling, bruker) } returns avkortingDto(avkortingsbeloep = 200)

        val resultat =
            runBlocking {
                service.beregnOmregning(
                    nyBehandling,
                    oms(Revurderingaarsak.REGULERING, LocalDate.of(2025, Month.MAY, 1)),
                    bruker,
                )
            }

        resultat.kontrolltall shouldBe
            OmregningKontrolltall(
                beloepFoer = 23255,
                beloepEtter = 24405,
                grunnbeloepFoer = 124028,
                grunnbeloepEtter = 130160,
                omregningsfaktor = BigDecimal("1.04945173081058"),
                avkortingFoer = 200,
                avkortingEtter = 210,
            )
        verify(exactly = 1) {
            beregningsGrunnlagService.tilpassOverstyrtBeregningsgrunnlagForRegulering(nyBehandling, bruker)
            grunnbeloepService.hentGrunnbeloep(any())
        }
        coVerify(exactly = 1) { avkortingService.kopierAvkorting(nyBehandling, gammelBehandling, bruker) }
        coVerify(exactly = 0) {
            aarligInntektsjusteringService.kopierAarligInntektsjustering(any(), any(), any(), any())
            mottattInntektsjusteringService.opprettAvkortingMedBrukeroppgittInntekt(any(), any())
        }
    }

    @Test
    fun `vanlig omregning for omstillingsstoenad kopierer avkorting og gir ingen kontrolltall`() {
        mockBeregning(gammelSum = 1000, gammelG = 1000, nySum = 1000, nyG = 1000)
        coEvery { avkortingService.kopierAvkorting(nyBehandling, gammelBehandling, bruker) } returns avkorting(avkortingsbeloep = 200)
        every { avkortingService.hentFullfoertAvkorting(gammelBehandling, bruker) } returns avkortingDto(avkortingsbeloep = 200)

        val resultat =
            runBlocking {
                service.beregnOmregning(
                    nyBehandling,
                    oms(Revurderingaarsak.OMREGNING, LocalDate.of(2025, Month.JANUARY, 1)),
                    bruker,
                )
            }

        resultat.kontrolltall shouldBe null
        coVerify(exactly = 1) { avkortingService.kopierAvkorting(nyBehandling, gammelBehandling, bruker) }
        coVerify(exactly = 0) {
            aarligInntektsjusteringService.kopierAarligInntektsjustering(any(), any(), any(), any())
            mottattInntektsjusteringService.opprettAvkortingMedBrukeroppgittInntekt(any(), any())
        }
        verify(exactly = 0) { beregningsGrunnlagService.tilpassOverstyrtBeregningsgrunnlagForRegulering(any(), any()) }
    }

    private fun reguleringBp(fraDato: LocalDate = LocalDate.of(2024, 1, 1)) =
        OmregningBeregningRequest(
            forrigeBehandlingId = gammelBehandling,
            sakType = SakType.BARNEPENSJON,
            fraDato = fraDato,
            revurderingaarsak = Revurderingaarsak.REGULERING,
        )

    private fun oms(
        revurderingaarsak: Revurderingaarsak,
        fraDato: LocalDate,
        inntektsjustering: MottattInntektsjustering? = null,
    ) = OmregningBeregningRequest(
        forrigeBehandlingId = gammelBehandling,
        sakType = SakType.OMSTILLINGSSTOENAD,
        fraDato = fraDato,
        revurderingaarsak = revurderingaarsak,
        inntektsjustering = inntektsjustering,
    )

    private fun mockBeregning(
        gammelSum: Int,
        gammelG: Int,
        nySum: Int,
        nyG: Int,
        gammelFom: YearMonth = YearMonth.of(2024, Month.MARCH),
        omregningsfaktor: BigDecimal = BigDecimal("1.2"),
    ) {
        every { beregningsGrunnlagService.dupliserBeregningsGrunnlag(nyBehandling, gammelBehandling, bruker) } just runs
        every { beregningsGrunnlagService.tilpassOverstyrtBeregningsgrunnlagForRegulering(nyBehandling, bruker) } just runs
        coEvery { beregningService.opprettBeregning(nyBehandling, bruker) } returns beregning(nyBehandling, nySum, nyG)
        every { beregningService.hentBeregning(gammelBehandling, bruker) } returns
            beregning(gammelBehandling, gammelSum, gammelG, gammelFom)
        every { grunnbeloepService.hentGrunnbeloep(any()) } returns Grunnbeloep(YearMonth.now(), 1000, omregningsfaktor)
    }

    private fun beregning(
        behandlingId: UUID,
        sum: Int,
        g: Int,
        fom: YearMonth = YearMonth.of(2024, Month.MARCH),
    ) = Beregning(
        beregningId = UUID.randomUUID(),
        behandlingId = behandlingId,
        type = Beregningstype.BP,
        beregningsperioder =
            listOf(
                Beregningsperiode(
                    datoFOM = fom,
                    datoTOM = null,
                    utbetaltBeloep = sum,
                    grunnbelop = g,
                    trygdetid = 40,
                ),
            ),
        beregnetDato = Tidspunkt.now(),
        grunnlagMetadata = Metadata(sakId = randomSakId(), versjon = 1L),
        overstyrBeregning = null,
    )

    private fun avkortingDto(
        avkortingsbeloep: Int,
        fom: YearMonth = YearMonth.of(2024, Month.JANUARY),
    ) = AvkortingDto(
        avkortingGrunnlag = emptyList(),
        avkortetYtelse =
            listOf(
                AvkortetYtelseDto(
                    fom = fom,
                    tom = null,
                    ytelseFoerAvkorting = 1000,
                    avkortingsbeloep = avkortingsbeloep,
                    ytelseEtterAvkorting = 1000 - avkortingsbeloep,
                    restanse = 0,
                    sanksjon = null,
                ),
            ),
    )

    private fun avkorting(
        avkortingsbeloep: Int,
        fom: YearMonth = YearMonth.of(2025, Month.JANUARY),
    ) = mockk<Avkorting>().also {
        every { it.toDto(any()) } returns avkortingDto(avkortingsbeloep, fom)
    }

    private fun mottattInntektsjustering() =
        MottattInntektsjustering(
            sak = SakId(123L),
            inntektsjusteringId = UUID.randomUUID(),
            journalpostId = "123",
            mottattDato = LocalDateTime.of(2025, Month.FEBRUARY, 1, 12, 0),
            inntektsaar = 2025,
            arbeidsinntekt = 300000,
            naeringsinntekt = 0,
            afpInntekt = null,
            inntektFraUtland = 0,
            datoForAaGaaAvMedAlderspensjon = null,
        )
}
