package no.nav.etterlatte.modules.beregning.grunnlag

import io.kotest.assertions.asClue
import io.kotest.matchers.equality.shouldBeEqualToIgnoringFields
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.behandling.randomSakId
import no.nav.etterlatte.behandling.sakId1
import no.nav.etterlatte.behandling.sakId3
import no.nav.etterlatte.beregning.grunnlag.BeregningsGrunnlag
import no.nav.etterlatte.beregning.grunnlag.GrunnlagMedPeriode
import no.nav.etterlatte.beregning.grunnlag.InstitusjonsoppholdBeregningsgrunnlag
import no.nav.etterlatte.beregning.grunnlag.LagreBeregningsGrunnlag
import no.nav.etterlatte.beregning.grunnlag.OverstyrBeregningGrunnlagDTO
import no.nav.etterlatte.beregning.grunnlag.OverstyrBeregningGrunnlagDao
import no.nav.etterlatte.beregning.grunnlag.OverstyrBeregningGrunnlagData
import no.nav.etterlatte.beregning.grunnlag.Reduksjon
import no.nav.etterlatte.beregning.grunnlag.Vedtaksperiode
import no.nav.etterlatte.ktor.token.simpleSaksbehandler
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.DetaljertBehandling
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.behandling.Virkningstidspunkt
import no.nav.etterlatte.libs.common.behandling.virkningstidspunkt
import no.nav.etterlatte.libs.common.beregning.BeregningsMetode
import no.nav.etterlatte.libs.common.beregning.BeregningsMetodeBeregningsgrunnlag
import no.nav.etterlatte.libs.common.beregning.OverstyrtBeregningKategori
import no.nav.etterlatte.libs.common.feilhaandtering.InternfeilException
import no.nav.etterlatte.libs.common.grunnlag.Grunnlagsopplysning
import no.nav.etterlatte.libs.common.grunnlag.opplysningstyper.SoeskenMedIBeregning
import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.libs.common.vedtak.Periode
import no.nav.etterlatte.libs.common.vedtak.VedtakType
import no.nav.etterlatte.libs.ktor.route.BehandlingTilgangsSjekk
import no.nav.etterlatte.libs.testdata.behandling.VirkningstidspunktTestData
import no.nav.etterlatte.libs.testdata.grunnlag.GrunnlagTestData
import no.nav.etterlatte.libs.testdata.grunnlag.HALVSOESKEN_ANNEN_FORELDER
import no.nav.etterlatte.libs.testdata.grunnlag.HALVSOESKEN_FOEDSELSNUMMER
import no.nav.etterlatte.libs.testdata.grunnlag.HELSOESKEN_FOEDSELSNUMMER
import no.nav.etterlatte.modules.behandling.BehandlingService
import no.nav.etterlatte.modules.behandling.BehandlingStatusService
import no.nav.etterlatte.modules.behandling.domain.TilstandException
import no.nav.etterlatte.modules.beregning.BeregningRepository
import no.nav.etterlatte.modules.beregning.BeregningTestKontekst
import no.nav.etterlatte.modules.beregning.OverstyrBeregning
import no.nav.etterlatte.modules.beregning.regler.toGrunnlag
import no.nav.etterlatte.modules.beregning.sanksjon.SanksjonService
import no.nav.etterlatte.modules.grunnlag.GrunnlagService
import no.nav.etterlatte.modules.vedtaksvurdering.InnvilgetPeriode
import no.nav.etterlatte.modules.vedtaksvurdering.service.VedtaksvurderingService
import no.nav.etterlatte.modules.vedtaksvurdering.vedtak
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.net.SocketTimeoutException
import java.time.LocalDate
import java.time.Month.APRIL
import java.time.Month.JANUARY
import java.time.Month.JULY
import java.time.Month.JUNE
import java.time.Month.MARCH
import java.time.Month.MAY
import java.time.YearMonth
import java.util.UUID
import java.util.UUID.randomUUID

@ExtendWith(BeregningTestKontekst::class)
internal class BeregningsGrunnlagServiceTest {
    private val behandlingStatusService = mockk<BehandlingStatusService>()
    private val behandlingTilgangsSjekk = mockk<BehandlingTilgangsSjekk>()
    private val behandlingService = mockk<BehandlingService>()
    private val vedtaksvurderingService = mockk<VedtaksvurderingService>()
    private val beregningsGrunnlagRepository = mockk<BeregningsGrunnlagRepository>()
    private val beregningRepository = mockk<BeregningRepository>()
    private val grunnlagService = mockk<GrunnlagService>()
    private val sanksjonService = mockk<SanksjonService>()
    private val beregningsGrunnlagService: BeregningsGrunnlagService =
        BeregningsGrunnlagService(
            beregningsGrunnlagRepository,
            beregningRepository,
            behandlingService,
            vedtaksvurderingService,
            grunnlagService,
            sanksjonService,
            behandlingStatusService = behandlingStatusService,
            behandlingTilgangsSjekk = behandlingTilgangsSjekk,
        )

    @BeforeEach
    fun beforeEach() {
        coEvery { behandlingStatusService.settTrygdetidOppdatert(any(), any(), true) } returns Unit
        coEvery { behandlingStatusService.settTrygdetidOppdatert(any(), any(), any()) } returns Unit
        coEvery { behandlingTilgangsSjekk.harTilgangTilBehandling(any(), any(), any()) } returns true
        coEvery { beregningRepository.hentOverstyrBeregning(any()) } returns null
    }

    @Test
    fun `skal gi internfeil uten aa lagre naar opplysningsgrunnlag mangler`() =
        runBlocking<Unit> {
            val behandlingId = randomUUID()
            val bruker = simpleSaksbehandler()
            every { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns mockk()
            every { grunnlagService.hentOpplysningsgrunnlag(behandlingId) } returns null

            val feil =
                assertThrows<InternfeilException> {
                    beregningsGrunnlagService.lagreBeregningsGrunnlag(
                        behandlingId,
                        LagreBeregningsGrunnlag(emptyList(), null),
                        bruker,
                    )
                }

            feil.somJsonRespons().status shouldBe 500
            feil.detail shouldBe "Mangler opplysningsgrunnlag for behandlingId=$behandlingId"
            verify(exactly = 0) { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(any()) }
            verify(exactly = 0) { behandlingStatusService.settTrygdetidOppdatert(any(), any(), false) }
        }

    @ParameterizedTest
    @EnumSource(value = SakType::class, names = ["BARNEPENSJON", "OMSTILLINGSSTOENAD"])
    fun `skal bevare vedtaksperioder uten aa skrive dem ved feil og nytt forsoek`(sakType: SakType) {
        val behandlingId = randomUUID()
        val bruker = simpleSaksbehandler()
        val vedtaksperioder =
            listOf(
                Vedtaksperiode(YearMonth.of(2024, 1), YearMonth.of(2024, 6)),
                Vedtaksperiode(YearMonth.of(2024, 9)),
            )
        val eksisterendeGrunnlag = beregningsgrunnlag(behandlingId).copy(vedtaksperioder = vedtaksperioder)
        val skriveforsok = mutableListOf<BeregningsGrunnlag>()
        val feil = SocketTimeoutException("Svaret fra lagringen gikk tapt")
        val forespoersel = LagreBeregningsGrunnlag(emptyList(), null)
        every { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns mockBehandling(sakType, behandlingId)
        every { grunnlagService.hentOpplysningsgrunnlag(behandlingId) } returns GrunnlagTestData().hentOpplysningsgrunnlag()
        every { beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingId) } returns eksisterendeGrunnlag
        every { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(capture(skriveforsok)) } throws feil andThen true

        assertThrows<SocketTimeoutException> {
            beregningsGrunnlagService.lagreBeregningsGrunnlag(behandlingId, forespoersel, bruker)
        } shouldBeSameInstanceAs feil
        skriveforsok.single().vedtaksperioder shouldBe null

        val resultat = beregningsGrunnlagService.lagreBeregningsGrunnlag(behandlingId, forespoersel, bruker)

        skriveforsok.size shouldBe 2
        skriveforsok.last().vedtaksperioder shouldBe null
        resultat shouldBe skriveforsok.last().copy(vedtaksperioder = vedtaksperioder)
        verify(exactly = 2) { beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingId) }
    }

