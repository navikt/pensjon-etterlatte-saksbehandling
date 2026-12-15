package no.nav.etterlatte.testdata.dolly

import com.typesafe.config.Config
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import no.nav.etterlatte.libs.common.objectMapper
import no.nav.etterlatte.libs.common.toJson
import org.slf4j.Logger
import org.slf4j.LoggerFactory

interface DollyClient {
    suspend fun hentDollyBruker(
        brukerId: String,
        tilgang: DollyTilgang,
    ): Bruker?

    suspend fun hentBrukersGrupper(
        brukerId: String,
        tilgang: DollyTilgang,
    ): HentGruppeResponse

    suspend fun opprettTestGruppe(
        gruppe: OpprettGruppeRequest,
        tilgang: DollyTilgang,
    ): Gruppe

    suspend fun opprettBestilling(
        bestilling: String,
        gruppeId: Long,
        tilgang: DollyTilgang,
    ): BestillingStatus

    suspend fun hentTestGruppeBestillinger(
        gruppeId: Long,
        tilgang: DollyTilgang,
        pageNo: Int,
        pageSize: Int,
    ): TestGruppeBestillinger

    suspend fun markerIdentIBruk(
        ident: String,
        tilgang: DollyTilgang,
    ): DollyIBrukResponse

    suspend fun hentStatus(
        bestilling: Long,
        tilgang: DollyTilgang,
    ): BestillingStatus
}

class DollyClientImpl(
    config: Config,
    private val httpClient: HttpClient,
) : DollyClient {
    private val logger: Logger = LoggerFactory.getLogger(DollyClientImpl::class.java)

    private val dollyUrl = config.getString("dolly.resource.url")

    override suspend fun hentDollyBruker(
        brukerId: String,
        tilgang: DollyTilgang,
    ): Bruker? {
        logger.info("Henter bruker med id=$brukerId fra Dolly ")
        return httpClient
            .get("$dollyUrl/bruker/$brukerId") {
                dollyHeadere(tilgang)
            }.body()
    }

    override suspend fun hentBrukersGrupper(
        brukerId: String,
        tilgang: DollyTilgang,
    ): HentGruppeResponse =
        httpClient
            .get("$dollyUrl/gruppe?brukerId=$brukerId") {
                dollyHeadere(tilgang)
            }.body()

    // Denne vil ikke fungere med client authorization grant.
    override suspend fun opprettTestGruppe(
        gruppe: OpprettGruppeRequest,
        tilgang: DollyTilgang,
    ): Gruppe =
        httpClient
            .post("$dollyUrl/gruppe") {
                dollyHeadere(tilgang)
                header(HttpHeaders.ContentType, ContentType.Application.Json)
                setBody(gruppe.toJson())
            }.body()

    override suspend fun opprettBestilling(
        bestilling: String,
        gruppeId: Long,
        tilgang: DollyTilgang,
    ): BestillingStatus =
        httpClient
            .post("$dollyUrl/gruppe/$gruppeId/bestilling") {
                dollyHeadere(tilgang)
                header(HttpHeaders.ContentType, ContentType.Application.Json)
                setBody(objectMapper.readTree(bestilling))
            }.body()

    override suspend fun hentTestGruppeBestillinger(
        gruppeId: Long,
        tilgang: DollyTilgang,
        pageNo: Int,
        pageSize: Int,
    ): TestGruppeBestillinger =
        httpClient
            .get("$dollyUrl/gruppe/$gruppeId/page/$pageNo?pageSize=$pageSize") {
                dollyHeadere(tilgang)
            }.body()

    override suspend fun markerIdentIBruk(
        ident: String,
        tilgang: DollyTilgang,
    ): DollyIBrukResponse =
        httpClient
            .put("$dollyUrl/ident/$ident/ibruk?iBruk=true") {
                dollyHeadere(tilgang)
            }.body()

    override suspend fun hentStatus(
        bestilling: Long,
        tilgang: DollyTilgang,
    ): BestillingStatus =
        httpClient
            .get("$dollyUrl/bestilling/$bestilling") {
                dollyHeadere(tilgang)
            }.body()
}

/**
 * Dolly krever headeren Nav-Ident når tokenet ikke inneholder brukerdata, slik som systemtokenet vårt
 * (client credentials). Dolly bruker identen til å finne saksbehandlerens Dolly-bruker.
 */
data class DollyTilgang(
    val accessToken: String,
    val navIdent: String,
) {
    override fun toString() = "DollyTilgang(navIdent=$navIdent)"
}

private fun HttpRequestBuilder.dollyHeadere(tilgang: DollyTilgang) {
    header(HttpHeaders.Authorization, "Bearer ${tilgang.accessToken}")
    header("Nav-Ident", tilgang.navIdent)
}
