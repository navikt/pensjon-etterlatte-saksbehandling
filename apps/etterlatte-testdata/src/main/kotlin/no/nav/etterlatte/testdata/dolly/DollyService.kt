package no.nav.etterlatte.testdata.dolly

import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.getDollyAccessToken
import no.nav.etterlatte.producer
import no.nav.etterlatte.rapidsandrivers.Behandlingssteg
import no.nav.etterlatte.testdata.features.dolly.NySoeknadRequest
import no.nav.etterlatte.testdata.features.soeknad.SoeknadMapper
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.util.UUID

interface DollyInterface {
    fun hentTestGruppeId(
        brukerId: String,
        tilgang: DollyTilgang,
    ): Long?

    fun hentFamilier(
        gruppeId: Long,
        tilgang: DollyTilgang,
    ): List<ForenkletFamilieModell>

    fun opprettBestilling(
        bestilling: String,
        gruppeId: Long,
        tilgang: DollyTilgang,
    ): BestillingStatus

    fun sendSoeknad(
        request: NySoeknadRequest,
        navIdent: String?,
        behandlingssteg: Behandlingssteg,
    ): String

    fun sendSoeknadFraDolly(
        request: NySoeknadRequest,
        navIdent: String?,
        behandlingssteg: Behandlingssteg,
    )
}

class DollyService(
    private val dollyClient: DollyClient,
    private val testnavClient: TestnavClient,
) : DollyInterface {
    private val logger: Logger = LoggerFactory.getLogger(DollyService::class.java)

    /**
     * Returnerer ID-en på testgruppen dersom den eksisterer. Hvis ikke må gruppen opprettes manuelt.
     */
    override fun hentTestGruppeId(
        brukerId: String,
        tilgang: DollyTilgang,
    ): Long? =
        runBlocking {
            val bruker =
                dollyClient.hentDollyBruker(brukerId, tilgang)
                    ?: throw IllegalStateException("Bruker finnes ikke i Dolly.")

            dollyClient
                .hentBrukersGrupper(bruker.brukerId!!, tilgang)
                .contents
                .find { it.navn == testdataGruppe.navn }
                ?.id
        }

    /**
     * Oppretter en ny bestilling i gruppen som er spesifisert.
     */
    override fun opprettBestilling(
        bestilling: String,
        gruppeId: Long,
        tilgang: DollyTilgang,
    ): BestillingStatus =
        runBlocking {
            dollyClient.opprettBestilling(bestilling, gruppeId, tilgang)
        }

    fun statusBestilling(
        bestilling: Long,
        tilgang: DollyTilgang,
    ) = runBlocking {
        dollyClient.hentStatus(bestilling, tilgang)
    }

    /**
     * Hent testfamilier som kan benyttes for å sende inn søknad.
     */
    override fun hentFamilier(
        gruppeId: Long,
        tilgang: DollyTilgang,
    ): List<ForenkletFamilieModell> =
        runBlocking {
            dollyClient.hentTestGruppeBestillinger(gruppeId, tilgang, 0, 10).let { bestillinger ->
                testnavClient
                    .hentPersonInfo(bestillinger.identer.map { it.ident })
                    .mapNotNull { personResponse ->
                        val hovedPerson = personResponse.ident
                        val person = personResponse.person ?: return@mapNotNull null
                        val iBruk = bestillinger.identer.any { hovedPerson == it.ident && it.iBruk }

                        val ektefelle =
                            person.sivilstand
                                .firstOrNull { it.type == "GIFT" }
                                ?.relatertVedSivilstand

                        val avdoed =
                            if (person.doedsfall.isEmpty()) {
                                ektefelle
                            } else {
                                hovedPerson
                            }

                        if (avdoed == null || ektefelle == null) {
                            null
                        } else {
                            ForenkletFamilieModell(
                                ibruk = iBruk,
                                avdoed = avdoed,
                                gjenlevende = ektefelle,
                                barn =
                                    person.forelderBarnRelasjon
                                        .filter { it.relatertPersonsRolle == "BARN" }
                                        .map { it.relatertPersonsIdent },
                            )
                        }
                    }
            }
        }

    override fun sendSoeknad(
        request: NySoeknadRequest,
        navIdent: String?,
        behandlingssteg: Behandlingssteg,
    ): String {
        val noekkel = UUID.randomUUID().toString()
        val (partisjon, offset) =
            producer.publiser(
                noekkel,
                SoeknadMapper
                    .opprettJsonMessage(
                        type = request.type,
                        gjenlevendeFnr = request.gjenlevende,
                        avdoedFnr = request.avdoed,
                        barn = request.barn,
                        soeker = request.soeker,
                        behandlingssteg = behandlingssteg,
                    ).toJson(),
                mapOf("NavIdent" to (navIdent!!.toByteArray())),
            )
        logger.info("Publiserer melding med partisjon: $partisjon offset: $offset")

        markerSomIBruk(request.avdoed, DollyTilgang(getDollyAccessToken(), navIdent))
        return noekkel
    }

    override fun sendSoeknadFraDolly(
        request: NySoeknadRequest,
        navIdent: String?,
        behandlingssteg: Behandlingssteg,
    ) {
        val noekkel = UUID.randomUUID().toString()
        val (partisjon, offset) =
            producer.publiser(
                noekkel,
                SoeknadMapper
                    .opprettJsonMessage(
                        type = request.type,
                        gjenlevendeFnr = request.gjenlevende,
                        avdoedFnr = request.avdoed,
                        barn = request.barn,
                        soeker = request.soeker,
                        behandlingssteg = behandlingssteg,
                    ).toJson(),
                mapOf("NavIdent" to (navIdent!!.toByteArray())),
            )
        logger.info("Publiserer melding med partisjon: $partisjon offset: $offset")
    }

    private fun markerSomIBruk(
        ident: String,
        tilgang: DollyTilgang,
    ) = runBlocking {
        try {
            logger.info("Forsøker å markere testident $ident som 'i bruk'")

            dollyClient
                .markerIdentIBruk(ident, tilgang)
                .also { logger.info("Test ident $ident markert med 'iBruk=${it.iBruk}'") }
        } catch (e: Exception) {
            logger.warn("Klart ikke markere testident $ident som 'i bruk'", e)
        }
    }

    companion object {
        private val testdataGruppe =
            OpprettGruppeRequest(
                navn = "etterlatte-testdata",
                hensikt = "Test av etterlatte-saksbehandling",
            )
    }
}

class DollyMock : DollyInterface {
    override fun hentTestGruppeId(
        brukerId: String,
        tilgang: DollyTilgang,
    ): Long = 0

    override fun hentFamilier(
        gruppeId: Long,
        tilgang: DollyTilgang,
    ): List<ForenkletFamilieModell> =
        listOf(
            ForenkletFamilieModell(
                ibruk = true,
                avdoed = "123",
                gjenlevende = "321",
                barn = listOf("044", "555"),
            ),
            ForenkletFamilieModell(
                ibruk = true,
                avdoed = "678",
                gjenlevende = "777",
                barn = listOf("888", "999"),
            ),
        )

    override fun opprettBestilling(
        bestilling: String,
        gruppeId: Long,
        tilgang: DollyTilgang,
    ): BestillingStatus =
        BestillingStatus(
            123L,
            false,
        )

    override fun sendSoeknad(
        request: NySoeknadRequest,
        navIdent: String?,
        behandlingssteg: Behandlingssteg,
    ): String = "123"

    override fun sendSoeknadFraDolly(
        request: NySoeknadRequest,
        navIdent: String?,
        behandlingssteg: Behandlingssteg,
    ) {
    }
}