    @Test
    fun `skal ikke lagre overstyrt grunnlag naar statusoppdateringen feiler`() =
        runBlocking<Unit> {
            val behandlingId = randomUUID()
            val bruker = simpleSaksbehandler()
            val feil = TilstandException.UgyldigTilstand("Statusendringen feilet")
            every { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns mockk()
            every { beregningsGrunnlagRepository.lagreOverstyrBeregningGrunnlagForBehandling(behandlingId, emptyList()) } just runs
            every { behandlingStatusService.settTrygdetidOppdatert(behandlingId, bruker, false) } throws feil

            assertThrows<TilstandException.UgyldigTilstand> {
                beregningsGrunnlagService.lagreOverstyrBeregningGrunnlag(
                    behandlingId,
                    OverstyrBeregningGrunnlagDTO(emptyList()),
                    bruker,
                )
            } shouldBeSameInstanceAs feil

            verify(exactly = 0) {
                beregningsGrunnlagRepository.lagreOverstyrBeregningGrunnlagForBehandling(behandlingId, emptyList())
            }
            verify(exactly = 0) { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(any()) }
        }

    @Test
    fun `skal viderefoere tekniske feil ved automatisk kopiering av grunnlag`() =
        runBlocking<Unit> {
            val behandlingId = randomUUID()
            val bruker = simpleSaksbehandler()
            val feil = IllegalStateException("Databasen er utilgjengelig")
            every { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns
                mockk {
                    every { sak } returns sakId1
                }
            every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(behandlingId) } returns emptyList()
            every { behandlingStatusService.settTrygdetidOppdatert(behandlingId, bruker, true) } throws feil

            assertThrows<IllegalStateException> {
                beregningsGrunnlagService.hentEllerKopierOverstyrBeregningGrunnlag(behandlingId, bruker)
            } shouldBeSameInstanceAs feil

            verify(exactly = 0) { beregningsGrunnlagRepository.lagreOverstyrBeregningGrunnlagForBehandling(any(), any()) }
        }

    @Test
    fun `alle søsken må være avdødes barn hvis ikke kast BPBeregningsgrunnlagBrukerUgydligFnr`() {
        val soeskenMedIBeregning: List<GrunnlagMedPeriode<List<SoeskenMedIBeregning>>> =
            listOf(
                GrunnlagMedPeriode(
                    fom = LocalDate.of(2022, 8, 1),
                    tom = null,
                    data =
                        listOf(
                            SoeskenMedIBeregning(HALVSOESKEN_ANNEN_FORELDER, true),
                        ),
                ),
            )

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockk {
                coEvery { sakType } returns SakType.BARNEPENSJON
                coEvery { virkningstidspunkt } returns
                    mockk {
                        coEvery { dato } returns YearMonth.of(2022, 8)
                    }
            }
        val behandlingId = randomUUID()
        val brukertokeninfo = simpleSaksbehandler()

        val hentOpplysningsgrunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()
        coEvery { grunnlagService.hentOpplysningsgrunnlag(behandlingId) } returns hentOpplysningsgrunnlag
        assertThrows<BPBeregningsgrunnlagSoeskenIkkeAvdoedesBarnException> {
            runBlocking {
                beregningsGrunnlagService.lagreBeregningsGrunnlag(
                    behandlingId,
                    LagreBeregningsGrunnlag(soeskenMedIBeregning, null),
                    brukertokeninfo,
                )
            }
        }
    }

    @Test
    fun `kan ikke lagre beregningsgrunnlag hvis et søsken har dødsdato og er død`() {
        val soeskenMedIBeregning: List<GrunnlagMedPeriode<List<SoeskenMedIBeregning>>> =
            listOf(
                GrunnlagMedPeriode(
                    fom = LocalDate.of(2022, 8, 1),
                    tom = null,
                    data =
                        listOf(
                            SoeskenMedIBeregning(HELSOESKEN_FOEDSELSNUMMER, true),
                        ),
                ),
            )

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockk {
                coEvery { sakType } returns SakType.BARNEPENSJON
                coEvery { virkningstidspunkt } returns
                    mockk {
                        coEvery { dato } returns YearMonth.of(2022, 8)
                    }
            }
        val behandlingId = randomUUID()
        val brukertokeninfo = simpleSaksbehandler()

        val hentOpplysningsgrunnlag = GrunnlagTestData().hentGrunnlagMedEgneAvdoedesBarn()

        coEvery { grunnlagService.hentOpplysningsgrunnlag(behandlingId) } returns hentOpplysningsgrunnlag
        assertThrows<BPBeregningsgrunnlagSoeskenMarkertDoedException> {
            runBlocking {
                beregningsGrunnlagService.lagreBeregningsGrunnlag(
                    behandlingId,
                    LagreBeregningsGrunnlag(soeskenMedIBeregning, null),
                    brukertokeninfo,
                )
            }
        }
    }

    @Test
    fun `skal lagre soeksken med i beregning hvis ikke det finnes`() {
        val soeskenMedIBeregning: List<GrunnlagMedPeriode<List<SoeskenMedIBeregning>>> =
            listOf(
                GrunnlagMedPeriode(
                    fom = LocalDate.of(2022, 8, 1),
                    tom = null,
                    data =
                        listOf(
                            SoeskenMedIBeregning(HELSOESKEN_FOEDSELSNUMMER, true),
                        ),
                ),
            )
        val institusjonsoppholdBeregningsgrunnlag =
            listOf(
                GrunnlagMedPeriode(
                    fom = LocalDate.of(2022, 8, 1),
                    tom = null,
                    data = InstitusjonsoppholdBeregningsgrunnlag(Reduksjon.NEI_KORT_OPPHOLD),
                ),
            )

        val behandling = mockBehandling(SakType.BARNEPENSJON, randomUUID())

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns behandling

        every { beregningsGrunnlagRepository.finnBeregningsGrunnlag(any()) } returns null
        every { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(any()) } returns true
        val hentOpplysningsgrunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns hentOpplysningsgrunnlag
        runBlocking {
            beregningsGrunnlagService.lagreBeregningsGrunnlag(
                randomUUID(),
                LagreBeregningsGrunnlag(soeskenMedIBeregning, institusjonsoppholdBeregningsgrunnlag),
                mockk {
                    every { ident() } returns "Z123456"
                },
            )

            verify(exactly = 1) { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(any()) }
        }
    }

    @Test
    fun `skal ikke tillate endringer i beregningsgrunnlaget før virk på revurdering`() {
        val sakId = randomSakId()
        val foerstegangsbehandling = mockBehandling(type = SakType.BARNEPENSJON, uuid = randomUUID(), sakId = sakId)

        val virk = YearMonth.of(2023, JANUARY)
        val virkMock = mockk<Virkningstidspunkt>()
        every { virkMock.dato } returns virk
        val revurdering =
            mockBehandling(
                type = SakType.BARNEPENSJON,
                uuid = randomUUID(),
                behandlingstype = BehandlingType.REVURDERING,
                sakId = sakId,
            )
        every { revurdering.virkningstidspunkt } returns virkMock

        val soesken = listOf(HELSOESKEN_FOEDSELSNUMMER, HALVSOESKEN_FOEDSELSNUMMER)

        val periode1 =
            GrunnlagMedPeriode(
                data = soesken.map { SoeskenMedIBeregning(it, true) },
                fom = LocalDate.of(2022, 8, 1),
                tom = null,
            )
        val periode2 =
            GrunnlagMedPeriode(
                data = soesken.map { SoeskenMedIBeregning(it, false) },
                fom = virk.atDay(1).minusMonths(1),
            )

        val grunnlagIverksatt =
            beregningsgrunnlag(
                behandlingId = foerstegangsbehandling.id,
                soeskenMedIBeregning = listOf(periode1),
            )
        val grunnlagEndring =
            beregningsgrunnlag(
                behandlingId = revurdering.id,
                soeskenMedIBeregning = listOf(periode1.copy(tom = periode2.fom.minusDays(1)), periode2),
            )

        coEvery { behandlingService.hentDetaljertBehandling(foerstegangsbehandling.id, any()) } returns foerstegangsbehandling
        coEvery { behandlingStatusService.settTrygdetidOppdatert(revurdering.id, any(), any()) } returns Unit
        coEvery {
            vedtaksvurderingService.hentIverksatteVedtakISak(sakId)
        } returns listOf(mockVedtak(foerstegangsbehandling.id, VedtakType.INNVILGELSE))
        coEvery { behandlingService.hentDetaljertBehandling(revurdering.id, any()) } returns revurdering

        every {
            beregningsGrunnlagRepository.finnBeregningsGrunnlag(foerstegangsbehandling.id)
        } returns grunnlagIverksatt
        every {
            beregningsGrunnlagRepository.finnBeregningsGrunnlag(revurdering.id)
        } returns grunnlagEndring
        val hentOpplysningsgrunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns hentOpplysningsgrunnlag
        runBlocking {
            assertThrows<UgyldigBeregningsgrunnlag> {
                beregningsGrunnlagService.lagreBeregningsGrunnlag(
                    behandlingId = revurdering.id,
                    beregningsGrunnlag =
                        LagreBeregningsGrunnlag(
                            soeskenMedIBeregning = grunnlagEndring.soeskenMedIBeregning,
                            institusjonsopphold = grunnlagEndring.institusjonsopphold,
                        ),
                    brukerTokenInfo = mockk(relaxed = true),
                )
            }
        }

        coVerify(exactly = 0) { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(any()) }
    }

    @Test
    fun `skal ikke tillate endringer i beregningsgrunnlaget hvis forrigeGrunnlag mangler`() {
        val sakId = randomSakId()
        val foerstegangsbehandling = mockBehandling(type = SakType.BARNEPENSJON, uuid = randomUUID(), sakId = sakId)

        val revurdering =
            mockBehandling(
                type = SakType.BARNEPENSJON,
                uuid = randomUUID(),
                behandlingstype = BehandlingType.REVURDERING,
                sakId = sakId,
            )

        val grunnlagEndring =
            beregningsgrunnlag(
                behandlingId = revurdering.id,
                soeskenMedIBeregning = emptyList(),
            )

        coEvery { behandlingService.hentDetaljertBehandling(foerstegangsbehandling.id, any()) } returns foerstegangsbehandling
        coEvery { behandlingStatusService.settBeregnet(revurdering.id, any(), any()) } returns Unit
        coEvery {
            vedtaksvurderingService.hentIverksatteVedtakISak(sakId)
        } returns listOf(mockVedtak(foerstegangsbehandling.id, VedtakType.INNVILGELSE))
        coEvery { behandlingService.hentDetaljertBehandling(revurdering.id, any()) } returns revurdering

        every {
            beregningsGrunnlagRepository.finnBeregningsGrunnlag(foerstegangsbehandling.id)
        } returns null

        every {
            beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(foerstegangsbehandling.id)
        } returns emptyList()

        every {
            beregningsGrunnlagRepository.finnBeregningsGrunnlag(revurdering.id)
        } returns grunnlagEndring

        val hentOpplysningsgrunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns hentOpplysningsgrunnlag

        runBlocking {
            assertThrows<ManglerForrigeGrunnlag> {
                beregningsGrunnlagService.lagreBeregningsGrunnlag(
                    behandlingId = revurdering.id,
                    beregningsGrunnlag =
                        LagreBeregningsGrunnlag(
                            soeskenMedIBeregning = emptyList(),
                            institusjonsopphold = emptyList(),
                        ),
                    brukerTokenInfo = mockk(relaxed = true),
                )
            }
        }

        coVerify(exactly = 0) { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(any()) }
    }

    @Test
    fun `skal tillate endringer i beregningsgrunnlaget hvis forrigeGrunnlag mangler pga overstyrt beregning`() {
        val sakId = randomSakId()
        val foerstegangsbehandling = mockBehandling(type = SakType.BARNEPENSJON, uuid = randomUUID(), sakId = sakId)

        val revurdering =
            mockBehandling(
                type = SakType.BARNEPENSJON,
                uuid = randomUUID(),
                behandlingstype = BehandlingType.REVURDERING,
                sakId = sakId,
            )

        val grunnlagEndring =
            beregningsgrunnlag(
                behandlingId = revurdering.id,
                soeskenMedIBeregning = emptyList(),
            )

        coEvery { behandlingService.hentDetaljertBehandling(foerstegangsbehandling.id, any()) } returns foerstegangsbehandling
        coEvery { behandlingStatusService.settBeregnet(revurdering.id, any(), any()) } returns Unit
        coEvery {
            vedtaksvurderingService.hentIverksatteVedtakISak(sakId)
        } returns listOf(mockVedtak(foerstegangsbehandling.id, VedtakType.INNVILGELSE))
        coEvery { behandlingService.hentDetaljertBehandling(revurdering.id, any()) } returns revurdering

        every {
            beregningsGrunnlagRepository.finnBeregningsGrunnlag(foerstegangsbehandling.id)
        } returns null

        every {
            beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(foerstegangsbehandling.id)
        } returns listOf(mockk<OverstyrBeregningGrunnlagDao>())

        every {
            beregningsGrunnlagRepository.finnBeregningsGrunnlag(revurdering.id)
        } returns grunnlagEndring

        every { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(any()) } returns true
        val hentOpplysningsgrunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns hentOpplysningsgrunnlag

        runBlocking {
            val lagret =
                beregningsGrunnlagService.lagreBeregningsGrunnlag(
                    behandlingId = revurdering.id,
                    beregningsGrunnlag =
                        LagreBeregningsGrunnlag(
                            soeskenMedIBeregning = emptyList(),
                            institusjonsopphold = emptyList(),
                        ),
                    brukerTokenInfo = mockk(relaxed = true),
                )
            assertNotNull(lagret)
        }

        coVerify(exactly = 1) { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(any()) }
    }

    @Test
    fun `skal tillate endringer i beregningsgrunnlaget etter virk på revurdering`() {
        val sakId = randomSakId()
        val foerstegangsbehandling = mockBehandling(type = SakType.BARNEPENSJON, uuid = randomUUID(), sakId = sakId)

        val virk = YearMonth.of(2023, JANUARY)
        val virkMock = mockk<Virkningstidspunkt>()
        every { virkMock.dato } returns virk
        val revurdering =
            mockBehandling(
                type = SakType.BARNEPENSJON,
                uuid = randomUUID(),
                behandlingstype = BehandlingType.REVURDERING,
                sakId = sakId,
            )
        every { revurdering.virkningstidspunkt } returns virkMock

        val soesken = listOf(HELSOESKEN_FOEDSELSNUMMER, HALVSOESKEN_FOEDSELSNUMMER)

        val periode1 =
            GrunnlagMedPeriode(
                data = soesken.map { SoeskenMedIBeregning(it, true) },
                fom = LocalDate.of(2022, 8, 1),
                tom = null,
            )
        val periode2 =
            GrunnlagMedPeriode(
                data = soesken.map { SoeskenMedIBeregning(it, false) },
                fom = virk.atDay(1),
            )

        val grunnlagIverksatt =
            beregningsgrunnlag(
                behandlingId = foerstegangsbehandling.id,
                soeskenMedIBeregning = listOf(periode1),
            )
        val grunnlagEndring =
            beregningsgrunnlag(
                behandlingId = revurdering.id,
                soeskenMedIBeregning = listOf(periode1.copy(tom = periode2.fom.minusDays(1)), periode2),
            )

        coEvery { behandlingService.hentDetaljertBehandling(foerstegangsbehandling.id, any()) } returns foerstegangsbehandling
        coEvery { behandlingStatusService.settTrygdetidOppdatert(revurdering.id, any(), any()) } returns Unit
        coEvery {
            vedtaksvurderingService.hentIverksatteVedtakISak(sakId)
        } returns listOf(mockVedtak(foerstegangsbehandling.id, VedtakType.INNVILGELSE))
        coEvery { behandlingService.hentDetaljertBehandling(revurdering.id, any()) } returns revurdering

        every {
            beregningsGrunnlagRepository.finnBeregningsGrunnlag(foerstegangsbehandling.id)
        } returns grunnlagIverksatt
        every {
            beregningsGrunnlagRepository.finnBeregningsGrunnlag(revurdering.id)
        } returns grunnlagEndring
        every { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(any()) } returns true
        val hentOpplysningsgrunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns hentOpplysningsgrunnlag
        runBlocking {
            val beregningsGrunnlag =
                beregningsGrunnlagService.lagreBeregningsGrunnlag(
                    behandlingId = revurdering.id,
                    beregningsGrunnlag =
                        LagreBeregningsGrunnlag(
                            soeskenMedIBeregning = grunnlagEndring.soeskenMedIBeregning,
                            institusjonsopphold = grunnlagEndring.institusjonsopphold,
                        ),
                    brukerTokenInfo = mockk(relaxed = true),
                )
            assertNotNull(beregningsGrunnlag)
        }

        coVerify(exactly = 1) { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(any()) }
    }

    private val bruker = simpleSaksbehandler()

    @Test
    fun `skal lage et kopi av grunnlaget`() {
        val behandling = mockBehandling(SakType.BARNEPENSJON, randomUUID())

        val omregningsId = randomUUID()
        val behandlingsId = randomUUID()

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns behandling
        coEvery { vedtaksvurderingService.hentInnvilgedePerioder(any<SakId>()) } returns emptyList()

        every { beregningsGrunnlagRepository.finnBeregningsGrunnlag(omregningsId) } returns null
        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(any()) } returns emptyList()
        every {
            beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingsId)
        } returns
            BeregningsGrunnlag(
                behandlingsId,
                Grunnlagsopplysning.Saksbehandler("Z123456", Tidspunkt.now()),
                emptyList(),
                BeregningsMetode.BEST.toGrunnlag(),
                emptyList(),
            )

