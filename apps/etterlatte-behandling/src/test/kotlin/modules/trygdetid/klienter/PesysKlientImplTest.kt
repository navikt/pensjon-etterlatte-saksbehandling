package no.nav.etterlatte.modules.trygdetid.klienter

import com.typesafe.config.ConfigFactory
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.headersOf
import io.ktor.serialization.jackson3.jackson
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.KONTANT_FOT
import no.nav.etterlatte.ktor.startRandomPort
import no.nav.etterlatte.ktor.token.issueSaksbehandlerToken
import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.libs.ktor.token.BrukerTokenInfo
import no.nav.security.mock.oauth2.MockOAuth2Server
import org.junit.jupiter.api.Test
import java.time.LocalDate

class PesysKlientImplTest {
    @Test
    fun `henter trygdetidsgrunnlag for ufoeretrygd og alderspensjon via api uten pen-prefiks`() =
        runBlocking<Unit> {
            val oauth = MockOAuth2Server()
            oauth.startRandomPort()
            try {
                val config =
                    ConfigFactory.parseMap(
                        mapOf(
                            "azure.app.well.known.url" to oauth.wellKnownUrl("azure").toString(),
                            "azure.app.client.id" to "etterlatte-behandling",
                            "azure.app.client.secret" to "test",
                            "pen.client.id" to "pensjon-pen",
                            "pen.client.url" to "http://pensjon-pen",
                        ),
                    )
                val engine =
                    MockEngine { request ->
                        request.method shouldBe HttpMethod.Post
                        respond(
                            """{"sakId":1,"trygdetidsgrunnlagListe":{"trygdetidsgrunnlagListe":[]}}""",
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                    }
                HttpClient(engine) {
                    install(ContentNegotiation) {
                        jackson { }
                    }
                }.use { httpClient ->
                    val bruker = mockk<BrukerTokenInfo>()
                    every { bruker.accessToken() } returns oauth.issueSaksbehandlerToken()

                    val resultat =
                        PesysKlientImpl(config, httpClient).hentTrygdetidsgrunnlag(
                            KONTANT_FOT.value to LocalDate.of(2024, 1, 1),
                            bruker,
                        )

                    engine.requestHistory.map { it.url.encodedPath }.toSet() shouldBe
                        setOf(
                            "/api/uforetrygd/grunnlag/trygdetidsgrunnlagListeForLopendeUforetrygd",
                            "/api/alderspensjon/grunnlag/trygdetidsgrunnlagListeForLopendeAlderspensjon",
                        )
                    val forventet = SakIdTrygdetidsgrunnlagListePairResponse(SakId(1), TrygdetidsgrunnlagListe(emptyList()))
                    resultat shouldBe TrygdetidsgrunnlagUfoeretrygdOgAlderspensjon(forventet, forventet)
                }
            } finally {
                oauth.shutdown()
            }
        }
}
