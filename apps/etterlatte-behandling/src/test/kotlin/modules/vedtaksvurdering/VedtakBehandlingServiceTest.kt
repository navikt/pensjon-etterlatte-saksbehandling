package no.nav.etterlatte.modules.vedtaksvurdering

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.Called
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.runs
import io.mockk.slot
import io.mockk.spyk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotliquery.queryOf
import no.nav.etterlatte.ConnectionAutoclosingTest
import no.nav.etterlatte.DatabaseExtension
import no.nav.etterlatte.Kontekst
import no.nav.etterlatte.Self
import no.nav.etterlatte.behandling.sakId1
import no.nav.etterlatte.common.ConnectionAutoclosingImpl
import no.nav.etterlatte.common.DatabaseContext
import no.nav.etterlatte.grunnbeloep.Grunnbeloep
import no.nav.etterlatte.inTransaction
import no.nav.etterlatte.lagContext
import no.nav.etterlatte.libs.common.Regelverk
import no.nav.etterlatte.libs.common.Vedtaksloesning
import no.nav.etterlatte.libs.common.behandling.BehandlingOpprinnelse
import no.nav.etterlatte.libs.common.behandling.BehandlingStatus
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.DetaljertBehandling
import no.nav.etterlatte.libs.common.behandling.Prosesstype
import no.nav.etterlatte.libs.common.behandling.RevurderingInfo
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.behandling.Virkningstidspunkt
import no.nav.etterlatte.libs.common.beregning.AvkortetYtelseDto
import no.nav.etterlatte.libs.common.beregning.AvkortingDto
import no.nav.etterlatte.libs.common.beregning.BeregningDTO
import no.nav.etterlatte.libs.common.beregning.Beregningsperiode
import no.nav.etterlatte.libs.common.beregning.Beregningstype
import no.nav.etterlatte.libs.common.feilhaandtering.InternfeilException
import no.nav.etterlatte.libs.common.grunnlag.Grunnlagsopplysning
import no.nav.etterlatte.libs.common.grunnlag.Metadata
import no.nav.etterlatte.libs.common.oppgave.VedtakEndringDTO
import no.nav.etterlatte.libs.common.person.Folkeregisteridentifikator
import no.nav.etterlatte.libs.common.rapidsandrivers.SKAL_SENDE_BREV
import no.nav.etterlatte.libs.common.sak.Sak
import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.libs.common.trygdetid.GrunnlagOpplysningerDto
import no.nav.etterlatte.libs.common.trygdetid.OpplysningerDifferanse
import no.nav.etterlatte.libs.common.trygdetid.TrygdetidDto
import no.nav.etterlatte.libs.common.vedtak.Attestasjon
import no.nav.etterlatte.libs.common.vedtak.UtbetalingsperiodeType
import no.nav.etterlatte.libs.common.vedtak.VedtakFattet
import no.nav.etterlatte.libs.common.vedtak.VedtakInnholdDto
import no.nav.etterlatte.libs.common.vedtak.VedtakKafkaHendelseHendelseType
import no.nav.etterlatte.libs.common.vedtak.VedtakStatus
import no.nav.etterlatte.libs.common.vedtak.VedtakType
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingDto
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingUtfall
import no.nav.etterlatte.libs.database.transaction
import no.nav.etterlatte.libs.testdata.grunnlag.GJENLEVENDE_FOEDSELSNUMMER
import no.nav.etterlatte.libs.testdata.grunnlag.SOEKER_FOEDSELSNUMMER
import no.nav.etterlatte.modules.behandling.BehandlingService
import no.nav.etterlatte.modules.behandling.BehandlingStatusService
import no.nav.etterlatte.modules.behandling.beregning.BeregningKlientIntern
import no.nav.etterlatte.modules.behandling.domain.Behandling
import no.nav.etterlatte.modules.behandling.etteroppgjoer.revurdering.EtteroppgjoerRevurderingService
import no.nav.etterlatte.modules.behandling.klienter.TrygdetidKlient
import no.nav.etterlatte.modules.grunnlag.GrunnlagService
import no.nav.etterlatte.modules.grunnlag.UlikVersjonGrunnlag
import no.nav.etterlatte.modules.sak.SakLesDao
import no.nav.etterlatte.modules.vedtaksvurdering.klienter.SamordningsKlient
import no.nav.etterlatte.modules.vedtaksvurdering.routes.UnderkjennVedtakDto
import no.nav.etterlatte.modules.vedtaksvurdering.routes.withSerializableRetry
import no.nav.etterlatte.modules.vedtaksvurdering.service.KanskjeAlleredeUtfoertOppdatering
import no.nav.etterlatte.modules.vedtaksvurdering.service.ManglerInntektForPaakrevdeAar
import no.nav.etterlatte.modules.vedtaksvurdering.service.VedtakBehandlingService
import no.nav.etterlatte.modules.vedtaksvurdering.service.VedtaksdataEndretUnderveis
import no.nav.etterlatte.modules.vedtaksvurdering.service.VilkaarsvurderingEndretUnderveis
import no.nav.etterlatte.modules.vedtaksvurdering.service.VirkningstidspunktEtterOpphoerException
import no.nav.etterlatte.modules.vedtaksvurdering.service.VirkningstidspunktOgOpphoerFomPaaSammeDatoException
import no.nav.etterlatte.modules.vilkaarsvurdering.service.BehandlingstilstandException
import no.nav.etterlatte.modules.vilkaarsvurdering.service.VilkaarsvurderingService
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.time.Month
import java.time.YearMonth
import java.util.UUID
import java.util.UUID.randomUUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.sql.DataSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@ExtendWith(DatabaseExtension::class)
internal class VedtakBehandlingServiceTest(
    private val dataSource: DataSource,
) {
    private val fellesGrunnlagVersjon: Long = 42
    private lateinit var repository: VedtaksvurderingRepository

    private val beregningKlientMock = mockk<BeregningKlientIntern>()
    private val samordningsKlientMock = mockk<SamordningsKlient>()
    private val trygdetidKlientMock = mockk<TrygdetidKlient>()
    private val etteroppgjoerRevurderingService = mockk<EtteroppgjoerRevurderingService>()
    private val vilkaarsvurderingService = mockk<VilkaarsvurderingService>()
    private val behandlingStatusService = mockk<BehandlingStatusService>()
    private val behandlingService = mockk<BehandlingService>()
    private val sakLesDao = mockk<SakLesDao>()
    private val grunnlagService = mockk<GrunnlagService>()

    private lateinit var service: VedtakBehandlingService

    private fun opprettService(repository: VedtaksvurderingRepository) =
        VedtakBehandlingService(
            vedtaksvurderingRepository = repository,
            beregningKlient = beregningKlientMock,
            samordningsKlient = samordningsKlientMock,
            trygdetidKlient = trygdetidKlientMock,
            etteroppgjorRevurderingService = etteroppgjoerRevurderingService,
            sakLesDao = sakLesDao,
            vilkaarsvurderingService = vilkaarsvurderingService,
            behandlingStatusService = behandlingStatusService,
            behandlingService = behandlingService,
            grunnlagService = grunnlagService,
        )

    @BeforeEach
    fun beforeEach() {
        repository = spyk(VedtaksvurderingRepository(ConnectionAutoclosingTest(dataSource)))
        service = opprettService(repository)
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()
        coEvery { beregningKlientMock.hentManglendeInntektsaar(any(), any()) } returns emptyList()
        coEvery { beregningKlientMock.opprettOppgaveHvisTidligAlderspensjon(any(), any()) } just runs
        every { grunnlagService.laasVersjonForBehandling(any()) } just runs
    }

    @AfterEach
    fun afterEach() {
        clearAllMocks()
    }

    @Test
    fun `skal ikke opprette vedtak for OMS naar det mangler inntekt for paakrevde aar`() {
        val behandlingId = randomUUID()
        val fom = YearMonth.of(2027, 1)
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = fom,
                behandlingId = behandlingId,
                saktype = SakType.OMSTILLINGSSTOENAD,
                revurderingAarsak = Revurderingaarsak.INNTEKTSENDRING,
            )
        every { sakLesDao.hentSak(any()) } returns
            mockk {
                every { sakType } returns SakType.OMSTILLINGSSTOENAD
            }
        every { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(fom, behandlingId, Beregningstype.OMS)
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns mockAvkorting(fom)
        coEvery { beregningKlientMock.hentManglendeInntektsaar(behandlingId, any()) } returns listOf(2027)
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        val feil =
            assertThrows<ManglerInntektForPaakrevdeAar> {
                service.opprettEllerOppdaterVedtak(behandlingId, saksbehandler)
            }

        feil.code shouldBe "VEDTAKSVURDERING_MANGLER_INNTEKTSAAR"
        feil.detail shouldBe
            "Det mangler forventet inntekt for 2027. " +
            "Legg inn forventet inntekt i inntektsavkortingen før vedtaket kan opprettes."
        repository.hentVedtak(behandlingId) shouldBe null
    }

    @Test
    fun `skal ikke fatte vedtak for OMS naar det mangler inntekt for paakrevde aar`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = VIRKNINGSTIDSPUNKT_JAN_2023
        coEvery { behandlingStatusService.sjekkOmKanFatteVedtak(any()) } just runs
        every { sakLesDao.hentSak(any()) } returns
            mockk {
                every { sakType } returns SakType.OMSTILLINGSSTOENAD
            }
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
                saktype = SakType.OMSTILLINGSSTOENAD,
            )
        every { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(virkningstidspunkt, behandlingId, Beregningstype.OMS)
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns mockAvkorting(virkningstidspunkt)
        coEvery { beregningKlientMock.hentManglendeInntektsaar(behandlingId, any()) } returns listOf(2023, 2024)
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        runBlocking {
            repository.opprettVedtak(
                opprettVedtak(virkningstidspunkt = virkningstidspunkt, behandlingId = behandlingId),
            )
            shouldThrow<ManglerInntektForPaakrevdeAar> {
                service.fattVedtak(behandlingId, saksbehandler)
            }
        }

        coVerify(exactly = 0) { behandlingStatusService.settFattetVedtak(any(), any(), any()) }
        repository.hentVedtak(behandlingId)!!.status shouldBe VedtakStatus.OPPRETTET
    }

    @Test
    fun `sjekker ikke manglende inntektsaar for barnepensjon`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = VIRKNINGSTIDSPUNKT_JAN_2023
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(virkningstidspunkt, behandlingId)
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(virkningstidspunkt, behandlingId, Beregningstype.BP)
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        service.opprettEllerOppdaterVedtak(behandlingId, saksbehandler)

        coVerify(exactly = 0) { beregningKlientMock.hentManglendeInntektsaar(any(), any()) }
    }

    @Test
    fun `forlenget omstillingsstønad gir tidsbegrenset innvilgelse og ikke endringsvedtak`() {
        val behandlingId = randomUUID()
        val fom = YearMonth.of(2027, 1)
        val tom = YearMonth.of(2027, 12)
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = fom,
                behandlingId = behandlingId,
                saktype = SakType.OMSTILLINGSSTOENAD,
                revurderingAarsak = Revurderingaarsak.FORLENGET_OMS,
                revurderingInfo = RevurderingInfo.ForlengetOms(fom, tom),
                opphoerFom = tom.plusMonths(1),
            )
        every { sakLesDao.hentSak(any()) } returns
            mockk {
                every { sakType } returns SakType.OMSTILLINGSSTOENAD
            }
        every { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(fom, behandlingId, Beregningstype.OMS)
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns mockAvkorting(fom)
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        val vedtak = service.opprettEllerOppdaterVedtak(behandlingId, saksbehandler)

        vedtak.type shouldBe VedtakType.INNVILGELSE
        val innhold = vedtak.innhold as VedtakInnhold.Behandling
        val utbetaling = innhold.utbetalingsperioder.single { it.type == UtbetalingsperiodeType.UTBETALING }
        utbetaling.periode.fom shouldBe fom
        utbetaling.periode.tom shouldBe tom
    }

    @Test
    fun `avslag paa forlenget omstillingsstønad oppretter ikke opphoer av eksisterende ytelse`() {
        val behandlingId = randomUUID()
        val fom = YearMonth.of(2027, 1)
        val tom = YearMonth.of(2027, 12)
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = fom,
                behandlingId = behandlingId,
                saktype = SakType.OMSTILLINGSSTOENAD,
                revurderingAarsak = Revurderingaarsak.FORLENGET_OMS,
                revurderingInfo = RevurderingInfo.ForlengetOms(fom, tom),
                opphoerFom = tom.plusMonths(1),
            )
        every { sakLesDao.hentSak(any()) } returns
            mockk {
                every { sakType } returns SakType.OMSTILLINGSSTOENAD
            }
        every { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns
            mockVilkaarsvurdering(VilkaarsvurderingUtfall.IKKE_OPPFYLT)
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        val vedtak = service.opprettEllerOppdaterVedtak(behandlingId, saksbehandler)

        vedtak.type shouldBe VedtakType.AVSLAG
        val innhold = vedtak.innhold as VedtakInnhold.Behandling
        innhold.utbetalingsperioder shouldBe emptyList()
        innhold.opphoerFraOgMed shouldBe null
    }

    @Test
    fun `skal opprette nytt vedtak`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = VIRKNINGSTIDSPUNKT_JAN_2023

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virkningstidspunkt,
                behandlingId,
            )
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(
                virkningstidspunkt = virkningstidspunkt,
                behandlingId = behandlingId,
                beregningstype = Beregningstype.BP,
            )
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns mockk()

        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        val vedtak = runBlocking { service.opprettEllerOppdaterVedtak(behandlingId, saksbehandler) }

        vedtak shouldNotBe null
        vedtak.status shouldBe VedtakStatus.OPPRETTET
    }

    @Test
    fun `skal bruke forhaandshentede vedtaksdata uten aa kalle beregning paa nytt`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = VIRKNINGSTIDSPUNKT_JAN_2023
        mockDatabasedataForVedtak(behandlingId, virkningstidspunkt, VilkaarsvurderingUtfall.OPPFYLT)
        val eksterneVedtaksdata =
            EksterneVedtaksdata(
                vilkaarsvurderingUtfall = VilkaarsvurderingUtfall.OPPFYLT,
                beregningOgAvkorting =
                    BeregningOgAvkorting(
                        beregning = mockBeregning(virkningstidspunkt, behandlingId, Beregningstype.BP),
                    ),
                etteroppgjoerResultat = null,
                behandlingsopplysninger =
                    BehandlingsopplysningerForVedtak.fra(
                        mockBehandling(
                            virkningstidspunkt,
                            behandlingId,
                        ),
                    ),
            )

        val vedtak = service.opprettEllerOppdaterVedtak(behandlingId, saksbehandler, eksterneVedtaksdata)

        vedtak.status shouldBe VedtakStatus.OPPRETTET
        (vedtak.innhold as VedtakInnhold.Behandling).beregning shouldNotBe null
        coVerify(exactly = 0) { beregningKlientMock.hentBeregning(any(), any()) }
    }

    @Test
    fun `skal ikke skrive vedtak hvis vilkaarsvurderingen er endret etter at vedtaksdata ble hentet`() {
        val behandlingId = randomUUID()
        mockDatabasedataForVedtak(behandlingId, VIRKNINGSTIDSPUNKT_JAN_2023, VilkaarsvurderingUtfall.IKKE_OPPFYLT)
        val eksterneVedtaksdata =
            EksterneVedtaksdata(
                vilkaarsvurderingUtfall = VilkaarsvurderingUtfall.OPPFYLT,
                beregningOgAvkorting =
                    BeregningOgAvkorting(
                        beregning = mockBeregning(VIRKNINGSTIDSPUNKT_JAN_2023, behandlingId, Beregningstype.BP),
                    ),
                etteroppgjoerResultat = null,
                behandlingsopplysninger =
                    BehandlingsopplysningerForVedtak.fra(mockBehandling(VIRKNINGSTIDSPUNKT_JAN_2023, behandlingId)),
            )

        shouldThrow<VilkaarsvurderingEndretUnderveis> {
            service.opprettEllerOppdaterVedtak(behandlingId, saksbehandler, eksterneVedtaksdata)
        }
        repository.hentVedtak(behandlingId) shouldBe null
    }

    private fun mockDatabasedataForVedtak(
        behandlingId: UUID,
        virkningstidspunkt: YearMonth,
        vilkaarsvurderingUtfall: VilkaarsvurderingUtfall,
    ) {
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(virkningstidspunkt, behandlingId)
        every { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        every { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns
            mockVilkaarsvurdering(vilkaarsvurderingUtfall)
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()
    }

    @ParameterizedTest
    @ValueSource(strings = ["virkningstidspunkt", "opphoerFraOgMed", "revurderingInfo", "revurderingsaarsak", "relatertBehandlingId"])
    fun `skal avvise gamle vedtaksdata naar behandlingsopplysninger endres`(felt: String) =
        runBlocking<Unit>(Kontekst.asContextElement(lagContext(Self("vedtakstest"), DatabaseContext(dataSource)))) {
            val behandlingId = randomUUID()
            val fom = VIRKNINGSTIDSPUNKT_JAN_2024
            mockDatabasedataForVedtak(behandlingId, fom, VilkaarsvurderingUtfall.OPPFYLT)
            val behandling = mockBehandling(fom, behandlingId, opphoerFom = fom.plusMonths(12))
            coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns behandling
            coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
                mockBeregning(
                    fom,
                    behandlingId,
                    beregningsperioder = listOf(mockBeregningsperiode(fom, fom.plusMonths(11))),
                )
            val skrivetjeneste = opprettService(VedtaksvurderingRepository(ConnectionAutoclosingImpl(dataSource)))
            val eksterneData = skrivetjeneste.hentEksterneVedtaksdata(behandlingId, saksbehandler)

            coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
                when (felt) {
                    "virkningstidspunkt" -> {
                        behandling.copy(
                            virkningstidspunkt =
                                behandling.virkningstidspunkt!!.copy(
                                    dato =
                                        fom.plusMonths(
                                            1,
                                        ),
                                ),
                        )
                    }

                    "opphoerFraOgMed" -> {
                        behandling.copy(opphoerFraOgMed = fom.plusMonths(6))
                    }

                    "revurderingInfo" -> {
                        behandling.copy(revurderingInfo = RevurderingInfo.ForlengetOms(fom, fom.plusMonths(5)))
                    }

                    "revurderingsaarsak" -> {
                        behandling.copy(revurderingsaarsak = Revurderingaarsak.ETTEROPPGJOER)
                    }

                    else -> {
                        behandling.copy(relatertBehandlingId = randomUUID())
                    }
                }

            shouldThrow<VedtaksdataEndretUnderveis> {
                inTransaction { skrivetjeneste.opprettEllerOppdaterVedtak(behandlingId, saksbehandler, eksterneData) }
            }
            inTransaction { repository.hentVedtak(behandlingId) } shouldBe null
            coVerify(exactly = 1) { beregningKlientMock.hentBeregning(any(), any()) }
        }

    @ParameterizedTest
    @ValueSource(strings = ["beregning", "avkorting"])
    fun `skal ikke overskrive et nyere vedtak med gamle eksterne data`(felt: String) =
        runBlocking<Unit>(Kontekst.asContextElement(lagContext(Self("vedtakstest"), DatabaseContext(dataSource)))) {
            val behandlingId = randomUUID()
            val fom = VIRKNINGSTIDSPUNKT_JAN_2024
            mockDatabasedataForVedtak(behandlingId, fom, VilkaarsvurderingUtfall.OPPFYLT)
            coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
                mockBehandling(fom, behandlingId, saktype = SakType.OMSTILLINGSSTOENAD)
            every { sakLesDao.hentSak(any()) } returns mockk { every { sakType } returns SakType.OMSTILLINGSSTOENAD }
            val beregning = mockBeregning(fom, behandlingId, Beregningstype.OMS)
            coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns beregning
            coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns mockAvkorting(fom)
            val skrivetjeneste = opprettService(VedtaksvurderingRepository(ConnectionAutoclosingImpl(dataSource)))
            val eldreData = skrivetjeneste.hentEksterneVedtaksdata(behandlingId, saksbehandler)

            if (felt == "beregning") {
                coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
                    mockBeregning(fom, behandlingId, Beregningstype.OMS)
            } else {
                coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns
                    mockAvkorting(
                        fom,
                        ytelseEtterAvkorting = 75,
                    )
            }
            val nyereData = skrivetjeneste.hentEksterneVedtaksdata(behandlingId, saksbehandler)
            val nyereVedtak =
                inTransaction { skrivetjeneste.opprettEllerOppdaterVedtak(behandlingId, saksbehandler, nyereData) }

            shouldThrow<VedtaksdataEndretUnderveis> {
                inTransaction { skrivetjeneste.opprettEllerOppdaterVedtak(behandlingId, saksbehandler, eldreData) }
            }
            inTransaction { repository.hentVedtak(behandlingId) } shouldBe nyereVedtak
        }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `skal kontrollere vedtaksdata paa nytt etter en reell serialiseringskonflikt`(endretBeregning: Boolean) =
        runBlocking<Unit>(Kontekst.asContextElement(lagContext(Self("vedtakstest"), DatabaseContext(dataSource)))) {
            val behandlingId = randomUUID()
            val fom = VIRKNINGSTIDSPUNKT_JAN_2024
            mockDatabasedataForVedtak(behandlingId, fom, VilkaarsvurderingUtfall.OPPFYLT)
            val behandling = mockBehandling(fom, behandlingId)
            coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns behandling
            coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns mockBeregning(fom, behandlingId)
            val skriverepository = VedtaksvurderingRepository(ConnectionAutoclosingImpl(dataSource))
            val skrivetjeneste = opprettService(skriverepository)
            val opprinneligeData = skrivetjeneste.hentEksterneVedtaksdata(behandlingId, saksbehandler)
            inTransaction { skrivetjeneste.opprettEllerOppdaterVedtak(behandlingId, saksbehandler, opprinneligeData) }
            val eldreData = skrivetjeneste.hentEksterneVedtaksdata(behandlingId, saksbehandler)
            coEvery {
                behandlingService.hentDetaljertBehandling(
                    any(),
                    any(),
                )
            } returns behandling.copy(status = BehandlingStatus.BEREGNET)
            if (endretBeregning) {
                coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns mockBeregning(fom, behandlingId)
            }
            val nyereData = skrivetjeneste.hentEksterneVedtaksdata(behandlingId, saksbehandler)
            val eldreHarLest = CountDownLatch(1)
            val nyereHarSkrevet = CountDownLatch(1)
            val forsoek = AtomicInteger()

            val eldreSkriving =
                async(
                    Dispatchers.IO +
                        Kontekst.asContextElement(
                            lagContext(
                                Self("eldre-vedtakstest"),
                                DatabaseContext(dataSource),
                            ),
                        ),
                ) {
                    val skriv = {
                        withSerializableRetry {
                            inTransaction {
                                if (forsoek.incrementAndGet() == 1) {
                                    skriverepository.hentVedtak(behandlingId)
                                    eldreHarLest.countDown()
                                    nyereHarSkrevet.await(10, TimeUnit.SECONDS) shouldBe true
                                }
                                skrivetjeneste.opprettEllerOppdaterVedtak(behandlingId, saksbehandler, eldreData)
                            }
                        }
                    }
                    if (endretBeregning) {
                        shouldThrow<VedtaksdataEndretUnderveis> { skriv() }
                    } else {
                        skriv()
                    }
                }

            val nyereVedtak =
                try {
                    eldreHarLest.await(10, TimeUnit.SECONDS) shouldBe true
                    inTransaction { skrivetjeneste.opprettEllerOppdaterVedtak(behandlingId, saksbehandler, nyereData) }
                } finally {
                    nyereHarSkrevet.countDown()
                }
            eldreSkriving.await()

            forsoek.get() shouldBe 2
            val innhold =
                inTransaction { skriverepository.hentVedtak(behandlingId) }!!.innhold as VedtakInnhold.Behandling
            val nyereInnhold = nyereVedtak.innhold as VedtakInnhold.Behandling
            innhold.beregning shouldBe nyereInnhold.beregning
            innhold.utbetalingsperioder.map { it.copy(id = null) } shouldBe
                nyereInnhold.utbetalingsperioder.map { it.copy(id = null) }
            coVerify(exactly = 3) { beregningKlientMock.hentBeregning(any(), any()) }
        }

    @ParameterizedTest
    @ValueSource(strings = ["grunnlagVersjon", "FATTET_VEDTAK", "ATTESTERT"])
    fun `eksisterende kontroller skal stoppe ugyldig skriving med forhaandshentede data`(endring: String) =
        runBlocking<Unit>(Kontekst.asContextElement(lagContext(Self("vedtakstest"), DatabaseContext(dataSource)))) {
            val behandlingId = randomUUID()
            val fom = VIRKNINGSTIDSPUNKT_JAN_2024
            mockDatabasedataForVedtak(behandlingId, fom, VilkaarsvurderingUtfall.OPPFYLT)
            coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns mockBeregning(fom, behandlingId)
            val skriverepository = VedtaksvurderingRepository(ConnectionAutoclosingImpl(dataSource))
            val skrivetjeneste = opprettService(skriverepository)
            val opprinneligeData = skrivetjeneste.hentEksterneVedtaksdata(behandlingId, saksbehandler)
            inTransaction { skrivetjeneste.opprettEllerOppdaterVedtak(behandlingId, saksbehandler, opprinneligeData) }
            val eksterneData = skrivetjeneste.hentEksterneVedtaksdata(behandlingId, saksbehandler)

            if (endring == "grunnlagVersjon") {
                val vilkaarsvurdering = mockVilkaarsvurdering()
                every { vilkaarsvurdering.grunnlagVersjon } returns fellesGrunnlagVersjon + 1
                every { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns vilkaarsvurdering
                shouldThrow<UlikVersjonGrunnlag> {
                    inTransaction {
                        skrivetjeneste.opprettEllerOppdaterVedtak(
                            behandlingId,
                            saksbehandler,
                            eksterneData,
                        )
                    }
                }
            } else {
                val ferdigVedtak =
                    inTransaction {
                        val fattet =
                            skriverepository.fattVedtak(
                                behandlingId,
                                VedtakFattet(SAKSBEHANDLER_1, ENHET_1, Tidspunkt.now()),
                            )
                        if (endring == "ATTESTERT") {
                            skriverepository.attesterVedtak(
                                behandlingId,
                                Attestasjon(SAKSBEHANDLER_2, ENHET_1, Tidspunkt.now()),
                            )
                        } else {
                            fattet
                        }
                    }
                shouldThrow<InternfeilException> {
                    inTransaction {
                        skrivetjeneste.opprettEllerOppdaterVedtak(
                            behandlingId,
                            saksbehandler,
                            eksterneData,
                        )
                    }
                }
                inTransaction { skriverepository.hentVedtak(behandlingId) } shouldBe ferdigVedtak
            }
        }

    @Test
    fun `vedtak for opphoer skal legge til opphor fra og med`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = VIRKNINGSTIDSPUNKT_JAN_2023

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
                revurderingAarsak = Revurderingaarsak.ALDERSOVERGANG,
            )
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns
            mockVilkaarsvurdering(
                utfall = VilkaarsvurderingUtfall.IKKE_OPPFYLT,
            )

        val vedtak = runBlocking { service.opprettEllerOppdaterVedtak(behandlingId, saksbehandler) }
        vedtak.type shouldBe VedtakType.OPPHOER
        (vedtak.innhold as VedtakInnhold.Behandling).opphoerFraOgMed shouldBe VIRKNINGSTIDSPUNKT_JAN_2023
    }

    @Test
    fun `vedtak skal viderefoere opphoer fra og med hvis finnes`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = VIRKNINGSTIDSPUNKT_JAN_2023

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
                revurderingAarsak = Revurderingaarsak.REGULERING,
                opphoerFom = YearMonth.of(2023, 3),
            )
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(
                virkningstidspunkt = virkningstidspunkt,
                behandlingId = behandlingId,
                beregningstype = Beregningstype.BP,
            )
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns mockk()
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        val vedtak = runBlocking { service.opprettEllerOppdaterVedtak(behandlingId, saksbehandler) }

        (vedtak.innhold as VedtakInnhold.Behandling).opphoerFraOgMed shouldBe YearMonth.of(2023, 3)
    }

    @Test
    fun `vedtak med opphoer fom foer virkningstidspunkt skal kaste exception`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = YearMonth.of(2023, 3)

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
                revurderingAarsak = Revurderingaarsak.ANNEN,
                opphoerFom = virkningstidspunkt.minusMonths(1),
            )
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(
                virkningstidspunkt = virkningstidspunkt,
                behandlingId = behandlingId,
                beregningstype = Beregningstype.BP,
            )
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns mockk()

        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        assertThrows<VirkningstidspunktEtterOpphoerException> {
            runBlocking {
                service.opprettEllerOppdaterVedtak(
                    behandlingId,
                    saksbehandler,
                )
            }
        }
    }

    @Test
    fun `skal opprette og hente nytt vedtak`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = VIRKNINGSTIDSPUNKT_JAN_2023
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
            )
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(virkningstidspunkt, behandlingId)
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns
            mockAvkorting()
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        val vedtak =
            runBlocking {
                service.opprettEllerOppdaterVedtak(behandlingId, saksbehandler)
            }

        vedtak shouldNotBe null
        vedtak.status shouldBe VedtakStatus.OPPRETTET
    }

    @Test
    fun `skal ikke kunne oppdatere allerede fattet vedtak`() {
        val behandlingId = randomUUID()

        runBlocking {
            repository.opprettVedtak(opprettVedtak(behandlingId = behandlingId))
            repository.fattVedtak(
                behandlingId,
                VedtakFattet(
                    ansvarligSaksbehandler = SAKSBEHANDLER_1,
                    ansvarligEnhet = ENHET_1,
                    tidspunkt = Tidspunkt.now(),
                ),
            )

            assertThrows<InternfeilException> {
                service.opprettEllerOppdaterVedtak(behandlingId, saksbehandler)
            }
        }
    }

    @Test
    fun `kan attestere opphørsvedtak på revurderinger av dødsfall`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = YearMonth.of(2022, 8)
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_2,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery {
            behandlingStatusService.settFattetVedtak(any(), any(), any())
            behandlingStatusService.sjekkOmKanAttestere(any())
        } just runs
        coEvery { behandlingStatusService.settAttestertVedtak(any(), any(), any()) } just runs
        coEvery { behandlingService.hentBehandling(any()) } returns mockk<Behandling>()
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
                revurderingAarsak = Revurderingaarsak.DOEDSFALL,
            )
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(virkningstidspunkt, behandlingId)
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns
            mockAvkorting()

        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        runBlocking {
            repository.opprettVedtak(opprettVedtak(behandlingId = behandlingId, type = VedtakType.OPPHOER))
            repository.fattVedtak(
                behandlingId = behandlingId,
                vedtakFattet =
                    VedtakFattet(
                        ansvarligSaksbehandler = saksbehandler.ident,
                        ansvarligEnhet = ENHET_1,
                        tidspunkt = Tidspunkt.now(),
                    ),
            )

            assertDoesNotThrow {
                service.attesterVedtak(behandlingId, "", attestant)
            }
        }
    }

    @Test
    fun `skal oppdatere virkningstidspunkt på vedtak som ikke er fattet`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt2023 = VIRKNINGSTIDSPUNKT_JAN_2023
        val virkningstidspunkt2024 = VIRKNINGSTIDSPUNKT_JAN_2024

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt2024,
                behandlingId = behandlingId,
            )
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(
                virkningstidspunkt = virkningstidspunkt2024,
                behandlingId = behandlingId,
            )
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns mockAvkorting()
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        val oppdatertVedtak =
            runBlocking {
                val nyttVedtak =
                    repository.opprettVedtak(
                        opprettVedtak(
                            virkningstidspunkt = virkningstidspunkt2023,
                            behandlingId = behandlingId,
                        ),
                    )
                (nyttVedtak.innhold as VedtakInnhold.Behandling).virkningstidspunkt shouldBe virkningstidspunkt2023

                service.opprettEllerOppdaterVedtak(behandlingId = behandlingId, brukerTokenInfo = saksbehandler)
            }

        (oppdatertVedtak.innhold as VedtakInnhold.Behandling).virkningstidspunkt shouldBe virkningstidspunkt2024
    }

    @Test
    fun `vedtak for opphoer skal oppdatere opphør fra og med`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = YearMonth.of(2023, 3)
        val endretVirkningstidspunkt = YearMonth.of(2023, 4)

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
                revurderingAarsak = Revurderingaarsak.ALDERSOVERGANG,
            ) andThen
            mockBehandling(
                virk = endretVirkningstidspunkt,
                behandlingId = behandlingId,
                revurderingAarsak = Revurderingaarsak.ALDERSOVERGANG,
            )
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns
            mockVilkaarsvurdering(
                utfall = VilkaarsvurderingUtfall.IKKE_OPPFYLT,
            )

        runBlocking { service.opprettEllerOppdaterVedtak(behandlingId, saksbehandler) }
        val vedtak = runBlocking { service.opprettEllerOppdaterVedtak(behandlingId, saksbehandler) }

        (vedtak.innhold as VedtakInnhold.Behandling).opphoerFraOgMed shouldBe endretVirkningstidspunkt
    }

    @Test
    fun `vedtak som oppdateres fra opphoer til endring skal viderefoere tidligere opphor fra og med`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = YearMonth.of(2023, 3)
        val opphoerFom = YearMonth.of(2023, 4)

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
                revurderingAarsak = Revurderingaarsak.ALDERSOVERGANG,
                opphoerFom = opphoerFom,
            )
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns
            mockVilkaarsvurdering(
                utfall = VilkaarsvurderingUtfall.IKKE_OPPFYLT,
            ) andThen mockVilkaarsvurdering()

        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(virkningstidspunkt, behandlingId)
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns mockAvkorting()
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        runBlocking { service.opprettEllerOppdaterVedtak(behandlingId, saksbehandler) }
        val vedtak = runBlocking { service.opprettEllerOppdaterVedtak(behandlingId, saksbehandler) }

        (vedtak.innhold as VedtakInnhold.Behandling).opphoerFraOgMed shouldBe opphoerFom
    }

    @Test
    fun `vedtak som oppdateres fra opphoer til endring med virk fom samme som opphoer fom skal kaste exception`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = YearMonth.of(2023, 3)
        val opphoerFom = YearMonth.of(2023, 3)

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
                revurderingAarsak = Revurderingaarsak.ALDERSOVERGANG,
                opphoerFom = opphoerFom,
            )
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns
            mockVilkaarsvurdering(
                utfall = VilkaarsvurderingUtfall.IKKE_OPPFYLT,
            ) andThen mockVilkaarsvurdering()

        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(virkningstidspunkt, behandlingId)
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns mockAvkorting()
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        runBlocking { service.opprettEllerOppdaterVedtak(behandlingId, saksbehandler) }
        assertThrows<VirkningstidspunktOgOpphoerFomPaaSammeDatoException> {
            runBlocking { service.opprettEllerOppdaterVedtak(behandlingId, saksbehandler) }
        }
    }

    @Test
    fun `skal fatte vedtak`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = VIRKNINGSTIDSPUNKT_JAN_2023
        val gjeldendeSaksbehandler = saksbehandler
        coEvery { behandlingStatusService.sjekkOmKanFatteVedtak(any()) } just runs
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { behandlingStatusService.settFattetVedtak(any(), any(), any()) } just runs
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
            )
        coEvery { behandlingService.hentBehandling(any()) } returns mockk()
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(virkningstidspunkt, behandlingId)
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns null
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        val fattetVedtak =
            runBlocking {
                repository.opprettVedtak(
                    opprettVedtak(virkningstidspunkt = virkningstidspunkt, behandlingId = behandlingId),
                )
                service.fattVedtak(behandlingId, gjeldendeSaksbehandler)
            }

        fattetVedtak shouldNotBe null
        with(fattetVedtak.vedtak.vedtakFattet!!) {
            ansvarligSaksbehandler shouldBe gjeldendeSaksbehandler.ident
            ansvarligEnhet shouldBe ENHET_1
            tidspunkt shouldNotBe null
        }

        coVerify(exactly = 1) { behandlingStatusService.sjekkOmKanFatteVedtak(any()) }
    }

    @Test
    fun `ved fatting av vedtak skal oppdatert beregning, vilkaarsvurdering, trygdetid og behandling brukes`() {
        val behandlingId = randomUUID()
        coEvery { behandlingStatusService.sjekkOmKanFatteVedtak(any()) } just runs
        val virkningstidspunktGammel = VIRKNINGSTIDSPUNKT_JAN_2024
        val virkningstidspunktNy = virkningstidspunktGammel.plusMonths(1)
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = GJENLEVENDE_FOEDSELSNUMMER.value,
                sakType = SakType.OMSTILLINGSSTOENAD,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )

        coEvery { behandlingStatusService.settFattetVedtak(any(), any(), any()) } just runs
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunktGammel,
                behandlingId = behandlingId,
                saktype = SakType.OMSTILLINGSSTOENAD,
            ) andThen
            mockBehandling(
                virk = virkningstidspunktNy,
                behandlingId = behandlingId,
                saktype = SakType.OMSTILLINGSSTOENAD,
            )
        coEvery { behandlingService.hentBehandling(any()) } returns mockk()
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(
                virkningstidspunkt = virkningstidspunktGammel,
                behandlingId = behandlingId,
                beregningstype = Beregningstype.OMS,
            ) andThen
            mockBeregning(
                virkningstidspunkt = virkningstidspunktNy,
                behandlingId = behandlingId,
                beregningstype = Beregningstype.OMS,
            )
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns
            mockAvkorting(virkningstidspunkt = virkningstidspunktGammel, ytelseEtterAvkorting = 4000) andThen
            mockAvkorting(virkningstidspunkt = virkningstidspunktNy, ytelseEtterAvkorting = 0)
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        val opprinneligVedtak =
            runBlocking {
                service.opprettEllerOppdaterVedtak(behandlingId = behandlingId, brukerTokenInfo = saksbehandler)
            }
        val oppdatertVedtak =
            runBlocking {
                service.fattVedtak(behandlingId = behandlingId, brukerTokenInfo = saksbehandler)
            }.vedtak

        with(opprinneligVedtak.innhold as VedtakInnhold.Behandling) {
            Assertions.assertEquals(virkningstidspunktGammel, virkningstidspunkt)
            Assertions.assertEquals(utbetalingsperioder[0].beloep, BigDecimal("4000"))
        }
        with(oppdatertVedtak.innhold as VedtakInnholdDto.VedtakBehandlingDto) {
            Assertions.assertEquals(virkningstidspunktNy, virkningstidspunkt)
            Assertions.assertEquals(utbetalingsperioder[0].beloep, BigDecimal("0"))
        }

        coVerify(exactly = 1) { behandlingStatusService.sjekkOmKanFatteVedtak(any()) }
    }

    @Test
    fun `skal ikke fatte vedtak naar behandling er i ugyldig tilstand`() {
        val behandlingId = randomUUID()

        coEvery { behandlingStatusService.sjekkOmKanFatteVedtak(any()) } throws
            BehandlingstilstandException("Behandling i ugyldig tilstand")
        coEvery { behandlingService.hentBehandling(any()) } returns mockk()

        runBlocking {
            assertThrows<BehandlingstilstandException> {
                repository.opprettVedtak(opprettVedtak(behandlingId = behandlingId))
                service.fattVedtak(behandlingId, saksbehandler)
            }
        }
    }

    @Test
    fun `skal ikke fatte vedtak naar vedtak allerede er fattet`() {
        val behandlingId = randomUUID()

        coEvery { behandlingStatusService.sjekkOmKanFatteVedtak(any()) } just runs
        coEvery { behandlingService.hentBehandling(any()) } returns mockk()

        runBlocking {
            repository.opprettVedtak(opprettVedtak(behandlingId = behandlingId))
            repository.fattVedtak(
                behandlingId,
                VedtakFattet(
                    ansvarligSaksbehandler = SAKSBEHANDLER_1,
                    ansvarligEnhet = ENHET_1,
                    tidspunkt = Tidspunkt.now(),
                ),
            )

            assertThrows<InternfeilException> {
                service.fattVedtak(behandlingId, saksbehandler)
            }
        }
    }

    @Test
    fun `skal rulle tilbake vedtak som blir fattet hvis attesteringsoppgave feiler`() {
        val behandlingId = randomUUID()
        val sakId = sakId1
        val virkningstidspunkt = YearMonth.of(2022, Month.AUGUST)
        val gjeldendeSaksbehandler = saksbehandler

        coEvery { behandlingStatusService.sjekkOmKanFatteVedtak(behandlingId) } just runs
        coEvery {
            behandlingStatusService.settFattetVedtak(any(), any(), any())
        } throws RuntimeException("Å nei")
        coEvery { behandlingService.hentDetaljertBehandling(behandlingId, any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
                sakId = sakId,
            )
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                SAKSBEHANDLER_1,
                SakType.BARNEPENSJON,
                sakId,
                ENHET_2,
                null,
                null,
            )
        coEvery {
            vilkaarsvurderingService.hentVilkaarsvurderingDto(behandlingId)
        } returns mockVilkaarsvurdering()
        coEvery {
            beregningKlientMock.hentBeregning(any(), any())
        } returns mockBeregning(virkningstidspunkt = virkningstidspunkt, behandlingId = behandlingId)

        coEvery {
            beregningKlientMock.hentAvkorting(behandlingId, any())
        } returns mockAvkorting()

        val opprettetVedtak =
            repository.opprettVedtak(
                opprettVedtak(virkningstidspunkt = virkningstidspunkt, behandlingId = behandlingId, sakId = sakId),
            )

        assertThrows<Exception> {
            runBlocking {
                service.fattVedtak(behandlingId, gjeldendeSaksbehandler)
            }
        }
        val vedtakEtterFeiletFatting = repository.hentVedtak(behandlingId)
        Assertions.assertEquals(opprettetVedtak, vedtakEtterFeiletFatting)

        // Sjekker også at den respekterer opprinnelig status på vedtak:
        val returnertVedtak = opprettetVedtak.copy(status = VedtakStatus.RETURNERT)
        dataSource.transaction { tx ->
            queryOf(
                "UPDATE vedtak SET vedtakstatus = :vedtakstatus WHERE behandlingid = :behandlingId",
                mapOf(
                    "vedtakstatus" to returnertVedtak.status.name,
                    "behandlingId" to returnertVedtak.behandlingId,
                ),
            ).let { query -> tx.run(query.asUpdate) }
        }

        assertThrows<Exception> {
            runBlocking {
                service.fattVedtak(behandlingId, gjeldendeSaksbehandler)
            }
        }
        val returnertVedtakEtterFeiletFatting = repository.hentVedtak(behandlingId)
        Assertions.assertEquals(returnertVedtak, returnertVedtakEtterFeiletFatting)
    }

    @Test
    fun `skal attestere vedtak`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = VIRKNINGSTIDSPUNKT_JAN_2023
        val gjeldendeSaksbehandler = saksbehandler
        val attestant = attestant
        coEvery { behandlingStatusService.sjekkOmKanFatteVedtak(any()) } just runs
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_2,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { behandlingStatusService.sjekkOmKanAttestere(any()) } just runs
        coEvery { behandlingStatusService.settAttestertVedtak(any(), any(), any()) } just runs
        coEvery { behandlingStatusService.settFattetVedtak(any(), any(), any()) } just runs
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
            )
        coEvery { behandlingService.hentBehandling(any()) } returns mockk()
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(virkningstidspunkt = virkningstidspunkt, behandlingId = behandlingId)
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns null
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        val attestertVedtak =
            runBlocking {
                repository.opprettVedtak(
                    opprettVedtak(virkningstidspunkt = virkningstidspunkt, behandlingId = behandlingId),
                )
                service.fattVedtak(behandlingId, gjeldendeSaksbehandler)
                service.attesterVedtak(behandlingId, KOMMENTAR, attestant)
            }

        attestertVedtak shouldNotBe null
        with(attestertVedtak.vedtak.attestasjon!!) {
            this.attestant shouldBe attestant.ident
            attesterendeEnhet shouldBe ENHET_2
            tidspunkt shouldNotBe null
        }
        verify { grunnlagService.laasVersjonForBehandling(behandlingId) }
        coVerify(exactly = 0) { beregningKlientMock.opprettOppgaveHvisTidligAlderspensjon(any(), any()) }

        val hendelse = slot<VedtakEndringDTO>()
        coVerify(exactly = 1) { behandlingStatusService.sjekkOmKanAttestere(any()) }
        coVerify(exactly = 1) { behandlingStatusService.settAttestertVedtak(any(), capture(hendelse), any()) }
        hendelse.captured.vedtakHendelse.kommentar shouldBe KOMMENTAR
        hendelse.captured.sakIdOgReferanse.referanse shouldBe behandlingId.toString()
    }

    @Test
    fun `attestering av omstillingsstoenad sjekker tidlig alderspensjon`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = VIRKNINGSTIDSPUNKT_JAN_2023
        coEvery { behandlingStatusService.sjekkOmKanFatteVedtak(any()) } just runs
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.OMSTILLINGSSTOENAD,
                id = sakId1,
                enhet = ENHET_2,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { behandlingStatusService.sjekkOmKanAttestere(any()) } just runs
        coEvery { behandlingStatusService.settAttestertVedtak(any(), any(), any()) } just runs
        coEvery { behandlingStatusService.settFattetVedtak(any(), any(), any()) } just runs
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
                saktype = SakType.OMSTILLINGSSTOENAD,
            )
        coEvery { behandlingService.hentBehandling(any()) } returns mockk()
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(virkningstidspunkt, behandlingId, Beregningstype.OMS)
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns mockAvkorting(virkningstidspunkt)
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        runBlocking {
            repository.opprettVedtak(
                opprettVedtak(virkningstidspunkt = virkningstidspunkt, behandlingId = behandlingId),
            )
            service.fattVedtak(behandlingId, saksbehandler)
            service.attesterVedtak(behandlingId, KOMMENTAR, attestant)
        }

        coVerify(exactly = 1) { beregningKlientMock.opprettOppgaveHvisTidligAlderspensjon(any(), any()) }
    }

    @Test
    fun `attestering av egen sak kaster feil`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = VIRKNINGSTIDSPUNKT_JAN_2023
        val gjeldendeSaksbehandler = saksbehandler
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_2,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { behandlingStatusService.settFattetVedtak(any(), any(), any()) } just runs
        coEvery { behandlingStatusService.sjekkOmKanFatteVedtak(any()) } just runs
        coEvery { behandlingStatusService.sjekkOmKanAttestere(any()) } just runs
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
            )
        coEvery { behandlingService.hentBehandling(any()) } returns mockk()
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(virkningstidspunkt = virkningstidspunkt, behandlingId = behandlingId)
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns null
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        runBlocking {
            repository.opprettVedtak(
                opprettVedtak(virkningstidspunkt = virkningstidspunkt, behandlingId = behandlingId),
            )
            service.fattVedtak(behandlingId, gjeldendeSaksbehandler)

            shouldThrow<UgyldigAttestantException> {
                service.attesterVedtak(behandlingId, KOMMENTAR, gjeldendeSaksbehandler)
            }
        }

        coVerify {
            behandlingStatusService.sjekkOmKanFatteVedtak(any())
            behandlingStatusService.settFattetVedtak(any(), any(), any())
            behandlingStatusService.sjekkOmKanAttestere(any())
        }
    }

    @Test
    fun `attestering av regulering skal ikke foere til brevutsending`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = VIRKNINGSTIDSPUNKT_JAN_2023
        val gjeldendeSaksbehandler = saksbehandler
        val attestant = attestant

        val regulering =
            DetaljertBehandling(
                id = behandlingId,
                sak = sakId1,
                sakType = SakType.BARNEPENSJON,
                behandlingType = BehandlingType.REVURDERING,
                revurderingsaarsak = Revurderingaarsak.REGULERING,
                soeker = SOEKER_FOEDSELSNUMMER.value,
                status = BehandlingStatus.VILKAARSVURDERT,
                virkningstidspunkt =
                    Virkningstidspunkt(
                        dato = virkningstidspunkt.withMonth(Month.MAY.value),
                        kilde = Grunnlagsopplysning.automatiskSaksbehandler,
                        begrunnelse = "",
                        kravdato = null,
                    ),
                boddEllerArbeidetUtlandet = null,
                utlandstilknytning = null,
                prosesstype = Prosesstype.MANUELL,
                revurderingInfo = null,
                vedtaksloesning = Vedtaksloesning.GJENNY,
                sendeBrev = false,
                opphoerFraOgMed = null,
                relatertBehandlingId = null,
                tidligereFamiliepleier = null,
                opprinnelse = BehandlingOpprinnelse.AUTOMATISK_JOBB,
            )
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { behandlingStatusService.sjekkOmKanFatteVedtak(any()) } just runs
        coEvery { behandlingStatusService.settFattetVedtak(any(), any(), any()) } just runs
        coEvery { behandlingStatusService.sjekkOmKanAttestere(any()) } just runs
        coEvery { behandlingStatusService.settAttestertVedtak(any(), any(), any()) } just runs
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns regulering
        coEvery { behandlingService.hentBehandling(any()) } returns mockk()
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(virkningstidspunkt = virkningstidspunkt, behandlingId = behandlingId)
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns null
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        val attestering =
            runBlocking {
                repository.opprettVedtak(
                    opprettVedtak(
                        virkningstidspunkt = virkningstidspunkt,
                        behandlingId = behandlingId,
                    ),
                )
                service.fattVedtak(behandlingId, gjeldendeSaksbehandler)
                service.attesterVedtak(behandlingId, KOMMENTAR, attestant)
            }

        val hendelse = attestering.rapidInfo1

        Assertions.assertEquals(hendelse.vedtakhendelse, VedtakKafkaHendelseHendelseType.ATTESTERT)
        Assertions.assertEquals(false, hendelse.extraParams[SKAL_SENDE_BREV])
    }

    @Test
    fun `skal ikke attestere vedtak naar behandling er i ugyldig tilstand`() {
        val behandlingId = randomUUID()
        coEvery { behandlingStatusService.sjekkOmKanFatteVedtak(any()) } just runs
        coEvery { behandlingStatusService.settFattetVedtak(any(), any(), any()) } just runs
        coEvery { behandlingStatusService.sjekkOmKanAttestere(any()) } throws BehandlingstilstandException("Behandling i ugyldig tilstand")
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = YearMonth.now(),
                behandlingId = behandlingId,
            )
        coEvery { behandlingService.hentBehandling(any()) } returns mockk()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(
                virkningstidspunkt = YearMonth.now(),
                behandlingId = behandlingId,
            )
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns null

        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        runBlocking {
            repository.opprettVedtak(opprettVedtak(behandlingId = behandlingId))
            service.fattVedtak(behandlingId = behandlingId, brukerTokenInfo = saksbehandler)

            assertThrows<BehandlingstilstandException> {
                service.attesterVedtak(behandlingId = behandlingId, kommentar = KOMMENTAR, brukerTokenInfo = attestant)
            }
        }
    }

    @Test
    fun `skal ikke attestere vedtak naar vedtak ikke er fattet`() {
        val behandlingId = randomUUID()

        coEvery { behandlingStatusService.sjekkOmKanAttestere(any()) } just runs
        coEvery { behandlingService.hentBehandling(any()) } returns mockk()

        runBlocking {
            repository.opprettVedtak(opprettVedtak(behandlingId = behandlingId))

            assertThrows<InternfeilException> {
                service.attesterVedtak(behandlingId, KOMMENTAR, saksbehandler)
            }
        }
    }

    @Test
    fun `skal ikke attestere vedtak naar vedtak allerede er attestert`() {
        val behandlingId = randomUUID()
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { behandlingStatusService.sjekkOmKanFatteVedtak(any()) } just runs
        coEvery { behandlingStatusService.settFattetVedtak(any(), any(), any()) } just runs
        coEvery { behandlingStatusService.sjekkOmKanAttestere(any()) } just runs
        coEvery { behandlingStatusService.settAttestertVedtak(any(), any(), any()) } just runs
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(virk = VIRKNINGSTIDSPUNKT_JAN_2023, behandlingId = behandlingId)
        coEvery { behandlingService.hentBehandling(any()) } returns mockk()
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(virkningstidspunkt = VIRKNINGSTIDSPUNKT_JAN_2023, behandlingId = behandlingId)
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns null
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        runBlocking {
            repository.opprettVedtak(opprettVedtak = opprettVedtak(behandlingId = behandlingId))
            service.fattVedtak(behandlingId = behandlingId, brukerTokenInfo = saksbehandler)
            service.attesterVedtak(behandlingId = behandlingId, kommentar = KOMMENTAR, brukerTokenInfo = attestant)

            assertThrows<InternfeilException> {
                service.attesterVedtak(behandlingId = behandlingId, kommentar = KOMMENTAR, brukerTokenInfo = attestant)
            }
        }
    }

    @Test
    fun `skal sette vedtak til iverksatt`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = VIRKNINGSTIDSPUNKT_JAN_2023
        val gjeldendeSaksbehandler = saksbehandler
        val attestant = attestant
        coEvery { behandlingStatusService.sjekkOmKanFatteVedtak(any()) } just runs
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { behandlingStatusService.sjekkOmKanAttestere(any()) } just runs
        coEvery { behandlingStatusService.settAttestertVedtak(any(), any(), any()) } just runs
        coEvery { behandlingStatusService.settIverksattVedtak(any(), any()) } just runs
        coEvery { behandlingStatusService.settFattetVedtak(any(), any(), any()) } just runs
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
            )
        coEvery { behandlingService.hentBehandling(any()) } returns mockk()
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(virkningstidspunkt = virkningstidspunkt, behandlingId = behandlingId)
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns null
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        val iverksattVedtak =
            runBlocking {
                repository.opprettVedtak(
                    opprettVedtak(virkningstidspunkt = virkningstidspunkt, behandlingId = behandlingId),
                )
                service.fattVedtak(behandlingId, gjeldendeSaksbehandler)
                service.attesterVedtak(behandlingId, KOMMENTAR, attestant)
                service.iverksettVedtak(behandlingId)
            }

        iverksattVedtak shouldNotBe null
        iverksattVedtak.vedtak.status shouldBe VedtakStatus.IVERKSATT
        val nyOppdatering = iverksattVedtak as KanskjeAlleredeUtfoertOppdatering.NyOppdatering

        Assertions.assertEquals(
            VedtakKafkaHendelseHendelseType.IVERKSATT,
            nyOppdatering.vedtakOgRapid.rapidInfo1.vedtakhendelse,
        )
    }

    @Test
    fun `skal ikke sette vedtak til iverksatt naar vedtak ikke er attestert`() {
        val behandlingId = randomUUID()

        runBlocking {
            repository.opprettVedtak(opprettVedtak(behandlingId = behandlingId))

            assertThrows<InternfeilException> {
                service.iverksettVedtak(behandlingId)
            }
        }
    }

    @Test
    fun `skal ikke sette vedtak til iverksatt naar vedtak allerede er satt til iverksatt`() {
        val behandlingId = randomUUID()
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { behandlingStatusService.sjekkOmKanFatteVedtak(any()) } just runs
        coEvery { behandlingStatusService.settFattetVedtak(any(), any(), any()) } just runs
        coEvery { behandlingStatusService.sjekkOmKanAttestere(any()) } just runs
        coEvery { behandlingStatusService.settAttestertVedtak(any(), any(), any()) } just runs
        coEvery { behandlingStatusService.settIverksattVedtak(any(), any()) } just runs
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(virk = VIRKNINGSTIDSPUNKT_JAN_2023, behandlingId = behandlingId)
        coEvery { behandlingService.hentBehandling(any()) } returns mockk()
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(virkningstidspunkt = VIRKNINGSTIDSPUNKT_JAN_2023, behandlingId = behandlingId)
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns null
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        runBlocking {
            repository.opprettVedtak(opprettVedtak(behandlingId = behandlingId))
            service.fattVedtak(behandlingId = behandlingId, brukerTokenInfo = saksbehandler)
            service.attesterVedtak(behandlingId = behandlingId, kommentar = KOMMENTAR, brukerTokenInfo = attestant)
            service.iverksettVedtak(behandlingId)

            val vedtak =
                assertDoesNotThrow {
                    service.iverksettVedtak(behandlingId)
                }

            (vedtak as? KanskjeAlleredeUtfoertOppdatering.AlleredeUtfoert).shouldNotBeNull()
        }
    }

    @Test
    fun `skal sette vedtak til underkjent`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = VIRKNINGSTIDSPUNKT_JAN_2023
        val gjeldendeSaksbehandler = saksbehandler
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { behandlingStatusService.sjekkOmKanFatteVedtak(any()) } just runs
        coEvery { behandlingStatusService.sjekkOmKanReturnereVedtak(any()) } just runs
        coEvery { behandlingStatusService.settFattetVedtak(any(), any(), any()) } just runs
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
            )
        coEvery { behandlingService.hentBehandling(any()) } returns mockk()
        coEvery { behandlingStatusService.settReturnertVedtak(any(), any(), any()) } just runs
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(virkningstidspunkt = virkningstidspunkt, behandlingId = behandlingId)
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns null
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        val underkjentVedtak =
            runBlocking {
                repository.opprettVedtak(
                    opprettVedtak(virkningstidspunkt = virkningstidspunkt, behandlingId = behandlingId),
                )
                service.fattVedtak(behandlingId = behandlingId, brukerTokenInfo = gjeldendeSaksbehandler)
                service.underkjennVedtak(
                    behandlingId = behandlingId,
                    brukerTokenInfo = attestant,
                    begrunnelse = underkjennVedtakBegrunnelse(),
                )
            }
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        underkjentVedtak shouldNotBe null
        underkjentVedtak.vedtak.status shouldBe VedtakStatus.RETURNERT

        Assertions.assertEquals(VedtakKafkaHendelseHendelseType.UNDERKJENT, underkjentVedtak.rapidInfo1.vedtakhendelse)
    }

    @Test
    fun `skal ikke underkjenne vedtak naar behandling er i ugyldig tilstand`() {
        val behandlingId = randomUUID()
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { behandlingStatusService.sjekkOmKanFatteVedtak(any()) } just runs
        coEvery { behandlingStatusService.sjekkOmKanReturnereVedtak(any()) } throws
            BehandlingstilstandException("Behandling i ugyldig tilstand")
        coEvery { behandlingStatusService.settFattetVedtak(any(), any(), any()) } just runs
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = YearMonth.now(),
                behandlingId = behandlingId,
            )
        coEvery { behandlingService.hentBehandling(any()) } returns mockk()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(
                virkningstidspunkt = YearMonth.now(),
                behandlingId = behandlingId,
            )
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns null
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        runBlocking {
            repository.opprettVedtak(opprettVedtak(behandlingId = behandlingId))
            service.fattVedtak(behandlingId = behandlingId, brukerTokenInfo = saksbehandler)

            assertThrows<BehandlingstilstandException> {
                service.underkjennVedtak(
                    behandlingId = behandlingId,
                    brukerTokenInfo = attestant,
                    begrunnelse = underkjennVedtakBegrunnelse(),
                )
            }
        }
    }

    @Test
    fun `skal ikke underkjenne vedtak naar vedtak ikke er fattet`() {
        val behandlingId = randomUUID()

        coEvery { behandlingStatusService.sjekkOmKanReturnereVedtak(any()) } just runs
        coEvery { behandlingService.hentBehandling(any()) } returns mockk()

        runBlocking {
            repository.opprettVedtak(opprettVedtak(behandlingId = behandlingId))

            assertThrows<InternfeilException> {
                service.underkjennVedtak(behandlingId, saksbehandler, underkjennVedtakBegrunnelse())
            }
        }
    }

    @Test
    fun `skal ikke underkjenne vedtak naar vedtak allerede er attestert`() {
        val behandlingId = randomUUID()
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { behandlingStatusService.sjekkOmKanFatteVedtak(any()) } just runs
        coEvery { behandlingStatusService.settFattetVedtak(any(), any(), any()) } just runs
        coEvery { behandlingStatusService.sjekkOmKanAttestere(any()) } just runs
        coEvery { behandlingStatusService.settAttestertVedtak(any(), any(), any()) } just runs
        coEvery { behandlingStatusService.sjekkOmKanReturnereVedtak(any()) } just runs
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(virk = VIRKNINGSTIDSPUNKT_JAN_2023, behandlingId = behandlingId)
        coEvery { behandlingService.hentBehandling(any()) } returns mockk()
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(virkningstidspunkt = VIRKNINGSTIDSPUNKT_JAN_2023, behandlingId = behandlingId)
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns null
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        runBlocking {
            repository.opprettVedtak(opprettVedtak(behandlingId = behandlingId))
            service.fattVedtak(behandlingId = behandlingId, brukerTokenInfo = saksbehandler)
            service.attesterVedtak(behandlingId = behandlingId, kommentar = KOMMENTAR, brukerTokenInfo = attestant)

            assertThrows<InternfeilException> {
                service.underkjennVedtak(
                    behandlingId = behandlingId,
                    brukerTokenInfo = attestant,
                    begrunnelse = underkjennVedtakBegrunnelse(),
                )
            }
        }
    }

    @Test
    fun `tilbakestill vedtak setter status tilbake til returnert`() {
        val behandlingId = randomUUID()
        runBlocking {
            val oppretta =
                repository
                    .opprettVedtak(opprettVedtak(behandlingId = behandlingId))
                    .let {
                        repository.fattVedtak(
                            behandlingId = behandlingId,
                            vedtakFattet = VedtakFattet(SAKSBEHANDLER_1, ENHET_1, Tidspunkt.now()),
                        )
                    }
            Assertions.assertEquals(oppretta.status, VedtakStatus.FATTET_VEDTAK)
            val tilbakestilt = service.tilbakestillIkkeIverksatteVedtak(behandlingId)
            Assertions.assertEquals(tilbakestilt!!.status, VedtakStatus.RETURNERT)
        }
    }

    @Test
    fun `skal sette utbetaling`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = YearMonth.now()

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
                saktype = SakType.BARNEPENSJON,
            )
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(virkningstidspunkt = virkningstidspunkt, behandlingId = behandlingId)
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns
            mockAvkorting(virkningstidspunkt)
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )

        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        with(runBlocking { service.opprettEllerOppdaterVedtak(behandlingId, saksbehandler) }) {
            val innhold = innhold as VedtakInnhold.Behandling
            innhold.utbetalingsperioder.size shouldBe 1
            innhold.utbetalingsperioder[0].beloep shouldBe BigDecimal(100)
            innhold.utbetalingsperioder[0].periode.fom shouldBe virkningstidspunkt
        }

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
                saktype = SakType.OMSTILLINGSSTOENAD,
            )
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.OMSTILLINGSSTOENAD,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )

        with(
            runBlocking {
                service.opprettEllerOppdaterVedtak(
                    behandlingId = behandlingId,
                    brukerTokenInfo = saksbehandler,
                )
            },
        ) {
            val innhold = innhold as VedtakInnhold.Behandling
            innhold.utbetalingsperioder.size shouldBe 1
            innhold.utbetalingsperioder[0].beloep shouldBe BigDecimal(50)
            innhold.utbetalingsperioder[0].periode.fom shouldBe virkningstidspunkt
        }
    }

    @Test
    fun `skal sette utbetaling hvis opphoer`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = YearMonth.now()

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
                saktype = SakType.BARNEPENSJON,
                revurderingAarsak = Revurderingaarsak.ALDERSOVERGANG,
            )
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns
            mockVilkaarsvurdering(
                utfall = VilkaarsvurderingUtfall.IKKE_OPPFYLT,
            )
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )

        with(
            runBlocking {
                service.opprettEllerOppdaterVedtak(
                    behandlingId = behandlingId,
                    brukerTokenInfo = saksbehandler,
                )
            },
        ) {
            val innhold = innhold as VedtakInnhold.Behandling
            innhold.utbetalingsperioder.size shouldBe 1
            innhold.utbetalingsperioder[0].beloep shouldBe null
            innhold.utbetalingsperioder[0].periode.fom shouldBe virkningstidspunkt
        }
    }

    @Test
    fun `skal sette utbetaling hvis opphoer etter oppdatert vedtak`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = YearMonth.now()

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
                saktype = SakType.BARNEPENSJON,
                revurderingAarsak = Revurderingaarsak.ALDERSOVERGANG,
            )
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns
            mockVilkaarsvurdering(
                utfall = VilkaarsvurderingUtfall.IKKE_OPPFYLT,
            )

        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        runBlocking { service.opprettEllerOppdaterVedtak(behandlingId, saksbehandler) }
        with(
            runBlocking {
                service.opprettEllerOppdaterVedtak(
                    behandlingId = behandlingId,
                    brukerTokenInfo = saksbehandler,
                )
            },
        ) {
            val innhold = innhold as VedtakInnhold.Behandling
            innhold.utbetalingsperioder.size shouldBe 1
            innhold.utbetalingsperioder[0].beloep shouldBe null
            innhold.utbetalingsperioder[0].periode.fom shouldBe virkningstidspunkt
        }
    }

    @Test
    fun `skal sette utbetaling hvis nytt opphoer med eksisterende opphoer fra og med`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = YearMonth.of(2024, 3)

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
                saktype = SakType.BARNEPENSJON,
                revurderingAarsak = Revurderingaarsak.ALDERSOVERGANG,
                opphoerFom = YearMonth.of(2024, 4),
            )
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns
            mockVilkaarsvurdering(
                utfall = VilkaarsvurderingUtfall.IKKE_OPPFYLT,
            )

        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )

        with(
            runBlocking {
                service.opprettEllerOppdaterVedtak(
                    behandlingId = behandlingId,
                    brukerTokenInfo = saksbehandler,
                )
            },
        ) {
            val innhold = innhold as VedtakInnhold.Behandling
            innhold.utbetalingsperioder.size shouldBe 1
            innhold.utbetalingsperioder[0].beloep shouldBe null
            innhold.utbetalingsperioder[0].periode.fom shouldBe virkningstidspunkt
        }
    }

    @Test
    fun `skal sette utbetaling endring med eksisterende opphoer fra og med`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = YearMonth.of(2024, 3)
        val opphoer = YearMonth.of(2024, 4)

        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
                saktype = SakType.BARNEPENSJON,
                revurderingAarsak = Revurderingaarsak.REGULERING,
                opphoerFom = opphoer,
            )
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(virkningstidspunkt, behandlingId)
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns
            mockAvkorting(virkningstidspunkt)
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.BARNEPENSJON,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )

        with(runBlocking { service.opprettEllerOppdaterVedtak(behandlingId, saksbehandler) }) {
            val innhold = innhold as VedtakInnhold.Behandling
            innhold.utbetalingsperioder.size shouldBe 2
            innhold.utbetalingsperioder[0].beloep shouldBe BigDecimal(100)
            innhold.utbetalingsperioder[0].periode.fom shouldBe virkningstidspunkt
            innhold.utbetalingsperioder[0].periode.tom shouldBe virkningstidspunkt

            innhold.utbetalingsperioder[1].beloep shouldBe null
            innhold.utbetalingsperioder[1].periode.fom shouldBe opphoer
            innhold.utbetalingsperioder[1].periode.tom shouldBe null
        }
    }

    @Test
    fun `skal ikke sette vedtak til til_samordning pga ugyldig vedtaksstatus`() {
        val behandlingId = randomUUID()

        runBlocking {
            repository.opprettVedtak(opprettVedtak(behandlingId = behandlingId, status = VedtakStatus.FATTET_VEDTAK))

            assertThrows<InternfeilException> {
                service.tilSamordningVedtak(behandlingId, attestant)
            }

            coVerify { behandlingStatusService wasNot Called }
        }
    }

    @Test
    fun `skal sette vedtak til til_samordning`() {
        val behandlingId = randomUUID()

        coEvery { behandlingStatusService.settTilSamordnetVedtak(any(), any()) } just runs

        runBlocking {
            repository.opprettVedtak(
                opprettVedtak(
                    behandlingId = behandlingId,
                    status = VedtakStatus.ATTESTERT,
                    soeker = Folkeregisteridentifikator.of("08815997000"),
                ),
            )

            val oppdatertVedtak = service.tilSamordningVedtak(behandlingId, attestant)

            oppdatertVedtak.vedtak.status shouldBe VedtakStatus.TIL_SAMORDNING

            coVerify(exactly = 1) { behandlingStatusService.settTilSamordnetVedtak(any(), any()) }
            coVerify(exactly = 0) {
                samordningsKlientMock.samordneVedtak(
                    vedtak = any(),
                    etterbetaling = EtterbetalingResultat(false, false),
                    brukerTokenInfo = attestant,
                )
            }
        }
    }

    @Test
    fun `skal kalle SAM for aa samordne, ikke oppdatere vedtaksstatus`() {
        mockkStatic(Vedtak::erVedtakMedEtterbetaling)
        val grunnbeloep = mockk<Grunnbeloep> { every { grunnbeloep } returns 150000 }
        val etterbetalingResultat = EtterbetalingResultat(erEtterbetaling = true)
        every { any<Vedtak>().erVedtakMedEtterbetaling(repository, grunnbeloep) } returns etterbetalingResultat
        coEvery { beregningKlientMock.hentGrunnbeloep(any()) } returns grunnbeloep

        val behandlingId = randomUUID()

        coEvery {
            samordningsKlientMock.samordneVedtak(
                vedtak = any(),
                etterbetaling = any(),
                brukerTokenInfo = attestant,
            )
        } returns true

        runBlocking {
            repository.opprettVedtak(opprettVedtak(behandlingId = behandlingId, status = VedtakStatus.TIL_SAMORDNING))

            service.samordne(behandlingId, attestant) shouldBe true

            coVerify(exactly = 1) { samordningsKlientMock.samordneVedtak(any(), etterbetalingResultat, attestant) }
            coVerify(exactly = 0) { behandlingStatusService.settSamordnetVedtak(any(), any()) }
        }

        verify {
            any<Vedtak>().erVedtakMedEtterbetaling(
                vedtaksvurderingRepository = repository,
                grunnbeloep = grunnbeloep,
            )
        }
    }

    @Test
    fun `skal ikke kalle SAM for aa samordne hvis REGULERING`() {
        val behandlingId = randomUUID()

        runBlocking {
            repository.opprettVedtak(
                opprettVedtak(
                    behandlingId = behandlingId,
                    status = VedtakStatus.TIL_SAMORDNING,
                    revurderingAarsak = Revurderingaarsak.REGULERING,
                ),
            )

            service.samordne(behandlingId = behandlingId, brukerTokenInfo = attestant) shouldBe false

            coVerify(exactly = 0) {
                samordningsKlientMock.samordneVedtak(
                    vedtak = any(),
                    etterbetaling = any(),
                    brukerTokenInfo = attestant,
                )
            }
        }
    }

    @Test
    fun `skal sette vedtak til samordnet`() {
        val behandlingId = randomUUID()

        coEvery { behandlingStatusService.settTilSamordnetVedtak(any(), any()) } just runs
        coEvery { behandlingStatusService.settSamordnetVedtak(any(), any()) } just runs
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        runBlocking {
            repository.opprettVedtak(
                opprettVedtak(
                    behandlingId = behandlingId,
                    behandlingType = BehandlingType.REVURDERING,
                    type = VedtakType.ENDRING,
                    status = VedtakStatus.ATTESTERT,
                    revurderingAarsak = Revurderingaarsak.INNTEKTSENDRING,
                ),
            )
            service.tilSamordningVedtak(behandlingId, attestant)
            val oppdatertVedtak = service.samordnetVedtak(behandlingId, attestant)!!

            oppdatertVedtak.vedtak.status shouldBe VedtakStatus.SAMORDNET

            service.samordnetVedtak(behandlingId, attestant) shouldBe null

            verify(exactly = 1) { repository.samordnetVedtak(behandlingId) }
            coVerify(exactly = 1) { behandlingStatusService.settTilSamordnetVedtak(any(), any()) }
            coVerify(exactly = 1) { behandlingStatusService.settSamordnetVedtak(any(), any()) }
            coVerify(exactly = 0) {
                samordningsKlientMock.run {
                    samordneVedtak(
                        vedtak = any(),
                        etterbetaling = any(),
                        brukerTokenInfo = attestant,
                    )
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(value = VedtakStatus::class, names = ["SAMORDNET", "IVERKSATT"])
    fun `skal ikke oppdatere vedtak som allerede er samordnet eller iverksatt`(status: VedtakStatus) {
        val behandlingId = randomUUID()
        val vedtak = repository.opprettVedtak(opprettVedtak(behandlingId = behandlingId, status = status))

        service.samordnetVedtak(behandlingId, attestant) shouldBe null

        repository.hentVedtak(behandlingId) shouldBe vedtak
        verify(exactly = 0) { repository.samordnetVedtak(any()) }
        coVerify { behandlingStatusService wasNot Called }
    }

    @Test
    fun `skal ikke sette vedtak til samordnet pga ugyldig vedtaksstatus for oppdatering`() {
        val behandlingId = randomUUID()

        repository.opprettVedtak(opprettVedtak(behandlingId = behandlingId, status = VedtakStatus.ATTESTERT))

        assertThrows<InternfeilException> {
            service.samordnetVedtak(behandlingId = behandlingId, brukerTokenInfo = attestant)
        }

        coVerify { behandlingStatusService wasNot Called }
    }

    @Test
    fun `skal opprette nytt vedtak og sette riktig regelverk for perioder`() {
        val behandlingId = randomUUID()
        val virkningstidspunkt = YearMonth.of(2024, Month.APRIL)
        coEvery { sakLesDao.hentSak(any()) } returns
            Sak(
                ident = SAKSBEHANDLER_1,
                sakType = SakType.OMSTILLINGSSTOENAD,
                id = sakId1,
                enhet = ENHET_1,
                adressebeskyttelse = null,
                erSkjermet = null,
            )
        coEvery { behandlingService.hentDetaljertBehandling(any(), any()) } returns
            mockBehandling(
                virk = virkningstidspunkt,
                behandlingId = behandlingId,
                saktype = SakType.OMSTILLINGSSTOENAD,
            )
        coEvery { vilkaarsvurderingService.hentVilkaarsvurderingDto(any()) } returns mockVilkaarsvurdering()
        coEvery { beregningKlientMock.hentBeregning(any(), any()) } returns
            mockBeregning(
                virkningstidspunkt = virkningstidspunkt,
                behandlingId = behandlingId,
                beregningsperioder =
                    listOf(
                        mockBeregningsperiode(
                            fom = YearMonth.of(2024, Month.APRIL),
                            tom = YearMonth.of(2024, Month.APRIL),
                        ),
                        mockBeregningsperiode(
                            fom = YearMonth.of(2024, Month.MAY),
                            tom = YearMonth.of(2025, Month.JANUARY),
                        ),
                    ),
            )
        coEvery { beregningKlientMock.hentAvkorting(any(), any()) } returns
            mockAvkorting(
                avkortetYtelse =
                    listOf(
                        mockAvkortetYtelse(
                            fom = YearMonth.of(2024, Month.APRIL),
                            tom = YearMonth.of(2024, Month.APRIL),
                        ),
                        mockAvkortetYtelse(
                            fom = YearMonth.of(2024, Month.MAY),
                            tom = YearMonth.of(2024, Month.DECEMBER),
                        ),
                        mockAvkortetYtelse(fom = YearMonth.of(2025, Month.JANUARY), tom = null),
                    ),
            )
        coEvery { trygdetidKlientMock.hentTrygdetid(any(), any()) } returns trygdetidDtoUtenDiff()

        val vedtak =
            runBlocking {
                service.opprettEllerOppdaterVedtak(behandlingId = behandlingId, brukerTokenInfo = saksbehandler)
            }

        vedtak shouldNotBe null
        vedtak.status shouldBe VedtakStatus.OPPRETTET
    }

    private fun mockBeregningsperiode(
        fom: YearMonth,
        tom: YearMonth?,
    ): Beregningsperiode =
        Beregningsperiode(
            datoFOM = fom,
            datoTOM = tom,
            utbetaltBeloep = 100,
            soeskenFlokk = null,
            grunnbelop = 10000,
            trygdetid = 40,
            regelverk = Regelverk.REGELVERK_FOM_JAN_2024,
        )

    private fun mockAvkortetYtelse(
        fom: YearMonth,
        tom: YearMonth?,
    ) = AvkortetYtelseDto(
        fom = fom,
        tom = tom,
        ytelseFoerAvkorting = 100,
        ytelseEtterAvkorting = 50,
        avkortingsbeloep = 50,
        restanse = 0,
        sanksjon = null,
    )

    private fun underkjennVedtakBegrunnelse() = UnderkjennVedtakDto("Vedtaket er ugyldig", "Annet")

    private fun mockBeregning(
        virkningstidspunkt: YearMonth,
        behandlingId: UUID,
        beregningstype: Beregningstype = Beregningstype.BP,
        beregningsperioder: List<Beregningsperiode> =
            listOf(
                Beregningsperiode(
                    datoFOM = virkningstidspunkt,
                    datoTOM = null,
                    utbetaltBeloep = 100,
                    soeskenFlokk = null,
                    grunnbelop = 10000,
                    trygdetid = 40,
                ),
            ),
    ): BeregningDTO =
        mockk(relaxed = true) {
            every { beregningId } returns randomUUID()
            every { this@mockk.behandlingId } returns behandlingId
            every { type } returns beregningstype
            every { beregnetDato } returns Tidspunkt.now()
            every { this@mockk.beregningsperioder } returns beregningsperioder
            every { grunnlagMetadata } returns Metadata(SakId(1), fellesGrunnlagVersjon)
        }

    private fun mockAvkorting(
        virkningstidspunkt: YearMonth = YearMonth.now(),
        ytelseEtterAvkorting: Int = 50,
        avkortetYtelse: List<AvkortetYtelseDto> =
            listOf(
                AvkortetYtelseDto(
                    fom = virkningstidspunkt,
                    tom = null,
                    ytelseFoerAvkorting = 100,
                    ytelseEtterAvkorting = ytelseEtterAvkorting,
                    avkortingsbeloep = 50,
                    restanse = 0,
                    sanksjon = null,
                ),
            ),
    ): AvkortingDto =
        mockk(relaxed = true) {
            every { this@mockk.avkortetYtelse } returns avkortetYtelse
        }

    private fun mockVilkaarsvurdering(utfall: VilkaarsvurderingUtfall = VilkaarsvurderingUtfall.OPPFYLT): VilkaarsvurderingDto =
        mockk(relaxed = true) {
            every { resultat?.utfall } returns utfall
            every { grunnlagVersjon } returns this@VedtakBehandlingServiceTest.fellesGrunnlagVersjon
        }

    private fun mockBehandling(
        virk: YearMonth,
        behandlingId: UUID,
        saktype: SakType = SakType.BARNEPENSJON,
        revurderingAarsak: Revurderingaarsak? = null,
        revurderingInfo: RevurderingInfo? = null,
        sakId: SakId = sakId1,
        opphoerFom: YearMonth? = null,
    ): DetaljertBehandling =
        DetaljertBehandling(
            id = behandlingId,
            sak = sakId,
            sakType = saktype,
            soeker = SOEKER_FOEDSELSNUMMER.value,
            status = BehandlingStatus.OPPRETTET,
            behandlingType =
                if (revurderingAarsak == null) {
                    BehandlingType.FØRSTEGANGSBEHANDLING
                } else {
                    BehandlingType.REVURDERING
                },
            virkningstidspunkt =
                Virkningstidspunkt(
                    virk,
                    Grunnlagsopplysning.Saksbehandler(SAKSBEHANDLER_1, Tidspunkt.now()),
                    "enBegrunnelse",
                ),
            boddEllerArbeidetUtlandet = null,
            utlandstilknytning = null,
            revurderingsaarsak = revurderingAarsak,
            revurderingInfo = revurderingInfo,
            prosesstype = Prosesstype.MANUELL,
            vedtaksloesning = Vedtaksloesning.GJENNY,
            sendeBrev = true,
            opphoerFraOgMed = opphoerFom,
            relatertBehandlingId = null,
            tidligereFamiliepleier = null,
            opprinnelse = BehandlingOpprinnelse.UKJENT,
        )

    private companion object {
        val VIRKNINGSTIDSPUNKT_JAN_2023: YearMonth = YearMonth.of(2023, Month.JANUARY)
        val VIRKNINGSTIDSPUNKT_JAN_2024: YearMonth = YearMonth.of(2024, Month.JANUARY)
        const val KOMMENTAR = "Sendt oppgave til NØP"
    }

    private fun trygdetidDtoUtenDiff(): List<TrygdetidDto> {
        val oppdaterteGrunnlagsopplysninger = mockk<GrunnlagOpplysningerDto>()
        val trygdetidDto =
            mockk<TrygdetidDto> {
                every { opplysningerDifferanse } returns
                    OpplysningerDifferanse(false, oppdaterteGrunnlagsopplysninger)
            }
        return listOf(trygdetidDto)
    }
}
