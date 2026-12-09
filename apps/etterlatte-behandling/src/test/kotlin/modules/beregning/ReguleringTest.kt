package no.nav.etterlatte.modules.beregning

import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.behandling.sakId1
import no.nav.etterlatte.beregning.grunnlag.BeregningsGrunnlag
import no.nav.etterlatte.beregning.grunnlag.GrunnlagMedPeriode
import no.nav.etterlatte.beregning.grunnlag.InstitusjonsoppholdBeregningsgrunnlag
import no.nav.etterlatte.beregning.grunnlag.Reduksjon
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleService
import no.nav.etterlatte.libs.common.Vedtaksloesning
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.DetaljertBehandling
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.beregning.BeregningsMetode
import no.nav.etterlatte.libs.common.beregning.BeregningsMetodeBeregningsgrunnlag
import no.nav.etterlatte.libs.common.beregning.BeregningsmetodeForAvdoed
import no.nav.etterlatte.libs.common.beregning.Beregningstype
import no.nav.etterlatte.libs.common.grunnlag.Grunnlagsopplysning
import no.nav.etterlatte.libs.common.grunnlag.Opplysning
import no.nav.etterlatte.libs.common.grunnlag.opplysningstyper.Opplysningstype
import no.nav.etterlatte.libs.common.grunnlag.opplysningstyper.SoeskenMedIBeregning
import no.nav.etterlatte.libs.common.person.Folkeregisteridentifikator
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.libs.common.toJsonNode
import no.nav.etterlatte.libs.testdata.behandling.VirkningstidspunktTestData
import no.nav.etterlatte.libs.testdata.grunnlag.AVDOED_FOEDSELSNUMMER
import no.nav.etterlatte.libs.testdata.grunnlag.GrunnlagTestData
import no.nav.etterlatte.modules.beregning.BeregnBarnepensjonService
import no.nav.etterlatte.modules.beregning.BeregnBarnepensjonServiceTest
import no.nav.etterlatte.modules.beregning.BeregningTestKontekst
import no.nav.etterlatte.modules.beregning.anvendttrygdetid.AnvendtTrygdetidRepository
import no.nav.etterlatte.modules.beregning.grunnbeloep.GrunnbeloepRepository.hentGjeldendeGrunnbeloep
import no.nav.etterlatte.modules.beregning.grunnlag.BeregningsGrunnlagService
import no.nav.etterlatte.modules.beregning.regler.MAKS_TRYGDETID
import no.nav.etterlatte.modules.beregning.regler.bruker
import no.nav.etterlatte.modules.beregning.regler.toGrunnlag
import no.nav.etterlatte.modules.grunnlag.GrunnlagService
import no.nav.etterlatte.modules.trygdetid.Trygdetid
import no.nav.etterlatte.modules.trygdetid.TrygdetidService
import no.nav.etterlatte.modules.vilkaarsvurdering.service.VilkaarsvurderingService
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import tools.jackson.databind.JsonNode
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.util.UUID
import kotlin.math.abs

@ExtendWith(BeregningTestKontekst::class)
class ReguleringTest {
    private val vilkaarsvurderingService = mockk<VilkaarsvurderingService>()
    private val grunnlagService = mockk<GrunnlagService>()
    private val beregningsGrunnlagService = mockk<BeregningsGrunnlagService>()
    private val trygdetidService = mockk<TrygdetidService>()
    private val anvendtTrygdetidRepository =
        mockk<AnvendtTrygdetidRepository>().also {
            every { it.lagreAnvendtTrygdetid(any(), any()) } returns 1
        }
    private val featureToggleService =
        mockk<FeatureToggleService>().also {
            every { it.isEnabled(any(), any<Boolean>()) } returns false
        }
    private lateinit var beregnBarnepensjonService: BeregnBarnepensjonService

