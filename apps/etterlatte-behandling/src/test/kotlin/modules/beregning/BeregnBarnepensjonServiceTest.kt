package no.nav.etterlatte.modules.beregning

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.behandling.sakId1
import no.nav.etterlatte.beregning.grunnlag.BeregningsGrunnlag
import no.nav.etterlatte.beregning.grunnlag.GrunnlagMedPeriode
import no.nav.etterlatte.beregning.grunnlag.InstitusjonsoppholdBeregningsgrunnlag
import no.nav.etterlatte.beregning.grunnlag.Reduksjon
import no.nav.etterlatte.beregning.grunnlag.TomVerdi
import no.nav.etterlatte.beregning.grunnlag.Vedtaksperiode
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleService
import no.nav.etterlatte.libs.common.IntBroek
import no.nav.etterlatte.libs.common.Regelverk
import no.nav.etterlatte.libs.common.Vedtaksloesning
import no.nav.etterlatte.libs.common.behandling.AnnenForelder
import no.nav.etterlatte.libs.common.behandling.AnnenForelder.AnnenForelderVurdering.KUN_EN_REGISTRERT_JURIDISK_FORELDER
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.DetaljertBehandling
import no.nav.etterlatte.libs.common.beregning.BeregningsMetode
import no.nav.etterlatte.libs.common.beregning.BeregningsMetodeBeregningsgrunnlag
import no.nav.etterlatte.libs.common.beregning.BeregningsmetodeForAvdoed
import no.nav.etterlatte.libs.common.beregning.Beregningstype
import no.nav.etterlatte.libs.common.feilhaandtering.InternfeilException
import no.nav.etterlatte.libs.common.grunnlag.Grunnlag
import no.nav.etterlatte.libs.common.grunnlag.Grunnlagsdata
import no.nav.etterlatte.libs.common.grunnlag.Grunnlagsopplysning
import no.nav.etterlatte.libs.common.grunnlag.Opplysning
import no.nav.etterlatte.libs.common.grunnlag.opplysningstyper.Opplysningstype
import no.nav.etterlatte.libs.common.grunnlag.opplysningstyper.SoeskenMedIBeregning
import no.nav.etterlatte.libs.common.objectMapper
import no.nav.etterlatte.libs.common.person.Folkeregisteridentifikator
import no.nav.etterlatte.libs.common.person.PersonRolle.AVDOED
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.libs.common.toJsonNode
import no.nav.etterlatte.libs.common.trygdetid.DetaljertBeregnetTrygdetidResultat
import no.nav.etterlatte.libs.common.trygdetid.GrunnlagOpplysningerDto
import no.nav.etterlatte.libs.common.trygdetid.OpplysningerDifferanse
import no.nav.etterlatte.libs.common.trygdetid.UKJENT_AVDOED
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingUtfall
import no.nav.etterlatte.libs.testdata.behandling.VirkningstidspunktTestData
import no.nav.etterlatte.libs.testdata.grunnlag.AVDOED2_FOEDSELSNUMMER
import no.nav.etterlatte.libs.testdata.grunnlag.AVDOED_FOEDSELSNUMMER
import no.nav.etterlatte.libs.testdata.grunnlag.GrunnlagTestData
import no.nav.etterlatte.libs.testdata.grunnlag.HELSOESKEN2_FOEDSELSNUMMER
import no.nav.etterlatte.libs.testdata.grunnlag.HELSOESKEN_FOEDSELSNUMMER
import no.nav.etterlatte.modules.beregning.BeregningTestKontekst
import no.nav.etterlatte.modules.beregning.anvendttrygdetid.AnvendtTrygdetidRepository
import no.nav.etterlatte.modules.beregning.grunnbeloep.GrunnbeloepRepository
import no.nav.etterlatte.modules.beregning.grunnlag.BeregningsGrunnlagService
import no.nav.etterlatte.modules.beregning.regler.MAKS_TRYGDETID
import no.nav.etterlatte.modules.beregning.regler.barnepensjon.BP_2024_DATO
import no.nav.etterlatte.modules.beregning.regler.bruker
import no.nav.etterlatte.modules.beregning.regler.toGrunnlag
import no.nav.etterlatte.modules.grunnlag.GrunnlagService
import no.nav.etterlatte.modules.trygdetid.DetaljertBeregnetTrygdetid
import no.nav.etterlatte.modules.trygdetid.Trygdetid
import no.nav.etterlatte.modules.trygdetid.TrygdetidService
import no.nav.etterlatte.modules.vilkaarsvurdering.service.VilkaarsvurderingService
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import tools.jackson.databind.JsonNode
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.util.UUID
import java.util.UUID.randomUUID

@ExtendWith(BeregningTestKontekst::class)
internal class BeregnBarnepensjonServiceTest {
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
    private val periodensSisteDato = LocalDate.of(2024, Month.APRIL, 30)

    private fun beregnBarnepensjonService() =
        BeregnBarnepensjonService(
            grunnlagService = grunnlagService,
            vilkaarsvurderingService = vilkaarsvurderingService,
            beregningsGrunnlagService = beregningsGrunnlagService,
            trygdetidService = trygdetidService,
            anvendtTrygdetidRepository = anvendtTrygdetidRepository,
            featureToggleService = featureToggleService,
        )

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `skal gi internfeil naar opplysningsgrunnlag eller vilkaarsvurdering mangler`(manglerGrunnlag: Boolean) =
        runBlocking<Unit> {
            val behandling = mockBehandling(BehandlingType.REVURDERING)
            every { grunnlagService.hentOpplysningsgrunnlag(behandling.id) } returns
                if (manglerGrunnlag) null else GrunnlagTestData().hentOpplysningsgrunnlag()
            every { beregningsGrunnlagService.hentBeregningsGrunnlag(behandling.id) } returns
                barnepensjonBeregningsGrunnlag(behandling.id, emptyList())
            coEvery { trygdetidService.hentTrygdetiderIBehandling(behandling.id, bruker) } returns listOf(mockTrygdetid(behandling.id))
            every { vilkaarsvurderingService.hentVilkaarsvurderingDto(behandling.id) } returns null

            val feil =
                assertThrows<InternfeilException> {
                    beregnBarnepensjonService().beregn(behandling, bruker)
                }

            feil.somJsonRespons().status shouldBe 500
            feil.detail shouldBe
                if (manglerGrunnlag) {
                    "Mangler opplysningsgrunnlag for behandlingId=${behandling.id}"
                } else {
                    "Mangler vilkårsvurdering for behandlingId=${behandling.id}"
                }
            verify(exactly = 0) { anvendtTrygdetidRepository.lagreAnvendtTrygdetid(any(), any()) }
        }

    @Test
    fun `skal kaste feil hvis beregningsgrunnlag hentet er på en annen behandling`() {
        val behandling = mockBehandling(BehandlingType.REVURDERING)
        val grunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag
        coEvery {
            beregningsGrunnlagService.hentBeregningsGrunnlag(
                any(),
            )
        } returns
            barnepensjonBeregningsGrunnlag(
                randomUUID(),
                emptyList(),
            )

        assertThrows<BeregningsgrunnlagMangler> {
            runBlocking {
                beregnBarnepensjonService().beregn(behandling, bruker)
            }
        }
    }

