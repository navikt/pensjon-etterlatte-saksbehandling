package no.nav.etterlatte

import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import no.nav.etterlatte.klienter.BeregningKlient
import no.nav.etterlatte.klienter.BeregningKlientImpl
import no.nav.etterlatte.klienter.KanIkkeBekrefteAtSakIkkeHarOverstyrtBeregning
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.UUID

internal class BeregningKlientTest {
    private val behandlingId = UUID.randomUUID()

    private fun klient(status: HttpStatusCode): Pair<BeregningKlient, MockEngine> {
        val engine = MockEngine { respond("", status) }
        return BeregningKlientImpl(HttpClient(engine), "http://behandling") to engine
    }

    @Test
    fun `har overstyrt beregning naar behandling svarer OK`() {
        val (klient, engine) = klient(HttpStatusCode.OK)

        klient.harOverstyrtBeregning(behandlingId) shouldBe true
        engine.requestHistory
            .single()
            .url.encodedPath shouldBe "/api/beregning/$behandlingId/overstyrt"
    }

    @Test
    fun `har ikke overstyrt beregning naar behandling svarer NoContent`() {
        val (klient, _) = klient(HttpStatusCode.NoContent)

        klient.harOverstyrtBeregning(behandlingId) shouldBe false
    }

    @Test
    fun `feiler naar behandling svarer med annen status`() {
        val (klient, _) = klient(HttpStatusCode.BadRequest)

        assertThrows<KanIkkeBekrefteAtSakIkkeHarOverstyrtBeregning> {
            klient.harOverstyrtBeregning(behandlingId)
        }
    }
}
