package no.nav.etterlatte.klienter

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import java.util.UUID

interface BeregningKlient {
    fun harOverstyrtBeregning(behandlingId: UUID): Boolean
}

class BeregningKlientImpl(
    private val httpClient: HttpClient,
    private val url: String,
) : BeregningKlient {
    override fun harOverstyrtBeregning(behandlingId: UUID): Boolean =
        runBlocking {
            val respons = httpClient.get("$url/api/beregning/$behandlingId/overstyrt")
            when (respons.status) {
                HttpStatusCode.NoContent -> false
                HttpStatusCode.OK -> true
                else -> throw KanIkkeBekrefteAtSakIkkeHarOverstyrtBeregning()
            }
        }
}

class KanIkkeBekrefteAtSakIkkeHarOverstyrtBeregning :
    Exception("Fikk ikke bekreftet at sak ikke har åpen behandling som er overstyrt beregning")
