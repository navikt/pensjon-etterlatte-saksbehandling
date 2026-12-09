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
import kotlinx.coroutines.withContext
import kotliquery.queryOf
import no.nav.etterlatte.DatabaseExtension
import no.nav.etterlatte.EnvKey.BRUK_INTERN_BEREGNING
import no.nav.etterlatte.Kontekst
import no.nav.etterlatte.Self
import no.nav.etterlatte.attachMockContextWithDb
import no.nav.etterlatte.beregning.grunnlag.BeregningsGrunnlag
import no.nav.etterlatte.beregning.grunnlag.OverstyrBeregningGrunnlagDao
import no.nav.etterlatte.beregning.grunnlag.Vedtaksperiode
import no.nav.etterlatte.common.ConnectionAutoclosingImpl
import no.nav.etterlatte.common.Enheter
import no.nav.etterlatte.config.modules.BeregningDatabaseKey.BRUK_EGEN_DATABASE_FOR_BEREGNING
import no.nav.etterlatte.config.modules.BeregningModule
import no.nav.etterlatte.config.modules.BeregningRepositoryModule
import no.nav.etterlatte.config.modules.KlientModule
import no.nav.etterlatte.config.modules.ServiceModule
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleService
import no.nav.etterlatte.inTransaction
import no.nav.etterlatte.inTransactionIfNeeded
import no.nav.etterlatte.insert
import no.nav.etterlatte.intern.beregningCrudRoutes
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
import no.nav.etterlatte.modules.beregning.klienter.BeregningCrudKlient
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
import no.nav.etterlatte.avkorting.AvkortingReparerAarsoppgjoeret as EksternAvkortingReparerAarsoppgjoeret
import no.nav.etterlatte.avkorting.AvkortingRepository as EksternAvkortingRepository
import no.nav.etterlatte.avkorting.AvkortingService as EksternAvkortingService
import no.nav.etterlatte.avkorting.avkorting as eksternAvkorting
import no.nav.etterlatte.avkorting.etteroppgjoer.EtteroppgjoerRepository as EksternEtteroppgjoerRepository
import no.nav.etterlatte.avkorting.etteroppgjoer.EtteroppgjoerService as EksternEtteroppgjoerService
import no.nav.etterlatte.avkorting.regler.grunnbeloep as eksternAvkortingGrunnbeloep
import no.nav.etterlatte.beregning.AnvendtTrygdetidRepository as EksternTrygdetidRepository
import no.nav.etterlatte.beregning.BeregnBarnepensjonService as EksternBeregnBarnepensjonService
import no.nav.etterlatte.beregning.BeregnOmstillingsstoenadService as EksternBeregnOmstillingsstoenadService
import no.nav.etterlatte.beregning.BeregningRepository as EksternBeregningRepository
import no.nav.etterlatte.beregning.BeregningService as EksternBeregningService
import no.nav.etterlatte.beregning.BeregningToggles as EksternBeregningToggles
import no.nav.etterlatte.beregning.beregning as eksternBeregning
import no.nav.etterlatte.beregning.grunnlag.BeregningsGrunnlagRepository as EksternGrunnlagRepository
import no.nav.etterlatte.beregning.grunnlag.BeregningsGrunnlagService as EksternGrunnlagService
import no.nav.etterlatte.beregning.regler.barnepensjon.sats.grunnbeloep as eksternBpGrunnbeloep
import no.nav.etterlatte.beregning.regler.omstillingstoenad.sats.grunnbeloep as eksternOmsGrunnbeloep
import no.nav.etterlatte.grunnbeloep.GrunnbeloepRepository as EksternGrunnbeloepRepository
import no.nav.etterlatte.klienter.BehandlingKlient as EksternBehandlingKlient
import no.nav.etterlatte.klienter.GrunnlagKlient as EksternGrunnlagKlient
import no.nav.etterlatte.klienter.TrygdetidKlient as EksternTrygdetidKlient
import no.nav.etterlatte.klienter.VedtaksvurderingKlient as EksternVedtakKlient
import no.nav.etterlatte.libs.common.vedtak.Periode as VedtaksPeriode
import no.nav.etterlatte.modules.beregning.avkorting.regler.grunnbeloep as avkortingGrunnbeloep
import no.nav.etterlatte.modules.beregning.regler.barnepensjon.sats.grunnbeloep as bpGrunnbeloep
import no.nav.etterlatte.modules.beregning.regler.omstillingstoenad.sats.grunnbeloep as omsGrunnbeloep
import no.nav.etterlatte.sanksjon.SanksjonRepository as EksternSanksjonRepository
import no.nav.etterlatte.sanksjon.SanksjonService as EksternSanksjonService
import no.nav.etterlatte.ytelseMedGrunnlag.BeregningOgAvkortingBrevService as EksternBrevService
import no.nav.etterlatte.ytelseMedGrunnlag.ytelseMedGrunnlag as eksternYtelseMedGrunnlag