    @Test
    fun `skal beregne barnepensjon foerstegangsbehandling - ingen soesken - nasjonal`() {
        val behandling = mockBehandling(BehandlingType.FØRSTEGANGSBEHANDLING)
        val grunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()

        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag
        coEvery {
            beregningsGrunnlagService.hentBeregningsGrunnlag(
                any(),
            )
        } returns barnepensjonBeregningsGrunnlag(behandling.id, emptyList())
        coEvery { trygdetidService.hentTrygdetiderIBehandling(any(), any()) } returns listOf(mockTrygdetid(behandling.id))

        runBlocking {
            val beregning = beregnBarnepensjonService().beregn(behandling, bruker)

            with(beregning) {
                beregningId shouldNotBe null
                behandlingId shouldBe behandling.id
                type shouldBe Beregningstype.BP
                beregnetDato shouldNotBe null
                grunnlagMetadata shouldBe grunnlag.metadata
                beregningsperioder.size shouldBeGreaterThanOrEqual 3
                with(beregningsperioder.first()) {
                    utbetaltBeloep shouldBe BP_BELOEP_INGEN_SOESKEN_JAN_23
                    datoFOM shouldBe behandling.virkningstidspunkt?.dato
                    datoTOM shouldBe YearMonth.of(2023, Month.APRIL)
                    soeskenFlokk shouldBe emptyList()
                    trygdetid shouldBe MAKS_TRYGDETID
                    regelResultat shouldNotBe null
                    regelVersjon shouldNotBe null
                    regelverk shouldBe Regelverk.REGELVERK_TOM_DES_2023
                }
                with(beregningsperioder[1]) {
                    datoFOM shouldBe YearMonth.of(2023, Month.MAY)
                    utbetaltBeloep shouldBe BP_BELOEP_INGEN_SOESKEN_MAI_23
                    datoTOM shouldBe YearMonth.of(2023, Month.DECEMBER)
                }
                with(beregningsperioder[2]) {
                    datoFOM shouldBe YearMonth.of(2024, Month.JANUARY)
                    utbetaltBeloep shouldBe BP_BELOEP_NYTT_REGELVERK_EN_DOED_FORELDER
                    datoTOM shouldBe YearMonth.of(2024, Month.APRIL)
                }

                // Videre perioder gjenspeiler G-endringer
                beregningsperioder.drop(3).map { it.datoFOM } shouldContainExactly
                    GrunnbeloepRepository.historiskeGrunnbeloep
                        .filter { it.dato > YearMonth.of(2023, Month.DECEMBER) }
                        .map { it.dato }
                        .reversed()
                beregningsperioder.last().datoTOM shouldBe null

                beregningsperioder.filter { p -> BP_2024_DATO.equals(p.datoFOM) } shouldBe emptyList()
                beregningsperioder.filter { p -> p.datoTOM == null }.size shouldBe 1
            }
        }
    }

    @Test
    fun `skal beregne barnepensjon foerstegangsbehandling - ingen soesken - prorata`() {
        val behandling = mockBehandling(BehandlingType.FØRSTEGANGSBEHANDLING)
        val grunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()

        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag
        coEvery {
            beregningsGrunnlagService.hentBeregningsGrunnlag(
                any(),
            )
        } returns barnepensjonBeregningsGrunnlag(behandling.id, emptyList(), BeregningsMetode.PRORATA)
        coEvery { trygdetidService.hentTrygdetiderIBehandling(any(), any()) } returns listOf(mockTrygdetid(behandling.id))

        runBlocking {
            val beregning = beregnBarnepensjonService().beregn(behandling, bruker)

            with(beregning) {
                beregningId shouldNotBe null
                behandlingId shouldBe behandling.id
                type shouldBe Beregningstype.BP
                beregnetDato shouldNotBe null
                grunnlagMetadata shouldBe grunnlag.metadata
                beregningsperioder.size shouldBeGreaterThanOrEqual 2
                with(beregningsperioder.first()) {
                    utbetaltBeloep shouldBe BP_BELOEP_INGEN_SOESKEN_JAN_23_PRORATA
                    datoFOM shouldBe behandling.virkningstidspunkt?.dato
                    datoTOM shouldBe YearMonth.of(2023, Month.APRIL)
                    soeskenFlokk shouldBe emptyList()
                    trygdetid shouldBe PRORATA_TRYGDETID_30_AAR / 2
                    regelResultat shouldNotBe null
                    regelVersjon shouldNotBe null
                    regelverk shouldBe Regelverk.REGELVERK_TOM_DES_2023
                }
                beregningsperioder.filter { p -> BP_2024_DATO.equals(p.datoFOM) } shouldBe emptyList()
            }
        }
    }

    @Test
    fun `skal beregne barnepensjon foerstegangsbehandling - ingen soesken - best`() {
        val behandling = mockBehandling(BehandlingType.FØRSTEGANGSBEHANDLING)
        val grunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()

        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag
        coEvery {
            beregningsGrunnlagService.hentBeregningsGrunnlag(
                any(),
            )
        } returns barnepensjonBeregningsGrunnlag(behandling.id, emptyList(), BeregningsMetode.BEST)
        coEvery { trygdetidService.hentTrygdetiderIBehandling(any(), any()) } returns listOf(mockTrygdetid(behandling.id))

        runBlocking {
            val beregning = beregnBarnepensjonService().beregn(behandling, bruker)

            with(beregning) {
                beregningId shouldNotBe null
                behandlingId shouldBe behandling.id
                type shouldBe Beregningstype.BP
                beregnetDato shouldNotBe null
                grunnlagMetadata shouldBe grunnlag.metadata
                beregningsperioder.size shouldBeGreaterThanOrEqual 2
                with(beregningsperioder.first()) {
                    utbetaltBeloep shouldBe BP_BELOEP_INGEN_SOESKEN_JAN_23
                    datoFOM shouldBe behandling.virkningstidspunkt?.dato
                    datoTOM shouldBe YearMonth.of(2023, Month.APRIL)
                    soeskenFlokk shouldBe emptyList()
                    trygdetid shouldBe MAKS_TRYGDETID
                    regelResultat shouldNotBe null
                    regelVersjon shouldNotBe null
                    regelverk shouldBe Regelverk.REGELVERK_TOM_DES_2023
                }
                beregningsperioder.filter { p -> BP_2024_DATO.equals(p.datoFOM) } shouldBe emptyList()
            }
        }
    }

