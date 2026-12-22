package no.nav.etterlatte.modules.beregning

import com.typesafe.config.ConfigFactory
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.headersOf
import io.ktor.serialization.ContentConvertException
import io.ktor.serialization.jackson3.JacksonConverter
import io.ktor.server.routing.Route
import io.ktor.server.testing.testApplication
import io.mockk.coEvery
import io.mockk.every
import io.mockk.isMockKMock
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotliquery.queryOf
import no.nav.etterlatte.DatabaseExtension
import no.nav.etterlatte.Kontekst
import no.nav.etterlatte.Self
import no.nav.etterlatte.attachMockContextWithDb
import no.nav.etterlatte.beregning.grunnlag.BeregningsGrunnlag
import no.nav.etterlatte.beregning.grunnlag.OverstyrBeregningGrunnlagDao
import no.nav.etterlatte.beregning.grunnlag.Vedtaksperiode
import no.nav.etterlatte.common.ConnectionAutoclosingImpl
import no.nav.etterlatte.common.Enheter
import no.nav.etterlatte.config.modules.BeregningModule
import no.nav.etterlatte.config.modules.BeregningRepositoryModule
import no.nav.etterlatte.config.modules.KlientModule
import no.nav.etterlatte.config.modules.ServiceModule
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleService
import no.nav.etterlatte.inTransaction
import no.nav.etterlatte.inTransactionIfNeeded
import no.nav.etterlatte.insert
import no.nav.etterlatte.ktor.runServer
import no.nav.etterlatte.ktor.token.issueSystembrukerToken
import no.nav.etterlatte.libs.common.Miljoevariabler
import no.nav.etterlatte.libs.common.behandling.BehandlingStatus
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.DetaljertBehandling
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.beregning.AvkortingDto
import no.nav.etterlatte.libs.common.beregning.AvkortingFrontendDto
import no.nav.etterlatte.libs.common.beregning.AvkortingGrunnlagFlereInntekterDto
import no.nav.etterlatte.libs.common.beregning.BeregnetEtteroppgjoerResultatDto
import no.nav.etterlatte.libs.common.beregning.BeregningDTO
import no.nav.etterlatte.libs.common.beregning.BeregningOgAvkortingDto
import no.nav.etterlatte.libs.common.beregning.BeregningsMetode
import no.nav.etterlatte.libs.common.beregning.Beregningstype
import no.nav.etterlatte.libs.common.beregning.EtteroppgjoerBeregnFaktiskInntektRequest
import no.nav.etterlatte.libs.common.beregning.EtteroppgjoerBeregnetAvkorting
import no.nav.etterlatte.libs.common.beregning.EtteroppgjoerBeregnetAvkortingRequest
import no.nav.etterlatte.libs.common.beregning.EtteroppgjoerHentBeregnetResultatRequest
import no.nav.etterlatte.libs.common.beregning.FaktiskInntektDto
import no.nav.etterlatte.libs.common.beregning.ForventetInntektDto
import no.nav.etterlatte.libs.common.beregning.OverstyrtBeregningKategori
import no.nav.etterlatte.libs.common.feilhaandtering.InternfeilException
import no.nav.etterlatte.libs.common.feilhaandtering.UgyldigForespoerselException
import no.nav.etterlatte.libs.common.grunnlag.Grunnlagsopplysning
import no.nav.etterlatte.libs.common.objectMapper
import no.nav.etterlatte.libs.common.periode.Periode
import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.libs.common.vedtak.VedtakEtteroppgjoerDto
import no.nav.etterlatte.libs.common.vedtak.VedtakEtteroppgjoerPeriode
import no.nav.etterlatte.libs.database.transaction
import no.nav.etterlatte.libs.ktor.token.HardkodaSystembruker
import no.nav.etterlatte.libs.testdata.grunnlag.GrunnlagTestData
import no.nav.etterlatte.mockSaksbehandler
import no.nav.etterlatte.modules.behandling.BehandlingDao
import no.nav.etterlatte.modules.behandling.BehandlingServiceImpl
import no.nav.etterlatte.modules.behandling.BehandlingStatusServiceImpl
import no.nav.etterlatte.modules.behandling.kommerbarnettilgode.KommerBarnetTilGodeDao
import no.nav.etterlatte.modules.behandling.revurdering.RevurderingDao
import no.nav.etterlatte.modules.beregning.avkorting.AvkortingReparerAarsoppgjoeret
import no.nav.etterlatte.modules.beregning.avkorting.AvkortingService
import no.nav.etterlatte.modules.beregning.avkorting.mockGrunnbeloepForAvkorting
import no.nav.etterlatte.modules.beregning.avkorting.mockGrunnbeloepRegel
import no.nav.etterlatte.modules.beregning.avkorting.unmockGrunnbeloepForAvkorting
import no.nav.etterlatte.modules.beregning.etteroppgjoer.EtteroppgjoerService
import no.nav.etterlatte.modules.beregning.grunnbeloep.GrunnbeloepRepository
import no.nav.etterlatte.modules.beregning.grunnlag.BeregningsGrunnlagService
import no.nav.etterlatte.modules.beregning.regler.avkortinggrunnlagLagreDto
import no.nav.etterlatte.modules.beregning.regler.behandling
import no.nav.etterlatte.modules.beregning.regler.bruker
import no.nav.etterlatte.modules.beregning.regler.lagreSanksjon
import no.nav.etterlatte.modules.beregning.regler.sanksjon
import no.nav.etterlatte.modules.beregning.regler.toGrunnlag
import no.nav.etterlatte.modules.beregning.sanksjon.SanksjonService
import no.nav.etterlatte.modules.grunnlag.GrunnlagService
import no.nav.etterlatte.modules.sak.SakSkrivDao
import no.nav.etterlatte.modules.sak.SakendringerDao
import no.nav.etterlatte.modules.trygdetid.TrygdetidService
import no.nav.etterlatte.modules.trygdetid.beregnetTrygdetid
import no.nav.etterlatte.modules.trygdetid.toDto
import no.nav.etterlatte.modules.trygdetid.trygdetid
import no.nav.etterlatte.nyKontekstMedBrukerOgDatabase
import no.nav.etterlatte.opprettBehandling
import no.nav.security.mock.oauth2.MockOAuth2Server
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInfo
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import tools.jackson.databind.JsonNode
import tools.jackson.databind.node.ArrayNode
import tools.jackson.databind.node.ObjectNode
import java.io.File
import java.net.SocketTimeoutException
import java.sql.SQLException
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID
import javax.sql.DataSource
import no.nav.etterlatte.libs.common.vedtak.Periode as VedtaksPeriode
import no.nav.etterlatte.modules.beregning.avkorting.regler.grunnbeloep as avkortingGrunnbeloep
import no.nav.etterlatte.modules.beregning.regler.barnepensjon.sats.grunnbeloep as bpGrunnbeloep
import no.nav.etterlatte.modules.beregning.regler.omstillingstoenad.sats.grunnbeloep as omsGrunnbeloep

