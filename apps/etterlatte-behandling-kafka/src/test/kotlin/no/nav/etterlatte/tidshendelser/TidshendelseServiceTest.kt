package no.nav.etterlatte.tidshendelser

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.jackson3.JacksonConverter
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import no.nav.etterlatte.behandling.BehandlingService
import no.nav.etterlatte.behandling.BehandlingServiceImpl
import no.nav.etterlatte.behandling.randomSakId
import no.nav.etterlatte.behandling.sakId2
import no.nav.etterlatte.libs.common.behandling.OpprettOppgaveForAktivitetspliktResponse
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.feilhaandtering.ExceptionResponse
import no.nav.etterlatte.libs.common.objectMapper
import no.nav.etterlatte.libs.common.oppgave.OppgaveType
import no.nav.etterlatte.libs.common.revurdering.AutomatiskRevurderingRequest
import no.nav.etterlatte.libs.common.revurdering.AutomatiskRevurderingResponse
import no.nav.etterlatte.libs.common.revurdering.TreAarsOpphoerKonflikt
import no.nav.etterlatte.libs.common.toJson
import no.nav.etterlatte.libs.tidshendelser.JobbType
import no.nav.etterlatte.rapidsandrivers.HENDELSE_DATA_KEY
import no.nav.etterlatte.rapidsandrivers.sakId
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import java.time.Month
import java.time.YearMonth
import java.util.UUID

internal class TidshendelseServiceTest {
    private val behandlingService = mockk<BehandlingService>()
    private val tidshendelseService = TidshendelseService(behandlingService)
    private val opprettetOppgaveId = UUID.randomUUID()
    private val forrigeBehandlingId = UUID.randomUUID()
    private val behandlingId = UUID.randomUUID()

    @BeforeEach
    fun setUp() {
        every { behandlingService.opprettOppgave(any(), any(), any(), any(), any()) } returns opprettetOppgaveId
    }

    @Test
    fun `skal opprette behandling og returnere dens id`() {
        val hendelseId = UUID.randomUUID()
        val sakId = randomSakId()
        val behandlingsmaaned = YearMonth.of(2024, Month.APRIL)
        val frist = behandlingsmaaned.atEndOfMonth()

        val melding = lagMeldingForVurdertLoependeYtelse(hendelseId, sakId, behandlingsmaaned, dryRun = false)

        val revurderingRequest =
            AutomatiskRevurderingRequest(
                sakId = sakId,
                fraDato = behandlingsmaaned.plusMonths(1).atDay(1),
                revurderingAarsak = Revurderingaarsak.ALDERSOVERGANG,
                oppgavefrist = frist,
            )

        every { behandlingService.opprettAutomatiskRevurdering(revurderingRequest) } returns
            AutomatiskRevurderingResponse(behandlingId, forrigeBehandlingId, sakType = SakType.BARNEPENSJON)

        tidshendelseService.haandterHendelse(TidshendelsePacket(melding)) shouldBe
            TidshendelseResult.OpprettetOmregning(behandlingId, forrigeBehandlingId)

        verify { behandlingService.opprettAutomatiskRevurdering(revurderingRequest) }
    }

    @Test
    fun `haandterHendelseMedLoependeYtelse med type oms_doed_4mnd skal opprette oppgave aktivitetsplikt`() {
        val behandlingId = UUID.randomUUID()
        every {
            behandlingService.opprettOppgaveOppfoelgingAktivitetsplikt(
                any(),
                any(),
                any(),
                any(),
            )
        } returns OpprettOppgaveForAktivitetspliktResponse(opprettetOppgave = true, oppgaveId = opprettetOppgaveId)
        val opprettetOppgave =
            tidshendelseService.haandterHendelse(
                TidshendelsePacket(
                    lagMeldingForVurdertLoependeYtelse(
                        sakId = sakId2,
                        type = JobbType.OMS_DOED_4MND,
                        behandlingsmaaned = YearMonth.of(2024, 1),
                        behandlingId = behandlingId,
                    ),
                ),
            ) as TidshendelseResult.OpprettetOppgave

        opprettetOppgave.opprettetOppgaveId shouldBe opprettetOppgaveId
        verify {
            behandlingService.opprettOppgaveOppfoelgingAktivitetsplikt(
                sakId = sakId2,
                jobbType = JobbType.OMS_DOED_4MND,
                referanse = null,
                frist = withArg { it shouldNotBe null },
            )
        }
        verify(exactly = 0) {
            behandlingService.opprettAutomatiskRevurdering(any())
            behandlingService.opprettOppgave(any(), any(), any(), any(), any())
        }
    }