    @Test
    fun `skal beregne barnepensjon foerstegangsbehandling - ett soesken`() {
        val behandling = mockBehandling(BehandlingType.FØRSTEGANGSBEHANDLING)
        val grunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()

        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag
        coEvery {
            beregningsGrunnlagService.hentBeregningsGrunnlag(
                any(),
            )
        } returns barnepensjonBeregningsGrunnlag(behandling.id, listOf(HELSOESKEN_FOEDSELSNUMMER))
        coEvery { trygdetidService.hentTrygdetiderIBehandling(any(), any()) } returns listOf(mockTrygdetid(behandling.id))

        runBlocking {
            val beregning = beregnBarnepensjonService().beregn(behandling, bruker)

            with(beregning) {
                beregningId shouldNotBe null
                behandlingId shouldBe behandling.id
                type shouldBe Beregningstype.BP
                beregnetDato shouldNotBe null
                grunnlagMetadata shouldBe grunnlag.metadata
                beregningsperioder.size shouldBeGreaterThanOrEqual 2
                with(beregningsperioder.first()) {
                    utbetaltBeloep shouldBe BP_BELOEP_ETT_SOESKEN_JAN_23
                    datoFOM shouldBe behandling.virkningstidspunkt?.dato
                    datoTOM shouldBe YearMonth.of(2023, Month.APRIL)
                    soeskenFlokk shouldBe listOf(HELSOESKEN_FOEDSELSNUMMER.value)
                    trygdetid shouldBe MAKS_TRYGDETID
                }
            }
        }
    }

    @Test
    fun `skal beregne barnepensjon foerstegangsbehandling - to soesken`() {
        val behandling = mockBehandling(BehandlingType.FØRSTEGANGSBEHANDLING)
        val grunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()

        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag
        coEvery {
            beregningsGrunnlagService.hentBeregningsGrunnlag(
                any(),
            )
        } returns
            barnepensjonBeregningsGrunnlag(
                behandling.id,
                listOf(HELSOESKEN_FOEDSELSNUMMER, HELSOESKEN2_FOEDSELSNUMMER),
            )
        coEvery { trygdetidService.hentTrygdetiderIBehandling(any(), any()) } returns listOf(mockTrygdetid(behandling.id))

        runBlocking {
            val beregning = beregnBarnepensjonService().beregn(behandling, bruker)

            with(beregning) {
                beregningId shouldNotBe null
                behandlingId shouldBe behandling.id
                type shouldBe Beregningstype.BP
                beregnetDato shouldNotBe null
                grunnlagMetadata shouldBe grunnlag.metadata
                beregningsperioder.size shouldBeGreaterThanOrEqual 2
                with(beregningsperioder.first()) {
                    utbetaltBeloep shouldBe BP_BELOEP_TO_SOESKEN_JAN_23
                    datoFOM shouldBe behandling.virkningstidspunkt?.dato
                    datoTOM shouldBe YearMonth.of(2023, Month.APRIL)
                    soeskenFlokk shouldBe listOf(HELSOESKEN_FOEDSELSNUMMER.value, HELSOESKEN2_FOEDSELSNUMMER.value)
                    trygdetid shouldBe MAKS_TRYGDETID
                }
            }
        }
    }

    @Test
    fun `skal beregne barnepensjon revurdering - ingen soesken`() {
        val behandling = mockBehandling(BehandlingType.REVURDERING)
        val grunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()

        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag
        coEvery {
            beregningsGrunnlagService.hentBeregningsGrunnlag(
                any(),
            )
        } returns barnepensjonBeregningsGrunnlag(behandling.id, emptyList())
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns
            mockk {
                every { resultat?.utfall } returns VilkaarsvurderingUtfall.OPPFYLT
            }
        coEvery { trygdetidService.hentTrygdetiderIBehandling(any(), any()) } returns listOf(mockTrygdetid(behandling.id))

        runBlocking {
            val beregning = beregnBarnepensjonService().beregn(behandling, bruker)

            with(beregning) {
                beregningId shouldNotBe null
                behandlingId shouldBe behandling.id
                type shouldBe Beregningstype.BP
                beregnetDato shouldNotBe null
                grunnlagMetadata shouldBe grunnlag.metadata
                beregningsperioder.size shouldBeGreaterThanOrEqual 2
                with(beregningsperioder.first()) {
                    utbetaltBeloep shouldBe BP_BELOEP_INGEN_SOESKEN_JAN_23
                    datoFOM shouldBe behandling.virkningstidspunkt?.dato
                    datoTOM shouldBe YearMonth.of(2023, Month.APRIL)
                    soeskenFlokk shouldBe emptyList()
                    trygdetid shouldBe MAKS_TRYGDETID
                }
            }
        }
    }

    @Test
    fun `Kaster feil hvis beregningsgrunnlag mangler`() {
        val behandling = mockBehandling(BehandlingType.REVURDERING)
        val grunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()

        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag
        coEvery {
            beregningsGrunnlagService.hentBeregningsGrunnlag(
                any(),
            )
        } returns null

        runBlocking {
            assertThrows<BeregningsgrunnlagMangler> {
                beregnBarnepensjonService().beregn(behandling, bruker)
            }
        }
    }

    @Test
    fun `skal opphoere ved revurdering og vilkaarsvurdering ikke oppfylt`() {
        val behandling = mockBehandling(BehandlingType.REVURDERING)
        val grunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()

        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag
        coEvery {
            beregningsGrunnlagService.hentBeregningsGrunnlag(
                any(),
            )
        } returns barnepensjonBeregningsGrunnlag(behandling.id, emptyList())
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns
            mockk {
                every { resultat?.utfall } returns VilkaarsvurderingUtfall.IKKE_OPPFYLT
            }
        coEvery { trygdetidService.hentTrygdetiderIBehandling(any(), any()) } returns listOf(mockTrygdetid(behandling.id))

        runBlocking {
            val beregning = beregnBarnepensjonService().beregn(behandling, bruker)

            with(beregning) {
                beregningId shouldNotBe null
                behandlingId shouldBe behandling.id
                type shouldBe Beregningstype.BP
                beregnetDato shouldNotBe null
                grunnlagMetadata shouldBe grunnlag.metadata
                beregningsperioder.size shouldBeGreaterThanOrEqual 1
                with(beregningsperioder.first()) {
                    utbetaltBeloep shouldBe 0
                    datoFOM shouldBe behandling.virkningstidspunkt?.dato
                    datoTOM shouldBe null
                    soeskenFlokk shouldBe null
                    trygdetid shouldBe 0
                }
            }
        }
    }