@ExtendWith(DatabaseExtension::class)
internal class BeregningDatakildeIntegrationTest(
    private val dataSource: DataSource,
) {
    private val oauth = MockOAuth2Server()
    private val behandlingApp = "dev-gcp:etterlatte:etterlatte-behandling"
    private val schema = "beregning_test_${UUID.randomUUID().toString().replace("-", "")}"
    private lateinit var eksternDatabase: HikariDataSource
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
    private val kall = mutableListOf<Pair<HttpMethod, String>>()
    private var feil: FeilendeKall? = null

    @BeforeEach
    fun setup(testInfo: TestInfo) {
        oauth.start()
        apiToken = oauth.issueSystembrukerToken(apiBruker.ident())
        val lokalPool = dataSource.unwrap(HikariDataSource::class.java)
        eksternDatabase =
            HikariDataSource(
                HikariConfig().apply {
                    jdbcUrl = lokalPool.jdbcUrl
                    username = lokalPool.username
                    password = lokalPool.password
                    this.schema = this@BeregningDatakildeIntegrationTest.schema
                    transactionIsolation = "TRANSACTION_SERIALIZABLE"
                },
            )
        Flyway
            .configure()
            .dataSource(eksternDatabase)
            .schemas(schema)
            .locations("filesystem:${File("../etterlatte-beregning/src/main/resources/db/migration").absolutePath}")
            .configuration(mapOf("flyway.postgresql.transactional.lock" to "false"))
            .load()
            .migrate()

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
        if ("beregning-produksjonsregler" in testInfo.tags) {
            listOf(
                GrunnbeloepRepository,
                EksternGrunnbeloepRepository,
                bpGrunnbeloep,
                eksternBpGrunnbeloep,
                omsGrunnbeloep,
                eksternOmsGrunnbeloep,
                avkortingGrunnbeloep,
                eksternAvkortingGrunnbeloep,
            ).forEach { isMockKMock(it) shouldBe false }
            File("../etterlatte-beregning/src/main/resources/grunnbelop.json").readText() shouldBe
                requireNotNull(GrunnbeloepRepository::class.java.getResource("/grunnbelop.json")).readText()
        } else {
            mockGrunnbeloepForAvkorting(historiskeGrunnbeloep)
            mockkObject(EksternGrunnbeloepRepository)
            every { EksternGrunnbeloepRepository.historiskeGrunnbeloep } returns historiskeGrunnbeloep
            mockGrunnbeloepRegel(bpGrunnbeloep, historiskeGrunnbeloep, "REGEL-HISTORISKE-GRUNNBELOEP")
            mockGrunnbeloepRegel(eksternBpGrunnbeloep, historiskeGrunnbeloep, "REGEL-HISTORISKE-GRUNNBELOEP")
            mockGrunnbeloepRegel(omsGrunnbeloep, historiskeGrunnbeloep)
            mockGrunnbeloepRegel(eksternOmsGrunnbeloep, historiskeGrunnbeloep)
        }
    }

    @AfterEach
    fun teardown(testInfo: TestInfo) {
        Kontekst.remove()
        if ("beregning-produksjonsregler" !in testInfo.tags) {
            unmockkObject(bpGrunnbeloep, eksternBpGrunnbeloep, omsGrunnbeloep, eksternOmsGrunnbeloep)
            unmockGrunnbeloepForAvkorting()
            unmockkObject(EksternGrunnbeloepRepository)
        }
        oauth.shutdown()
        if (::eksternDatabase.isInitialized) eksternDatabase.close()
        dataSource.connection.use { connection ->
            connection.createStatement().use { it.execute("DROP SCHEMA IF EXISTS $schema CASCADE") }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `full beregning og avkorting gir samme resultat fra begge datakilder`(nyeRegler: Boolean) {
        medCrud { crud ->
            val sanksjon =
                sanksjon(
                    behandlingId = behandlingId,
                    sakId = beregningsgrunnlagSak(),
                    fom = YearMonth.of(2024, 2),
                    tom = YearMonth.of(2024, 3),
                )
            val resultater =
                listOf(false, true).map { lokal ->
                    val tjenester = tjenester(lokal, crud, nyeRegler)
                    tjenester.repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag) shouldBe true
                    (if (lokal) dataSource else eksternDatabase).insert("sanksjon") {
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
                    beregning.toDTO().normalisert() to avkorting.normalisert()
                }

            resultater[0] shouldBe resultater[1]
            kall.any { it == HttpMethod.Put to "/api/beregning/intern/beregning" } shouldBe true
            kall.any { it == HttpMethod.Put to "/api/beregning/intern/avkorting/$behandlingId" } shouldBe true
        }
    }

    @Test
    fun `kan bytte datakilde frem og tilbake etter omstart med avstemte data`() {
        medCrud { crud ->
            val ekstern = tjenester(false, crud)
            ekstern.repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag)
            val beregning = ekstern.beregning.opprettBeregning(behandlingId, bruker)
            ekstern.avkorting.beregnAvkortingMedNyeGrunnlag(behandlingId, inntekter, bruker)
            val avkorting = requireNotNull(ekstern.repositories.avkortingRepository.hentAvkorting(behandlingId))

            val lokal = tjenester(true, crud)
            lokal.repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag)
            lokal.repositories.beregningRepository.lagreEllerOppdaterBeregning(beregning)
            lokal.repositories.avkortingRepository.lagreAvkorting(behandlingId, beregningsgrunnlagSak(), avkorting)

            listOf(false, true, false, true).forEach { brukLokal ->
                val antallKall = kall.size
                val startetPaaNytt = tjenester(brukLokal, crud)
                startetPaaNytt.repositories.beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingId) shouldBe beregningsgrunnlag
                startetPaaNytt.beregning
                    .hentBeregningNonnull(behandlingId)
                    .toDTO()
                    .normalisert() shouldBe beregning.toDTO().normalisert()
                startetPaaNytt.avkorting.hentFullfoertAvkorting(behandlingId, bruker).normalisert() shouldBe
                    avkorting.toDto(YearMonth.of(2024, 1)).normalisert()
                startetPaaNytt.beregning
                    .opprettBeregning(behandlingId, bruker)
                    .toDTO()
                    .normalisert() shouldBe
                    beregning.toDTO().normalisert()
                startetPaaNytt.avkorting.beregnAvkortingMedNyeGrunnlag(behandlingId, inntekter, bruker)
                startetPaaNytt.avkorting.hentFullfoertAvkorting(behandlingId, bruker).normalisert() shouldBe
                    avkorting.toDto(YearMonth.of(2024, 1)).normalisert()
                status() shouldBe BehandlingStatus.AVKORTET
                if (brukLokal) kall.size shouldBe antallKall else (kall.size > antallKall) shouldBe true
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `skriver bare til valgt database og kopierer ikke data ved bytte`(lokal: Boolean) {
        medCrud { crud ->
            val valgt = tjenester(lokal, crud)
            val annen = tjenester(!lokal, crud)
            valgt.repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag)
            valgt.beregning.opprettBeregning(behandlingId, bruker)
            valgt.avkorting.beregnAvkortingMedNyeGrunnlag(behandlingId, inntekter, bruker)
            kall.isEmpty() shouldBe lokal

            annen.repositories.beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingId) shouldBe null
            annen.repositories.beregningRepository.hent(behandlingId) shouldBe null
            annen.repositories.avkortingRepository.hentAvkorting(behandlingId) shouldBe null
            valgt.repositories.beregningRepository.hent(behandlingId) shouldNotBe null
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `valideringsfeil i avkorting bevarer beregning og status i begge datakilder`(lokal: Boolean) {
        medCrud { crud ->
            val tjenester = tjenester(lokal, crud)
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
    }

    @ParameterizedTest
    @EnumSource(Feil::class, names = ["UGYLDIG_JSON_ETTER_COMMIT"], mode = EnumSource.Mode.EXCLUDE)
    fun `CRUD-skrivefeil sendes videre og nytt forsoek gjenoppretter avkorting uten duplikater`(utfall: Feil) {
        medCrud { crud ->
            val tjenester = tjenester(false, crud)
            tjenester.repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag)
            val beregning = tjenester.beregning.opprettBeregning(behandlingId, bruker)
            val sti = "/api/beregning/intern/avkorting/$behandlingId"
            feil = FeilendeKall(HttpMethod.Put, sti, utfall)

            forventFeil(utfall) {
                tjenester.avkorting.beregnAvkortingMedNyeGrunnlag(behandlingId, inntekter, bruker)
            }

            status() shouldBe BehandlingStatus.BEREGNET
            tjenester.repositories.beregningRepository.hent(behandlingId) shouldBe beregning
            (tjenester.repositories.avkortingRepository.hentAvkorting(behandlingId) != null) shouldBe utfall.committer
            BeregningRepository(dataSource).hent(behandlingId) shouldBe null
            kall.count { it == HttpMethod.Put to sti } shouldBe 1

            feil = null
            tjenester.avkorting.beregnAvkortingMedNyeGrunnlag(behandlingId, inntekter, bruker)

            status() shouldBe BehandlingStatus.AVKORTET
            val lagret = requireNotNull(tjenester.repositories.avkortingRepository.hentAvkorting(behandlingId))
            lagret.aarsoppgjoer.map { it.aar } shouldBe listOf(2024, 2025)
            tjenester.avkorting.hentFullfoertAvkorting(behandlingId, bruker).avkortingGrunnlag shouldHaveSize 2
            kall.count { it == HttpMethod.Put to sti } shouldBe 2
        }
    }

    @ParameterizedTest
    @EnumSource(Feil::class)
    fun `feil ved lagring av beregning ruller tilbake status og kan gjenopptas etter omstart`(utfall: Feil) {
        medCrud { crud ->
            val tjenester = tjenester(false, crud)
            tjenester.repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag)
            val sti = "/api/beregning/intern/beregning"
            feil = FeilendeKall(HttpMethod.Put, sti, utfall)

            forventFeil(utfall) { tjenester.beregning.opprettBeregning(behandlingId, bruker) }

            status() shouldBe BehandlingStatus.TRYGDETID_OPPDATERT
            (tjenester.repositories.beregningRepository.hent(behandlingId) != null) shouldBe utfall.committer
            BeregningRepository(dataSource).hent(behandlingId) shouldBe null
            kall.count { it == HttpMethod.Put to sti } shouldBe 1

            feil = null
            val startetPaaNytt = tjenester(false, crud)
            val beregning = startetPaaNytt.beregning.opprettBeregning(behandlingId, bruker)

            status() shouldBe BehandlingStatus.BEREGNET
            startetPaaNytt.repositories.beregningRepository.hent(behandlingId) shouldBe beregning
            beregning.beregningsperioder shouldHaveSize 3
            kall.count { it == HttpMethod.Put to sti } shouldBe 2
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `databasefeil under reberegning av avkorting bevarer forrige resultat og status`(lokal: Boolean) {
        medCrud { crud ->
            val tjenester = tjenester(lokal, crud)
            tjenester.repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag)
            tjenester.beregning.opprettBeregning(behandlingId, bruker)
            tjenester.avkorting.beregnAvkortingMedNyeGrunnlag(behandlingId, inntekter, bruker)
            val foer = tjenester.avkorting.hentFullfoertAvkorting(behandlingId, bruker)
            tjenester.beregning.opprettBeregning(behandlingId, bruker)
            status() shouldBe BehandlingStatus.BEREGNET
            val database = if (lokal) dataSource else eksternDatabase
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
                if (lokal) {
                    assertThrows<SQLException> { beregnPaaNytt() }
                } else {
                    assertThrows<InternfeilException> { beregnPaaNytt() }
                }

                status() shouldBe BehandlingStatus.BEREGNET
                tjenester.avkorting.hentFullfoertAvkorting(behandlingId, bruker) shouldBe foer
            } finally {
                database.connection.use { connection ->
                    connection.createStatement().use { it.execute("ALTER TABLE avkorting_aarsoppgjoer DROP CONSTRAINT $constraint") }
                }
            }
        }
    }

    @Test
    fun `lesefeil fra CRUD gir ikke tomt resultat eller fallback til lokal database`() {
        medCrud { crud ->
            val lokal = tjenester(true, crud)
            lokal.repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag)
            lokal.beregning.opprettBeregning(behandlingId, bruker)
            feil = FeilendeKall(HttpMethod.Get, "/api/beregning/intern/beregning/$behandlingId", Feil.HTTP_500)

            assertThrows<InternfeilException> { tjenester(false, crud).beregning.hentBeregningNonnull(behandlingId) }

            lokal.repositories.beregningRepository.hent(behandlingId) shouldNotBe null
            status() shouldBe BehandlingStatus.BEREGNET
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `BP lagrer trygdetidhistorikk selv om senere beregningslagring feiler`(lokal: Boolean) {
        behandlingId = opprettTestBehandling(sakType = SakType.BARNEPENSJON).id
        beregningsgrunnlag = beregningsgrunnlag.copy(behandlingId = behandlingId)
        medCrud { crud ->
            val tjenester = tjenester(lokal, crud)
            tjenester.repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag)

            medDatabaseFeil(lokal, "beregningsperiode", "INSERT") {
                forventDatabaseFeil(lokal) { tjenester.beregning.opprettBeregning(behandlingId, bruker) }
            }

            status() shouldBe BehandlingStatus.TRYGDETID_OPPDATERT
            tjenester.repositories.beregningRepository.hent(behandlingId) shouldBe null
            antallRader(lokal, "anvendt_trygdetid", behandlingId) shouldBe 1
            antallRader(!lokal, "anvendt_trygdetid", behandlingId) shouldBe 0

            val beregning = tjenester(lokal, crud).beregning.opprettBeregning(behandlingId, bruker)

            beregning.type shouldBe Beregningstype.BP
            beregning.beregningsperioder.isNotEmpty() shouldBe true
            status() shouldBe BehandlingStatus.BEREGNET
            antallRader(lokal, "anvendt_trygdetid", behandlingId) shouldBe 2
            antallRader(lokal, "beregningsperiode", behandlingId) shouldBe beregning.beregningsperioder.size
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `feil ved kopiering av sanksjon etterlater kopiert grunnlag og avviser blind gjentakelse`(lokal: Boolean) {
        medCrud { crud ->
            val tjenester = tjenester(lokal, crud)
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

            medDatabaseFeil(lokal, "sanksjon", "INSERT") {
                forventDatabaseFeil(lokal) {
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
            tjenester(!lokal, crud).repositories.beregningsGrunnlagRepository.finnBeregningsGrunnlag(revurdering.id) shouldBe null

            assertThrows<InternfeilException> {
                tjenester(lokal, crud).grunnlag.dupliserBeregningsGrunnlag(revurdering.id, forrigeId, bruker)
            }
            tjenester.repositories.sanksjonRepository.hentSanksjon(revurdering.id) shouldBe emptyList()
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `delvis sletting av overstyring er synlig og nytt forsoek fullfoerer slettingen`(lokal: Boolean) {
        medCrud { crud ->
            val tjenester = tjenester(lokal, crud)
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

            medDatabaseFeil(lokal, "overstyr_beregningsgrunnlag", "DELETE") {
                forventDatabaseFeil(lokal) { tjenester.beregning.deaktiverOverstyrtberegning(behandlingId, bruker) }
            }

            status() shouldBe BehandlingStatus.BEREGNET
            tjenester.repositories.beregningRepository.hentOverstyrBeregning(sakId) shouldBe null
            tjenester.repositories.beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(behandlingId) shouldBe
                listOf(overstyrtGrunnlag)

            tjenester(lokal, crud).beregning.deaktiverOverstyrtberegning(behandlingId, bruker)

            status() shouldBe BehandlingStatus.TRYGDETID_OPPDATERT
            tjenester.repositories.beregningsGrunnlagRepository.finnOverstyrBeregningGrunnlagForBehandling(behandlingId) shouldBe
                emptyList()
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `feil ved erstatning av vedtaksperioder kan slette tidligere perioder uten aa oppdatere grunnlaget`(lokal: Boolean) {
        medCrud { crud ->
            val repositories = tjenester(lokal, crud).repositories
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

            medDatabaseFeil(lokal, "vedtaksperioder", "INSERT") {
                forventDatabaseFeil(lokal) { repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(nyttGrunnlag) }
            }

            repositories.beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingId) shouldBe foer.copy(vedtaksperioder = null)
            status() shouldBe BehandlingStatus.TRYGDETID_OPPDATERT
            tjenester(!lokal, crud).repositories.beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingId) shouldBe null

            tjenester(lokal, crud).repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(nyttGrunnlag) shouldBe true
            repositories.beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingId) shouldBe nyttGrunnlag
        }
    }

    @ParameterizedTest
    @EnumSource(Feil::class, names = ["UGYLDIG_JSON_ETTER_COMMIT"], mode = EnumSource.Mode.EXCLUDE)
    fun `uavklart reberegning fra AVKORTET beholder status men krever nytt vellykket forsoek`(utfall: Feil) {
        medCrud { crud ->
            val tjenester = tjenester(false, crud)
            tjenester.repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag)
            tjenester.beregning.opprettBeregning(behandlingId, bruker)
            tjenester.avkorting.beregnAvkortingMedNyeGrunnlag(behandlingId, inntekter, bruker)
            val foer = tjenester.avkorting.hentFullfoertAvkorting(behandlingId, bruker).normalisert()
            val nyeInntekter = inntekter.map { it.copy(inntektTom = it.inntektTom + 100000) }
            feil = FeilendeKall(HttpMethod.Put, "/api/beregning/intern/avkorting/$behandlingId", utfall)

            forventFeil(utfall) { tjenester.avkorting.beregnAvkortingMedNyeGrunnlag(behandlingId, nyeInntekter, bruker) }

            status() shouldBe BehandlingStatus.AVKORTET
            val etterFeil = tjenester.avkorting.hentFullfoertAvkorting(behandlingId, bruker).normalisert()
            (etterFeil != foer) shouldBe utfall.committer
            tjenester(true, crud).repositories.avkortingRepository.hentAvkorting(behandlingId) shouldBe null

            feil = null
            val startetPaaNytt = tjenester(false, crud)
            startetPaaNytt.avkorting.beregnAvkortingMedNyeGrunnlag(behandlingId, nyeInntekter, bruker)
            val gjenopprettet = startetPaaNytt.avkorting.hentFullfoertAvkorting(behandlingId, bruker).normalisert()

            gjenopprettet shouldNotBe foer
            if (utfall.committer) gjenopprettet shouldBe etterFeil
            status() shouldBe BehandlingStatus.AVKORTET
            gjenopprettet.avkortingGrunnlag shouldHaveSize 2
            gjenopprettet.avkortingGrunnlag.filterIsInstance<ForventetInntektDto>().map { it.inntektTom } shouldBe
                nyeInntekter.map { it.inntektTom }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `databasefeil fra AVKORTET bevarer eksisterende avkorting i begge datakilder`(lokal: Boolean) {
        medCrud { crud ->
            val tjenester = tjenester(lokal, crud)
            tjenester.repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag)
            tjenester.beregning.opprettBeregning(behandlingId, bruker)
            tjenester.avkorting.beregnAvkortingMedNyeGrunnlag(behandlingId, inntekter, bruker)
            val foer = tjenester.avkorting.hentFullfoertAvkorting(behandlingId, bruker)
            val nyeInntekter = inntekter.map { it.copy(inntektTom = it.inntektTom + 100000) }

            medDatabaseFeil(lokal, "avkorting_aarsoppgjoer", "INSERT") {
                forventDatabaseFeil(lokal) { tjenester.avkorting.beregnAvkortingMedNyeGrunnlag(behandlingId, nyeInntekter, bruker) }
            }

            status() shouldBe BehandlingStatus.AVKORTET
            tjenester.avkorting.hentFullfoertAvkorting(behandlingId, bruker) shouldBe foer

            tjenester(lokal, crud).avkorting.beregnAvkortingMedNyeGrunnlag(behandlingId, nyeInntekter, bruker)
            tjenester.avkorting.hentFullfoertAvkorting(behandlingId, bruker).normalisert() shouldNotBe foer.normalisert()
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `etteroppgjoer ruller tilbake begge delene naar resultatlagring feiler`(lokal: Boolean) {
        medCrud { crud ->
            val tjenester = tjenester(lokal, crud)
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

            medDatabaseFeil(lokal, "etteroppgjoer_beregnet_resultat", "INSERT OR UPDATE") {
                forventDatabaseFeil(lokal) { tjenester.etteroppgjoer.beregnOgLagreEtteroppgjoer(nyRequest, bruker) }
            }

            tjenester.repositories.avkortingRepository.hentAvkorting(request.forbehandlingId) shouldBe avkortingFoer
            tjenester.repositories.etteroppgjoerRepository.hentEtteroppgjoerResultat(2024, request.forbehandlingId, behandlingId) shouldBe
                foer
            status() shouldBe BehandlingStatus.AVKORTET

            val nytt = tjenester(lokal, crud).etteroppgjoer.beregnOgLagreEtteroppgjoer(nyRequest, bruker)
            nytt.nyBruttoStoenad shouldNotBe foer.nyBruttoStoenad
            val lagretAvkorting = requireNotNull(tjenester.repositories.avkortingRepository.hentAvkorting(request.forbehandlingId))
            lagretAvkorting.aarsoppgjoer.single().id shouldBe nytt.referanseAvkorting.avkortingForbehandling
            tjenester.repositories.etteroppgjoerRepository
                .hentEtteroppgjoerResultat(2024, request.forbehandlingId, behandlingId)
                ?.toDto()
                ?.normalisert() shouldBe nytt.toDto().normalisert()
            tjenester(!lokal, crud).repositories.avkortingRepository.hentAvkorting(request.forbehandlingId) shouldBe null
        }
    }

    @ParameterizedTest
    @EnumSource(Feil::class, names = ["UGYLDIG_JSON_ETTER_COMMIT"], mode = EnumSource.Mode.EXCLUDE)
    fun `etteroppgjoer med tapt CRUD svar bevarer referansene og kan beregnes paa nytt`(utfall: Feil) {
        medCrud { crud ->
            val tjenester = tjenester(false, crud)
            tjenester.repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag)
            tjenester.beregning.opprettBeregning(behandlingId, bruker)
            tjenester.avkorting.beregnAvkortingMedNyeGrunnlag(behandlingId, inntekter, bruker)
            val request = etteroppgjoerRequest(UUID.randomUUID())
            tjenester.etteroppgjoer.beregnOgLagreEtteroppgjoer(request, bruker)
            val foer =
                requireNotNull(
                    tjenester.repositories.etteroppgjoerRepository.hentEtteroppgjoerResultat(2024, request.forbehandlingId, behandlingId),
                )
            val avkortingFoer = requireNotNull(tjenester.repositories.avkortingRepository.hentAvkorting(request.forbehandlingId))
            val nyRequest = request.copy(loennsinntekt = request.loennsinntekt + 100000)
            val sti = "/api/beregning/intern/etteroppgjoer/${request.forbehandlingId}"
            feil = FeilendeKall(HttpMethod.Put, sti, utfall)

            forventFeil(utfall) { tjenester.etteroppgjoer.beregnOgLagreEtteroppgjoer(nyRequest, bruker) }
            kall.last() shouldBe (HttpMethod.Put to sti)
            status() shouldBe BehandlingStatus.AVKORTET
            val avkortingEtter = requireNotNull(tjenester.repositories.avkortingRepository.hentAvkorting(request.forbehandlingId))
            val resultatEtter =
                requireNotNull(
                    tjenester.repositories.etteroppgjoerRepository.hentEtteroppgjoerResultat(2024, request.forbehandlingId, behandlingId),
                )
            resultatEtter.referanseAvkorting.avkortingForbehandling shouldBe avkortingEtter.aarsoppgjoer.single().id
            resultatEtter.referanseAvkorting.avkortingSisteIverksatte shouldBe null
            resultatEtter.referanseAvkorting.vedtakReferanse shouldBe listOf(42L)
            if (utfall.committer) {
                resultatEtter.nyBruttoStoenad shouldNotBe foer.nyBruttoStoenad
                avkortingEtter.aarsoppgjoer.single().id shouldNotBe avkortingFoer.aarsoppgjoer.single().id
            } else {
                resultatEtter shouldBe foer
                avkortingEtter shouldBe avkortingFoer
            }

            feil = null
            val nytt = tjenester(false, crud).etteroppgjoer.beregnOgLagreEtteroppgjoer(nyRequest, bruker)
            val lagretAvkorting = requireNotNull(tjenester.repositories.avkortingRepository.hentAvkorting(request.forbehandlingId))
            lagretAvkorting.aarsoppgjoer.single().id shouldBe nytt.referanseAvkorting.avkortingForbehandling
            tjenester.repositories.etteroppgjoerRepository
                .hentEtteroppgjoerResultat(2024, request.forbehandlingId, behandlingId)
                ?.toDto()
                ?.normalisert() shouldBe nytt.toDto().normalisert()
            nytt.nyBruttoStoenad shouldNotBe foer.nyBruttoStoenad
            tjenester(true, crud).repositories.avkortingRepository.hentAvkorting(request.forbehandlingId) shouldBe null
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    @Tag("beregning-produksjonsregler")
    fun `OMS gir samme resultat fra tom tilstand via API og intern klient med produksjonsregler`(nyeRegler: Boolean) {
        medCrud { crud ->
            val sakId = beregningsgrunnlagSak()
            val resultater = mutableListOf<OmsResultat>()
            Beregningsflyt.entries.forEach { flyt ->
                behandlingId = opprettTestBehandling(sakId = sakId).id
                beregningsgrunnlag = beregningsgrunnlag.copy(behandlingId = behandlingId)
                val forbehandlingId = UUID.randomUUID()
                val nyeInntekter = inntekter.map { it.copy(id = UUID.randomUUID()) }
                listOf(false, true).forEach { lokal ->
                    val repositories = tjenester(lokal, crud).repositories
                    repositories.beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingId) shouldBe null
                    repositories.beregningRepository.hent(behandlingId) shouldBe null
                    repositories.avkortingRepository.hentAvkorting(behandlingId) shouldBe null
                    repositories.avkortingRepository.hentAvkorting(forbehandlingId) shouldBe null
                    repositories.etteroppgjoerRepository.hentEtteroppgjoerResultat(2024, forbehandlingId, behandlingId) shouldBe null
                }
                val repositories = tjenester(flyt.lokal, crud).repositories
                repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag) shouldBe true
                medOffentligApi(flyt.aktivert, flyt.lokal, crud, nyeRegler) { api, klientModule ->
                    val klient =
                        if (flyt.internKlient) {
                            klientModule.beregningKlient.shouldBeInstanceOf<BeregningKlientIntern>()
                        } else {
                            null
                        }
                    val beregnet =
                        if (klient != null) {
                            klient.beregnBehandling(behandlingId, apiBruker)
                            requireNotNull(klient.hentBeregning(behandlingId, apiBruker))
                        } else {
                            val response = api.post("/api/beregning/$behandlingId")
                            response.status shouldBe HttpStatusCode.OK
                            response.body<BeregningDTO>()
                        }
                    beregnet.behandlingId shouldBe behandlingId
                    beregnet.beregningsperioder.isNotEmpty() shouldBe true
                    beregnet.beregningsperioder.all { it.regelResultat != null && it.regelVersjon != null } shouldBe true
                    status() shouldBe BehandlingStatus.BEREGNET
                    val avkorting =
                        api.post("/api/beregning/avkorting/$behandlingId/liste") {
                            contentType(ContentType.Application.Json)
                            setBody(AvkortingGrunnlagFlereInntekterDto(nyeInntekter))
                        }
                    avkorting.status shouldBe HttpStatusCode.OK
                    avkorting.body<AvkortingFrontendDto>().avkortingGrunnlag shouldHaveSize 2
                    status() shouldBe BehandlingStatus.AVKORTET
                    val lagretBeregning = api.get("/api/beregning/$behandlingId")
                    lagretBeregning.status shouldBe HttpStatusCode.OK
                    lagretBeregning.body<BeregningDTO>().beregningId shouldBe beregnet.beregningId
                    lagretBeregning.body<BeregningDTO>().normalisert() shouldBe beregnet.normalisert()
                    val ferdigAvkorting = api.get("/api/beregning/avkorting/$behandlingId/ferdig")
                    ferdigAvkorting.status shouldBe HttpStatusCode.OK
                    val avkortingDto = ferdigAvkorting.body<AvkortingDto>()
                    avkortingDto.avkortingGrunnlag.map { it.id } shouldBe nyeInntekter.map { it.id }
                    avkortingDto.avkortingGrunnlag.map { it.fom.year } shouldBe listOf(2024, 2025)
                    avkortingDto.avkortetYtelse.any { it.avkortingsbeloep > 0 } shouldBe true
                    val brev = api.get("/api/beregning/ytelse-med-grunnlag/$behandlingId")
                    brev.status shouldBe HttpStatusCode.OK
                    val brevdata = brev.body<BeregningOgAvkortingDto>()
                    brevdata.perioder.isNotEmpty() shouldBe true
                    val hentResultat = EtteroppgjoerHentBeregnetResultatRequest(2024, forbehandlingId, behandlingId)
                    if (klient != null) {
                        requireNotNull(klient.hentAvkorting(behandlingId, apiBruker)).normalisert() shouldBe avkortingDto.normalisert()
                        klient.hentBeregningOgAvkorting(behandlingId, apiBruker) shouldBe brevdata
                        klient.hentBeregnetEtteroppgjoerResultat(hentResultat, apiBruker) shouldBe null
                    }
                    val beregnetEtteroppgjoer =
                        if (klient != null) {
                            klient.beregnAvkortingFaktiskInntekt(etteroppgjoerRequest(forbehandlingId), apiBruker)
                        } else {
                            val response =
                                api.post("/api/beregning/avkorting/etteroppgjoer/beregn-faktisk-inntekt") {
                                    contentType(ContentType.Application.Json)
                                    setBody(etteroppgjoerRequest(forbehandlingId))
                                }
                            response.status shouldBe HttpStatusCode.OK
                            response.body<BeregnetEtteroppgjoerResultatDto>()
                        }
                    beregnetEtteroppgjoer.forbehandlingId shouldBe forbehandlingId
                    beregnetEtteroppgjoer.sisteIverksatteBehandlingId shouldBe behandlingId
                    beregnetEtteroppgjoer.utbetaltStoenad shouldBe 120000
                    beregnetEtteroppgjoer.vedtakReferanse shouldBe listOf(42L)
                    val lagretEtteroppgjoer =
                        api.post("/api/beregning/avkorting/etteroppgjoer/hent-beregnet-resultat") {
                            contentType(ContentType.Application.Json)
                            setBody(hentResultat)
                        }
                    lagretEtteroppgjoer.status shouldBe HttpStatusCode.OK
                    lagretEtteroppgjoer.body<BeregnetEtteroppgjoerResultatDto>().id shouldBe beregnetEtteroppgjoer.id
                    lagretEtteroppgjoer.body<BeregnetEtteroppgjoerResultatDto>().normalisert() shouldBe
                        beregnetEtteroppgjoer.normalisert()
                    val hentAvkorting = EtteroppgjoerBeregnetAvkortingRequest(forbehandlingId, behandlingId, 2024, sakId)
                    val avkortingEtteroppgjoer =
                        api.post("/api/beregning/avkorting/etteroppgjoer/hent") {
                            contentType(ContentType.Application.Json)
                            setBody(hentAvkorting)
                        }
                    avkortingEtteroppgjoer.status shouldBe HttpStatusCode.OK
                    val etteroppgjoerAvkorting = avkortingEtteroppgjoer.body<EtteroppgjoerBeregnetAvkorting>()
                    requireNotNull(etteroppgjoerAvkorting.avkortingMedFaktiskInntekt)
                        .avkortingGrunnlag
                        .single()
                        .shouldBeInstanceOf<FaktiskInntektDto>()
                    if (klient != null) {
                        requireNotNull(klient.hentBeregnetEtteroppgjoerResultat(hentResultat, apiBruker)).normalisert() shouldBe
                            beregnetEtteroppgjoer.normalisert()
                        klient.hentAvkortingForForbehandlingEtteroppgjoer(hentAvkorting, apiBruker).normalisert() shouldBe
                            etteroppgjoerAvkorting.normalisert()
                    }
                    resultater +=
                        OmsResultat(
                            beregnet.normalisert().copy(behandlingId = UUID(0, 0)),
                            avkortingDto.normalisertForParitet(),
                            beregnetEtteroppgjoer.normalisert().copy(
                                forbehandlingId = UUID(0, 0),
                                sisteIverksatteBehandlingId = UUID(0, 0),
                            ),
                            brevdata,
                            etteroppgjoerAvkorting.normalisertForParitet(),
                        )
                }
                val lagretAvkorting = requireNotNull(repositories.avkortingRepository.hentAvkorting(forbehandlingId))
                val lagretResultat =
                    requireNotNull(
                        repositories.etteroppgjoerRepository.hentEtteroppgjoerResultat(2024, forbehandlingId, behandlingId),
                    )
                lagretResultat.referanseAvkorting.avkortingForbehandling shouldBe lagretAvkorting.aarsoppgjoer.single().id
                lagretResultat.referanseAvkorting.vedtakReferanse shouldBe listOf(42L)
                val ubrukt = tjenester(!flyt.lokal, crud).repositories
                ubrukt.beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingId) shouldBe null
                ubrukt.beregningRepository.hent(behandlingId) shouldBe null
                ubrukt.avkortingRepository.hentAvkorting(behandlingId) shouldBe null
                ubrukt.avkortingRepository.hentAvkorting(forbehandlingId) shouldBe null
                ubrukt.etteroppgjoerRepository.hentEtteroppgjoerResultat(2024, forbehandlingId, behandlingId) shouldBe null
            }

            resultater.distinct() shouldHaveSize 1
        }
    }

    @Test
    @Tag("beregning-produksjonsregler")
    fun `BP gir samme resultat fra tom tilstand via API og intern klient med produksjonsregler`() {
        val sakId = opprettTestBehandling(sakType = SakType.BARNEPENSJON).sak
        medCrud { crud ->
            val resultater = mutableListOf<BeregningDTO>()
            Beregningsflyt.entries.forEach { flyt ->
                behandlingId = opprettTestBehandling(sakType = SakType.BARNEPENSJON, sakId = sakId).id
                beregningsgrunnlag = beregningsgrunnlag.copy(behandlingId = behandlingId)
                listOf(false, true).forEach { lokal ->
                    val repositories = tjenester(lokal, crud).repositories
                    repositories.beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingId) shouldBe null
                    repositories.beregningRepository.hent(behandlingId) shouldBe null
                    antallRader(lokal, "anvendt_trygdetid", behandlingId) shouldBe 0
                }
                tjenester(flyt.lokal, crud)
                    .repositories.beregningsGrunnlagRepository
                    .lagreBeregningsGrunnlag(beregningsgrunnlag) shouldBe true
                medOffentligApi(flyt.aktivert, flyt.lokal, crud) { api, klientModule ->
                    val beregnet =
                        if (flyt.internKlient) {
                            val klient = klientModule.beregningKlient.shouldBeInstanceOf<BeregningKlientIntern>()
                            klient.beregnBehandling(behandlingId, apiBruker)
                            requireNotNull(klient.hentBeregning(behandlingId, apiBruker))
                        } else {
                            val response = api.post("/api/beregning/$behandlingId")
                            response.status shouldBe HttpStatusCode.OK
                            response.body<BeregningDTO>()
                        }
                    beregnet.behandlingId shouldBe behandlingId
                    beregnet.type shouldBe Beregningstype.BP
                    beregnet.beregningsperioder.isNotEmpty() shouldBe true
                    beregnet.beregningsperioder.all { it.regelResultat != null && it.regelVersjon != null } shouldBe true
                    status() shouldBe BehandlingStatus.BEREGNET
                    val lagret = api.get("/api/beregning/$behandlingId")
                    lagret.status shouldBe HttpStatusCode.OK
                    lagret.body<BeregningDTO>().beregningId shouldBe beregnet.beregningId
                    lagret.body<BeregningDTO>().normalisert() shouldBe beregnet.normalisert()
                    resultater += beregnet.normalisert().copy(behandlingId = UUID(0, 0))
                }
                (antallRader(flyt.lokal, "anvendt_trygdetid", behandlingId) > 0) shouldBe true
                antallRader(!flyt.lokal, "anvendt_trygdetid", behandlingId) shouldBe 0
                val ubrukt = tjenester(!flyt.lokal, crud).repositories
                ubrukt.beregningsGrunnlagRepository.finnBeregningsGrunnlag(behandlingId) shouldBe null
                ubrukt.beregningRepository.hent(behandlingId) shouldBe null
            }

            resultater.distinct() shouldHaveSize 1
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `offentlig BP API bevarer beregning og trygdetid ved bytte av implementasjon`(lokal: Boolean) {
        behandlingId = opprettTestBehandling(sakType = SakType.BARNEPENSJON).id
        beregningsgrunnlag = beregningsgrunnlag.copy(behandlingId = behandlingId)
        medCrud { crud ->
            val resultater = mutableListOf<BeregningDTO>()
            listOf(false, true, false, true).forEach { aktivert ->
                tjenester(aktivert && lokal, crud).repositories.beregningsGrunnlagRepository.lagreBeregningsGrunnlag(beregningsgrunnlag)
                medOffentligApi(aktivert, lokal, crud) { api, _ ->
                    val response = api.post("/api/beregning/$behandlingId")
                    response.status shouldBe HttpStatusCode.OK
                    val beregning = response.body<BeregningDTO>()
                    beregning.type shouldBe Beregningstype.BP
                    beregning.beregningsperioder.isNotEmpty() shouldBe true
                    status() shouldBe BehandlingStatus.BEREGNET
                    val lagret = api.get("/api/beregning/$behandlingId")
                    lagret.status shouldBe HttpStatusCode.OK
                    lagret.body<BeregningDTO>().normalisert() shouldBe beregning.normalisert()
                    resultater += beregning.normalisert()
                }
            }

            resultater.distinct() shouldHaveSize 1
            antallRader(false, "anvendt_trygdetid", behandlingId) shouldBe if (lokal) 4 else 6
            antallRader(true, "anvendt_trygdetid", behandlingId) shouldBe if (lokal) 2 else 0
            val trygdetidResultater =
                listOf(false, true)
                    .flatMap { trygdetidHistorikk(it) }
                    .filter { it.second.size() > 0 }
                    .map { it.first.utenKjoeretidspunkt() to it.second.utenKjoeretidspunkt() }
            trygdetidResultater.isNotEmpty() shouldBe true
            trygdetidResultater.distinct() shouldHaveSize 1
        }
    }

    private fun tjenester(
        lokal: Boolean,
        crud: BeregningCrudKlient,
        nyeRegler: Boolean = false,
    ): Tjenester {
        val repositories =
            BeregningRepositoryModule(
                dataSource,
                Miljoevariabler.httpClient(mapOf(BRUK_EGEN_DATABASE_FOR_BEREGNING to lokal.toString())),
            ) { crud }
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
            every { isEnabled(EksternBeregningToggles.BEREGNING_BRUK_NYE_BEREGNINGSREGLER, any()) } returns nyeRegler
        }

    private fun serviceModule(): ServiceModule {
        val testSak = inTransactionIfNeeded { requireNotNull(behandlingDao.hentBehandling(behandlingId)).sak }
        return mockk(relaxed = true) {
            every { behandlingService } returns this@BeregningDatakildeIntegrationTest.behandlingService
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

    private fun medOffentligApi(
        aktivert: Boolean,
        lokal: Boolean,
        crud: BeregningCrudKlient,
        nyeRegler: Boolean = false,
        test: suspend (HttpClient, KlientModule) -> Unit,
    ) {
        val kontekst = Kontekst.get()
        val antallKall = kall.size
        val env =
            Miljoevariabler.httpClient(
                mapOf(
                    BRUK_INTERN_BEREGNING to aktivert.toString(),
                    BRUK_EGEN_DATABASE_FOR_BEREGNING to lokal.toString(),
                ),
            )
        val modul =
            BeregningModule(
                env,
                BeregningRepositoryModule(dataSource, env) { crud },
                serviceModule(),
                toggles(nyeRegler),
            )
        val klientModule =
            KlientModule(
                config = ConfigFactory.empty(),
                env = env,
                featureToggleService = toggles(nyeRegler),
                beregningKlientIntern = { modul.beregningKlient },
            )
        testApplication {
            val api =
                runServer(oauth) {
                    attachMockContextWithDb(mockSaksbehandler(), dataSource)
                    modul.registrerRoutes(this)
                    if (!aktivert) registrerEksterneRoutes(nyeRegler)
                }
            api
                .config {
                    expectSuccess = false
                    defaultRequest { bearerAuth(apiToken) }
                }.use { autentisert ->
                    withContext(Kontekst.asContextElement(kontekst)) { test(autentisert, klientModule) }
                }
        }
        if (!aktivert || lokal) kall.size shouldBe antallKall else (kall.size > antallKall) shouldBe true
    }

    private fun Route.registrerEksterneRoutes(nyeRegler: Boolean) {
        val toggles = toggles(nyeRegler)
        val behandlingKlient =
            mockk<EksternBehandlingKlient> {
                coEvery { hentBehandling(any(), any()) } answers {
                    requireNotNull(detaljerteBehandlinger[firstArg<UUID>()]).copy(status = status(firstArg()))
                }
                coEvery { harTilgangTilBehandling(any(), any(), any()) } returns true
                coEvery { kanBeregnes(any(), any(), any()) } coAnswers {
                    val id = firstArg<UUID>()
                    inTransactionIfNeeded { statusService.settBeregnet(id, secondArg(), dryRun = !thirdArg<Boolean>()) }
                    true
                }
                coEvery { avkort(any(), any(), any()) } coAnswers {
                    val id = firstArg<UUID>()
                    inTransactionIfNeeded { statusService.settAvkortet(id, secondArg(), dryRun = !thirdArg<Boolean>()) }
                    true
                }
            }
        val grunnlagKlient = mockk<EksternGrunnlagKlient> { coEvery { hentGrunnlag(any(), any()) } returns opplysningsgrunnlag }
        val trygdetidKlient =
            mockk<EksternTrygdetidKlient> {
                coEvery { hentTrygdetid(any(), any()) } answers {
                    listOf(trygdetid(behandlingId = firstArg(), beregnetTrygdetid = beregnetTrygdetid(total = 40)).toDto())
                }
            }
        val vedtakKlient =
            mockk<EksternVedtakKlient> {
                coEvery { hentInnvilgedePerioder(any(), any()) } returns emptyList()
                coEvery { hentIverksatteVedtak(any(), any()) } returns emptyList()
                coEvery { hentVedtakslisteIEtteroppgjoersAar(any(), any(), any(), any()) } returns etteroppgjoerVedtak
            }
        val beregningRepository = EksternBeregningRepository(eksternDatabase)
        val avkortingRepository = EksternAvkortingRepository(eksternDatabase)
        val sanksjoner = EksternSanksjonService(behandlingKlient, EksternSanksjonRepository(eksternDatabase), toggles)
        val grunnlag =
            EksternGrunnlagService(
                EksternGrunnlagRepository(eksternDatabase),
                beregningRepository,
                behandlingKlient,
                vedtakKlient,
                grunnlagKlient,
                sanksjoner,
            )
        val beregning =
            EksternBeregningService(
                beregningRepository,
                behandlingKlient,
                EksternBeregnBarnepensjonService(
                    grunnlagKlient = grunnlagKlient,
                    vilkaarsvurderingKlient = mockk(),
                    beregningsGrunnlagService = grunnlag,
                    trygdetidKlient = trygdetidKlient,
                    anvendtTrygdetidRepository = EksternTrygdetidRepository(eksternDatabase),
                    featureToggleService = toggles,
                ),
                EksternBeregnOmstillingsstoenadService(
                    grunnlagKlient,
                    mockk(),
                    trygdetidKlient,
                    grunnlag,
                    sanksjonService = sanksjoner,
                    featureToggleService = toggles,
                ),
                mockk(),
            )
        val reparer = EksternAvkortingReparerAarsoppgjoeret(avkortingRepository)
        val avkorting =
            EksternAvkortingService(
                behandlingKlient,
                avkortingRepository,
                beregning,
                sanksjoner,
                grunnlagKlient,
                vedtakKlient,
                reparer,
                toggles,
            )
        val etteroppgjoer =
            EksternEtteroppgjoerService(
                avkortingRepository,
                sanksjoner,
                EksternEtteroppgjoerRepository(eksternDatabase),
                avkorting,
                reparer,
                vedtakKlient,
                behandlingKlient,
                toggles,
            )
        eksternBeregning(beregning, behandlingKlient)
        eksternAvkorting(avkorting, behandlingKlient, mockk(), mockk(), mockk(), etteroppgjoer)
        eksternYtelseMedGrunnlag(EksternBrevService(beregningRepository, avkorting, grunnlag, behandlingKlient), behandlingKlient)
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
        lokal: Boolean,
        tabell: String,
        id: UUID,
    ): Int =
        (if (lokal) dataSource else eksternDatabase).transaction { tx ->
            val kolonne = if (tabell == "beregningsperiode") "behandlingid" else "behandling_id"
            tx.run(queryOf("SELECT count(*) AS antall FROM $tabell WHERE $kolonne = ?", id).map { it.int("antall") }.asSingle)!!
        }

    private fun trygdetidHistorikk(lokal: Boolean): List<Pair<JsonNode, JsonNode>> =
        (if (lokal) dataSource else eksternDatabase).transaction { tx ->
            tx.run(
                queryOf("SELECT foer_kombinering, etter_kombinering FROM anvendt_trygdetid WHERE behandling_id = ?", behandlingId)
                    .map {
                        objectMapper.readTree(it.string("foer_kombinering")) to objectMapper.readTree(it.string("etter_kombinering"))
                    }.asList,
            )
        }

    private suspend fun medDatabaseFeil(
        lokal: Boolean,
        tabell: String,
        operasjon: String,
        test: suspend () -> Unit,
    ) {
        val database = if (lokal) dataSource else eksternDatabase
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

    private suspend fun forventDatabaseFeil(
        lokal: Boolean,
        test: suspend () -> Unit,
    ) {
        if (lokal) assertThrows<SQLException> { test() } else assertThrows<InternfeilException> { test() }
    }

    private fun medCrud(test: suspend (BeregningCrudKlient) -> Unit) {
        val kontekst = Kontekst.get()
        testApplication {
            val backend =
                runServer(oauth) {
                    beregningCrudRoutes(
                        EksternBeregningRepository(eksternDatabase),
                        EksternGrunnlagRepository(eksternDatabase),
                        EksternTrygdetidRepository(eksternDatabase),
                        EksternAvkortingRepository(eksternDatabase),
                        EksternEtteroppgjoerRepository(eksternDatabase),
                        EksternSanksjonRepository(eksternDatabase),
                        behandlingApp,
                        aktivert = true,
                    )
                }
            startApplication()
            val token = oauth.issueSystembrukerToken(behandlingApp)
            val engine =
                MockEngine { request ->
                    val sti = request.url.encodedPath
                    kall += request.method to sti
                    val utfall = feil?.takeIf { it.sti == sti && it.metode == request.method }?.utfall
                    if (utfall == Feil.HTTP_500) {
                        respond("CRUD utilgjengelig", HttpStatusCode.InternalServerError)
                    } else {
                        if (utfall == Feil.TIMEOUT_FOER_COMMIT) throw SocketTimeoutException("Kallet naaer ikke beregning")
                        val response =
                            backend.request(sti) {
                                method = request.method
                                bearerAuth(token)
                                headers.appendAll(request.headers)
                                setBody(request.body)
                            }
                        if (utfall?.committer == true) (response.status.value in 200..299) shouldBe true
                        if (utfall == Feil.TIMEOUT_ETTER_COMMIT) throw SocketTimeoutException("Svaret gaar tapt etter commit")
                        if (utfall == Feil.UGYLDIG_JSON_ETTER_COMMIT) {
                            respond("{", HttpStatusCode.OK, headersOf("Content-Type", "application/json"))
                        } else if (utfall == Feil.UVENTET_STATUS_ETTER_COMMIT) {
                            respond("Uventet status etter commit", HttpStatusCode.Accepted)
                        } else {
                            respond(response.bodyAsText(), response.status, response.headers)
                        }
                    }
                }
            HttpClient(engine) {
                install(ContentNegotiation) {
                    register(ContentType.Application.Json, JacksonConverter(objectMapper))
                }
            }.use { client ->
                withContext(Kontekst.asContextElement(kontekst)) {
                    test(BeregningCrudKlient(client, "http://beregning"))
                }
            }
        }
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
            tidspunkt = this@BeregningDatakildeIntegrationTest.tidspunkt,
            kilde = regelKilde.copy(ts = this@BeregningDatakildeIntegrationTest.tidspunkt),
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

    private suspend fun forventFeil(
        utfall: Feil,
        block: suspend () -> Unit,
    ) {
        when (utfall) {
            Feil.HTTP_500, Feil.UVENTET_STATUS_ETTER_COMMIT -> assertThrows<InternfeilException> { block() }
            Feil.TIMEOUT_FOER_COMMIT, Feil.TIMEOUT_ETTER_COMMIT -> assertThrows<SocketTimeoutException> { block() }
            Feil.UGYLDIG_JSON_ETTER_COMMIT -> assertThrows<ContentConvertException> { block() }
        }
    }

    private data class FeilendeKall(
        val metode: HttpMethod,
        val sti: String,
        val utfall: Feil,
    )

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

    private fun EtteroppgjoerBeregnetAvkorting.normalisert() =
        copy(
            avkortingMedForventaInntekt = avkortingMedForventaInntekt.normalisert(),
            avkortingMedFaktiskInntekt = avkortingMedFaktiskInntekt?.normalisert(),
        )

    private fun AvkortingDto.normalisertForParitet(): AvkortingDto {
        val normalisert = normalisert()
        return normalisert.copy(
            avkortingGrunnlag =
                normalisert.avkortingGrunnlag.map {
                    when (it) {
                        is ForventetInntektDto -> it.copy(id = UUID(0, 0))
                        is FaktiskInntektDto -> it.copy(id = UUID(0, 0))
                    }
                },
        )
    }

    private fun EtteroppgjoerBeregnetAvkorting.normalisertForParitet() =
        copy(
            avkortingMedForventaInntekt = avkortingMedForventaInntekt.normalisertForParitet(),
            avkortingMedFaktiskInntekt = avkortingMedFaktiskInntekt?.normalisertForParitet(),
        )

    private data class OmsResultat(
        val beregning: BeregningDTO,
        val avkorting: AvkortingDto,
        val etteroppgjoer: BeregnetEtteroppgjoerResultatDto,
        val brevdata: BeregningOgAvkortingDto,
        val etteroppgjoerAvkorting: EtteroppgjoerBeregnetAvkorting,
    )

    private enum class Beregningsflyt(
        val aktivert: Boolean,
        val lokal: Boolean,
        val internKlient: Boolean = false,
    ) {
        OPPRINNELIG_API(false, false),
        INTERN_API_CRUD(true, false),
        INTERN_API_JDBC(true, true),
        INTERN_KLIENT_CRUD(true, false, true),
        INTERN_KLIENT_JDBC(true, true, true),
    }

    private data class Tjenester(
        val repositories: BeregningRepositoryModule,
        val beregning: BeregningService,
        val avkorting: AvkortingService,
        val grunnlag: BeregningsGrunnlagService,
        val etteroppgjoer: EtteroppgjoerService,
        val serviceModule: ServiceModule,
    )

    enum class Feil(
        val committer: Boolean,
    ) {
        HTTP_500(false),
        TIMEOUT_FOER_COMMIT(false),
        TIMEOUT_ETTER_COMMIT(true),
        UVENTET_STATUS_ETTER_COMMIT(true),
        UGYLDIG_JSON_ETTER_COMMIT(true),
    }
}