    @Test
    fun `skal ikke opprette omregning eller oppgave hvis BP20 og yrkesskadefordel`() {
        val sakId = randomSakId()
        val behandlingsmaaned = YearMonth.of(2024, Month.MARCH)

        val melding = lagMeldingForVurdertLoependeYtelse(sakId, behandlingsmaaned, type = JobbType.AO_BP20)
        melding["yrkesskadefordel_pre_20240101"] = true

        tidshendelseService.haandterHendelse(TidshendelsePacket(melding))

        verify(exactly = 0) { behandlingService.opprettAutomatiskRevurdering(any()) }
        verify(exactly = 0) { behandlingService.opprettOppgave(sakId, any(), any(), any(), any()) }
    }

    @Test
    fun `OMS tre aar siden doedsfall, skal ikke opprette oppgave hvis rett uten tidsbegrensning`() {
        val hendelseId = UUID.randomUUID()
        val sakId = randomSakId()
        val behandlingsmaaned = YearMonth.of(2024, Month.APRIL)

        val melding =
            lagMeldingForVurdertLoependeYtelse(hendelseId, sakId, behandlingsmaaned, type = JobbType.OMS_DOED_3AAR)
        melding["oms_rett_uten_tidsbegrensning"] = true

        tidshendelseService.haandterHendelse(TidshendelsePacket(melding))

        verify(exactly = 0) { behandlingService.opprettOppgave(sakId, any(), any(), "Aldersovergang", any()) }
    }

