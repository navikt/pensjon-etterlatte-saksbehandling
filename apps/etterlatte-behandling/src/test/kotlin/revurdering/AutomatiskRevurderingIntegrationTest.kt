package no.nav.etterlatte.revurdering

import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.asContextElement
import no.nav.etterlatte.BehandlingIntegrationTest
import no.nav.etterlatte.Context
import no.nav.etterlatte.Kontekst
import no.nav.etterlatte.behandling.domain.Foerstegangsbehandling
import no.nav.etterlatte.behandling.randomSakId
import no.nav.etterlatte.common.ConnectionAutoclosingImpl
import no.nav.etterlatte.common.Enheter
import no.nav.etterlatte.defaultPersongalleriGydligeFnr
import no.nav.etterlatte.gyldighetsresultatVurdering
import no.nav.etterlatte.inTransaction
import no.nav.etterlatte.ktor.runServerWithModule
import no.nav.etterlatte.libs.common.Vedtaksloesning
import no.nav.etterlatte.libs.common.behandling.BehandlingOpprinnelse
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.DetaljertBehandling
import no.nav.etterlatte.libs.common.behandling.JaNei
import no.nav.etterlatte.libs.common.behandling.KommerBarnetTilgode
import no.nav.etterlatte.libs.common.behandling.RevurderingInfo
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.feilhaandtering.ExceptionResponse
import no.nav.etterlatte.libs.common.grunnlag.Grunnlagsopplysning
import no.nav.etterlatte.libs.common.person.Folkeregisteridentifikator
import no.nav.etterlatte.libs.common.revurdering.AutomatiskRevurderingRequest
import no.nav.etterlatte.libs.common.revurdering.AutomatiskRevurderingResponse
import no.nav.etterlatte.libs.common.revurdering.TreAarsOpphoerKonflikt
import no.nav.etterlatte.libs.common.sak.Sak
import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.libs.common.toJsonNode
import no.nav.etterlatte.libs.common.vedtak.Attestasjon
import no.nav.etterlatte.libs.common.vedtak.VedtakFattet
import no.nav.etterlatte.libs.common.vedtak.VedtakType
import no.nav.etterlatte.mockSaksbehandler
import no.nav.etterlatte.module
import no.nav.etterlatte.modules.vedtaksvurdering.OpprettVedtak
import no.nav.etterlatte.modules.vedtaksvurdering.VedtakInnhold
import no.nav.etterlatte.modules.vedtaksvurdering.VedtaksvurderingRepository
import no.nav.etterlatte.modules.vedtaksvurdering.opprettVedtak
import no.nav.etterlatte.nyKontekstMedBrukerOgDatabase
import no.nav.etterlatte.virkningstidspunktVurdering
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.UUID

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AutomatiskRevurderingIntegrationTest : BehandlingIntegrationTest() {
    val testUser = mockSaksbehandler("User")
    private val vedtakRepository by lazy { VedtaksvurderingRepository(ConnectionAutoclosingImpl(applicationContext.dataSource)) }

    private lateinit var context: Context

    @BeforeAll
    fun start() {
        startServer()
        context = nyKontekstMedBrukerOgDatabase(testUser, applicationContext.dataSource)
    }

    @AfterAll
    fun shutdown() = afterAll()

    private var sakId: SakId = randomSakId()

    fun opprettSakMedFoerstegangsbehandling(fnr: String): Pair<Sak, Foerstegangsbehandling?> =
        inTransaction {
            val sak =
                applicationContext.sakSkrivDao.opprettSak(fnr, SakType.BARNEPENSJON, Enheter.defaultEnhet.enhetNr)

            val behandling =
                applicationContext.behandlingFactory
                    .opprettBehandling(
                        sak.id,
                        defaultPersongalleriGydligeFnr,
                        LocalDateTime.now().toString(),
                        Vedtaksloesning.GJENNY,
                        request = applicationContext.behandlingFactory.hentDataForOpprettBehandling(sak.id),
                        BehandlingOpprinnelse.UKJENT,
                    ).behandling
            Pair(sak, behandling as Foerstegangsbehandling)
        }

    private fun iverksettFoerstegangsbehandling(
        sak: Sak,
        behandling: Foerstegangsbehandling?,
    ) {
        val kommerBarnetTilgode =
            KommerBarnetTilgode(
                JaNei.JA,
                "",
                Grunnlagsopplysning.Saksbehandler.create("A0"),
                behandling!!.id,
            )
        inTransaction {
            applicationContext.kommerBarnetTilGodeService.lagreKommerBarnetTilgode(
                kommerBarnetTilgode,
            )
        }

        sakId = sak.id

        val virkningstidspunkt = virkningstidspunktVurdering()

        val iverksattBehandling =
            behandling
                .copy(kommerBarnetTilgode = kommerBarnetTilgode)
                .oppdaterGyldighetsproeving(gyldighetsresultatVurdering())
                .oppdaterVirkningstidspunkt(virkningstidspunkt)
                .tilVilkaarsvurdert()
                .tilTrygdetidOppdatert()
                .tilBeregnet()
                .tilFattetVedtak()
                .tilAttestert()
                .tilIverksatt()

        inTransaction {
            applicationContext.behandlingDao.lagreStatus(iverksattBehandling)
            vedtakRepository.opprettVedtak(
                opprettVedtak(
                    virkningstidspunkt = virkningstidspunkt.dato,
                    soeker = Folkeregisteridentifikator.of(defaultPersongalleriGydligeFnr.soeker),
                    sakId = sak.id,
                    behandlingId = behandling.id,
                ),
            )
            val enhet = Enheter.defaultEnhet.enhetNr
            vedtakRepository.fattVedtak(behandling.id, VedtakFattet("saksbehandler", enhet, Tidspunkt.now()))
            vedtakRepository.attesterVedtak(behandling.id, Attestasjon("attestant", enhet, Tidspunkt.now()))
            vedtakRepository.iverksettVedtak(behandling.id)
        }
    }

    @Test
    fun `kan opprette revurdering automatisk paa sak som har iverksatt foerstegangsbehandling`() {
        testApplication(Kontekst.asContextElement(context)) {
            val client =
                runServerWithModule(mockOAuth2Server) {
                    module(applicationContext)
                }

            for (i in 1..100) {
                val dato = LocalDate.now()
                val (sak, behandling) = opprettSakMedFoerstegangsbehandling(i.toString())
                iverksettFoerstegangsbehandling(sak, behandling)

                val (revurdering) =
                    client
                        .post("/automatisk-revurdering") {
                            addAuthToken(this@AutomatiskRevurderingIntegrationTest.systemBruker)
                            header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                            setBody(
                                AutomatiskRevurderingRequest(
                                    sakId,
                                    dato,
                                    Revurderingaarsak.REGULERING,
                                ),
                            )
                        }.let {
                            Assertions.assertEquals(HttpStatusCode.OK, it.status)
                            it.body<AutomatiskRevurderingResponse>()
                        }

                client
                    .get("/behandlinger/$revurdering") {
                        addAuthToken(tokenSaksbehandler)
                        header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    }.let {
                        Assertions.assertEquals(HttpStatusCode.OK, it.status)
                        it.body<DetaljertBehandling>().also { behandling ->
                            Assertions.assertEquals(revurdering, behandling.id)
                            Assertions.assertEquals(sakId, behandling.sak)
                        }
                    }
            }
        }
    }

    @Test
    fun `opprettelseskallet for treårsopphør finner iverksatt forlengelse etter en måned uten ytelse`() {
        testApplication(Kontekst.asContextElement(context)) {
            val opphoersmaaned = YearMonth.of(2027, 2)
            val forlengelseFom = opphoersmaaned.plusMonths(1)
            val forlengelseTom = forlengelseFom.plusYears(2).minusMonths(1)
            val soeker = Folkeregisteridentifikator.of(defaultPersongalleriGydligeFnr.soeker)
            val enhet = Enheter.defaultEnhet.enhetNr
            val sak =
                inTransaction {
                    val sak = applicationContext.sakSkrivDao.opprettSak(soeker.value, SakType.OMSTILLINGSSTOENAD, enhet)
                    val ordinaer =
                        opprettVedtak(
                            virkningstidspunkt = opphoersmaaned.minusYears(3),
                            soeker = soeker,
                            sakId = sak.id,
                            sakType = sak.sakType,
                        )
                    val innhold = (ordinaer.innhold as VedtakInnhold.Behandling).copy(utbetalingsperioder = emptyList())
                    val forlengelse =
                        OpprettVedtak(
                            soeker = soeker,
                            sakId = sak.id,
                            sakType = sak.sakType,
                            behandlingId = UUID.randomUUID(),
                            type = VedtakType.INNVILGELSE,
                            innhold =
                                innhold.copy(
                                    behandlingType = BehandlingType.REVURDERING,
                                    virkningstidspunkt = forlengelseFom,
                                    revurderingAarsak = Revurderingaarsak.FORLENGET_OMS,
                                    revurderingInfo = RevurderingInfo.ForlengetOms(forlengelseFom, forlengelseTom).toJsonNode(),
                                    opphoerFraOgMed = forlengelseTom.plusMonths(1),
                                ),
                        )
                    val ordinaerOms = ordinaer.copy(innhold = innhold.copy(opphoerFraOgMed = opphoersmaaned))
                    listOf(ordinaerOms, forlengelse).forEach {
                        vedtakRepository.opprettVedtak(it)
                        vedtakRepository.fattVedtak(it.behandlingId, VedtakFattet("saksbehandler", enhet, Tidspunkt.now()))
                        vedtakRepository.attesterVedtak(it.behandlingId, Attestasjon("attestant", enhet, Tidspunkt.now()))
                        vedtakRepository.iverksettVedtak(it.behandlingId)
                    }
                    sak
                }
            val client = runServerWithModule(mockOAuth2Server) { module(applicationContext) }

            val response =
                client.post("/automatisk-revurdering") {
                    addAuthToken(this@AutomatiskRevurderingIntegrationTest.systemBruker)
                    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    setBody(
                        AutomatiskRevurderingRequest(
                            sak.id,
                            opphoersmaaned.atDay(1),
                            Revurderingaarsak.OPPHOER_3_AAR_ETTER_DOEDSFALL,
                        ),
                    )
                }

            Assertions.assertEquals(HttpStatusCode.Conflict, response.status)
            Assertions.assertEquals(
                TreAarsOpphoerKonflikt.FORLENGET_OMS_STARTER_ETTER_OPPHOERSMAANED.name,
                response.body<ExceptionResponse>().code,
            )
        }
    }

    @Test
    fun `Opprettelse av revurdering feiler hvis det ikke finnes noen iverksatt behandling fra foer`() {
        testApplication(Kontekst.asContextElement(context)) {
            val (sak, _) = opprettSakMedFoerstegangsbehandling("234")
            val client =
                runServerWithModule(mockOAuth2Server) {
                    module(applicationContext)
                }

            client
                .post("/automatisk-revurdering") {
                    addAuthToken(this@AutomatiskRevurderingIntegrationTest.systemBruker)
                    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    setBody(AutomatiskRevurderingRequest(sak.id, LocalDate.now(), Revurderingaarsak.REGULERING))
                }.also {
                    Assertions.assertEquals(HttpStatusCode.BadRequest, it.status)
                }
        }
    }
}
