package no.nav.etterlatte.modules.beregning

import com.typesafe.config.ConfigFactory
import io.kotest.assertions.withClue
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import io.mockk.Called
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.attachMockContext
import no.nav.etterlatte.config.modules.BeregningModule
import no.nav.etterlatte.config.modules.BeregningRepositoryModule
import no.nav.etterlatte.config.modules.KlientModule
import no.nav.etterlatte.config.modules.ServiceModule
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleService
import no.nav.etterlatte.ktor.runServer
import no.nav.etterlatte.ktor.token.issueSaksbehandlerToken
import no.nav.etterlatte.ktor.token.issueSystembrukerToken
import no.nav.etterlatte.libs.common.EnvEnum
import no.nav.etterlatte.libs.common.Miljoevariabler
import no.nav.etterlatte.libs.common.behandling.BehandlingStatus
import no.nav.etterlatte.libs.common.beregning.Sanksjon
import no.nav.etterlatte.libs.common.toJson
import no.nav.etterlatte.libs.ktor.token.HardkodaSystembruker
import no.nav.etterlatte.mockSaksbehandler
import no.nav.etterlatte.modules.behandling.beregning.BeregningKlientIntern
import no.nav.etterlatte.modules.beregning.regler.behandling
import no.nav.etterlatte.modules.beregning.regler.lagreSanksjon
import no.nav.etterlatte.modules.beregning.regler.sanksjon
import no.nav.security.mock.oauth2.MockOAuth2Server
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.NullSource
import org.junit.jupiter.params.provider.ValueSource
import java.io.File
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.util.UUID
import javax.sql.DataSource

internal class BeregningModuleTest {
    private val server = MockOAuth2Server()
    private val dataSource = mockk<DataSource>()
    private val serviceModule = mockk<ServiceModule>(relaxed = true)
    private val featureToggleService = mockk<FeatureToggleService>(relaxed = true)

    @BeforeEach
    fun setup() {
        server.start()
    }

    @AfterEach
    fun teardown() {
        server.shutdown()
    }

    @Test
    fun `intern klient opprettes uten aa initialisere tjenester som avhenger av klienten`() {
        val klient = klientModule(modul()).beregningKlient

        klient.shouldBeInstanceOf<BeregningKlientIntern>()
        verify(exactly = 0) {
            serviceModule.behandlingService
            serviceModule.vedtaksvurderingService
            serviceModule.etteroppgjoerForbehandlingService
        }
        verify { dataSource wasNot Called }
    }

    @Test
    fun `eksplisitt klientoverstyring beholdes og initialiserer ikke den interne klienten`() {
        val overstyrt = mockk<BeregningKlientIntern>()
        val klientModule =
            KlientModule(
                config = ConfigFactory.empty(),
                env = Miljoevariabler.httpClient(emptyMap()),
                featureToggleService = featureToggleService,
                beregningKlientIntern = { error("Skal ikke initialiseres") },
                beregningKlientOverride = overstyrt,
            )

        klientModule.beregningKlient shouldBe overstyrt
    }

    @Test
    fun `behandling registrerer alle rutefamiliene`() {
        val modul = modul()

        testApplication {
            val client = runServer(server) { modul.registrerRoutes(this) }
            teststier.forEach { sti ->
                val forventetStatus =
                    if (sti.endsWith("/grunnbeloep")) HttpStatusCode.OK else HttpStatusCode.BadRequest
                client
                    .get(sti) {
                        header(HttpHeaders.Authorization, "Bearer ${server.issueSystembrukerToken()}")
                    }.status shouldBe forventetStatus
            }
        }

        verify { dataSource wasNot Called }
    }

    @Test
    fun `konsumentenes metoder og stier finnes i behandling ogsaa for vedlikehold og sletting`() {
        val modul = modul()
        val stier =
            listOf(
                HttpMethod.Get to "/ugyldig-id",
                HttpMethod.Post to "/ugyldig-id",
                HttpMethod.Get to "/ugyldig-id/overstyrt",
                HttpMethod.Post to "/ugyldig-id/overstyrt",
                HttpMethod.Delete to "/ugyldig-id/overstyrt",
                HttpMethod.Get to "/beregningsgrunnlag/ugyldig-id",
                HttpMethod.Post to "/beregningsgrunnlag/ugyldig-id",
                HttpMethod.Post to "/beregningsgrunnlag/ugyldig-id/fra/ugyldig-id",
                HttpMethod.Get to "/beregningsgrunnlag/ugyldig-id/overstyr",
                HttpMethod.Post to "/beregningsgrunnlag/ugyldig-id/overstyr",
                HttpMethod.Put to "/beregningsgrunnlag/ugyldig-id/overstyr/regulering",
                HttpMethod.Get to "/avkorting/ugyldig-id",
                HttpMethod.Get to "/avkorting/ugyldig-id/ferdig",
                HttpMethod.Get to "/avkorting/ugyldig-id/manglende-inntektsaar",
                HttpMethod.Get to "/avkorting/ugyldig-id/har-sanksjon-gamle-regler",
                HttpMethod.Post to "/avkorting/ugyldig-id/liste",
                HttpMethod.Post to "/avkorting/ugyldig-id/med/ugyldig-id",
                HttpMethod.Post to "/avkorting/ugyldig-id/haandter-tidlig-alderspensjon",
                HttpMethod.Delete to "/avkorting/ugyldig-id",
                HttpMethod.Post to "/avkorting/aarlig-inntektsjustering-sjekk",
                HttpMethod.Post to "/avkorting/aarlig-inntektsjustering",
                HttpMethod.Post to "/avkorting/mottatt-inntektsjustering",
                HttpMethod.Post to "/avkorting/etteroppgjoer/hent",
                HttpMethod.Post to "/avkorting/etteroppgjoer/beregn-faktisk-inntekt",
                HttpMethod.Post to "/avkorting/etteroppgjoer/hent-beregnet-resultat",
                HttpMethod.Get to "/sanksjon/ugyldig-id",
                HttpMethod.Post to "/sanksjon/ugyldig-id",
                HttpMethod.Delete to "/sanksjon/ugyldig-id/ugyldig-id",
                HttpMethod.Get to "/ytelse-med-grunnlag/ugyldig-id",
            )

        testApplication {
            val client = runServer(server) { modul.registrerRoutes(this) }
            stier.forEach { (metode, sti) ->
                val response =
                    client.request("/api/beregning$sti") {
                        method = metode
                    }
                response.status shouldBe HttpStatusCode.Unauthorized
            }
            client.get("/api/beregning/intern/beregning/${UUID.randomUUID()}").status shouldBe HttpStatusCode.NotFound
        }

        verify { dataSource wasNot Called }
    }