    @BeforeEach
    fun setup() {
        beregnBarnepensjonService =
            BeregnBarnepensjonService(
                grunnlagService = grunnlagService,
                vilkaarsvurderingService = vilkaarsvurderingService,
                beregningsGrunnlagService = beregningsGrunnlagService,
                trygdetidService = trygdetidService,
                anvendtTrygdetidRepository = anvendtTrygdetidRepository,
                featureToggleService = featureToggleService,
            )
    }

    private fun mockTrygdetid(behandlingId_: UUID): Trygdetid =
        mockk<Trygdetid>().apply {
            every { ident } returns AVDOED_FOEDSELSNUMMER.value
            every { trygdetidGrunnlag } returns emptyList()
            every { opplysninger } returns emptyList()
            every { overstyrtNorskPoengaar } returns null
            every { opplysningerDifferanse } returns mockk()
            every { begrunnelse } returns null
            every { id } returns UUID.randomUUID()
            every { behandlingId } returns behandlingId_
            every { ident } returns AVDOED_FOEDSELSNUMMER.value
            every { beregnetTrygdetid } returns
                mockk {
                    every { resultat } returns
                        mockk {
                            every { samletTrygdetidNorge } returns BeregnBarnepensjonServiceTest.TRYGDETID_40_AAR
                            every { samletTrygdetidTeoretisk } returns BeregnBarnepensjonServiceTest.PRORATA_TRYGDETID_30_AAR
                            every { prorataBroek } returns BeregnBarnepensjonServiceTest.PRORATA_BROEK
                        }
                    every { tidspunkt } returns Tidspunkt.now()
                }
        }

    @Test
    fun `skal regulere barnepensjon foerstegangsbehandling - ingen soesken`() {
        val virk = BeregnBarnepensjonServiceTest.VIRKNINGSTIDSPUNKT_JAN_2023.minusYears(1)
        val behandling = mockBehandling(virk)
        val grunnlag =
            GrunnlagTestData(opplysningsmapAvdoedOverrides = avdoedOverrides(virk.atDay(1).minusDays(20)))
                .hentOpplysningsgrunnlag()

        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag
        coEvery {
            beregningsGrunnlagService.hentBeregningsGrunnlag(
                any(),
            )
        } returns
            barnepensjonBeregningsGrunnlag(
                behandling.id,
                emptyList(),
                BeregnBarnepensjonServiceTest.VIRKNINGSTIDSPUNKT_JAN_2023.minusYears(1),
            )
        coEvery { trygdetidService.hentTrygdetiderIBehandling(any(), any()) } returns listOf(mockTrygdetid(behandling.id))

        runBlocking {
            val beregning22 = beregnBarnepensjonService.beregn(behandling, bruker)

            with(beregning22) {
                beregningId shouldNotBe null
                behandlingId shouldBe behandling.id
                type shouldBe Beregningstype.BP
                beregnetDato shouldNotBe null
                grunnlagMetadata shouldBe grunnlag.metadata
                beregningsperioder.size shouldBeGreaterThanOrEqual 3
                with(beregningsperioder.first()) {
                    utbetaltBeloep shouldBe 3547
                    datoFOM shouldBe behandling.virkningstidspunkt?.dato
                    datoTOM shouldBe YearMonth.of(2022, Month.APRIL)
                    grunnbelop shouldBe
                        hentGjeldendeGrunnbeloep(
                            this.datoFOM,
                        ).grunnbeloep
                    soeskenFlokk shouldBe emptyList()
                    trygdetid shouldBe MAKS_TRYGDETID
                    regelResultat shouldNotBe null
                    regelVersjon shouldNotBe null
                }
            }

            val utbetaltBeloep22 = beregning22.beregningsperioder.first().utbetaltBeloep
            val utbetaltBeloep23 = beregning22.beregningsperioder.get(1).utbetaltBeloep
            val faktorUtbetalt = utbetaltBeloep23.toDouble().div(utbetaltBeloep22)

            val grunnbeloep22 = hentGjeldendeGrunnbeloep(YearMonth.of(2022, Month.JANUARY)).grunnbeloep / 12.0
            val grunnbeloep23 =
                hentGjeldendeGrunnbeloep(BeregnBarnepensjonServiceTest.VIRKNINGSTIDSPUNKT_JAN_2023).grunnbeloep / 12.0
            val faktorGrunnbeloep = grunnbeloep23.toDouble().div(grunnbeloep22)

            Assertions.assertTrue(
                abs(faktorGrunnbeloep - faktorUtbetalt) < 0.0001,
                """Utbetalt 22: $utbetaltBeloep22, utbetalt 23: $utbetaltBeloep23,
                    faktor utbetalt: $faktorUtbetalt,
                    grunnbeløp 22: $grunnbeloep22, grunnbeløp 23: $grunnbeloep23,
                    faktor grunnbeløp: $faktorGrunnbeloep""",
            )
        }
    }

