package no.nav.etterlatte.modules.behandling.etteroppgjoer

import io.kotest.matchers.equality.shouldBeEqualToIgnoringFields
import io.kotest.matchers.equals.shouldBeEqual
import io.kotest.matchers.equals.shouldNotBeEqual
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import no.nav.etterlatte.ConnectionAutoclosingTest
import no.nav.etterlatte.DatabaseExtension
import no.nav.etterlatte.User
import no.nav.etterlatte.common.Enheter
import no.nav.etterlatte.libs.common.behandling.JaNei
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.behandling.etteroppgjoer.AarsakTilAvbryteForbehandling
import no.nav.etterlatte.libs.common.behandling.etteroppgjoer.EtteroppgjoerForbehandlingStatus
import no.nav.etterlatte.libs.common.behandling.etteroppgjoer.InntektSummert
import no.nav.etterlatte.libs.common.behandling.etteroppgjoer.Inntektsmaaned
import no.nav.etterlatte.libs.common.beregning.EtteroppgjoerResultatType
import no.nav.etterlatte.libs.common.feilhaandtering.GenerellIkkeFunnetException
import no.nav.etterlatte.libs.common.feilhaandtering.InternfeilException
import no.nav.etterlatte.libs.common.periode.Periode
import no.nav.etterlatte.libs.common.sak.Sak
import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.libs.common.toJsonNode
import no.nav.etterlatte.modules.behandling.BehandlingDao
import no.nav.etterlatte.modules.behandling.etteroppgjoer.forbehandling.EtteroppgjoerForbehandling
import no.nav.etterlatte.modules.behandling.etteroppgjoer.forbehandling.EtteroppgjoerForbehandlingDao
import no.nav.etterlatte.modules.behandling.etteroppgjoer.inntektskomponent.InntektBulkResponsDto
import no.nav.etterlatte.modules.behandling.etteroppgjoer.inntektskomponent.InntektskomponentBeregning
import no.nav.etterlatte.modules.behandling.etteroppgjoer.inntektskomponent.InntektskomponentenFilter
import no.nav.etterlatte.modules.behandling.etteroppgjoer.inntektskomponent.SummerteInntekterAOrdningen
import no.nav.etterlatte.modules.behandling.etteroppgjoer.inntektskomponent.inntektDto
import no.nav.etterlatte.modules.behandling.etteroppgjoer.inntektskomponent.inntektsinformasjonDto
import no.nav.etterlatte.modules.behandling.etteroppgjoer.pensjonsgivendeinntekt.SummertePensjonsgivendeInntekter
import no.nav.etterlatte.modules.behandling.kommerbarnettilgode.KommerBarnetTilGodeDao
import no.nav.etterlatte.modules.behandling.objectMapper
import no.nav.etterlatte.modules.behandling.revurdering.RevurderingDao
import no.nav.etterlatte.modules.sak.SakSkrivDao
import no.nav.etterlatte.modules.sak.SakendringerDao
import no.nav.etterlatte.nyKontekstMedBrukerOgDatabase
import no.nav.etterlatte.sak
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import tools.jackson.databind.JsonNode
import tools.jackson.databind.node.StringNode
import java.math.BigDecimal
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.util.UUID
import javax.sql.DataSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@ExtendWith(DatabaseExtension::class)
class EtteroppgjoerForbehandlingDaoTest(
    val dataSource: DataSource,
) {
    private lateinit var sakSkrivDao: SakSkrivDao
    private lateinit var etteroppgjoerForbehandlingDao: EtteroppgjoerForbehandlingDao
    private lateinit var behandlingRepo: BehandlingDao
    private lateinit var sak: Sak

    @BeforeAll
    fun setup() {
        val kommerBarnetTilGodeDao = KommerBarnetTilGodeDao(ConnectionAutoclosingTest(dataSource))
        val revurderingDao = RevurderingDao(ConnectionAutoclosingTest(dataSource))
        sakSkrivDao = SakSkrivDao(SakendringerDao(ConnectionAutoclosingTest(dataSource)))
        behandlingRepo = BehandlingDao(kommerBarnetTilGodeDao, revurderingDao, ConnectionAutoclosingTest(dataSource))
        etteroppgjoerForbehandlingDao = EtteroppgjoerForbehandlingDao(ConnectionAutoclosingTest(dataSource))

        nyKontekstMedBrukerOgDatabase(
            mockk<User>().also { every { it.name() } returns this::class.java.simpleName },
            dataSource,
        )
    }

    @BeforeEach
    fun resetTabell() {
        dataSource.connection.use {
            it.prepareStatement("""TRUNCATE TABLE etteroppgjoer_behandling CASCADE""").executeUpdate()
            it.prepareStatement("""TRUNCATE TABLE sak CASCADE """).executeUpdate()
        }
        sak =
            sakSkrivDao.opprettSak(
                fnr = "en bruker",
                type = SakType.OMSTILLINGSSTOENAD,
                enhet = Enheter.defaultEnhet.enhetNr,
            )
    }

    @ParameterizedTest
    @MethodSource("forbehandlingVarianter")
    fun `lagre og oppdatere forbehandling`(variant: EtteroppgjoerForbehandling) {
        val ny = variant.copy(sak = sak)

        etteroppgjoerForbehandlingDao.lagreForbehandling(ny.copy())
        val lagret = etteroppgjoerForbehandlingDao.hentForbehandling(ny.id) ?: throw GenerellIkkeFunnetException()
        lagret.shouldBeEqualToIgnoringFields(ny, EtteroppgjoerForbehandling::id)
    }

    @Test
    fun `skal oppdatere forbehandling med mottatt svar fra bruker`() {
        val forbehandlingId = UUID.randomUUID()
        val forbehandling = opprettForbehandling(forbehandlingId, 2024)
        forbehandling
            .oppdaterBrukerHarSvart(
                JaNei.JA,
                JaNei.JA,
                "beskrivelse",
            ).also { etteroppgjoerForbehandlingDao.lagreForbehandling(it) }

        with(etteroppgjoerForbehandlingDao.hentForbehandling(forbehandlingId)) {
            this?.harMottattNyInformasjon shouldBe JaNei.JA
            this?.endringErTilUgunstForBruker shouldBe JaNei.JA
            this?.beskrivelseAvUgunst shouldBe "beskrivelse"
        }

        // skal tilbakestille svar hvis mottat ny informasjon endres til nei
        forbehandling
            .oppdaterBrukerHarSvart(JaNei.NEI, null, null)
            .also { etteroppgjoerForbehandlingDao.lagreForbehandling(it) }

        with(etteroppgjoerForbehandlingDao.hentForbehandling(forbehandlingId)) {
            this?.harMottattNyInformasjon shouldBe JaNei.NEI
            this?.endringErTilUgunstForBruker shouldBe null
            this?.beskrivelseAvUgunst shouldBe null
        }
    }

    @Test
    fun `skal oppdatere forbehandling med opphoer skyldes doedsfall og i etteroppgjoersAar`() {
        val forbehandlingId = UUID.randomUUID()
        val forbehandling = opprettForbehandling(forbehandlingId, 2024)
        forbehandling
            .oppdaterOmOpphoerSkyldesDoedsfall(opphoerSkyldesDoedsfall = JaNei.JA, opphoerSkyldesDoedsfallIEtteroppgjoersaar = JaNei.JA)
            .also { etteroppgjoerForbehandlingDao.lagreForbehandling(it) }

        with(etteroppgjoerForbehandlingDao.hentForbehandling(forbehandlingId)) {
            this?.opphoerSkyldesDoedsfall shouldBe JaNei.JA
            this?.opphoerSkyldesDoedsfallIEtteroppgjoersaar shouldBe JaNei.JA
        }

        // skal tilbakestille svar hvis opphoer skyldes doedsfall endres til nei
        forbehandling
            .oppdaterOmOpphoerSkyldesDoedsfall(JaNei.NEI, null)
            .also { etteroppgjoerForbehandlingDao.lagreForbehandling(it) }

        with(etteroppgjoerForbehandlingDao.hentForbehandling(forbehandlingId)) {
            this?.opphoerSkyldesDoedsfall shouldBe JaNei.NEI
            this?.opphoerSkyldesDoedsfallIEtteroppgjoersaar shouldBe null
        }
    }

    @Test
    fun `lagre med varselbrev sendt`() {
        val forbehandling =
            EtteroppgjoerForbehandling(
                id = UUID.randomUUID(),
                status = EtteroppgjoerForbehandlingStatus.OPPRETTET,
                aar = 2024,
                opprettet = Tidspunkt.now(),
                sak = sak,
                brevId = null,
                innvilgetPeriode = Periode(YearMonth.of(2024, 1), YearMonth.of(2024, 12)),
                kopiertFra = null,
                sisteIverksatteBehandlingId = UUID.randomUUID(),
                harMottattNyInformasjon = null,
                endringErTilUgunstForBruker = null,
                beskrivelseAvUgunst = null,
                varselbrevSendt = null,
                opphoerSkyldesDoedsfall = null,
                opphoerSkyldesDoedsfallIEtteroppgjoersaar = null,
            )
        val datoBrevSendt = LocalDate.now().minusDays(1)
        etteroppgjoerForbehandlingDao.lagreForbehandling(forbehandling)
        etteroppgjoerForbehandlingDao.hentForbehandling(forbehandling.id)!!.varselbrevSendt shouldBe null
        etteroppgjoerForbehandlingDao.lagreForbehandling(forbehandling.medVarselbrevSendt(dato = datoBrevSendt))
        etteroppgjoerForbehandlingDao.hentForbehandling(forbehandling.id)!!.varselbrevSendt shouldBe datoBrevSendt
    }

    @Test
    fun `hent forbehandlinger`() {
        opprettForbehandling(UUID.randomUUID(), 2024)
        opprettForbehandling(UUID.randomUUID(), 2025)

        with(etteroppgjoerForbehandlingDao.hentForbehandlingerForSak(sak.id)) {
            size shouldBe 2
            forEach {
                it.aarsakTilAvbrytelse shouldBe AarsakTilAvbryteForbehandling.FEILREGISTRERT
            }
        }
    }

    @Test
    fun `lagre og hente pensjonsgivendeInntekt`() {
        val forbehandlingId = opprettForbehandling(inntektsaar = 2024).id

        // negative returnere null hvis tomt
        etteroppgjoerForbehandlingDao.hentPensjonsgivendeInntekt(forbehandlingId) shouldBe null

        val regelresultatJson = "{\"regel\":\"lorem\"}".toJsonNode()
        val tidspunktBeregnet = Tidspunkt.now()

        val pensjonsgivendeInntekter = SummertePensjonsgivendeInntekter(12, 34, tidspunktBeregnet, regelresultatJson)
        etteroppgjoerForbehandlingDao.lagrePensjonsgivendeInntekt(
            forbehandlingId,
            pensjonsgivendeInntekter,
        )

        with(etteroppgjoerForbehandlingDao.hentPensjonsgivendeInntekt(forbehandlingId)!!) {
            this.shouldBeEqualToIgnoringFields(pensjonsgivendeInntekter, SummertePensjonsgivendeInntekter::regelresultat)
        }
        lesRegelResultatPGI(forbehandlingId) shouldBe regelresultatJson
    }

    @Test
    fun `kan lagre ned og hente ut summerte inntekter for forbehandling`() {
        val afp =
            InntektskomponentBeregning.beregnInntekt(
                InntektBulkResponsDto(
                    filter = "test",
                    data =
                        listOf(
                            inntektsinformasjonDto(
                                maaned = YearMonth.of(2024, Month.JANUARY),
                                inntektListe =
                                    listOf(
                                        inntektDto(BigDecimal.ONE),
                                    ),
                            ),
                        ),
                ),
                2024,
            )
        val loenn = InntektskomponentBeregning.beregnInntekt(InntektBulkResponsDto("a", emptyList()), 2024)
        val oms = InntektskomponentBeregning.beregnInntekt(InntektBulkResponsDto("a", emptyList()), 2024)

        val summerteInntekterAOrdningen =
            SummerteInntekterAOrdningen(
                afp = afp.verdi,
                loenn = loenn.verdi,
                oms = oms.verdi,
                tidspunktBeregnet = Tidspunkt(oms.opprettet),
                regelresultat =
                    mapOf(
                        InntektskomponentenFilter.ETTEROPPGJOER_AFP to objectMapper.valueToTree(afp),
                        InntektskomponentenFilter.ETTEROPPGJOER_LOENN to objectMapper.valueToTree(loenn),
                        InntektskomponentenFilter.ETTEROPPGJOER_OMS to objectMapper.valueToTree(oms),
                    ),
            )
        val ny =
            EtteroppgjoerForbehandling(
                id = UUID.randomUUID(),
                status = EtteroppgjoerForbehandlingStatus.OPPRETTET,
                aar = 2024,
                opprettet = Tidspunkt.now(),
                sak = sak,
                brevId = null,
                innvilgetPeriode = Periode(YearMonth.of(2024, 1), YearMonth.of(2024, 12)),
                kopiertFra = null,
                sisteIverksatteBehandlingId = UUID.randomUUID(),
                harMottattNyInformasjon = null,
                endringErTilUgunstForBruker = null,
                beskrivelseAvUgunst = null,
                varselbrevSendt = null,
                opphoerSkyldesDoedsfall = null,
                opphoerSkyldesDoedsfallIEtteroppgjoersaar = null,
            )
        etteroppgjoerForbehandlingDao.lagreForbehandling(ny)
        etteroppgjoerForbehandlingDao.lagreSummerteInntekter(ny.id, summerteInntekterAOrdningen)

        val hentetInntekter = etteroppgjoerForbehandlingDao.hentSummertAInntektNonNull(ny.id)
        summerteInntekterAOrdningen.shouldBeEqualToIgnoringFields(hentetInntekter, SummerteInntekterAOrdningen::regelresultat)
    }

    @Test
    fun `kan oppdatere inntekter for forbehandling`() {
        val ny =
            EtteroppgjoerForbehandling(
                id = UUID.randomUUID(),
                status = EtteroppgjoerForbehandlingStatus.OPPRETTET,
                aar = 2024,
                opprettet = Tidspunkt.now(),
                sak = sak,
                brevId = null,
                innvilgetPeriode = Periode(YearMonth.of(2024, 1), YearMonth.of(2024, 12)),
                kopiertFra = null,
                sisteIverksatteBehandlingId = UUID.randomUUID(),
                harMottattNyInformasjon = null,
                endringErTilUgunstForBruker = null,
                beskrivelseAvUgunst = null,
                varselbrevSendt = null,
                opphoerSkyldesDoedsfall = null,
                opphoerSkyldesDoedsfallIEtteroppgjoersaar = null,
            )
        etteroppgjoerForbehandlingDao.lagreForbehandling(ny)
        val afp =
            InntektskomponentBeregning.beregnInntekt(
                InntektBulkResponsDto(
                    filter = "test",
                    data =
                        listOf(
                            inntektsinformasjonDto(
                                maaned = YearMonth.of(2024, Month.JANUARY),
                                inntektListe =
                                    listOf(
                                        inntektDto(BigDecimal.ONE),
                                    ),
                            ),
                        ),
                ),
                2024,
            )
        val loenn = InntektskomponentBeregning.beregnInntekt(InntektBulkResponsDto("a", emptyList()), 2024)
        val oms = InntektskomponentBeregning.beregnInntekt(InntektBulkResponsDto("a", emptyList()), 2024)

        val summerteInntekterAOrdningenEn =
            SummerteInntekterAOrdningen(
                afp = afp.verdi,
                loenn = loenn.verdi,
                oms = oms.verdi,
                tidspunktBeregnet = Tidspunkt(oms.opprettet),
                regelresultat =
                    mapOf(
                        InntektskomponentenFilter.ETTEROPPGJOER_AFP to objectMapper.valueToTree(afp),
                        InntektskomponentenFilter.ETTEROPPGJOER_LOENN to objectMapper.valueToTree(loenn),
                        InntektskomponentenFilter.ETTEROPPGJOER_OMS to objectMapper.valueToTree(oms),
                    ),
            )

        val summerteInntekterAOrdningenTo =
            SummerteInntekterAOrdningen(
                afp = afp.verdi,
                loenn = afp.verdi,
                oms = afp.verdi,
                tidspunktBeregnet = Tidspunkt(oms.opprettet),
                regelresultat =
                    mapOf(
                        InntektskomponentenFilter.ETTEROPPGJOER_AFP to objectMapper.valueToTree(afp),
                        InntektskomponentenFilter.ETTEROPPGJOER_LOENN to objectMapper.valueToTree(loenn),
                        InntektskomponentenFilter.ETTEROPPGJOER_OMS to objectMapper.valueToTree(oms),
                    ),
            )

        etteroppgjoerForbehandlingDao.lagreSummerteInntekter(ny.id, summerteInntekterAOrdningenEn)
        val hentetInntekterEn = etteroppgjoerForbehandlingDao.hentSummertAInntektNonNull(ny.id)
        summerteInntekterAOrdningenEn.shouldBeEqualToIgnoringFields(hentetInntekterEn, SummerteInntekterAOrdningen::regelresultat)

        etteroppgjoerForbehandlingDao.lagreSummerteInntekter(ny.id, summerteInntekterAOrdningenTo)
        val hentetInntekterTo = etteroppgjoerForbehandlingDao.hentSummertAInntektNonNull(ny.id)
        summerteInntekterAOrdningenTo.shouldBeEqualToIgnoringFields(hentetInntekterTo, SummerteInntekterAOrdningen::regelresultat)
        hentetInntekterEn shouldNotBeEqual hentetInntekterTo
    }

    @Test
    fun `kopier summerte inntekter til ny forbehandling`() {
        val forbehandlingId = UUID.randomUUID()
        val nyForbehandlingId = UUID.randomUUID()
        opprettForbehandling(forbehandlingId, 2024)

        etteroppgjoerForbehandlingDao.hentSummertAInntekt(forbehandlingId) shouldBe null
        etteroppgjoerForbehandlingDao.lagreSummerteInntekter(
            forbehandlingId,
            SummerteInntekterAOrdningen(
                afp = InntektSummert("A", tolvMndInntekter(2024, 5000.toBigDecimal())),
                loenn = InntektSummert("B", tolvMndInntekter(2024, 6000.toBigDecimal())),
                oms = InntektSummert("C", tolvMndInntekter(2024, 7000.toBigDecimal())),
                tidspunktBeregnet = Tidspunkt.now(),
                regelresultat =
                    mapOf(
                        InntektskomponentenFilter.ETTEROPPGJOER_LOENN to StringNode("test"),
                        InntektskomponentenFilter.ETTEROPPGJOER_AFP to StringNode("test"),
                        InntektskomponentenFilter.ETTEROPPGJOER_OMS to StringNode("test"),
                    ),
            ),
        )
        opprettForbehandling(nyForbehandlingId, 2024)

        etteroppgjoerForbehandlingDao.kopierSummerteInntekter(forbehandlingId, nyForbehandlingId)

        val summerteInntekter = etteroppgjoerForbehandlingDao.hentSummertAInntektNonNull(forbehandlingId)
        val summerteInntekterKopi = etteroppgjoerForbehandlingDao.hentSummertAInntektNonNull(nyForbehandlingId)

        summerteInntekterKopi.loenn shouldBe summerteInntekter.loenn
        summerteInntekterKopi.afp shouldBe summerteInntekter.afp
        summerteInntekterKopi.oms shouldBe summerteInntekter.oms
        summerteInntekterKopi.regelresultat shouldBe summerteInntekter.regelresultat
        summerteInntekterKopi.tidspunktBeregnet shouldBe summerteInntekter.tidspunktBeregnet
    }

    private fun opprettForbehandling(
        forbehandlingId: UUID = UUID.randomUUID(),
        inntektsaar: Int,
    ): EtteroppgjoerForbehandling {
        val forbehandling =
            EtteroppgjoerForbehandling(
                id = forbehandlingId,
                status = EtteroppgjoerForbehandlingStatus.OPPRETTET,
                aar = inntektsaar,
                opprettet = Tidspunkt.now(),
                sak = sak,
                brevId = null,
                innvilgetPeriode = Periode(YearMonth.of(2024, 1), YearMonth.of(2024, 12)),
                kopiertFra = UUID.randomUUID(),
                sisteIverksatteBehandlingId = UUID.randomUUID(),
                harMottattNyInformasjon = null,
                endringErTilUgunstForBruker = null,
                varselbrevSendt = null,
                aarsakTilAvbrytelse = AarsakTilAvbryteForbehandling.FEILREGISTRERT,
                aarsakTilAvbrytelseBeskrivelse = "test",
                beskrivelseAvUgunst = "test",
                etteroppgjoerResultatType = EtteroppgjoerResultatType.ETTERBETALING,
                opphoerSkyldesDoedsfall = null,
                opphoerSkyldesDoedsfallIEtteroppgjoersaar = null,
            )

        etteroppgjoerForbehandlingDao.lagreForbehandling(
            forbehandling,
        )

        return forbehandling
    }

    @Test
    fun `kopier pensjonsgivendeInntekt til ny forbehandling`() {
        val forbehandlingId = opprettForbehandling(inntektsaar = 2024).id
        val nyForbehandlingId = opprettForbehandling(inntektsaar = 2024).id

        val regelresultatJson = "{\"regel\":\"lorem\"}".toJsonNode()
        etteroppgjoerForbehandlingDao.hentPensjonsgivendeInntekt(forbehandlingId) shouldBe null
        etteroppgjoerForbehandlingDao.hentPensjonsgivendeInntekt(nyForbehandlingId) shouldBe null
        val tidspunktBeregnet = Tidspunkt.now()
        etteroppgjoerForbehandlingDao.lagrePensjonsgivendeInntekt(
            forbehandlingId,
            SummertePensjonsgivendeInntekter(126000, 214000, tidspunktBeregnet, regelresultatJson),
        )

        etteroppgjoerForbehandlingDao.kopierPensjonsgivendeInntekt(forbehandlingId, nyForbehandlingId)

        val pensjonsgivendeInntekt = etteroppgjoerForbehandlingDao.hentPensjonsgivendeInntekt(forbehandlingId)!!
        val pensjonsgivendeInntektKopi =
            etteroppgjoerForbehandlingDao.hentPensjonsgivendeInntekt(
                nyForbehandlingId,
            )!!

        pensjonsgivendeInntektKopi.loensinntekt shouldBe 126000
        pensjonsgivendeInntektKopi.naeringsinntekt shouldBe 214000
        pensjonsgivendeInntektKopi.tidspunktBeregnet shouldBe tidspunktBeregnet
        pensjonsgivendeInntektKopi.regelresultat shouldBe null // DAO henter den ikke ut
        pensjonsgivendeInntektKopi shouldBeEqual pensjonsgivendeInntekt

        lesRegelResultatPGI(nyForbehandlingId) shouldBe regelresultatJson
    }

    @Test
    fun `PGI kan bare mangle ved kopiering hvis det er en utenlandssak`() {
        val forbehandlingId = opprettForbehandling(inntektsaar = 2024).id
        val nyForbehandlingId = opprettForbehandling(inntektsaar = 2024).id

        assertThrows<InternfeilException> {
            etteroppgjoerForbehandlingDao.kopierPensjonsgivendeInntekt(forbehandlingId, nyForbehandlingId)
        }

        etteroppgjoerForbehandlingDao.kopierPensjonsgivendeInntekt(
            forbehandlingId,
            nyForbehandlingId,
            tillatManglendePgi = true,
        ) shouldBe 0
        etteroppgjoerForbehandlingDao.hentPensjonsgivendeInntekt(nyForbehandlingId) shouldBe null
    }

    private fun tolvMndInntekter(
        aar: Int,
        beloep: BigDecimal,
    ): List<Inntektsmaaned> =
        (1..12).map { mnd ->
            Inntektsmaaned(YearMonth.of(aar, mnd), beloep)
        }

    private fun lesRegelResultatPGI(forbehandlingId: UUID?): JsonNode =
        ConnectionAutoclosingTest(dataSource).hentConnection { connection ->
            val statement =
                connection.prepareStatement(
                    "SELECT regel_resultat FROM etteroppgjoer_pensjonsgivendeInntekt WHERE forbehandling_id = ?",
                )
            statement.setObject(1, forbehandlingId)
            val resultSet = statement.executeQuery()
            resultSet.next()

            val value =
                no.nav.etterlatte.libs.common.objectMapper
                    .readValue(resultSet.getString(1), JsonNode::class.java)

            resultSet.next() shouldBe false
            value
        }

    companion object {
        @JvmStatic
        fun forbehandlingVarianter(): List<EtteroppgjoerForbehandling> =
            listOf(
                EtteroppgjoerForbehandling(
                    id = UUID.fromString("11111111-1111-1111-1111-111111111111"),
                    status = EtteroppgjoerForbehandlingStatus.OPPRETTET,
                    aar = 2021,
                    opprettet = Tidspunkt.now(),
                    sak = sak(SakId(1)),
                    brevId = 12,
                    innvilgetPeriode = Periode(YearMonth.of(2021, 1), YearMonth.of(2021, 12)),
                    kopiertFra = UUID.randomUUID(),
                    sisteIverksatteBehandlingId = UUID.fromString("aaaaaaaa-1111-1111-1111-111111111111"),
                    harMottattNyInformasjon = JaNei.JA,
                    endringErTilUgunstForBruker = JaNei.JA,
                    beskrivelseAvUgunst = "ja da",
                    varselbrevSendt = LocalDate.of(2021, 2, 1),
                    etteroppgjoerResultatType = EtteroppgjoerResultatType.TILBAKEKREVING,
                    harVedtakAvTypeOpphoer = false,
                    opphoerSkyldesDoedsfall = JaNei.JA,
                    opphoerSkyldesDoedsfallIEtteroppgjoersaar = JaNei.JA,
                    omgjoeringEgetInitiativ = true,
                ),
                EtteroppgjoerForbehandling(
                    id = UUID.fromString("22222222-2222-2222-2222-222222222222"),
                    status = EtteroppgjoerForbehandlingStatus.OPPRETTET,
                    aar = 2023,
                    opprettet = Tidspunkt.now(),
                    sak = sak(SakId(1)),
                    brevId = null,
                    innvilgetPeriode = Periode(YearMonth.of(2023, 3), YearMonth.of(2023, 9)),
                    kopiertFra = UUID.fromString("bbbbbbbb-2222-2222-2222-222222222222"),
                    sisteIverksatteBehandlingId = UUID.fromString("aaaaaaaa-2222-2222-2222-222222222222"),
                    harMottattNyInformasjon = JaNei.NEI,
                    endringErTilUgunstForBruker = JaNei.NEI,
                    beskrivelseAvUgunst = null,
                    varselbrevSendt = LocalDate.of(2024, 5, 15),
                    etteroppgjoerResultatType = EtteroppgjoerResultatType.ETTERBETALING,
                    harVedtakAvTypeOpphoer = true,
                    opphoerSkyldesDoedsfall = JaNei.NEI,
                    opphoerSkyldesDoedsfallIEtteroppgjoersaar = JaNei.NEI,
                    omgjoeringEgetInitiativ = true,
                ),
                EtteroppgjoerForbehandling(
                    id = UUID.fromString("33333333-3333-3333-3333-333333333333"),
                    status = EtteroppgjoerForbehandlingStatus.OPPRETTET,
                    aar = 2025,
                    opprettet = Tidspunkt.now(),
                    sak = sak(SakId(1)),
                    brevId = null,
                    innvilgetPeriode = Periode(YearMonth.of(2025, 1), YearMonth.of(2025, 6)),
                    kopiertFra = null,
                    sisteIverksatteBehandlingId = UUID.fromString("aaaaaaaa-3333-3333-3333-333333333333"),
                    harMottattNyInformasjon = null,
                    endringErTilUgunstForBruker = null,
                    beskrivelseAvUgunst = null,
                    varselbrevSendt = LocalDate.of(2026, 2, 1),
                    etteroppgjoerResultatType = EtteroppgjoerResultatType.INGEN_ENDRING_UTEN_UTBETALING,
                    harVedtakAvTypeOpphoer = false,
                    opphoerSkyldesDoedsfall = null,
                    opphoerSkyldesDoedsfallIEtteroppgjoersaar = null,
                ),
            )
    }
}