    @Test
    fun `sanksjonsruten leser fra lokal JDBC`() {
        val behandlingId = UUID.randomUUID()
        val connection = mockk<Connection>(relaxed = true)
        val statement = mockk<PreparedStatement>(relaxed = true)
        val resultSet = mockk<ResultSet>()
        every { dataSource.connection } returns connection
        every { connection.autoCommit } returns true
        every { connection.prepareStatement(any<String>()) } returns statement
        every { statement.executeQuery() } returns resultSet
        every { resultSet.next() } returns false
        every { resultSet.isClosed } returns false
        justRun { resultSet.close() }
        val modul = modul()

        testApplication {
            val client = runServer(server) { modul.registrerRoutes(this) }
            client
                .get("/api/beregning/sanksjon/$behandlingId") {
                    header(HttpHeaders.Authorization, "Bearer ${server.issueSystembrukerToken()}")
                }.status shouldBe HttpStatusCode.NoContent
        }

        verify(exactly = 1) {
            connection.prepareStatement("SELECT * FROM sanksjon WHERE behandling_id = ?")
            connection.commit()
            connection.close()
        }
    }

    @Test
    fun `rutene avviser saksbehandler uten skrivetilgang foer data endres`() {
        val modul = modul()
        val behandlingId = UUID.randomUUID()
        val saksbehandler = mockSaksbehandler(enheter = emptyList())

        testApplication {
            val client =
                runServer(server) {
                    attachMockContext(saksbehandler)
                    modul.registrerRoutes(this)
                }
            listOf("$behandlingId", "sanksjon/$behandlingId", "beregningsgrunnlag/$behandlingId", "avkorting/$behandlingId/liste")
                .forEach { sti ->
                    client
                        .post("/api/beregning/$sti") {
                            header(HttpHeaders.Authorization, "Bearer ${server.issueSaksbehandlerToken()}")
                        }.status shouldBe HttpStatusCode.Forbidden
                }
        }
    }

    @ParameterizedTest
    @EnumSource(value = BehandlingStatus::class, names = ["ATTESTERT", "IVERKSATT"])
    fun `rutene tillater ikke endring av ferdig behandling`(status: BehandlingStatus) {
        val behandlingId = UUID.randomUUID()
        every { serviceModule.behandlingService.hentDetaljertBehandling(behandlingId, any()) } returns
            behandling(id = behandlingId, status = status)
        val modul = modul()

        testApplication {
            val client =
                runServer(server) {
                    attachMockContext()
                    modul.registrerRoutes(this)
                }
            client
                .post("/api/beregning/sanksjon/$behandlingId") {
                    header(HttpHeaders.Authorization, "Bearer ${server.issueSystembrukerToken()}")
                    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    setBody(lagreSanksjon().toJson())
                }.status shouldBe HttpStatusCode.Forbidden
        }
    }

    private fun modul() = BeregningModule(BeregningRepositoryModule(dataSource), serviceModule, featureToggleService)

    private fun klientModule(modul: BeregningModule) =
        KlientModule(
            config = ConfigFactory.empty(),
            env = Miljoevariabler.httpClient(emptyMap()),
            featureToggleService = featureToggleService,
            beregningKlientIntern = { modul.beregningKlient },
        )

    private val teststier =
        listOf(
            "/api/beregning/ugyldig-id",
            "/api/beregning/beregningsgrunnlag/ugyldig-id",
            "/api/beregning/avkorting/ugyldig-id",
            "/api/beregning/sanksjon/ugyldig-id",
            "/api/beregning/ytelse-med-grunnlag/ugyldig-id",
            "/api/beregning/grunnbeloep",
        )
}