    @Test
    fun `skal beregne barnepensjon foerstegangsbehandling - ett soesken - med nytt regelverk`() {
        val behandling = mockBehandling(BehandlingType.FØRSTEGANGSBEHANDLING)
        val grunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()

        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag
        coEvery {
            beregningsGrunnlagService.hentBeregningsGrunnlag(
                any(),
            )
        } returns
            beregningsGrunnlagMedSoesken(
                behandling.id,
                Triple(
                    YearMonth.of(2023, 1),
                    YearMonth.of(2023, 3),
                    listOf(HELSOESKEN_FOEDSELSNUMMER.value, HELSOESKEN2_FOEDSELSNUMMER.value),
                ),
                Triple(YearMonth.of(2023, 4), null, listOf(HELSOESKEN_FOEDSELSNUMMER.value)),
            )
        coEvery { trygdetidService.hentTrygdetiderIBehandling(any(), any()) } returns listOf(mockTrygdetid(behandling.id))

        runBlocking {
            val beregning = beregnBarnepensjonService().beregn(behandling, bruker)

            with(beregning) {
                beregningId shouldNotBe null
                behandlingId shouldBe behandling.id
                type shouldBe Beregningstype.BP
                beregnetDato shouldNotBe null
                grunnlagMetadata shouldBe grunnlag.metadata
                beregningsperioder.size shouldBeGreaterThanOrEqual 3
                with(beregningsperioder.first()) {
                    utbetaltBeloep shouldBe BP_BELOEP_TO_SOESKEN_JAN_23
                    datoFOM shouldBe behandling.virkningstidspunkt?.dato
                    datoTOM shouldBe YearMonth.of(2023, Month.MARCH)
                    soeskenFlokk shouldBe listOf(HELSOESKEN_FOEDSELSNUMMER.value, HELSOESKEN2_FOEDSELSNUMMER.value)
                    trygdetid shouldBe MAKS_TRYGDETID
                    regelResultat shouldNotBe null
                    regelVersjon shouldNotBe null
                    regelverk shouldBe Regelverk.REGELVERK_TOM_DES_2023
                }
                with(beregningsperioder.single { p -> YearMonth.of(2023, 4).equals(p.datoFOM) }) {
                    utbetaltBeloep shouldBe BP_BELOEP_ETT_SOESKEN_JAN_23
                    regelverk shouldBe Regelverk.REGELVERK_TOM_DES_2023
                }
                with(beregningsperioder.single { p -> YearMonth.of(2023, 5).equals(p.datoFOM) }) {
                    utbetaltBeloep shouldBe BP_BELOEP_ETT_SOESKEN_MAI_23
                    regelverk shouldBe Regelverk.REGELVERK_TOM_DES_2023
                }
                with(beregningsperioder.single { p -> YearMonth.of(2024, 1).equals(p.datoFOM) }) {
                    utbetaltBeloep shouldBe BP_BELOEP_NYTT_REGELVERK_EN_DOED_FORELDER
                    regelverk shouldBe Regelverk.REGELVERK_FOM_JAN_2024
                }
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("flereAvdoedeGrunnlag")
    fun `skal beregne barnepensjon foerstegangsbehandling - med flere avdoede foreldre og nytt regelverk`(
        beskrivelse: String,
        grunnlagFom1: LocalDate,
        grunnlagTom1: LocalDate?,
        grunnlagBeregningsMetode1: BeregningsMetode,
        grunnlagFom2: LocalDate,
        grunnlagTom2: LocalDate?,
        grunnlagBeregningsMetode2: BeregningsMetode,
        forventetUtbetalt: Int,
    ) {
        val behandling = mockBehandling(BehandlingType.FØRSTEGANGSBEHANDLING)
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns
            grunnlagMedEkstraAvdoedForelder(LocalDate.of(2023, 11, 12))
        coEvery {
            beregningsGrunnlagService.hentBeregningsGrunnlag(
                any(),
            )
        } returns
            barnepensjonBeregningsGrunnlag(
                behandling.id,
                emptyList(),
                institusjonsoppholdBeregningsgrunnlag = emptyList(),
                avdoedeBeregningmetode =
                    listOf(
                        GrunnlagMedPeriode(
                            fom = grunnlagFom1,
                            tom = grunnlagTom1,
                            data =
                                BeregningsmetodeForAvdoed(
                                    AVDOED_FOEDSELSNUMMER.value,
                                    BeregningsMetodeBeregningsgrunnlag(
                                        beregningsMetode = grunnlagBeregningsMetode1,
                                        begrunnelse = "Beskrivelse",
                                    ),
                                ),
                        ),
                        GrunnlagMedPeriode(
                            fom = grunnlagFom2,
                            tom = grunnlagTom2,
                            data =
                                BeregningsmetodeForAvdoed(
                                    AVDOED2_FOEDSELSNUMMER.value,
                                    BeregningsMetodeBeregningsgrunnlag(
                                        beregningsMetode = grunnlagBeregningsMetode2,
                                        begrunnelse = "Beskrivelse",
                                    ),
                                ),
                        ),
                    ),
            )
        coEvery {
            trygdetidService.hentTrygdetiderIBehandling(any(), any())
        } returns listOf(mockTrygdetid(behandling.id), mockTrygdetid(behandling.id, fnr = AVDOED2_FOEDSELSNUMMER.value))

        runBlocking {
            val beregning = beregnBarnepensjonService().beregn(behandling, bruker, periodensSisteDato)
            beregning.beregningsperioder.size shouldBeGreaterThanOrEqual 3

            with(beregning.beregningsperioder[0]) {
                datoFOM shouldBe YearMonth.of(2023, 1)
                datoTOM shouldBe YearMonth.of(2023, 4)
                avdoedeForeldre shouldBe null
                kunEnJuridiskForelder shouldBe false
            }
            with(beregning.beregningsperioder[1]) {
                datoFOM shouldBe YearMonth.of(2023, 5)
                datoTOM shouldBe YearMonth.of(2023, 12)
                avdoedeForeldre shouldBe null
                kunEnJuridiskForelder shouldBe false
            }
            with(beregning.beregningsperioder[2]) {
                datoFOM shouldBe YearMonth.of(2024, 1)
                datoTOM shouldBe YearMonth.of(2024, 4)
                utbetaltBeloep shouldBe forventetUtbetalt
                avdoedeForeldre shouldBe listOf(AVDOED_FOEDSELSNUMMER.value, AVDOED2_FOEDSELSNUMMER.value)
                kunEnJuridiskForelder shouldBe false
            }
        }
    }

    @Test
    fun `beregne foerstegangsbehandling med ukjent avdoed - NYTT REGELVERK`() {
        val behandling = mockBehandling(BehandlingType.FØRSTEGANGSBEHANDLING, virk = YearMonth.of(2024, Month.JANUARY))
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns GrunnlagTestData().hentGrunnlagMedUkjentAvdoed()

        coEvery {
            beregningsGrunnlagService.hentBeregningsGrunnlag(
                any(),
            )
        } returns
            barnepensjonBeregningsGrunnlag(
                behandling.id,
                emptyList(),
                beregningsMetode = BeregningsMetode.BEST,
                virk = YearMonth.of(2024, Month.JANUARY).atDay(1),
                avdoedeBeregningmetode =
                    listOf(
                        GrunnlagMedPeriode(
                            fom = LocalDate.of(2023, 1, 1),
                            tom = null,
                            data =
                                BeregningsmetodeForAvdoed(
                                    UKJENT_AVDOED,
                                    BeregningsMetodeBeregningsgrunnlag(
                                        beregningsMetode = BeregningsMetode.BEST,
                                        begrunnelse = "Beskrivelse",
                                    ),
                                ),
                        ),
                    ),
            )

        coEvery { trygdetidService.hentTrygdetiderIBehandling(any(), any()) } returns
            listOf(
                Trygdetid(
                    randomUUID(),
                    ident = UKJENT_AVDOED,
                    behandlingId = behandling.id,
                    sakId = behandling.sak,
                    yrkesskade = false,
                    beregnetTrygdetid =
                        DetaljertBeregnetTrygdetid(
                            resultat = DetaljertBeregnetTrygdetidResultat.fraSamletTrygdetidProrata(40, null),
                            tidspunkt = Tidspunkt.now(),
                            regelResultat = objectMapper.createObjectNode(),
                        ),
                    trygdetidGrunnlag = emptyList(),
                    opplysninger = emptyList(),
                    overstyrtNorskPoengaar = null,
                    opplysningerDifferanse = OpplysningerDifferanse(false, mockk<GrunnlagOpplysningerDto>()),
                    begrunnelse = null,
                ),
            )

        runBlocking {
            val beregning = beregnBarnepensjonService().beregn(behandling, bruker, periodensSisteDato)
            beregning.beregningsperioder.size shouldBeGreaterThanOrEqual 1

            with(beregning.beregningsperioder[0]) {
                datoFOM shouldBe YearMonth.of(2024, 1)
                datoTOM shouldBe YearMonth.of(2024, 4)
                utbetaltBeloep shouldBe GRUNNBELOEP_MAI_23
                kunEnJuridiskForelder shouldBe false
                harForeldreloessats shouldBe false
            }
        }
    }

    @Test
    fun `beregne foerstegangsbehandling med to avdoede foreldre, ignorere inst med NEI_KORT_OPPHOLD - NYTT REGELVERK`() {
        val behandling = mockBehandling(BehandlingType.FØRSTEGANGSBEHANDLING, virk = YearMonth.of(2024, Month.JANUARY))
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns
            grunnlagMedEkstraAvdoedForelder(LocalDate.of(2024, 1, 12))

        coEvery {
            beregningsGrunnlagService.hentBeregningsGrunnlag(
                any(),
            )
        } returns
            barnepensjonBeregningsGrunnlag(
                behandling.id,
                emptyList(),
                institusjonsoppholdBeregningsgrunnlag = defaultInstitusjonsopphold(),
                beregningsMetode = BeregningsMetode.BEST,
                virk = YearMonth.of(2024, Month.JANUARY).atDay(1),
                avdoedeBeregningmetode =
                    listOf(
                        GrunnlagMedPeriode(
                            fom = LocalDate.of(2024, 1, 1),
                            tom = null,
                            data =
                                BeregningsmetodeForAvdoed(
                                    AVDOED_FOEDSELSNUMMER.value,
                                    BeregningsMetodeBeregningsgrunnlag(
                                        beregningsMetode = BeregningsMetode.BEST,
                                        begrunnelse = "Beskrivelse",
                                    ),
                                ),
                        ),
                        GrunnlagMedPeriode(
                            fom = LocalDate.of(2024, 1, 1),
                            tom = null,
                            data =
                                BeregningsmetodeForAvdoed(
                                    AVDOED2_FOEDSELSNUMMER.value,
                                    BeregningsMetodeBeregningsgrunnlag(
                                        beregningsMetode = BeregningsMetode.BEST,
                                        begrunnelse = "Beskrivelse",
                                    ),
                                ),
                        ),
                    ),
            )

        coEvery { trygdetidService.hentTrygdetiderIBehandling(any(), any()) } returns
            listOf(
                Trygdetid(
                    randomUUID(),
                    ident = UKJENT_AVDOED,
                    behandlingId = behandling.id,
                    sakId = behandling.sak,
                    yrkesskade = false,
                    beregnetTrygdetid =
                        DetaljertBeregnetTrygdetid(
                            resultat = DetaljertBeregnetTrygdetidResultat.fraSamletTrygdetidProrata(40, null),
                            tidspunkt = Tidspunkt.now(),
                            regelResultat = objectMapper.createObjectNode(),
                        ),
                    trygdetidGrunnlag = emptyList(),
                    opplysninger = emptyList(),
                    overstyrtNorskPoengaar = null,
                    opplysningerDifferanse = OpplysningerDifferanse(false, mockk<GrunnlagOpplysningerDto>()),
                    begrunnelse = null,
                ),
            )
        coEvery {
            trygdetidService.hentTrygdetiderIBehandling(any(), any())
        } returns listOf(mockTrygdetid(behandling.id), mockTrygdetid(behandling.id, fnr = AVDOED2_FOEDSELSNUMMER.value))

        runBlocking {
            val beregning = beregnBarnepensjonService().beregn(behandling, bruker, periodensSisteDato)
            beregning.beregningsperioder.size shouldBeGreaterThanOrEqual 1

            with(beregning.beregningsperioder[0]) {
                utbetaltBeloep shouldBe BP_BELOEP_NYTT_REGELVERK_TO_DOEDE_FORELDRE
            }
        }
    }

    @Test
    fun `beregne foerstegangsbehandling med flere avdoed og foreldreloes flag tar foerst trygdetid - gammelt regelverk`() {
        val behandling = mockBehandling(BehandlingType.FØRSTEGANGSBEHANDLING)
        val grunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()

        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag
        coEvery {
            beregningsGrunnlagService.hentBeregningsGrunnlag(
                any(),
            )
        } returns barnepensjonBeregningsGrunnlag(behandling.id, emptyList())
        coEvery {
            trygdetidService.hentTrygdetiderIBehandling(
                any(),
                any(),
            )
        } returns listOf(mockTrygdetid(behandling.id), mockTrygdetid(behandling.id, 20))

        runBlocking {
            val beregning = beregnBarnepensjonService().beregn(behandling, bruker)

            with(beregning) {
                beregningId shouldNotBe null
                behandlingId shouldBe behandling.id
                type shouldBe Beregningstype.BP
                beregnetDato shouldNotBe null
                grunnlagMetadata shouldBe grunnlag.metadata
                beregningsperioder.size shouldBeGreaterThanOrEqual 2
                with(beregningsperioder.first()) {
                    utbetaltBeloep shouldBe BP_BELOEP_INGEN_SOESKEN_JAN_23
                    datoFOM shouldBe behandling.virkningstidspunkt?.dato
                    datoTOM shouldBe YearMonth.of(2023, Month.APRIL)
                    soeskenFlokk shouldBe emptyList()
                    trygdetid shouldBe MAKS_TRYGDETID
                    regelResultat shouldNotBe null
                    regelVersjon shouldNotBe null
                }
                beregningsperioder.filter { p -> BP_2024_DATO.equals(p.datoFOM) } shouldBe emptyList()
            }
        }
    }

    @Test
    fun `beregne foerstegangsbehandling med en avdoed og kun en juridisk forelder gir foreldreloessats - nytt regelverk`() {
        val virk = YearMonth.of(2024, Month.JANUARY)
        val datoAdopsjon = YearMonth.of(2024, Month.MARCH).atEndOfMonth()
        val behandling = mockBehandling(BehandlingType.FØRSTEGANGSBEHANDLING, virk = virk)
        val grunnlag =
            GrunnlagTestData(annenForelder = AnnenForelder(KUN_EN_REGISTRERT_JURIDISK_FORELDER))
                .hentOpplysningsgrunnlag()

        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag
        coEvery {
            beregningsGrunnlagService.hentBeregningsGrunnlag(
                any(),
            )
        } returns
            barnepensjonBeregningsGrunnlag(
                behandlingId = behandling.id,
                soesken = emptyList(),
                kunEnJuridiskForelder = GrunnlagMedPeriode(TomVerdi, virk.atDay(1), datoAdopsjon),
            )
        coEvery {
            trygdetidService.hentTrygdetiderIBehandling(
                any(),
                any(),
            )
        } returns listOf(mockTrygdetid(behandling.id))

        runBlocking {
            val beregning = beregnBarnepensjonService().beregn(behandling, bruker)

            with(beregning) {
                beregningId shouldNotBe null
                behandlingId shouldBe behandling.id
                type shouldBe Beregningstype.BP
                beregnetDato shouldNotBe null
                grunnlagMetadata shouldBe grunnlag.metadata
                beregningsperioder.size shouldBeGreaterThanOrEqual 2
                with(beregningsperioder[0]) {
                    utbetaltBeloep shouldBe BP_BELOEP_NYTT_REGELVERK_TO_DOEDE_FORELDRE
                    datoFOM shouldBe behandling.virkningstidspunkt?.dato
                    datoTOM shouldBe YearMonth.of(2024, Month.MARCH)
                    soeskenFlokk shouldBe emptyList()
                    trygdetid shouldBe MAKS_TRYGDETID
                    regelResultat shouldNotBe null
                    regelVersjon shouldNotBe null
                    avdoedeForeldre shouldBe listOf(AVDOED_FOEDSELSNUMMER.value)
                    kunEnJuridiskForelder shouldBe true
                    harForeldreloessats shouldBe true
                }
                with(beregningsperioder[1]) {
                    utbetaltBeloep shouldBe BP_BELOEP_NYTT_REGELVERK_EN_DOED_FORELDER
                    datoFOM shouldBe YearMonth.of(2024, Month.APRIL)
                    datoTOM shouldBe YearMonth.of(2024, Month.APRIL)
                    soeskenFlokk shouldBe emptyList()
                    trygdetid shouldBe MAKS_TRYGDETID
                    regelResultat shouldNotBe null
                    regelVersjon shouldNotBe null
                    avdoedeForeldre shouldBe listOf(AVDOED_FOEDSELSNUMMER.value)
                    kunEnJuridiskForelder shouldBe false
                    harForeldreloessats shouldBe false
                }
                beregningsperioder.filter { p -> BP_2024_DATO.equals(p.datoFOM) } shouldBe emptyList()
            }
        }
    }

    @Test
    fun `skal ikke tillate kun en juridisk forelder hvis ikke registrert i persongalleri`() {
        val virk = YearMonth.of(2024, Month.JANUARY)
        val behandling = mockBehandling(BehandlingType.FØRSTEGANGSBEHANDLING, virk = virk)

        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns GrunnlagTestData().hentOpplysningsgrunnlag()
        coEvery {
            beregningsGrunnlagService.hentBeregningsGrunnlag(
                any(),
            )
        } returns
            barnepensjonBeregningsGrunnlag(
                behandlingId = behandling.id,
                soesken = emptyList(),
                kunEnJuridiskForelder =
                    GrunnlagMedPeriode(
                        TomVerdi,
                        virk.atDay(1),
                        LocalDate.of(2025, 6, 1),
                    ),
            )
        assertThrows<BPBeregningsgrunnlagKunEnJuridiskForelderFinnesIkkeIPersongalleri> {
            runBlocking {
                beregnBarnepensjonService().beregn(behandling, bruker)
            }
        }
    }

    @Test
    fun `skal ikke tillate kun en juridisk forelder med startdato etter virk`() {
        val virk = YearMonth.of(2024, Month.JANUARY)
        val behandling = mockBehandling(BehandlingType.FØRSTEGANGSBEHANDLING, virk = virk)

        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns
            GrunnlagTestData(
                annenForelder = AnnenForelder(KUN_EN_REGISTRERT_JURIDISK_FORELDER),
            ).hentOpplysningsgrunnlag()
        coEvery {
            beregningsGrunnlagService.hentBeregningsGrunnlag(
                any(),
            )
        } returns
            barnepensjonBeregningsGrunnlag(
                behandlingId = behandling.id,
                soesken = emptyList(),
                kunEnJuridiskForelder =
                    GrunnlagMedPeriode(
                        TomVerdi,
                        virk.plusMonths(2).atDay(1),
                        LocalDate.of(2025, 6, 1),
                    ),
            )
        assertThrows<BPKunEnJuridiskForelderMaaGjeldeFraVirkningstidspunkt> {
            runBlocking {
                beregnBarnepensjonService().beregn(behandling, bruker)
            }
        }
    }

    @Test
    fun `tillater kun en juridisk forelder med virk etter startdato`() {
        val virk = YearMonth.of(2025, Month.MAY)
        val behandling = mockBehandling(BehandlingType.REVURDERING, virk = virk)

        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns
            GrunnlagTestData(
                annenForelder = AnnenForelder(KUN_EN_REGISTRERT_JURIDISK_FORELDER),
            ).hentOpplysningsgrunnlag()
        coEvery {
            beregningsGrunnlagService.hentBeregningsGrunnlag(
                any(),
            )
        } returns
            barnepensjonBeregningsGrunnlag(
                behandlingId = behandling.id,
                soesken = emptyList(),
                kunEnJuridiskForelder =
                    GrunnlagMedPeriode(
                        TomVerdi,
                        virk.minusMonths(2).atDay(1),
                        null,
                    ),
            )
        coEvery {
            trygdetidService.hentTrygdetiderIBehandling(
                any(),
                any(),
            )
        } returns listOf(mockTrygdetid(behandling.id))
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns
            mockk {
                every { resultat?.utfall } returns VilkaarsvurderingUtfall.OPPFYLT
            }

        assertDoesNotThrow {
            runBlocking {
                beregnBarnepensjonService().beregn(behandling, bruker)
            }
        }
    }

    @Nested
    inner class BeregnOverFlerePerioder {
        @Test
        fun `skal bruke vanlig beregning naar virkningstidspunkt er etter alle eksisterende vedtaksperioder`() {
            val tidligereOpphoerstidspunkt = YearMonth.of(2024, 6)
            val nyVirkningstidspunkt = YearMonth.of(2025, 10)
            val behandling = mockBehandling(BehandlingType.FØRSTEGANGSBEHANDLING, virk = nyVirkningstidspunkt)
            val grunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()

            every { featureToggleService.isEnabled(BeregningToggles.BEREGN_OVER_FLERE_PERIODER, any()) } returns true
            coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag
            coEvery { trygdetidService.hentTrygdetiderIBehandling(any(), any()) } returns listOf(mockTrygdetid(behandling.id))
            coEvery {
                beregningsGrunnlagService.hentBeregningsGrunnlag(any())
            } returns
                barnepensjonBeregningsGrunnlagMedVedtaksperioder(
                    behandling.id,
                    vedtaksperioder =
                        listOf(
                            Vedtaksperiode(
                                fraOgMed = YearMonth.of(2024, 1),
                                tilOgMed = tidligereOpphoerstidspunkt,
                            ),
                        ),
                )

            runBlocking {
                val beregning = beregnBarnepensjonService().beregn(behandling, bruker)

                with(beregning) {
                    beregningsperioder.first().datoFOM shouldBe nyVirkningstidspunkt
                    beregningsperioder.last().datoTOM shouldBe null
                }
            }
        }

        @Test
        fun `skal beregne over flere perioder naar virkningstidspunkt er innenfor en vedtaksperiode`() {
            val virkningstidspunkt = YearMonth.of(2024, 3)
            val behandling = mockBehandling(BehandlingType.FØRSTEGANGSBEHANDLING, virk = virkningstidspunkt)
            val grunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()

            every { featureToggleService.isEnabled(BeregningToggles.BEREGN_OVER_FLERE_PERIODER, any()) } returns true
            coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag
            coEvery { trygdetidService.hentTrygdetiderIBehandling(any(), any()) } returns listOf(mockTrygdetid(behandling.id))
            coEvery {
                beregningsGrunnlagService.hentBeregningsGrunnlag(any())
            } returns
                barnepensjonBeregningsGrunnlagMedVedtaksperioder(
                    behandling.id,
                    vedtaksperioder =
                        listOf(
                            Vedtaksperiode(
                                fraOgMed = YearMonth.of(2024, 1),
                                tilOgMed = YearMonth.of(2024, 6),
                            ),
                            Vedtaksperiode(
                                fraOgMed = YearMonth.of(2024, 10),
                                tilOgMed = null,
                            ),
                        ),
                )

            runBlocking {
                val beregning = beregnBarnepensjonService().beregn(behandling, bruker)

                with(beregning) {
                    beregningsperioder.first().datoFOM shouldBe virkningstidspunkt
                    beregningsperioder.last().datoTOM shouldBe null

                    val perioderFoersteVedtaksperiode =
                        beregningsperioder.filter {
                            it.datoFOM <= YearMonth.of(2024, 6)
                        }
                    perioderFoersteVedtaksperiode.last().datoTOM shouldBe YearMonth.of(2024, 6)

                    val perioderAndreVedtaksperiode =
                        beregningsperioder.filter {
                            it.datoFOM >= YearMonth.of(2024, 10)
                        }
                    perioderAndreVedtaksperiode.first().datoFOM shouldBe YearMonth.of(2024, 10)
                }
            }
        }

        @Test
        fun `skal kaste feil naar virkningstidspunkt er mellom to vedtaksperioder`() {
            val virkningstidspunktMellomPerioder = YearMonth.of(2024, 8)
            val behandling = mockBehandling(BehandlingType.FØRSTEGANGSBEHANDLING, virk = virkningstidspunktMellomPerioder)
            val grunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()

            every { featureToggleService.isEnabled(BeregningToggles.BEREGN_OVER_FLERE_PERIODER, any()) } returns true
            coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns grunnlag
            coEvery { trygdetidService.hentTrygdetiderIBehandling(any(), any()) } returns listOf(mockTrygdetid(behandling.id))
            coEvery {
                beregningsGrunnlagService.hentBeregningsGrunnlag(any())
            } returns
                barnepensjonBeregningsGrunnlagMedVedtaksperioder(
                    behandling.id,
                    vedtaksperioder =
                        listOf(
                            Vedtaksperiode(
                                fraOgMed = YearMonth.of(2024, 1),
                                tilOgMed = YearMonth.of(2024, 6),
                            ),
                            Vedtaksperiode(
                                fraOgMed = YearMonth.of(2024, 10),
                                tilOgMed = null,
                            ),
                        ),
                )

            runBlocking {
                assertThrows<Exception> {
                    beregnBarnepensjonService().beregn(behandling, bruker)
                }
            }
        }
    }

    private fun grunnlagMedEkstraAvdoedForelder(doedsdato: LocalDate): Grunnlag {
        val grunnlagEnAvdoed = GrunnlagTestData().hentOpplysningsgrunnlag()
        val nyligAvdoedFoedselsnummer = AVDOED2_FOEDSELSNUMMER
        val nyligAvdoed: Grunnlagsdata<JsonNode> =
            mapOf(
                Opplysningstype.DOEDSDATO to konstantOpplysning(doedsdato),
                Opplysningstype.PERSONROLLE to konstantOpplysning(AVDOED),
                Opplysningstype.FOEDSELSNUMMER to konstantOpplysning(nyligAvdoedFoedselsnummer),
            )
        return GrunnlagTestData(
            opplysningsmapAvdoedeOverrides = listOf(nyligAvdoed) + grunnlagEnAvdoed.hentAvdoede(),
        ).hentOpplysningsgrunnlag()
    }

    private fun <T : Any> konstantOpplysning(a: T): Opplysning.Konstant<JsonNode> {
        val kilde = Grunnlagsopplysning.Pdl(Tidspunkt.now(), "", "")
        return Opplysning.Konstant(randomUUID(), kilde, a.toJsonNode())
    }

    private fun barnepensjonBeregningsGrunnlag(
        behandlingId: UUID,
        soesken: List<Folkeregisteridentifikator>,
        beregningsMetode: BeregningsMetode = BeregningsMetode.NASJONAL,
        institusjonsoppholdBeregningsgrunnlag: List<GrunnlagMedPeriode<InstitusjonsoppholdBeregningsgrunnlag>> =
            defaultInstitusjonsopphold(),
        virk: LocalDate = VIRKNINGSTIDSPUNKT_JAN_2023.minusMonths(1).atDay(1),
        avdoedeBeregningmetode: List<GrunnlagMedPeriode<BeregningsmetodeForAvdoed>> =
            defaultAvdoedeBeregningmetode(
                beregningsMetode,
            ),
        kunEnJuridiskForelder: GrunnlagMedPeriode<TomVerdi>? = null,
    ) = BeregningsGrunnlag(
        behandlingId,
        defaultKilde(),
        soeskenMedIBeregning =
            listOf(
                GrunnlagMedPeriode(
                    fom = virk,
                    tom = null,
                    data =
                        soesken.map {
                            SoeskenMedIBeregning(
                                it,
                                skalBrukes = true,
                            )
                        },
                ),
            ),
        institusjonsopphold = institusjonsoppholdBeregningsgrunnlag,
        beregningsMetode = beregningsMetode.toGrunnlag(),
        beregningsMetodeFlereAvdoede = avdoedeBeregningmetode,
        kunEnJuridiskForelder = kunEnJuridiskForelder,
    )

    private fun barnepensjonBeregningsGrunnlagMedVedtaksperioder(
        behandlingId: UUID,
        soesken: List<Folkeregisteridentifikator> = emptyList(),
        beregningsMetode: BeregningsMetode = BeregningsMetode.NASJONAL,
        vedtaksperioder: List<Vedtaksperiode>,
    ) = BeregningsGrunnlag(
        behandlingId,
        defaultKilde(),
        soeskenMedIBeregning =
            listOf(
                GrunnlagMedPeriode(
                    fom = VIRKNINGSTIDSPUNKT_JAN_2023.minusMonths(1).atDay(1),
                    tom = null,
                    data =
                        soesken.map {
                            SoeskenMedIBeregning(
                                it,
                                skalBrukes = true,
                            )
                        },
                ),
            ),
        institusjonsopphold = defaultInstitusjonsopphold(),
        beregningsMetode = beregningsMetode.toGrunnlag(),
        beregningsMetodeFlereAvdoede = defaultAvdoedeBeregningmetode(beregningsMetode),
        vedtaksperioder = vedtaksperioder,
    )

    private fun beregningsGrunnlagMedSoesken(
        behandlingId: UUID,
        vararg soesken: Triple<YearMonth, YearMonth?, List<String>>,
    ) = BeregningsGrunnlag(
        behandlingId,
        defaultKilde(),
        soeskenMedIBeregning =
            soesken.map {
                GrunnlagMedPeriode(
                    fom = it.first.atDay(1),
                    tom = it.second?.atEndOfMonth(),
                    data =
                        it.third.map { fnr ->
                            SoeskenMedIBeregning(
                                Folkeregisteridentifikator.of(fnr),
                                skalBrukes = true,
                            )
                        },
                )
            },
        institusjonsopphold = defaultInstitusjonsopphold(),
        beregningsMetode = BeregningsMetode.NASJONAL.toGrunnlag(),
        beregningsMetodeFlereAvdoede = defaultAvdoedeBeregningmetode(),
    )

    private fun defaultKilde(): Grunnlagsopplysning.Saksbehandler =
        mockk {
            every { ident } returns "Z123456"
            every { tidspunkt } returns Tidspunkt.now()
            every { type } returns ""
        }

    private fun defaultInstitusjonsopphold() =
        listOf(
            GrunnlagMedPeriode(
                fom = LocalDate.of(2022, 8, 1),
                tom = null,
                data = InstitusjonsoppholdBeregningsgrunnlag(Reduksjon.NEI_KORT_OPPHOLD),
            ),
        )

    private fun defaultAvdoedeBeregningmetode(beregningsMetode: BeregningsMetode = BeregningsMetode.BEST) =
        listOf(
            GrunnlagMedPeriode(
                fom = LocalDate.of(2023, 1, 1),
                tom = null,
                data =
                    BeregningsmetodeForAvdoed(
                        AVDOED_FOEDSELSNUMMER.value,
                        BeregningsMetodeBeregningsgrunnlag(
                            beregningsMetode = beregningsMetode,
                            begrunnelse = "Beskrivelse",
                        ),
                    ),
            ),
        )

    private fun mockBehandling(
        type: BehandlingType,
        virk: YearMonth = VIRKNINGSTIDSPUNKT_JAN_2023,
        vedtaksloesning: Vedtaksloesning = Vedtaksloesning.GJENNY,
    ): DetaljertBehandling =
        mockk<DetaljertBehandling> {
            every { id } returns randomUUID()
            every { sak } returns sakId1
            every { behandlingType } returns type
            every { virkningstidspunkt } returns VirkningstidspunktTestData.virkningstidsunkt(virk)
            every { this@mockk.vedtaksloesning } returns vedtaksloesning
            every { revurderingsaarsak } returns null
        }

    private fun mockTrygdetid(
        behandlingId_: UUID,
        anvendtTrygdetid: Int = TRYGDETID_40_AAR,
        fnr: String = AVDOED_FOEDSELSNUMMER.value,
    ): Trygdetid =
        mockk<Trygdetid>().apply {
            every { ident } returns AVDOED_FOEDSELSNUMMER.value
            every { trygdetidGrunnlag } returns emptyList()
            every { opplysninger } returns emptyList()
            every { overstyrtNorskPoengaar } returns null
            every { opplysningerDifferanse } returns mockk()
            every { begrunnelse } returns null
            every { id } returns randomUUID()
            every { behandlingId } returns behandlingId_
            every { ident } returns fnr
            every { beregnetTrygdetid } returns
                mockk {
                    every { resultat } returns
                        mockk {
                            every { samletTrygdetidNorge } returns anvendtTrygdetid
                            every { samletTrygdetidTeoretisk } returns PRORATA_TRYGDETID_30_AAR
                            every { prorataBroek } returns PRORATA_BROEK
                        }
                    every { tidspunkt } returns Tidspunkt.now()
                }
        }

    companion object {
        val VIRKNINGSTIDSPUNKT_JAN_2023: YearMonth = YearMonth.of(2023, Month.JANUARY)
        const val TRYGDETID_40_AAR: Int = 40
        const val PRORATA_TRYGDETID_30_AAR: Int = 30
        val PRORATA_BROEK: IntBroek = IntBroek(1, 2)
        const val GRUNNBELOEP_MAI_23: Int = 9885
        const val BP_BELOEP_INGEN_SOESKEN_JAN_23: Int = 3716
        const val BP_BELOEP_INGEN_SOESKEN_MAI_23: Int = 3954
        const val BP_BELOEP_INGEN_SOESKEN_JAN_23_PRORATA: Int = 1393
        const val BP_BELOEP_ETT_SOESKEN_JAN_23: Int = 3019
        const val BP_BELOEP_TO_SOESKEN_JAN_23: Int = 2787
        const val BP_BELOEP_ETT_SOESKEN_MAI_23: Int = 3213
        const val BP_BELOEP_NYTT_REGELVERK_EN_DOED_FORELDER: Int = GRUNNBELOEP_MAI_23
        const val BP_BELOEP_NYTT_REGELVERK_TO_DOEDE_FORELDRE: Int = 22_241

        @JvmStatic
        fun flereAvdoedeGrunnlag() =
            listOf(
                Arguments.of(
                    "Begge har BEST",
                    LocalDate.of(2023, 1, 1),
                    null,
                    BeregningsMetode.BEST,
                    LocalDate.of(2023, 1, 1),
                    null,
                    BeregningsMetode.BEST,
                    BP_BELOEP_NYTT_REGELVERK_TO_DOEDE_FORELDRE,
                ),
                Arguments.of(
                    "Begge har NASJONAL",
                    LocalDate.of(2023, 1, 1),
                    null,
                    BeregningsMetode.NASJONAL,
                    LocalDate.of(2023, 1, 1),
                    null,
                    BeregningsMetode.NASJONAL,
                    BP_BELOEP_NYTT_REGELVERK_TO_DOEDE_FORELDRE,
                ),
                Arguments.of(
                    "Begge har PRORATA",
                    LocalDate.of(2023, 1, 1),
                    null,
                    BeregningsMetode.PRORATA,
                    LocalDate.of(2023, 1, 1),
                    null,
                    BeregningsMetode.PRORATA,
                    8340,
                ),
                Arguments.of(
                    "En har PRORATA, en har BEST",
                    LocalDate.of(2023, 1, 1),
                    null,
                    BeregningsMetode.BEST,
                    LocalDate.of(2023, 1, 1),
                    null,
                    BeregningsMetode.PRORATA,
                    BP_BELOEP_NYTT_REGELVERK_TO_DOEDE_FORELDRE,
                ),
                Arguments.of(
                    "Begge har BEST men en har bare begrenset tid",
                    LocalDate.of(2024, 1, 1),
                    LocalDate.of(2024, 4, 30),
                    BeregningsMetode.BEST,
                    LocalDate.of(2023, 1, 1),
                    null,
                    BeregningsMetode.PRORATA,
                    BP_BELOEP_NYTT_REGELVERK_TO_DOEDE_FORELDRE,
                ),
            )
    }
}