        every { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(any()) } returns true
        val hentOpplysningsgrunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns hentOpplysningsgrunnlag
        runBlocking {
            beregningsGrunnlagService.dupliserBeregningsGrunnlag(omregningsId, behandlingsId, bruker)

            verify(exactly = 1) { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(any()) }
            verify(exactly = 0) {
                beregningsGrunnlagRepository.lagreOverstyrBeregningGrunnlagForBehandling(
                    any(),
                    any(),
                )
            }
        }
    }

    @Test
    fun `skal lage et kopi av grunnlaget og kopiere sanksjon hvis revurdering`() {
        val behandling = mockBehandling(SakType.OMSTILLINGSSTOENAD, randomUUID(), BehandlingType.REVURDERING)

        val omregningsId = randomUUID()
        val behandlingsId = randomUUID()

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns behandling
        coEvery { sanksjonService.kopierSanksjon(any(), any(), any()) } just Runs
        coEvery { vedtaksvurderingService.hentInnvilgedePerioder(any<SakId>()) } returns emptyList()
        every { beregningsGrunnlagRepository.finnBeregningsGrunnlag(omregningsId) } returns null
        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(any()) } returns emptyList()
        every {
            beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingsId)
        } returns
            BeregningsGrunnlag(
                behandlingsId,
                Grunnlagsopplysning.Saksbehandler("Z123456", Tidspunkt.now()),
                emptyList(),
                BeregningsMetode.BEST.toGrunnlag(),
                emptyList(),
            )

        every { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(any()) } returns true
        val hentOpplysningsgrunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns hentOpplysningsgrunnlag
        runBlocking {
            beregningsGrunnlagService.dupliserBeregningsGrunnlag(omregningsId, behandlingsId, bruker)

            verify(exactly = 1) { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(any()) }
            verify(exactly = 0) {
                beregningsGrunnlagRepository.lagreOverstyrBeregningGrunnlagForBehandling(
                    any(),
                    any(),
                )
            }
            coVerify(exactly = 1) { sanksjonService.kopierSanksjon(omregningsId, behandlingsId, bruker) }
        }
    }

    @Test
    fun `skal lage et kopi av grunnlaget med overstyrt`() {
        val behandling = mockBehandling(SakType.BARNEPENSJON, randomUUID())
        val sakId = behandling.sak

        val omregningsId = randomUUID()
        val behandlingsId = randomUUID()

        val overstyrBeregningGrunnlagDao = mockk<OverstyrBeregningGrunnlagDao>()

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns behandling
        coEvery { vedtaksvurderingService.hentInnvilgedePerioder(any<SakId>()) } returns emptyList()
        coEvery { beregningRepository.hentOverstyrBeregning(sakId) } returns overstyrBeregning(sakId)

        beregningRepository.hentOverstyrBeregning(sakId) shouldNotBe null

        every { beregningsGrunnlagRepository.finnBeregningsGrunnlag(omregningsId) } returns null
        every {
            beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(omregningsId)
        } returns emptyList()
        every {
            beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(behandlingsId)
        } returns listOf(overstyrBeregningGrunnlagDao)
        every { beregningsGrunnlagRepository.lagreOverstyrBeregningGrunnlagForBehandling(any(), any()) } just runs
        every { overstyrBeregningGrunnlagDao.copy(any(), any()) } returns overstyrBeregningGrunnlagDao
        every {
            beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingsId)
        } returns
            BeregningsGrunnlag(
                behandlingsId,
                Grunnlagsopplysning.Saksbehandler("Z123456", Tidspunkt.now()),
                emptyList(),
                BeregningsMetode.BEST.toGrunnlag(),
                emptyList(),
            )

        every { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(any()) } returns true
        val hentOpplysningsgrunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns hentOpplysningsgrunnlag
        runBlocking {
            beregningsGrunnlagService.dupliserBeregningsGrunnlag(omregningsId, behandlingsId, bruker)

            verify(exactly = 0) { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(any()) }
            verify(exactly = 1) {
                beregningsGrunnlagRepository.lagreOverstyrBeregningGrunnlagForBehandling(
                    any(),
                    any(),
                )
            }
        }
    }

    @Test
    fun `kan ikke lage et kopi av grunnlaget hvis forrige mangler`() {
        val behandling = mockBehandling(SakType.BARNEPENSJON, randomUUID())

        val behandlingsId = randomUUID()

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns behandling

        every { beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingsId) } returns null
        val hentOpplysningsgrunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns hentOpplysningsgrunnlag
        runBlocking {
            assertThrows<RuntimeException> {
                beregningsGrunnlagService.dupliserBeregningsGrunnlag(randomUUID(), behandlingsId, bruker)

                verify(exactly = 0) { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(any()) }
            }
        }
    }

    @Test
    fun `kan ikke lage et kopi av grunnlaget hvis den allerede finnes`() {
        val behandling = mockBehandling(SakType.BARNEPENSJON, randomUUID())

        val behandlingsId = randomUUID()
        val omregningsId = randomUUID()

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns behandling

        every { beregningsGrunnlagRepository.finnBeregningsGrunnlag(any()) } returns
            BeregningsGrunnlag(
                behandlingId = behandlingsId,
                kilde = Grunnlagsopplysning.Saksbehandler("Z123456", Tidspunkt.now()),
                soeskenMedIBeregning = emptyList(),
                institusjonsopphold = emptyList(),
                beregningsMetode = BeregningsMetode.BEST.toGrunnlag(),
            )
        val hentOpplysningsgrunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns hentOpplysningsgrunnlag
        runBlocking {
            assertThrows<InternfeilException> {
                beregningsGrunnlagService.dupliserBeregningsGrunnlag(omregningsId, behandlingsId, bruker)
            }
            verify(exactly = 0) { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(any()) }
        }
    }

    @Test
    fun `hentEllerKopierBeregningsGrunnlag skal ikke duplisere overstyrt grunnlag`() {
        val sakId = SakId(1L)
        val forrigeBehandlingId = randomUUID()
        val behandlingId = randomUUID()
        val revurdering =
            mockBehandling(
                type = SakType.BARNEPENSJON,
                uuid = behandlingId,
                behandlingstype = BehandlingType.REVURDERING,
                sakId = sakId,
            )

        coEvery { behandlingService.hentDetaljertBehandling(behandlingId, any()) } returns revurdering
        coEvery { vedtaksvurderingService.hentIverksatteVedtakISak(sakId) } returns
            listOf(mockVedtak(forrigeBehandlingId, VedtakType.INNVILGELSE))

        // Nåværende behandling har ikke grunnlag, og forrige behandling var overstyrt (ingen ordinært grunnlag)
        every { beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingId) } returns null
        every { beregningsGrunnlagRepository.finnBeregningsGrunnlag(forrigeBehandlingId) } returns null

        val grunnlag =
            runBlocking { beregningsGrunnlagService.hentEllerKopierBeregningsGrunnlag(behandlingId, bruker) }

        grunnlag shouldBe null
        verify(exactly = 0) {
            beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(any())
            beregningsGrunnlagRepository.lagreOverstyrBeregningGrunnlagForBehandling(any(), any())
            beregningRepository.hentOverstyrBeregning(any())
        }
    }

    @Test
    fun `skal lagre beregningsmetode BP etter reformtidspunkt`() {
        val behandling = mockBehandling(SakType.BARNEPENSJON, randomUUID())
        val slot = slot<BeregningsGrunnlag>()

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns behandling

        every { beregningsGrunnlagRepository.finnBeregningsGrunnlag(any()) } returns null
        every { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(capture(slot)) } returns true
        val hentOpplysningsgrunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns hentOpplysningsgrunnlag
        runBlocking {
            beregningsGrunnlagService.lagreBeregningsGrunnlag(
                randomUUID(),
                LagreBeregningsGrunnlag(
                    emptyList(),
                    emptyList(),
                    BeregningsMetodeBeregningsgrunnlag(BeregningsMetode.BEST),
                ),
                mockk {
                    every { ident() } returns "Z123456"
                },
            )

            assertEquals(BeregningsMetode.BEST, slot.captured.beregningsMetode.beregningsMetode)

            verify(exactly = 1) { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(any()) }
        }
    }

    @Test
    fun `skal lagre beregningsmetode BP før reform, må ha med søskenperioder`() {
        val behandling =
            mockBehandling(SakType.BARNEPENSJON, randomUUID(), virkningstidspunktdato = YearMonth.of(2023, 11))
        val slot = slot<BeregningsGrunnlag>()

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns behandling

        every { beregningsGrunnlagRepository.finnBeregningsGrunnlag(any()) } returns null
        every { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(capture(slot)) } returns true
        val hentOpplysningsgrunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns hentOpplysningsgrunnlag

        val soeskenMedIBeregning: List<GrunnlagMedPeriode<List<SoeskenMedIBeregning>>> =
            listOf(
                GrunnlagMedPeriode(
                    fom = LocalDate.of(2022, 8, 1),
                    tom = null,
                    data =
                        listOf(
                            SoeskenMedIBeregning(HELSOESKEN_FOEDSELSNUMMER, true),
                        ),
                ),
            )

        runBlocking {
            beregningsGrunnlagService.lagreBeregningsGrunnlag(
                randomUUID(),
                LagreBeregningsGrunnlag(
                    soeskenMedIBeregning,
                    emptyList(),
                    BeregningsMetodeBeregningsgrunnlag(BeregningsMetode.BEST),
                ),
                mockk {
                    every { ident() } returns "Z123456"
                },
            )

            assertEquals(BeregningsMetode.BEST, slot.captured.beregningsMetode.beregningsMetode)

            verify(exactly = 1) { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(any()) }
        }
    }

    @Test
    fun `skal lagre beregningsmetode BP før reform uten søsken kaster feil VirkningstidsErFoerReformMenManglerSoeskenjustering`() {
        val behandling =
            mockBehandling(SakType.BARNEPENSJON, randomUUID(), virkningstidspunktdato = YearMonth.of(2023, 11))
        val slot = slot<BeregningsGrunnlag>()

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns behandling

        every { beregningsGrunnlagRepository.finnBeregningsGrunnlag(any()) } returns null
        every { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(capture(slot)) } returns true
        val hentOpplysningsgrunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns hentOpplysningsgrunnlag

        runBlocking {
            beregningsGrunnlagService.lagreBeregningsGrunnlag(
                randomUUID(),
                LagreBeregningsGrunnlag(
                    emptyList(),
                    emptyList(),
                    BeregningsMetodeBeregningsgrunnlag(BeregningsMetode.BEST),
                ),
                mockk {
                    every { ident() } returns "Z123456"
                },
            )
        }
        assertEquals(
            listOf(
                GrunnlagMedPeriode<List<SoeskenMedIBeregning>>(
                    emptyList(),
                    behandling.virkningstidspunkt?.dato?.atDay(1)!!,
                    null,
                ),
            ),
            slot.captured.soeskenMedIBeregning,
        )
    }

    @Test
    fun `skal hente overstyr beregning grunnlag`() {
        val behandlingId = randomUUID()

        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(behandlingId) } returns
            listOf(
                OverstyrBeregningGrunnlagDao(
                    id = randomUUID(),
                    behandlingId = behandlingId,
                    datoFOM = LocalDate.now().minusYears(12L),
                    datoTOM = LocalDate.now().minusYears(6L),
                    utbetaltBeloep = 123L,
                    foreldreloessats = false,
                    trygdetid = 10L,
                    trygdetidForIdent = null,
                    prorataBroekTeller = null,
                    prorataBroekNevner = null,
                    sakId = sakId1,
                    beskrivelse = "test periode 1",
                    aarsak = "ANNET",
                    kilde =
                        mockk {
                            every { ident } returns "Z123456"
                            every { tidspunkt } returns Tidspunkt.now()
                            every { type } returns ""
                        },
                ),
                OverstyrBeregningGrunnlagDao(
                    id = randomUUID(),
                    behandlingId = behandlingId,
                    datoFOM = LocalDate.now().minusYears(6L),
                    datoTOM = null,
                    utbetaltBeloep = 456L,
                    foreldreloessats = false,
                    trygdetid = 20L,
                    trygdetidForIdent = null,
                    prorataBroekTeller = null,
                    prorataBroekNevner = null,
                    sakId = sakId1,
                    beskrivelse = "test periode 2",
                    aarsak = "ANNET",
                    kilde =
                        mockk {
                            every { ident } returns "Z123456"
                            every { tidspunkt } returns Tidspunkt.now()
                            every { type } returns ""
                        },
                ),
            )

        val grunnlag =
            runBlocking { beregningsGrunnlagService.hentOverstyrBeregningGrunnlag(behandlingId) }

        grunnlag.perioder.let { perioder ->
            perioder.size shouldBe 2
            perioder.minBy { it.fom }.let { periode ->
                periode.fom shouldBe LocalDate.now().minusYears(12L)
                periode.tom shouldBe LocalDate.now().minusYears(6L)
                periode.data.utbetaltBeloep shouldBe 123L
                periode.data.trygdetid shouldBe 10L
            }
            perioder.maxBy { it.fom }.let { periode ->
                periode.fom shouldBe LocalDate.now().minusYears(6L)
                periode.tom shouldBe null
                periode.data.utbetaltBeloep shouldBe 456L
                periode.data.trygdetid shouldBe 20L
            }
        }

        verify(exactly = 1) {
            beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(behandlingId)
        }
    }

    @Test
    fun `skal lagre overstyr beregning grunnlag`() {
        val behandlingId = randomUUID()

        val slot = slot<List<OverstyrBeregningGrunnlagDao>>()

        val fom = LocalDate.now().minusYears(12)
        val tom = LocalDate.now().minusYears(6)

        coEvery {
            behandlingService.hentDetaljertBehandling(any(), any())
        } returns mockBehandling(SakType.BARNEPENSJON, randomUUID(), BehandlingType.FØRSTEGANGSBEHANDLING, sakId3)

        every {
            beregningsGrunnlagRepository.lagreOverstyrBeregningGrunnlagForBehandling(
                behandlingId,
                capture(slot),
            )
        } just runs
        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(behandlingId) } returns emptyList()

        runBlocking {
            beregningsGrunnlagService.lagreOverstyrBeregningGrunnlag(
                behandlingId = behandlingId,
                data =
                    OverstyrBeregningGrunnlagDTO(
                        perioder =
                            listOf(
                                GrunnlagMedPeriode(
                                    data =
                                        OverstyrBeregningGrunnlagData(
                                            utbetaltBeloep = 12L,
                                            foreldreloessats = false,
                                            trygdetid = 25L,
                                            trygdetidForIdent = null,
                                            prorataBroekTeller = null,
                                            prorataBroekNevner = null,
                                            beskrivelse = "test periode 1",
                                            aarsak = "ANNET",
                                        ),
                                    fom = fom,
                                    tom = tom,
                                ),
                            ),
                    ),
                brukerTokenInfo =
                    mockk {
                        every { ident() } returns "Z123456"
                    },
            )

            slot.captured.first().let { dao ->
                dao.behandlingId shouldBe behandlingId
                dao.datoFOM shouldBe fom
                dao.datoTOM shouldBe tom
                dao.utbetaltBeloep shouldBe 12L
                dao.trygdetid shouldBe 25L
                dao.sakId shouldBe sakId3
            }

            verify(exactly = 1) {
                beregningsGrunnlagRepository.lagreOverstyrBeregningGrunnlagForBehandling(behandlingId, any())
            }
        }
    }

    @Test
    fun `reguler overstyrt beregningsgrunnlag til sak med utbetalingsperioder før reguleringsmåned`() {
        val behandlingId = randomUUID()
        val behandling = mockk<DetaljertBehandling>()
        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(behandlingId) } returns
            listOf(
                overstyrtBeregningsgrunnlag(
                    behandlingId = behandlingId,
                    datoFOM = LocalDate.of(2023, JANUARY, 1),
                    datoTOM = LocalDate.of(2023, MARCH, 31),
                    utbetaltBeloep = 1000,
                ),
                overstyrtBeregningsgrunnlag(
                    behandlingId = behandlingId,
                    datoFOM = LocalDate.of(2023, APRIL, 1),
                    utbetaltBeloep = 2000,
                ),
            )
        coEvery { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling
        every { behandling.virkningstidspunkt() } returns
            Virkningstidspunkt(
                dato = YearMonth.of(2023, MAY),
                kilde = Grunnlagsopplysning.Saksbehandler.create(""),
                begrunnelse = "",
            )
        every { beregningsGrunnlagRepository.lagreOverstyrBeregningGrunnlagForBehandling(any(), any()) } returns Unit

        beregningsGrunnlagService.tilpassOverstyrtBeregningsgrunnlagForRegulering(
            behandlingId = behandlingId,
            bruker,
        )

        val forventet =
            listOf(
                overstyrtBeregningsgrunnlag(
                    behandlingId = behandlingId,
                    datoFOM = LocalDate.of(2023, JANUARY, 1),
                    datoTOM = LocalDate.of(2023, MARCH, 31),
                    utbetaltBeloep = 1000,
                ),
                overstyrtBeregningsgrunnlag(
                    behandlingId = behandlingId,
                    datoFOM = LocalDate.of(2023, APRIL, 1),
                    datoTOM = LocalDate.of(2023, APRIL, 30),
                    utbetaltBeloep = 2000,
                ),
                overstyrtBeregningsgrunnlag(
                    behandlingId = behandlingId,
                    datoFOM = LocalDate.of(2023, MAY, 1),
                    utbetaltBeloep = 2128,
                ),
            )
        verify {
            beregningsGrunnlagRepository.lagreOverstyrBeregningGrunnlagForBehandling(
                behandlingId,
                withArg {
                    it.size shouldBe 3
                    it[0].shouldBeEqualToIgnoringFields(
                        forventet[0],
                        OverstyrBeregningGrunnlagDao::id,
                        OverstyrBeregningGrunnlagDao::kilde,
                    )
                    it[1].shouldBeEqualToIgnoringFields(
                        forventet[1],
                        OverstyrBeregningGrunnlagDao::id,
                        OverstyrBeregningGrunnlagDao::kilde,
                    )
                    it[2].shouldBeEqualToIgnoringFields(
                        forventet[2],
                        OverstyrBeregningGrunnlagDao::id,
                        OverstyrBeregningGrunnlagDao::kilde,
                        OverstyrBeregningGrunnlagDao::reguleringRegelresultat,
                        OverstyrBeregningGrunnlagDao::beskrivelse,
                    )
                },
            )
        }
    }

    @Test
    fun `reguler overstyrt beregningsgrunnlag til sak med utbetalingsperioder etter reguleringsmåned`() {
        val behandlingId = randomUUID()
        val behandling = mockk<DetaljertBehandling>()
        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(behandlingId) } returns
            listOf(
                overstyrtBeregningsgrunnlag(
                    behandlingId = behandlingId,
                    datoFOM = LocalDate.of(2023, JUNE, 1),
                    utbetaltBeloep = 2000,
                    beskrivelse = "gammel beskrivelse",
                ),
            )
        coEvery { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling
        every { behandling.virkningstidspunkt() } returns
            Virkningstidspunkt(
                dato = YearMonth.of(2023, JUNE),
                kilde = Grunnlagsopplysning.Saksbehandler.create(""),
                begrunnelse = "",
            )
        every { beregningsGrunnlagRepository.lagreOverstyrBeregningGrunnlagForBehandling(any(), any()) } returns Unit

        beregningsGrunnlagService.tilpassOverstyrtBeregningsgrunnlagForRegulering(
            behandlingId = behandlingId,
            bruker,
        )

        val forventet =
            overstyrtBeregningsgrunnlag(
                behandlingId = behandlingId,
                datoFOM = LocalDate.of(2023, JUNE, 1),
                datoTOM = null,
                utbetaltBeloep = 2128,
                beskrivelse = "gammel beskrivelse",
            )
        verify {
            beregningsGrunnlagRepository.lagreOverstyrBeregningGrunnlagForBehandling(
                behandlingId,
                withArg {
                    it.size shouldBe 1
                    it[0].shouldBeEqualToIgnoringFields(
                        forventet,
                        OverstyrBeregningGrunnlagDao::id,
                        OverstyrBeregningGrunnlagDao::kilde,
                        OverstyrBeregningGrunnlagDao::reguleringRegelresultat,
                    )
                },
            )
        }
    }

    @Test
    fun `reguler overstyrt beregningsgrunnlag til sak med utbetalingsperuoder før og etter reguleringsmåned`() {
        val behandlingId = randomUUID()
        val behandling = mockk<DetaljertBehandling>()
        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(behandlingId) } returns
            listOf(
                overstyrtBeregningsgrunnlag(
                    behandlingId = behandlingId,
                    datoFOM = LocalDate.of(2023, APRIL, 1),
                    datoTOM = LocalDate.of(2023, JUNE, 30),
                    utbetaltBeloep = 2000,
                    beskrivelse = "gammel beskrivelse",
                ),
                overstyrtBeregningsgrunnlag(
                    behandlingId = behandlingId,
                    datoFOM = LocalDate.of(2023, JULY, 1),
                    utbetaltBeloep = 3000,
                    beskrivelse = "gammel beskrivelse",
                ),
            )
        coEvery { behandlingService.hentDetaljertBehandling(behandlingId, bruker) } returns behandling
        every { behandling.virkningstidspunkt() } returns
            Virkningstidspunkt(
                dato = YearMonth.of(2023, APRIL),
                kilde = Grunnlagsopplysning.Saksbehandler.create(""),
                begrunnelse = "",
            )
        every { beregningsGrunnlagRepository.lagreOverstyrBeregningGrunnlagForBehandling(any(), any()) } returns Unit

        beregningsGrunnlagService.tilpassOverstyrtBeregningsgrunnlagForRegulering(
            behandlingId = behandlingId,
            bruker,
        )

        val forventet =
            listOf(
                overstyrtBeregningsgrunnlag(
                    behandlingId = behandlingId,
                    datoFOM = LocalDate.of(2023, APRIL, 1),
                    datoTOM = LocalDate.of(2023, APRIL, 30),
                    utbetaltBeloep = 2000,
                    beskrivelse = "gammel beskrivelse",
                ),
                overstyrtBeregningsgrunnlag(
                    behandlingId = behandlingId,
                    datoFOM = LocalDate.of(2023, MAY, 1),
                    datoTOM = LocalDate.of(2023, JUNE, 30),
                    utbetaltBeloep = 2128,
                    beskrivelse = "gammel beskrivelse",
                ),
                overstyrtBeregningsgrunnlag(
                    behandlingId = behandlingId,
                    datoFOM = LocalDate.of(2023, JULY, 1),
                    datoTOM = null,
                    utbetaltBeloep = 3192,
                    beskrivelse = "gammel beskrivelse",
                ),
            )
        verify {
            beregningsGrunnlagRepository.lagreOverstyrBeregningGrunnlagForBehandling(
                behandlingId,
                withArg {
                    it.size shouldBe 3
                    it[0].shouldBeEqualToIgnoringFields(
                        forventet[0],
                        OverstyrBeregningGrunnlagDao::id,
                        OverstyrBeregningGrunnlagDao::kilde,
                        OverstyrBeregningGrunnlagDao::reguleringRegelresultat,
                    )
                    it[1].shouldBeEqualToIgnoringFields(
                        forventet[1],
                        OverstyrBeregningGrunnlagDao::id,
                        OverstyrBeregningGrunnlagDao::kilde,
                        OverstyrBeregningGrunnlagDao::reguleringRegelresultat,
                    )
                    it[2].shouldBeEqualToIgnoringFields(
                        forventet[2],
                        OverstyrBeregningGrunnlagDao::id,
                        OverstyrBeregningGrunnlagDao::kilde,
                        OverstyrBeregningGrunnlagDao::reguleringRegelresultat,
                    )
                },
            )
        }
    }

    @Test
    fun `hentEllerKopierOverstyrBeregningGrunnlag skal hente og kopiere forrige behandlings grunnlag hvis nåværende er tom`() {
        val sakId = SakId(1L)

        val behandlingId = randomUUID()
        val virkFoerstegangsbehandling = YearMonth.of(2024, 1)
        val foerstegangsbehandling =
            mockBehandling(
                type = SakType.BARNEPENSJON,
                virkningstidspunktdato = virkFoerstegangsbehandling,
                uuid = behandlingId,
                behandlingstype = BehandlingType.FØRSTEGANGSBEHANDLING,
                sakId = sakId,
            )

        val revurderingId = randomUUID()
        val virkRevurdering = YearMonth.of(2024, 6)
        val revurdering =
            mockBehandling(
                type = SakType.BARNEPENSJON,
                virkningstidspunktdato = virkRevurdering,
                uuid = revurderingId,
                behandlingstype = BehandlingType.REVURDERING,
                sakId = sakId,
            )
        coEvery { behandlingService.hentDetaljertBehandling(revurderingId, any()) } returns revurdering
        coEvery { behandlingService.hentDetaljertBehandling(behandlingId, any()) } returns foerstegangsbehandling
        every { beregningRepository.hentOverstyrBeregning(sakId) } returns overstyrBeregning(sakId)
        coEvery { vedtaksvurderingService.hentIverksatteVedtakISak(sakId) } returns
            listOf(
                mockVedtak(
                    behandlingId,
                    VedtakType.INNVILGELSE,
                ),
            )
        val overstyrtePerioderForrigeBehandling =
            listOf(
                overstyrtBeregningsgrunnlag(
                    behandlingId = behandlingId,
                    utbetaltBeloep = 1L,
                    datoFOM = virkFoerstegangsbehandling.atDay(1),
                ),
            )
        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(behandlingId) } returns
            overstyrtePerioderForrigeBehandling

        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(revurderingId) } returns emptyList()

        val slotOverstyrtePerioder = slot<List<OverstyrBeregningGrunnlagDao>>()
        every {
            beregningsGrunnlagRepository.lagreOverstyrBeregningGrunnlagForBehandling(
                revurderingId,
                capture(slotOverstyrtePerioder),
            )
        } just Runs

        val grunnlag =
            runBlocking { beregningsGrunnlagService.hentEllerKopierOverstyrBeregningGrunnlag(revurderingId, mockk(relaxed = true)) }
        assertEquals(1, grunnlag.perioder.size)

        val forrigePeriode = overstyrtePerioderForrigeBehandling.single()
        slotOverstyrtePerioder.captured.single().asClue {
            it.trygdetid shouldBe forrigePeriode.trygdetid
            it.utbetaltBeloep shouldBe forrigePeriode.utbetaltBeloep
            it.foreldreloessats shouldBe forrigePeriode.foreldreloessats
            it.prorataBroekNevner shouldBe forrigePeriode.prorataBroekNevner
            it.prorataBroekTeller shouldBe forrigePeriode.prorataBroekTeller
            it.datoFOM shouldBe forrigePeriode.datoFOM
            it.datoTOM shouldBe forrigePeriode.datoTOM
        }
    }

    @Test
    fun `hentEllerKopierOverstyrBeregningGrunnlag skal ikke kopiere forrige grunnlag hvis overstyrt beregning er deaktivert på saken`() {
        val sakId = SakId(1L)

        val forrigeBehandlingId = randomUUID()
        val forrigeBehandling =
            mockBehandling(
                type = SakType.BARNEPENSJON,
                virkningstidspunktdato = YearMonth.of(2024, 1),
                uuid = forrigeBehandlingId,
                behandlingstype = BehandlingType.REVURDERING,
                sakId = sakId,
            )

        val revurderingId = randomUUID()
        val revurdering =
            mockBehandling(
                type = SakType.BARNEPENSJON,
                virkningstidspunktdato = YearMonth.of(2024, 6),
                uuid = revurderingId,
                behandlingstype = BehandlingType.REVURDERING,
                sakId = sakId,
            )
        coEvery { behandlingService.hentDetaljertBehandling(revurderingId, any()) } returns revurdering
        coEvery { behandlingService.hentDetaljertBehandling(forrigeBehandlingId, any()) } returns forrigeBehandling
        // Overstyrt beregning er deaktivert på saken
        every { beregningRepository.hentOverstyrBeregning(sakId) } returns null
        coEvery { vedtaksvurderingService.hentIverksatteVedtakISak(sakId) } returns
            listOf(mockVedtak(forrigeBehandlingId, VedtakType.INNVILGELSE))
        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(revurderingId) } returns emptyList()

        val grunnlag =
            runBlocking { beregningsGrunnlagService.hentEllerKopierOverstyrBeregningGrunnlag(revurderingId, mockk(relaxed = true)) }

        grunnlag.perioder.shouldBe(emptyList())
        verify(exactly = 0) {
            beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(forrigeBehandlingId)
            beregningsGrunnlagRepository.lagreOverstyrBeregningGrunnlagForBehandling(any(), any())
        }
    }

    @Test
    fun `hentEllerKopierOverstyrBeregningGrunnlag skal ikke kopiere til en ferdigstilt behandling`() {
        val sakId = SakId(1L)

        val revurderingId = randomUUID()
        val revurdering =
            mockBehandling(
                type = SakType.BARNEPENSJON,
                virkningstidspunktdato = YearMonth.of(2024, 6),
                uuid = revurderingId,
                behandlingstype = BehandlingType.REVURDERING,
                sakId = sakId,
            )
        coEvery { behandlingService.hentDetaljertBehandling(revurderingId, any()) } returns revurdering
        // Behandlingen er ferdigstilt og kan ikke redigeres
        coEvery { behandlingStatusService.settTrygdetidOppdatert(revurderingId, any(), true) } throws
            TilstandException.UgyldigTilstand("Ugyldig status")
        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(revurderingId) } returns emptyList()

        val grunnlag =
            runBlocking { beregningsGrunnlagService.hentEllerKopierOverstyrBeregningGrunnlag(revurderingId, mockk(relaxed = true)) }

        grunnlag.perioder.shouldBe(emptyList())
        coVerify(exactly = 0) { vedtaksvurderingService.hentIverksatteVedtakISak(any()) }
        verify(exactly = 0) {
            beregningsGrunnlagRepository.lagreOverstyrBeregningGrunnlagForBehandling(any(), any())
        }
    }

    @Test
    fun `sjekkOmOverstyrtGrunnlagErLiktFoerVirk gir ingen feil i revurdering hvis kun denne behandling er overstyrt`() {
        val sakId = SakId(1L)

        val behandlingId = randomUUID()
        val virkFoerstegangsbehandling = YearMonth.of(2024, 6)
        val foerstegangsbehandling =
            mockBehandling(
                type = SakType.BARNEPENSJON,
                virkningstidspunktdato = virkFoerstegangsbehandling,
                uuid = behandlingId,
                behandlingstype = BehandlingType.FØRSTEGANGSBEHANDLING,
                sakId = sakId,
            )

        val revurderingId = randomUUID()
        val virkRevurdering = YearMonth.of(2024, 6)
        val revurdering =
            mockBehandling(
                type = SakType.BARNEPENSJON,
                virkningstidspunktdato = virkRevurdering,
                uuid = revurderingId,
                behandlingstype = BehandlingType.REVURDERING,
                sakId = sakId,
            )
        coEvery { behandlingService.hentDetaljertBehandling(revurderingId, any()) } returns revurdering
        coEvery { behandlingService.hentDetaljertBehandling(behandlingId, any()) } returns foerstegangsbehandling
        coEvery { vedtaksvurderingService.hentIverksatteVedtakISak(sakId) } returns
            listOf(
                mockVedtak(
                    behandlingId,
                    VedtakType.INNVILGELSE,
                ),
            )
        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(behandlingId) } returns emptyList()
        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(revurderingId) } returns
            listOf(
                overstyrtBeregningsgrunnlag(
                    behandlingId = revurderingId,
                    utbetaltBeloep = 1L,
                    datoFOM = virkRevurdering.atDay(1),
                ),
            )

        assertDoesNotThrow {
            beregningsGrunnlagService.sjekkOmOverstyrtGrunnlagErLiktFoerVirk(
                revurderingId,
                virkRevurdering,
                mockk(relaxed = true),
            )
        }
    }

    @Test
    fun `sjekkOmOverstyrtGrunnlagErLiktFoerVirk gir ingen feil i førstegangsbehandling`() {
        val sakId = SakId(1L)
        val behandlingId = UUID.randomUUID()
        val virk = YearMonth.of(2024, 6)
        val behandling =
            mockBehandling(
                type = SakType.BARNEPENSJON,
                virkningstidspunktdato = virk,
                uuid = behandlingId,
                behandlingstype = BehandlingType.FØRSTEGANGSBEHANDLING,
                sakId = sakId,
            )
        coEvery { behandlingService.hentDetaljertBehandling(behandlingId, any()) } returns behandling
        coEvery { vedtaksvurderingService.hentIverksatteVedtakISak(sakId) } returns emptyList()
        assertDoesNotThrow {
            beregningsGrunnlagService.sjekkOmOverstyrtGrunnlagErLiktFoerVirk(behandlingId, virk, mockk(relaxed = true))
        }
    }

    @Test
    fun `sjekkOmOverstyrtGrunnlagErLiktFoerVirk kaster ikke feil hvis det kun er endret i detaljer etter virk`() {
        val sakId = SakId(1L)

        val behandlingId = randomUUID()
        val virkFoerstegangsbehandling = YearMonth.of(2024, 1)
        val foerstegangsbehandling =
            mockBehandling(
                type = SakType.BARNEPENSJON,
                virkningstidspunktdato = virkFoerstegangsbehandling,
                uuid = behandlingId,
                behandlingstype = BehandlingType.FØRSTEGANGSBEHANDLING,
                sakId = sakId,
            )

        val revurderingId = randomUUID()
        val virkRevurdering = YearMonth.of(2024, 6)
        val revurdering =
            mockBehandling(
                type = SakType.BARNEPENSJON,
                virkningstidspunktdato = virkRevurdering,
                uuid = revurderingId,
                behandlingstype = BehandlingType.REVURDERING,
                sakId = sakId,
            )
        coEvery { behandlingService.hentDetaljertBehandling(revurderingId, any()) } returns revurdering
        coEvery { behandlingService.hentDetaljertBehandling(behandlingId, any()) } returns foerstegangsbehandling
        coEvery { vedtaksvurderingService.hentIverksatteVedtakISak(sakId) } returns
            listOf(
                mockVedtak(
                    behandlingId,
                    VedtakType.INNVILGELSE,
                ),
            )
        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(behandlingId) } returns
            listOf(
                overstyrtBeregningsgrunnlag(
                    behandlingId = behandlingId,
                    utbetaltBeloep = 1L,
                    datoFOM = virkFoerstegangsbehandling.atDay(1),
                ),
            )
        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(revurderingId) } returns
            listOf(
                overstyrtBeregningsgrunnlag(
                    behandlingId = behandlingId,
                    utbetaltBeloep = 1L,
                    datoFOM = virkFoerstegangsbehandling.atDay(1),
                    datoTOM = virkRevurdering.minusMonths(1).atEndOfMonth(),
                ),
                overstyrtBeregningsgrunnlag(
                    behandlingId = revurderingId,
                    utbetaltBeloep = 2L,
                    datoFOM = virkRevurdering.atDay(1),
                ),
            )

        assertDoesNotThrow {
            beregningsGrunnlagService.sjekkOmOverstyrtGrunnlagErLiktFoerVirk(
                revurderingId,
                virkRevurdering,
                mockk(relaxed = true),
            )
        }
    }

    @Test
    fun `sjekkOmOverstyrtGrunnlagErLiktFoerVirk kaster feil hvis det er endret i detaljer før virk`() {
        val sakId = SakId(1L)

        val behandlingId = randomUUID()
        val virkFoerstegangsbehandling = YearMonth.of(2024, 1)
        val foerstegangsbehandling =
            mockBehandling(
                type = SakType.BARNEPENSJON,
                virkningstidspunktdato = virkFoerstegangsbehandling,
                uuid = behandlingId,
                behandlingstype = BehandlingType.FØRSTEGANGSBEHANDLING,
                sakId = sakId,
            )

        val revurderingId = randomUUID()
        val virkRevurdering = YearMonth.of(2024, 6)
        val revurdering =
            mockBehandling(
                type = SakType.BARNEPENSJON,
                virkningstidspunktdato = virkRevurdering,
                uuid = revurderingId,
                behandlingstype = BehandlingType.REVURDERING,
                sakId = sakId,
            )
        coEvery { behandlingService.hentDetaljertBehandling(revurderingId, any()) } returns revurdering
        coEvery { behandlingService.hentDetaljertBehandling(behandlingId, any()) } returns foerstegangsbehandling
        coEvery { vedtaksvurderingService.hentIverksatteVedtakISak(sakId) } returns
            listOf(
                mockVedtak(
                    behandlingId,
                    VedtakType.INNVILGELSE,
                ),
            )
        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(behandlingId) } returns
            listOf(
                overstyrtBeregningsgrunnlag(
                    behandlingId = behandlingId,
                    utbetaltBeloep = 1L,
                    datoFOM = virkFoerstegangsbehandling.atDay(1),
                ),
            )
        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(revurderingId) } returns
            listOf(
                overstyrtBeregningsgrunnlag(
                    behandlingId = revurderingId,
                    utbetaltBeloep = 2L,
                    datoFOM = virkFoerstegangsbehandling.atDay(1),
                ),
            )

        assertThrows<OverstyrtBeregningsgrunnlagEndresFoerVirkException> {
            beregningsGrunnlagService.sjekkOmOverstyrtGrunnlagErLiktFoerVirk(
                revurderingId,
                virkRevurdering,
                mockk(relaxed = true),
            )
        }
    }

    @Test
    fun `sjekkOmOverstyrtGrunnlagErLiktFoerVirk kaster feil hvis det er manglende perioder før virk`() {
        val sakId = SakId(1L)

        val behandlingId = randomUUID()
        val virkFoerstegangsbehandling = YearMonth.of(2024, 1)
        val foerstegangsbehandling =
            mockBehandling(
                type = SakType.BARNEPENSJON,
                virkningstidspunktdato = virkFoerstegangsbehandling,
                uuid = behandlingId,
                behandlingstype = BehandlingType.FØRSTEGANGSBEHANDLING,
                sakId = sakId,
            )

        val revurderingId = randomUUID()
        val virkRevurdering = YearMonth.of(2024, 6)
        val revurdering =
            mockBehandling(
                type = SakType.BARNEPENSJON,
                virkningstidspunktdato = virkRevurdering,
                uuid = revurderingId,
                behandlingstype = BehandlingType.REVURDERING,
                sakId = sakId,
            )
        coEvery { behandlingService.hentDetaljertBehandling(revurderingId, any()) } returns revurdering
        coEvery { behandlingService.hentDetaljertBehandling(behandlingId, any()) } returns foerstegangsbehandling
        coEvery { vedtaksvurderingService.hentIverksatteVedtakISak(sakId) } returns
            listOf(
                mockVedtak(
                    behandlingId,
                    VedtakType.INNVILGELSE,
                ),
            )
        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(behandlingId) } returns
            listOf(
                overstyrtBeregningsgrunnlag(
                    behandlingId = behandlingId,
                    utbetaltBeloep = 1L,
                    datoFOM = virkFoerstegangsbehandling.atDay(1),
                ),
            )
        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(revurderingId) } returns
            listOf(
                overstyrtBeregningsgrunnlag(
                    behandlingId = revurderingId,
                    utbetaltBeloep = 2L,
                    datoFOM = virkRevurdering.atDay(1),
                ),
            )

        assertThrows<OverstyrtBeregningsgrunnlagEndresFoerVirkException> {
            beregningsGrunnlagService.sjekkOmOverstyrtGrunnlagErLiktFoerVirk(
                revurderingId,
                virkRevurdering,
                mockk(relaxed = true),
            )
        }
    }

    @Test
    fun `skal inkludere vedtaksperioder fra innvilgede perioder ved duplisering av grunnlag`() {
        val behandling = mockBehandling(SakType.BARNEPENSJON, randomUUID())
        val omregningsId = randomUUID()
        val behandlingsId = randomUUID()
        val slot = slot<BeregningsGrunnlag>()

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns behandling
        coEvery { vedtaksvurderingService.hentInnvilgedePerioder(any<SakId>()) } returns
            listOf(
                InnvilgetPeriode(
                    periode = Periode(YearMonth.of(2023, 1), YearMonth.of(2023, 6)),
                    vedtak = emptyList(),
                ),
                InnvilgetPeriode(
                    periode = Periode(YearMonth.of(2023, 9), null),
                    vedtak = emptyList(),
                ),
            )

        every { beregningsGrunnlagRepository.finnBeregningsGrunnlag(omregningsId) } returns null
        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(any()) } returns emptyList()
        every { beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingsId) } returns
            BeregningsGrunnlag(
                behandlingsId,
                Grunnlagsopplysning.Saksbehandler("Z123456", Tidspunkt.now()),
                emptyList(),
                BeregningsMetode.BEST.toGrunnlag(),
                emptyList(),
            )

        every { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(capture(slot)) } returns true
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns GrunnlagTestData().hentOpplysningsgrunnlag()

        runBlocking {
            beregningsGrunnlagService.dupliserBeregningsGrunnlag(omregningsId, behandlingsId, bruker)
        }

        slot.captured.vedtaksperioder.let { perioder ->
            assertNotNull(perioder)
            perioder!!.size shouldBe 2
            perioder[0].fraOgMed shouldBe YearMonth.of(2023, 1)
            perioder[0].tilOgMed shouldBe YearMonth.of(2023, 6)
            perioder[1].fraOgMed shouldBe YearMonth.of(2023, 9)
            perioder[1].tilOgMed shouldBe null
        }
    }

    @Test
    fun `skal sette vedtaksperioder til null hvis ingen innvilgede perioder`() {
        val behandling = mockBehandling(SakType.BARNEPENSJON, randomUUID())
        val omregningsId = randomUUID()
        val behandlingsId = randomUUID()
        val slot = slot<BeregningsGrunnlag>()

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns behandling
        coEvery { vedtaksvurderingService.hentInnvilgedePerioder(any<SakId>()) } returns emptyList()

        every { beregningsGrunnlagRepository.finnBeregningsGrunnlag(omregningsId) } returns null
        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(any()) } returns emptyList()
        every { beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingsId) } returns
            BeregningsGrunnlag(
                behandlingsId,
                Grunnlagsopplysning.Saksbehandler("Z123456", Tidspunkt.now()),
                emptyList(),
                BeregningsMetode.BEST.toGrunnlag(),
                emptyList(),
            )

        every { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(capture(slot)) } returns true
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns GrunnlagTestData().hentOpplysningsgrunnlag()

        runBlocking {
            beregningsGrunnlagService.dupliserBeregningsGrunnlag(omregningsId, behandlingsId, bruker)
        }

        slot.captured.vedtaksperioder shouldBe null
    }

    @Test
    fun `skal inkludere én vedtaksperiode når det ikke er hull`() {
        val behandling = mockBehandling(SakType.BARNEPENSJON, randomUUID())
        val omregningsId = randomUUID()
        val behandlingsId = randomUUID()
        val slot = slot<BeregningsGrunnlag>()

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns behandling
        coEvery { vedtaksvurderingService.hentInnvilgedePerioder(any<SakId>()) } returns
            listOf(
                InnvilgetPeriode(
                    periode = Periode(YearMonth.of(2023, 1), null),
                    vedtak = emptyList(),
                ),
            )

        every { beregningsGrunnlagRepository.finnBeregningsGrunnlag(omregningsId) } returns null
        every { beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(any()) } returns emptyList()
        every { beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingsId) } returns
            BeregningsGrunnlag(
                behandlingsId,
                Grunnlagsopplysning.Saksbehandler("Z123456", Tidspunkt.now()),
                emptyList(),
                BeregningsMetode.BEST.toGrunnlag(),
                emptyList(),
            )

        every { beregningsGrunnlagRepository.lagreBeregningsGrunnlag(capture(slot)) } returns true
        coEvery { grunnlagService.hentOpplysningsgrunnlag(any()) } returns GrunnlagTestData().hentOpplysningsgrunnlag()

        runBlocking {
            beregningsGrunnlagService.dupliserBeregningsGrunnlag(omregningsId, behandlingsId, bruker)
        }

        slot.captured.vedtaksperioder.let { perioder ->
            assertNotNull(perioder)
            perioder!!.size shouldBe 1
            perioder[0].fraOgMed shouldBe YearMonth.of(2023, 1)
            perioder[0].tilOgMed shouldBe null
        }
    }

    private fun mockBehandling(
        type: SakType,
        uuid: UUID,
        behandlingstype: BehandlingType = BehandlingType.FØRSTEGANGSBEHANDLING,
        sakId: SakId = sakId1,
        virkningstidspunktdato: YearMonth = REFORM_TIDSPUNKT_BP,
    ): DetaljertBehandling =
        mockk<DetaljertBehandling>().apply {
            every { id } returns uuid
            every { sak } returns sakId
            every { sakType } returns type
            every { behandlingType } returns behandlingstype
            every { virkningstidspunkt } returns VirkningstidspunktTestData.virkningstidsunkt(virkningstidspunktdato)
        }

    private fun beregningsgrunnlag(
        behandlingId: UUID = randomUUID(),
        soeskenMedIBeregning: List<GrunnlagMedPeriode<List<SoeskenMedIBeregning>>> = emptyList(),
        institusjonsoppholdBeregningsgrunnlag: List<GrunnlagMedPeriode<InstitusjonsoppholdBeregningsgrunnlag>> =
            emptyList(),
        kilde: Grunnlagsopplysning.Saksbehandler = Grunnlagsopplysning.Saksbehandler("test", Tidspunkt.now()),
    ): BeregningsGrunnlag =
        BeregningsGrunnlag(
            behandlingId = behandlingId,
            kilde = kilde,
            soeskenMedIBeregning = soeskenMedIBeregning,
            institusjonsopphold = institusjonsoppholdBeregningsgrunnlag,
            beregningsMetode = BeregningsMetode.NASJONAL.toGrunnlag(),
        )

    private fun mockVedtak(
        behandlingId: UUID,
        type: VedtakType,
    ) = vedtak(behandlingId = behandlingId, type = type)

    private fun overstyrBeregning(sakId: SakId) =
        OverstyrBeregning(
            sakId,
            "Test",
            Tidspunkt.now(),
            kategori = OverstyrtBeregningKategori.UKJENT_KATEGORI,
        )

    private fun overstyrtBeregningsgrunnlag(
        behandlingId: UUID = randomUUID(),
        utbetaltBeloep: Long = 0L,
        datoFOM: LocalDate,
        datoTOM: LocalDate? = null,
        beskrivelse: String = "",
    ) = OverstyrBeregningGrunnlagDao(
        id = randomUUID(),
        behandlingId = behandlingId,
        datoFOM = datoFOM,
        datoTOM = datoTOM,
        utbetaltBeloep = utbetaltBeloep,
        foreldreloessats = false,
        trygdetid = 0,
        trygdetidForIdent = "",
        prorataBroekTeller = null,
        prorataBroekNevner = null,
        sakId = SakId(123L),
        beskrivelse = beskrivelse,
        aarsak = "ANNET",
        kilde = Grunnlagsopplysning.Saksbehandler.create(""),
    )
}