    @Test
    fun `treårsopphør med gjeldende forlengelse hopper over uten å opprette oppgave`() {
        val konflikt = TreAarsOpphoerKonflikt.FORLENGET_OMS_DEKKER_OPPHOERSMAANED
        val melding = meldingForTreAarsOpphoer()

        klientForTreAarsOpphoer(svar = konflikt.toExceptionResponse()).use { client ->
            val service = TidshendelseService(BehandlingServiceImpl(client, "http://behandling"))
            service.haandterHendelse(TidshendelsePacket(melding)) shouldBe TidshendelseResult.Skipped
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `treårsopphør med forlengelse fra en senere måned gir manuell oppgave uavhengig av løpende ytelse`(loependeYtelse: Boolean) {
        val konflikt = TreAarsOpphoerKonflikt.FORLENGET_OMS_STARTER_ETTER_OPPHOERSMAANED
        val melding = meldingForTreAarsOpphoer(loependeYtelse = loependeYtelse)

        klientForTreAarsOpphoer(
            svar = konflikt.toExceptionResponse(),
            oppgavePath = "/oppgaver/sak/${melding.sakId.sakId}/opprett",
            forventetMerknad = konflikt.merknad,
        ).use { client ->
            val service = TidshendelseService(BehandlingServiceImpl(client, "http://behandling"))
            service.haandterHendelse(TidshendelsePacket(melding)) shouldBe TidshendelseResult.OpprettetOppgave(opprettetOppgaveId)
        }
    }

    @ParameterizedTest
    @EnumSource(TreAarsOpphoerKonflikt::class, names = ["INGEN_LOEPENDE_YTELSE", "RETT_UTEN_TIDSBEGRENSNING"])
    fun `treårsopphør bruker den ferske vurderingen av løpende ytelse og rett uten tidsbegrensning`(konflikt: TreAarsOpphoerKonflikt) {
        val melding = meldingForTreAarsOpphoer(loependeYtelse = false)

        klientForTreAarsOpphoer(svar = konflikt.toExceptionResponse()).use { client ->
            val service = TidshendelseService(BehandlingServiceImpl(client, "http://behandling"))
            service.haandterHendelse(TidshendelsePacket(melding)) shouldBe TidshendelseResult.Skipped
        }
    }

    @Test
    fun `treårsopphør kan opprettes når ytelsen har blitt løpende etter første oppslag`() {
        val melding = meldingForTreAarsOpphoer(loependeYtelse = false)
        val respons = AutomatiskRevurderingResponse(behandlingId, forrigeBehandlingId, SakType.OMSTILLINGSSTOENAD)

        klientForTreAarsOpphoer(svar = respons.toJson(), status = HttpStatusCode.OK).use { client ->
            val service = TidshendelseService(BehandlingServiceImpl(client, "http://behandling"))
            service.haandterHendelse(TidshendelsePacket(melding)) shouldBe
                TidshendelseResult.OpprettetOmregning(behandlingId, forrigeBehandlingId)
        }
    }

    @Test
    fun `dryrun for treårsopphør uten løpende ytelse gjør ingen oppslag eller opprettelser`() {
        val melding = meldingForTreAarsOpphoer(loependeYtelse = false, dryRun = true)

        tidshendelseService.haandterHendelse(TidshendelsePacket(melding)) shouldBe TidshendelseResult.Skipped

        verify(exactly = 0) { behandlingService.opprettAutomatiskRevurdering(any()) }
        verify(exactly = 0) { behandlingService.opprettOppgave(any(), any(), any(), any(), any()) }
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "{", """{"status":409,"detail":"Konflikt","code":"UKJENT_KODE"}"""])
    fun `treårsopphør med tomt, ugyldig eller ukjent konfliktsvar oppretter ordinær oppgave`(svar: String) {
        val melding = meldingForTreAarsOpphoer()

        klientForTreAarsOpphoer(
            svar = svar,
            oppgavePath = "/oppgaver/sak/${melding.sakId.sakId}/opprett",
            forventetMerknad = JobbType.OMS_DOED_3AAR.beskrivelse,
        ).use { client ->
            val service = TidshendelseService(BehandlingServiceImpl(client, "http://behandling"))
            service.haandterHendelse(TidshendelsePacket(melding)) shouldBe TidshendelseResult.OpprettetOppgave(opprettetOppgaveId)
        }
    }

    private fun meldingForTreAarsOpphoer(
        loependeYtelse: Boolean = true,
        dryRun: Boolean = false,
    ) = lagMeldingForVurdertLoependeYtelse(
        behandlingsmaaned = YearMonth.of(2027, 1),
        type = JobbType.OMS_DOED_3AAR,
        dryRun = dryRun,
    ).apply {
        this[HENDELSE_DATA_KEY] = mapOf("loependeYtelse" to loependeYtelse)
    }

    private fun TreAarsOpphoerKonflikt.toExceptionResponse() = ExceptionResponse(409, merknad, name, null).toJson()

    private fun klientForTreAarsOpphoer(
        svar: String,
        status: HttpStatusCode = HttpStatusCode.Conflict,
        oppgavePath: String? = null,
        forventetMerknad: String? = null,
    ): HttpClient {
        val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        val engine =
            MockEngine { request ->
                when (request.url.encodedPath) {
                    "/automatisk-revurdering" -> {
                        request.method shouldBe HttpMethod.Post
                        objectMapper
                            .readTree(request.body.toByteArray())["fraDato"]
                            .asString() shouldBe "2027-02-01"
                        respond(svar, status, jsonHeaders)
                    }

                    oppgavePath -> {
                        request.method shouldBe HttpMethod.Post
                        objectMapper
                            .readTree(request.body.toByteArray())["merknad"]
                            .asString() shouldBe forventetMerknad
                        respond(mapOf("id" to opprettetOppgaveId.toString()).toJson(), headers = jsonHeaders)
                    }

                    else -> {
                        error("Uventet API-kall: ${request.url.encodedPath}")
                    }
                }
            }
        return HttpClient(engine) {
            expectSuccess = false
            install(ContentNegotiation) { register(ContentType.Application.Json, JacksonConverter(objectMapper)) }
        }
    }

    @Test
    fun `skal ikke kalle tjeneste for aa opprette behandling hvis dry-run`() {
        val hendelseId = UUID.randomUUID()
        val sakId = randomSakId()
        val behandlingsmaaned = YearMonth.of(2024, Month.MARCH)

        val melding = lagMeldingForVurdertLoependeYtelse(hendelseId, sakId, behandlingsmaaned, dryRun = true)
        tidshendelseService.haandterHendelse(TidshendelsePacket(melding))

        verify(exactly = 0) { behandlingService.opprettAutomatiskRevurdering(any()) }
        verify(exactly = 0) { behandlingService.opprettOppgave(any(), any(), any(), any()) }
    }

    @Test
    fun `skal opprette oppgave hvis opprett omregning feiler`() {
        val hendelseId = UUID.randomUUID()
        val sakId = randomSakId()
        val behandlingsmaaned = YearMonth.of(2024, Month.MARCH)
        every { behandlingService.opprettAutomatiskRevurdering(any()) } throws RuntimeException("Feil ved opprettelse av omregning")
        every { behandlingService.opprettOppgave(any(), any(), any(), any(), any()) } returns opprettetOppgaveId

        val melding = lagMeldingForVurdertLoependeYtelse(hendelseId, sakId, behandlingsmaaned)
        tidshendelseService.haandterHendelse(TidshendelsePacket(melding))

        verify { behandlingService.opprettAutomatiskRevurdering(any()) }
        verify {
            behandlingService.opprettOppgave(
                sakId = sakId,
                oppgaveType = OppgaveType.REVURDERING,
                referanse = null,
                merknad = any(),
                frist = any(),
            )
        }
    }

    @Test
    fun `skal oppdatere skjerming hvis jobbtypen er oppdater skjerming`() {
        val behandlingsmaaned = YearMonth.of(2024, Month.MARCH)
        every { behandlingService.oppdaterSkjerming(any()) } just runs

        val melding =
            lagMeldingForVurdertLoependeYtelse(
                behandlingsmaaned = behandlingsmaaned,
                type = JobbType.OPPDATER_SKJERMING_BP,
            )
        tidshendelseService.haandterHendelse(TidshendelsePacket(melding))

        verify { behandlingService.oppdaterSkjerming(melding.sakId) }
    }
}