@ExtendWith(DatabaseExtension::class)
internal class BeregningLokalIntegrationTest(
    private val dataSource: DataSource,
) {
    private val oauth = MockOAuth2Server()
    private lateinit var behandlingDao: BehandlingDao
    private lateinit var behandlingService: BehandlingServiceImpl
    private lateinit var statusService: BehandlingStatusServiceImpl
    private lateinit var beregningsgrunnlag: BeregningsGrunnlag
    private lateinit var behandlingId: UUID
    private lateinit var apiToken: String
    private val apiBruker = HardkodaSystembruker.testdata
    private val detaljerteBehandlinger = mutableMapOf<UUID, DetaljertBehandling>()
    private val opplysningsgrunnlag = GrunnlagTestData().hentOpplysningsgrunnlag()
    private val tidspunkt = Tidspunkt.now()
    private val historiskeGrunnbeloep = GrunnbeloepRepository.historiskeGrunnbeloep
    private val inntekter =
        listOf(
            avkortinggrunnlagLagreDto(fom = YearMonth.of(2024, 1), aarsinntekt = 300000, fratrekkInnAar = 0),
            avkortinggrunnlagLagreDto(fom = YearMonth.of(2025, 1), aarsinntekt = 350000, fratrekkInnAar = 0),
        )
    private val etteroppgjoerVedtak =
        listOf(
            VedtakEtteroppgjoerDto(
                vedtakId = 42L,
                perioder =
                    listOf(
                        VedtakEtteroppgjoerPeriode(YearMonth.of(2024, 1), YearMonth.of(2024, 6), 9000),
                        VedtakEtteroppgjoerPeriode(YearMonth.of(2024, 7), YearMonth.of(2024, 12), 11000),
                    ),
            ),
        )

    @BeforeEach
    fun setup() {
        oauth.start()
        apiToken = oauth.issueSystembrukerToken(apiBruker.ident())

        nyKontekstMedBrukerOgDatabase(Self("beregning-datakilde-test"), dataSource)
        val connection = ConnectionAutoclosingImpl(dataSource)
        behandlingDao = BehandlingDao(KommerBarnetTilGodeDao(connection), RevurderingDao(connection), connection)
        behandlingId = opprettTestBehandling().id
        behandlingService =
            mockk {
                every { hentDetaljertBehandling(any(), any()) } answers {
                    val id = firstArg<UUID>()
                    detaljerteBehandlinger[id]?.copy(status = status(id))
                }
                every { hentBehandling(any()) } answers { inTransactionIfNeeded { behandlingDao.hentBehandling(firstArg()) } }
                justRun { registrerBehandlingHendelse(any(), any()) }
            }
        statusService =
            BehandlingStatusServiceImpl(
                behandlingDao = behandlingDao,
                behandlingService = behandlingService,
                behandlingInfoDao = mockk(),
                oppgaveService = mockk(),
                grunnlagsendringshendelseService = mockk(),
                generellBehandlingService = mockk(),
                aktivitetspliktService = mockk(),
                saksbehandlerService = mockk(),
                etteroppgjoerService = mockk(),
                forbehandlingService = mockk(),
                grunnlagService = mockk(),
                vilkaarsvurderingDao = mockk(),
                featureToggleService = mockk(),
            )
        beregningsgrunnlag =
            BeregningsGrunnlag(
                behandlingId = behandlingId,
                kilde = Grunnlagsopplysning.Saksbehandler.create(bruker.ident()),
                beregningsMetode = BeregningsMetode.NASJONAL.toGrunnlag(),
            )
        mockGrunnbeloepForAvkorting(historiskeGrunnbeloep)
        mockGrunnbeloepRegel(bpGrunnbeloep, historiskeGrunnbeloep, "REGEL-HISTORISKE-GRUNNBELOEP")
        mockGrunnbeloepRegel(omsGrunnbeloep, historiskeGrunnbeloep)
    }

    @AfterEach
    fun teardown() {
        Kontekst.remove()
        unmockkObject(bpGrunnbeloep, omsGrunnbeloep)
        unmockGrunnbeloepForAvkorting()
        oauth.shutdown()
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `full beregning og avkorting lagres lokalt med sanksjon og flere inntektsår`(nyeRegler: Boolean) =
        runBlocking<Unit>(Kontekst.asContextElement(Kontekst.get())) {
            val sanksjon =
                sanksjon(
                    behandlingId = behandlingId,
                    sakId = beregningsgrunnlagSak(),
                    fom = YearMonth.of(2024, 2),
                    tom = YearMonth.of(2024, 3),
                )
            val tjenester = tjenester(nyeRegler)
            tjenester.repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag) shouldBe true
            dataSource.insert("sanksjon") {
                mapOf(
                    "id" to sanksjon.id,
                    "behandling_id" to behandlingId,
                    "sak_id" to sanksjon.sakId.sakId,
                    "sanksjon_type" to sanksjon.type.name,
                    "fom" to sanksjon.fom.atDay(1),
                    "tom" to sanksjon.tom?.atEndOfMonth(),
                    "opprettet" to sanksjon.opprettet.toJson(),
                    "endret" to sanksjon.endret?.toJson(),
                    "beskrivelse" to sanksjon.beskrivelse,
                )
            }
            val beregning = tjenester.beregning.opprettBeregning(behandlingId, bruker)
            status() shouldBe BehandlingStatus.BEREGNET
            beregning.beregningsperioder.first().utbetaltBeloep shouldBe 22241
            beregning.beregningsperioder.all { it.regelResultat != null && it.regelVersjon != null } shouldBe true
            val frontend = tjenester.avkorting.beregnAvkortingMedNyeGrunnlag(behandlingId, inntekter, bruker)
            status() shouldBe BehandlingStatus.AVKORTET
            val avkorting = tjenester.avkorting.hentFullfoertAvkorting(behandlingId, bruker)
            avkorting.avkortingGrunnlag.map { it.fom.year } shouldBe listOf(2024, 2025)
            avkorting.avkortetYtelse.any { it.avkortingsbeloep > 0 } shouldBe true
            avkorting.avkortetYtelse.any { it.sanksjon != null } shouldBe true
            AvkortingDto(
                frontend.avkortingGrunnlag.sortedBy { it.fom },
                frontend.avkortetYtelse,
            ).normalisert() shouldBe avkorting.normalisert()
        }

    @Test
    fun `valideringsfeil i avkorting bevarer beregning og status`() =
        runBlocking<Unit>(Kontekst.asContextElement(Kontekst.get())) {
            val tjenester = tjenester()
            tjenester.repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag)
            val beregning = tjenester.beregning.opprettBeregning(behandlingId, bruker)
            val feil =
                assertThrows<UgyldigForespoerselException> {
                    tjenester.avkorting.beregnAvkortingMedNyeGrunnlag(behandlingId, inntekter.take(1), bruker)
                }

            feil.code shouldBe "MANGLER_INNTEKTER_FOR_AVKORTING"
            status() shouldBe BehandlingStatus.BEREGNET
            tjenester.repositories.beregningRepository.hent(behandlingId) shouldBe beregning
            tjenester.repositories.avkortingRepository.hentAvkorting(behandlingId) shouldBe null
        }

    @Test
    fun `databasefeil under reberegning av avkorting bevarer forrige resultat og status`() =
        runBlocking<Unit>(Kontekst.asContextElement(Kontekst.get())) {
            val tjenester = tjenester()
            tjenester.repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag)
            tjenester.beregning.opprettBeregning(behandlingId, bruker)
            tjenester.avkorting.beregnAvkortingMedNyeGrunnlag(behandlingId, inntekter, bruker)
            val foer = tjenester.avkorting.hentFullfoertAvkorting(behandlingId, bruker)
            tjenester.beregning.opprettBeregning(behandlingId, bruker)
            status() shouldBe BehandlingStatus.BEREGNET
            val database = dataSource
            val constraint = "feil_${UUID.randomUUID().toString().replace("-", "")}"
            database.connection.use { connection ->
                connection.createStatement().use {
                    it.execute(
                        "ALTER TABLE avkorting_aarsoppgjoer ADD CONSTRAINT $constraint " +
                            "CHECK (behandling_id <> '$behandlingId'::uuid) NOT VALID",
                    )
                }
            }
            try {
                val beregnPaaNytt: suspend () -> Unit = {
                    tjenester.avkorting.beregnAvkortingMedNyeGrunnlag(
                        behandlingId,
                        inntekter.map { it.copy(inntektTom = it.inntektTom + 100000) },
                        bruker,
                    )
                }
                assertThrows<SQLException> { beregnPaaNytt() }

                status() shouldBe BehandlingStatus.BEREGNET
                tjenester.avkorting.hentFullfoertAvkorting(behandlingId, bruker) shouldBe foer
            } finally {
                database.connection.use { connection ->
                    connection.createStatement().use { it.execute("ALTER TABLE avkorting_aarsoppgjoer DROP CONSTRAINT $constraint") }
                }
            }
        }

    @Test
    fun `BP lagrer trygdetidhistorikk selv om senere beregningslagring feiler`() =
        runBlocking<Unit>(Kontekst.asContextElement(Kontekst.get())) {
            behandlingId = opprettTestBehandling(sakType = SakType.BARNEPENSJON).id
            beregningsgrunnlag = beregningsgrunnlag.copy(behandlingId = behandlingId)
            val tjenester = tjenester()
            tjenester.repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag)

            medDatabaseFeil("beregningsperiode", "INSERT") {
                forventDatabaseFeil { tjenester.beregning.opprettBeregning(behandlingId, bruker) }
            }

            status() shouldBe BehandlingStatus.TRYGDETID_OPPDATERT
            tjenester.repositories.beregningRepository.hent(behandlingId) shouldBe null
            antallRader("anvendt_trygdetid", behandlingId) shouldBe 1

            val beregning = tjenester().beregning.opprettBeregning(behandlingId, bruker)

            beregning.type shouldBe Beregningstype.BP
            beregning.beregningsperioder.isNotEmpty() shouldBe true
            status() shouldBe BehandlingStatus.BEREGNET
            antallRader("anvendt_trygdetid", behandlingId) shouldBe 2
            antallRader("beregningsperiode", behandlingId) shouldBe beregning.beregningsperioder.size
        }

    @Test
    fun `feil ved kopiering av sanksjon etterlater kopiert grunnlag og avviser blind gjentakelse`() =
        runBlocking<Unit>(Kontekst.asContextElement(Kontekst.get())) {
            val tjenester = tjenester()
            val forrigeId = behandlingId
            val sakId = beregningsgrunnlagSak()
            val revurdering = opprettTestBehandling(behandlingType = BehandlingType.REVURDERING, sakId = sakId)
            val testPeriode = VedtaksPeriode(YearMonth.of(2024, 1), YearMonth.of(2025, 12))
            val vedtaksvurdering = tjenester.serviceModule.vedtaksvurderingService
            every { vedtaksvurdering.hentInnvilgedePerioder(sakId) } returns
                listOf(mockk { every { periode } returns testPeriode })
            tjenester.repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag)
            tjenester.repositories.sanksjonRepository.opprettSanksjon(forrigeId, sakId, bruker.ident(), lagreSanksjon(sakId = sakId))
            val forrigeSanksjoner = tjenester.repositories.sanksjonRepository.hentSanksjon(forrigeId)

            medDatabaseFeil("sanksjon", "INSERT") {
                forventDatabaseFeil {
                    tjenester.grunnlag.dupliserBeregningsGrunnlag(revurdering.id, forrigeId, bruker)
                }
            }
            verify(exactly = 1) { vedtaksvurdering.hentInnvilgedePerioder(sakId) }

            val kopiert = requireNotNull(tjenester.repositories.beregningsGrunnlagRepository.finnBeregningsGrunnlag(revurdering.id))
            kopiert.behandlingId shouldBe revurdering.id
            kopiert.vedtaksperioder shouldBe listOf(Vedtaksperiode(testPeriode.fom, testPeriode.tom))
            tjenester.repositories.sanksjonRepository.hentSanksjon(revurdering.id) shouldBe emptyList()
            tjenester.repositories.sanksjonRepository.hentSanksjon(forrigeId) shouldBe forrigeSanksjoner
            status(revurdering.id) shouldBe BehandlingStatus.TRYGDETID_OPPDATERT

            assertThrows<InternfeilException> {
                tjenester().grunnlag.dupliserBeregningsGrunnlag(revurdering.id, forrigeId, bruker)
            }
            tjenester.repositories.sanksjonRepository.hentSanksjon(revurdering.id) shouldBe emptyList()
        }

    @Test
    fun `delvis sletting av overstyring er synlig og nytt forsoek fullfoerer slettingen`() =
        runBlocking<Unit>(Kontekst.asContextElement(Kontekst.get())) {
            val tjenester = tjenester()
            val sakId = beregningsgrunnlagSak()
            tjenester.repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag)
            tjenester.beregning.opprettBeregning(behandlingId, bruker)
            tjenester.repositories.beregningRepository.opprettOverstyrBeregning(
                OverstyrBeregning(sakId, "Testoverstyring", tidspunkt, kategori = OverstyrtBeregningKategori.FENGSELSOPPHOLD),
            )
            val overstyrtGrunnlag =
                OverstyrBeregningGrunnlagDao(
                    id = UUID.randomUUID(),
                    behandlingId = behandlingId,
                    datoFOM = LocalDate.of(2024, 1, 1),
                    datoTOM = LocalDate.of(2025, 12, 31),
                    utbetaltBeloep = 20000,
                    foreldreloessats = null,
                    trygdetid = 40,
                    trygdetidForIdent = null,
                    prorataBroekTeller = null,
                    prorataBroekNevner = null,
                    sakId = sakId,
                    beskrivelse = "Testoverstyring",
                    aarsak = null,
                    kilde = Grunnlagsopplysning.Saksbehandler.create(bruker.ident()),
                )
            tjenester.repositories.beregningsGrunnlagRepository.lagreOverstyrBeregningGrunnlagForBehandling(
                behandlingId,
                listOf(overstyrtGrunnlag),
            )

            medDatabaseFeil("overstyr_beregningsgrunnlag", "DELETE") {
                forventDatabaseFeil { tjenester.beregning.deaktiverOverstyrtberegning(behandlingId, bruker) }
            }

            status() shouldBe BehandlingStatus.BEREGNET
            tjenester.repositories.beregningRepository.hentOverstyrBeregning(sakId) shouldBe null
            tjenester.repositories.beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(behandlingId) shouldBe
                listOf(overstyrtGrunnlag)

            tjenester().beregning.deaktiverOverstyrtberegning(behandlingId, bruker)

            status() shouldBe BehandlingStatus.TRYGDETID_OPPDATERT
            tjenester.repositories.beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(behandlingId) shouldBe
                emptyList()
        }

    @Test
    fun `feil ved erstatning av vedtaksperioder kan slette tidligere perioder uten aa oppdatere grunnlaget`() =
        runBlocking<Unit>(Kontekst.asContextElement(Kontekst.get())) {
            val repositories = tjenester().repositories
            val foersteGrunnlag =
                beregningsgrunnlag.copy(vedtaksperioder = listOf(Vedtaksperiode(YearMonth.of(2024, 1), YearMonth.of(2024, 12))))
            repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(foersteGrunnlag)
            val foer = requireNotNull(repositories.beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingId))
            val nyttGrunnlag =
                foersteGrunnlag.copy(
                    vedtaksperioder =
                        listOf(
                            Vedtaksperiode(YearMonth.of(2024, 1), YearMonth.of(2025, 6)),
                            Vedtaksperiode(YearMonth.of(2025, 8), YearMonth.of(2025, 12)),
                        ),
                    beregningsMetode = BeregningsMetode.PRORATA.toGrunnlag(),
                )

            medDatabaseFeil("vedtaksperioder", "INSERT") {
                forventDatabaseFeil { repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(nyttGrunnlag) }
            }

            repositories.beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingId) shouldBe foer.copy(vedtaksperioder = null)
            status() shouldBe BehandlingStatus.TRYGDETID_OPPDATERT

            tjenester().repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(nyttGrunnlag) shouldBe true
            repositories.beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingId) shouldBe nyttGrunnlag
        }

    @Test
    fun `databasefeil fra AVKORTET bevarer eksisterende avkorting`() =
        runBlocking<Unit>(Kontekst.asContextElement(Kontekst.get())) {
            val tjenester = tjenester()
            tjenester.repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag)
            tjenester.beregning.opprettBeregning(behandlingId, bruker)
            tjenester.avkorting.beregnAvkortingMedNyeGrunnlag(behandlingId, inntekter, bruker)
            val foer = tjenester.avkorting.hentFullfoertAvkorting(behandlingId, bruker)
            val nyeInntekter = inntekter.map { it.copy(inntektTom = it.inntektTom + 100000) }

            medDatabaseFeil("avkorting_aarsoppgjoer", "INSERT") {
                forventDatabaseFeil { tjenester.avkorting.beregnAvkortingMedNyeGrunnlag(behandlingId, nyeInntekter, bruker) }
            }

            status() shouldBe BehandlingStatus.AVKORTET
            tjenester.avkorting.hentFullfoertAvkorting(behandlingId, bruker) shouldBe foer

            tjenester().avkorting.beregnAvkortingMedNyeGrunnlag(behandlingId, nyeInntekter, bruker)
            tjenester.avkorting.hentFullfoertAvkorting(behandlingId, bruker).normalisert() shouldNotBe foer.normalisert()
        }

    @Test
    fun `etteroppgjoer ruller tilbake begge delene naar resultatlagring feiler`() =
        runBlocking<Unit>(Kontekst.asContextElement(Kontekst.get())) {
            val tjenester = tjenester()
            tjenester.repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag)
            tjenester.beregning.opprettBeregning(behandlingId, bruker)
            tjenester.avkorting.beregnAvkortingMedNyeGrunnlag(behandlingId, inntekter, bruker)
            val request = etteroppgjoerRequest(UUID.randomUUID())
            tjenester.etteroppgjoer.beregnOgLagreEtteroppgjoer(request, bruker)
            val foer =
                requireNotNull(
                    tjenester.repositories.etteroppgjoerRepository.hentEtteroppgjoerResultat(2024, request.forbehandlingId, behandlingId),
                )
            foer.utbetaltStoenad shouldBe 120000
            foer.referanseAvkorting.vedtakReferanse shouldBe listOf(42L)
            val avkortingFoer = tjenester.repositories.avkortingRepository.hentAvkorting(request.forbehandlingId)
            val nyRequest = request.copy(loennsinntekt = request.loennsinntekt + 100000)

            medDatabaseFeil("etteroppgjoer_beregnet_resultat", "INSERT OR UPDATE") {
                forventDatabaseFeil { tjenester.etteroppgjoer.beregnOgLagreEtteroppgjoer(nyRequest, bruker) }
            }

            tjenester.repositories.avkortingRepository.hentAvkorting(request.forbehandlingId) shouldBe avkortingFoer
            tjenester.repositories.etteroppgjoerRepository.hentEtteroppgjoerResultat(2024, request.forbehandlingId, behandlingId) shouldBe
                foer
            status() shouldBe BehandlingStatus.AVKORTET

            val nytt = tjenester().etteroppgjoer.beregnOgLagreEtteroppgjoer(nyRequest, bruker)
            nytt.nyBruttoStoenad shouldNotBe foer.nyBruttoStoenad
            val lagretAvkorting = requireNotNull(tjenester.repositories.avkortingRepository.hentAvkorting(request.forbehandlingId))
            lagretAvkorting.aarsoppgjoer.single().id shouldBe nytt.referanseAvkorting.avkortingForbehandling
            tjenester.repositories.etteroppgjoerRepository
                .hentEtteroppgjoerResultat(2024, request.forbehandlingId, behandlingId)
                ?.toDto()
                ?.normalisert() shouldBe nytt.toDto().normalisert()
        }

    @Test
    fun `BP API lagrer beregning og anvendt trygdetid`() {
        behandlingId = opprettTestBehandling(sakType = SakType.BARNEPENSJON).id
        beregningsgrunnlag = beregningsgrunnlag.copy(behandlingId = behandlingId)
        tjenester().repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag)
        val kontekst = Kontekst.get()
        val modul = BeregningModule(BeregningRepositoryModule(dataSource), serviceModule(), toggles(false))
        testApplication {
            val api =
                runServer(oauth) {
                    attachMockContextWithDb(mockSaksbehandler(), dataSource)
                    modul.registrerRoutes(this)
                }
            withContext(Kontekst.asContextElement(kontekst)) {
                val response = api.post("/api/beregning/$behandlingId") { bearerAuth(apiToken) }
                response.status shouldBe HttpStatusCode.OK
                val beregning = response.body<BeregningDTO>()
                beregning.type shouldBe Beregningstype.BP
                beregning.beregningsperioder.isNotEmpty() shouldBe true
                status() shouldBe BehandlingStatus.BEREGNET
                val lagret = api.get("/api/beregning/$behandlingId") { bearerAuth(apiToken) }
                lagret.status shouldBe HttpStatusCode.OK
                lagret.body<BeregningDTO>().normalisert() shouldBe beregning.normalisert()
            }
        }
        antallRader("anvendt_trygdetid", behandlingId) shouldBe 1
    }

    private fun tjenester(nyeRegler: Boolean = false): Tjenester {
        val repositories = BeregningRepositoryModule(dataSource)
        val toggles = toggles(nyeRegler)
        val serviceModule = serviceModule()
        val sanksjoner = SanksjonService(behandlingService, repositories.sanksjonRepository, toggles, statusService)
        val grunnlag =
            BeregningsGrunnlagService(
                repositories.beregningsGrunnlagRepository,
                repositories.beregningRepository,
                behandlingService,
                serviceModule.vedtaksvurderingService,
                serviceModule.grunnlagService,
                sanksjoner,
                statusService,
                mockk(),
            )
        val beregning =
            BeregningService(
                beregningRepository = repositories.beregningRepository,
                behandlingService = behandlingService,
                beregnBarnepensjonService =
                    BeregnBarnepensjonService(
                        grunnlagService = serviceModule.grunnlagService,
                        vilkaarsvurderingService = serviceModule.vilkaarsvurderingService,
                        beregningsGrunnlagService = grunnlag,
                        trygdetidService = serviceModule.trygdetidService,
                        anvendtTrygdetidRepository = repositories.anvendtTrygdetidRepository,
                        featureToggleService = toggles,
                    ),
                beregnOmstillingsstoenadService =
                    BeregnOmstillingsstoenadService(
                        grunnlagService = serviceModule.grunnlagService,
                        vilkaarsvurderingService = serviceModule.vilkaarsvurderingService,
                        trygdetidService = serviceModule.trygdetidService,
                        beregningsGrunnlagService = grunnlag,
                        sanksjonService = sanksjoner,
                        featureToggleService = toggles,
                    ),
                beregnOverstyrBeregningService = mockk(),
                behandlingStatusService = statusService,
            )
        val avkorting =
            AvkortingService(
                behandlingService = behandlingService,
                avkortingRepository = repositories.avkortingRepository,
                beregningService = beregning,
                sanksjonService = sanksjoner,
                aldersovergangService = serviceModule.nyAldersovergangService,
                vedtaksvurderingService = serviceModule.vedtaksvurderingService,
                avkortingReparerAarsoppgjoeret = AvkortingReparerAarsoppgjoeret(repositories.avkortingRepository),
                featureToggleService = toggles,
                behandlingStatusService = statusService,
                behandlingTilgangsSjekk = mockk { coEvery { harTilgangTilBehandling(behandlingId, true, bruker) } returns true },
            )
        val etteroppgjoer =
            EtteroppgjoerService(
                repositories.avkortingRepository,
                sanksjoner,
                repositories.etteroppgjoerRepository,
                avkorting,
                AvkortingReparerAarsoppgjoeret(repositories.avkortingRepository),
                serviceModule.vedtakEtteroppgjoerService,
                behandlingService,
                toggles,
                serviceModule.etteroppgjoerForbehandlingService,
            )
        return Tjenester(repositories, beregning, avkorting, grunnlag, etteroppgjoer, serviceModule)
    }

    private fun toggles(nyeRegler: Boolean) =
        mockk<FeatureToggleService> {
            every { isEnabled(any(), any()) } returns false
            every { isEnabled(BeregningToggles.BEREGNING_BRUK_NYE_BEREGNINGSREGLER, any()) } returns nyeRegler
        }

    private fun serviceModule(): ServiceModule {
        val testSak = inTransactionIfNeeded { requireNotNull(behandlingDao.hentBehandling(behandlingId)).sak }
        return mockk(relaxed = true) {
            every { behandlingService } returns this@BeregningLokalIntegrationTest.behandlingService
            every { behandlingsStatusService } returns statusService
            every { grunnlagService } returns
                mockk<GrunnlagService> { every { hentOpplysningsgrunnlag(any()) } returns opplysningsgrunnlag }
            every { trygdetidService } returns
                mockk<TrygdetidService> {
                    coEvery { hentTrygdetiderIBehandling(any(), any()) } answers {
                        listOf(trygdetid(behandlingId = firstArg(), beregnetTrygdetid = beregnetTrygdetid(total = 40)))
                    }
                }
            every { vedtaksvurderingService } returns
                mockk {
                    every { hentInnvilgedePerioder(any<SakId>()) } returns emptyList()
                    every { hentIverksatteVedtakISak(any()) } returns emptyList()
                }
            every { vedtakEtteroppgjoerService } returns
                mockk { every { hentVedtakslisteIEtteroppgjoersAar(any(), any(), any()) } returns etteroppgjoerVedtak }
            every { etteroppgjoerForbehandlingService } returns
                mockk { every { hentForbehandling(any()) } returns mockk { every { sak } returns testSak } }
            every { tilgangService } returns mockk { every { harTilgangTilBehandling(any(), any()) } returns true }
        }
    }

    private fun opprettTestBehandling(
        sakType: SakType = SakType.OMSTILLINGSSTOENAD,
        behandlingType: BehandlingType = BehandlingType.FØRSTEGANGSBEHANDLING,
        sakId: SakId? = null,
    ): DetaljertBehandling =
        inTransactionIfNeeded {
            val connection = ConnectionAutoclosingImpl(dataSource)
            val sak =
                sakId ?: SakSkrivDao(SakendringerDao(connection))
                    .opprettSak("123", sakType, Enheter.defaultEnhet.enhetNr)
                    .id
            val revurderingaarsak = Revurderingaarsak.REGULERING.takeIf { behandlingType == BehandlingType.REVURDERING }
            val opprettet =
                opprettBehandling(
                    behandlingType,
                    sak,
                    status = BehandlingStatus.TRYGDETID_OPPDATERT,
                    revurderingAarsak = revurderingaarsak,
                )
            behandlingDao.opprettBehandling(opprettet)
            behandling(
                id = opprettet.id,
                sak = sak,
                sakType = sakType,
                behandlingType = behandlingType,
                revurderingaarsak = revurderingaarsak,
                opphoerFraOgMed = YearMonth.of(2026, 1),
            ).also { detaljerteBehandlinger[it.id] = it }
        }

    private fun etteroppgjoerRequest(forbehandlingId: UUID) =
        EtteroppgjoerBeregnFaktiskInntektRequest(
            sakId = beregningsgrunnlagSak(),
            forbehandlingId = forbehandlingId,
            sisteIverksatteBehandling = behandlingId,
            aar = 2024,
            loennsinntekt = 400000,
            afp = 10000,
            naeringsinntekt = 20000,
            utlandsinntekt = 30000,
            spesifikasjon = "Faktisk inntekt",
            harDoedsfall = false,
            innvilgetPeriodeIEtteroppgjoersAar = Periode(YearMonth.of(2024, 1), YearMonth.of(2024, 12)),
            opphoerFom = null,
        )

    private fun antallRader(
        tabell: String,
        id: UUID,
    ): Int =
        dataSource.transaction { tx ->
            val kolonne = if (tabell == "beregningsperiode") "behandlingid" else "behandling_id"
            tx.run(queryOf("SELECT count(*) AS antall FROM $tabell WHERE $kolonne = ?", id).map { it.int("antall") }.asSingle)!!
        }

    private suspend fun medDatabaseFeil(
        tabell: String,
        operasjon: String,
        test: suspend () -> Unit,
    ) {
        val database = dataSource
        val navn = "feil_${UUID.randomUUID().toString().replace("-", "")}"
        database.connection.use { connection ->
            connection.createStatement().use {
                it.execute(
                    "CREATE FUNCTION $navn() RETURNS trigger LANGUAGE plpgsql AS 'BEGIN RAISE EXCEPTION ''Testfeil under skriving''; END;'",
                )
                it.execute("CREATE TRIGGER $navn BEFORE $operasjon ON $tabell FOR EACH ROW EXECUTE FUNCTION $navn()")
            }
        }
        try {
            test()
        } finally {
            database.connection.use { connection ->
                connection.createStatement().use {
                    it.execute("DROP TRIGGER $navn ON $tabell")
                    it.execute("DROP FUNCTION $navn()")
                }
            }
        }
    }

    private suspend fun forventDatabaseFeil(test: suspend () -> Unit) {
        assertThrows<SQLException> { test() }
    }

    private fun status(id: UUID = behandlingId) = inTransactionIfNeeded { requireNotNull(behandlingDao.hentBehandling(id)).status }

    private fun beregningsgrunnlagSak() = inTransactionIfNeeded { requireNotNull(behandlingDao.hentBehandling(behandlingId)).sak.id }

    private fun BeregningDTO.normalisert() =
        copy(
            beregningId = UUID(0, 0),
            beregnetDato = tidspunkt,
            beregningsperioder =
                beregningsperioder.map { periode ->
                    periode.copy(
                        id = null,
                        kilde = periode.kilde?.copy(ts = tidspunkt),
                        regelResultat = periode.regelResultat?.utenKjoeretidspunkt(),
                    )
                },
        )

    private fun BeregnetEtteroppgjoerResultatDto.normalisert(): BeregnetEtteroppgjoerResultatDto {
        val regelKilde = kilde
        require(regelKilde is Grunnlagsopplysning.RegelKilde)
        return copy(
            id = UUID(0, 0),
            avkortingForbehandlingId = UUID(0, 0),
            tidspunkt = this@BeregningLokalIntegrationTest.tidspunkt,
            kilde = regelKilde.copy(ts = this@BeregningLokalIntegrationTest.tidspunkt),
        )
    }

    private fun JsonNode.utenKjoeretidspunkt(): JsonNode =
        when (this) {
            is ObjectNode -> {
                objectMapper.createObjectNode().also { resultat ->
                    properties().forEach { (navn, verdi) ->
                        if (navn == "opprettet" || navn == "ts" || navn == "tidspunkt") {
                            resultat.put(navn, tidspunkt.toString())
                        } else {
                            resultat.set(navn, verdi.utenKjoeretidspunkt())
                        }
                    }
                }
            }

            is ArrayNode -> {
                objectMapper.createArrayNode().also { resultat -> forEach { resultat.add(it.utenKjoeretidspunkt()) } }
            }

            else -> {
                this
            }
        }

    private fun AvkortingDto.normalisert() =
        copy(
            avkortingGrunnlag =
                avkortingGrunnlag.map {
                    when (it) {
                        is ForventetInntektDto -> {
                            it.copy(kilde = it.kilde.copy(tidspunkt = tidspunkt.toString()))
                        }

                        is FaktiskInntektDto -> {
                            it.copy(kilde = it.kilde.copy(tidspunkt = tidspunkt.toString()))
                        }
                    }
                },
            avkortetYtelse = avkortetYtelse.map { it.copy(id = null) },
        )

    private data class Tjenester(
        val repositories: BeregningRepositoryModule,
        val beregning: BeregningService,
        val avkorting: AvkortingService,
        val grunnlag: BeregningsGrunnlagService,
        val etteroppgjoer: EtteroppgjoerService,
        val serviceModule: ServiceModule,
    )
}