    private fun avdoedOverrides(doedsdato: LocalDate): Map<Opplysningstype, Opplysning<JsonNode>> {
        val kilde = Grunnlagsopplysning.Pdl(Tidspunkt.now(), null, "opplysningsId1")
        val avdoedOverrides =
            doedsdato.toJsonNode().let {
                mapOf(Opplysningstype.DOEDSDATO to Opplysning.Konstant(UUID.randomUUID(), kilde, it))
            }
        return avdoedOverrides
    }

    private fun barnepensjonBeregningsGrunnlag(
        behandlingId: UUID,
        soesken: List<String>,
        virkningstidspunkt: YearMonth = BeregnBarnepensjonServiceTest.VIRKNINGSTIDSPUNKT_JAN_2023,
    ) = BeregningsGrunnlag(
        behandlingId,
        mockk {
            every { ident } returns "Z123456"
            every { tidspunkt } returns Tidspunkt.now()
            every { type } returns ""
        },
        soeskenMedIBeregning =
            listOf(
                GrunnlagMedPeriode(
                    fom = virkningstidspunkt.minusMonths(1).atDay(1),
                    tom = null,
                    data =
                        soesken.map {
                            SoeskenMedIBeregning(
                                Folkeregisteridentifikator.of(it),
                                skalBrukes = true,
                            )
                        },
                ),
            ),
        institusjonsopphold =
            listOf(
                GrunnlagMedPeriode(
                    fom = LocalDate.of(2022, 8, 1),
                    tom = null,
                    data = InstitusjonsoppholdBeregningsgrunnlag(Reduksjon.NEI_KORT_OPPHOLD),
                ),
            ),
        beregningsMetode = BeregningsMetode.NASJONAL.toGrunnlag(),
        beregningsMetodeFlereAvdoede =
            listOf(
                GrunnlagMedPeriode(
                    fom = LocalDate.of(2022, 1, 1),
                    tom = null,
                    data =
                        BeregningsmetodeForAvdoed(
                            AVDOED_FOEDSELSNUMMER.value,
                            BeregningsMetodeBeregningsgrunnlag(
                                beregningsMetode = BeregningsMetode.NASJONAL,
                                begrunnelse = "Beskrivelse",
                            ),
                        ),
                ),
            ),
    )

    private fun mockBehandling(
        virk: YearMonth = BeregnBarnepensjonServiceTest.VIRKNINGSTIDSPUNKT_JAN_2023,
        vedtaksloesning: Vedtaksloesning = Vedtaksloesning.GJENNY,
    ) = mockk<DetaljertBehandling>().apply {
        every { id } returns UUID.randomUUID()
        every { sak } returns sakId1
        every { behandlingType } returns BehandlingType.FØRSTEGANGSBEHANDLING
        every { virkningstidspunkt } returns VirkningstidspunktTestData.virkningstidsunkt(virk)
        every { this@apply.vedtaksloesning } returns vedtaksloesning
        every { revurderingsaarsak } returns Revurderingaarsak.REGULERING
    }
}
