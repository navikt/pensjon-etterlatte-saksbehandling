package no.nav.etterlatte.modules.behandling.forlengetoms

import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.DatabaseExtension
import no.nav.etterlatte.Kontekst
import no.nav.etterlatte.common.ConnectionAutoclosingImpl
import no.nav.etterlatte.common.Enheter
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleService
import no.nav.etterlatte.inTransaction
import no.nav.etterlatte.libs.common.behandling.BehandlingStatus
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.JaNei
import no.nav.etterlatte.libs.common.behandling.RevurderingInfo
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.behandling.Virkningstidspunkt
import no.nav.etterlatte.libs.common.grunnlag.Grunnlagsopplysning
import no.nav.etterlatte.libs.common.vilkaarsvurdering.Delvilkaar
import no.nav.etterlatte.libs.common.vilkaarsvurdering.Lovreferanse
import no.nav.etterlatte.libs.common.vilkaarsvurdering.Utfall
import no.nav.etterlatte.libs.common.vilkaarsvurdering.Vilkaar
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarType
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarVurderingData
import no.nav.etterlatte.libs.common.vilkaarsvurdering.Vilkaarsvurdering
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingMedBehandlingGrunnlagsversjon
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingResultat
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingUtfall
import no.nav.etterlatte.libs.ktor.token.BrukerTokenInfo
import no.nav.etterlatte.mockSaksbehandler
import no.nav.etterlatte.modules.behandling.BehandlingDao
import no.nav.etterlatte.modules.behandling.BehandlingService
import no.nav.etterlatte.modules.behandling.domain.Revurdering
import no.nav.etterlatte.modules.behandling.domain.TilstandException
import no.nav.etterlatte.modules.behandling.kommerbarnettilgode.KommerBarnetTilGodeDao
import no.nav.etterlatte.modules.behandling.revurdering.RevurderingDao
import no.nav.etterlatte.modules.behandling.revurdering.RevurderingService
import no.nav.etterlatte.modules.behandling.revurdering.RevurderingToggle
import no.nav.etterlatte.modules.sak.SakSkrivDao
import no.nav.etterlatte.modules.sak.SakendringerDao
import no.nav.etterlatte.modules.vilkaarsvurdering.service.VilkaarsvurderingService
import no.nav.etterlatte.nyKontekstMedBrukerOgDatabase
import no.nav.etterlatte.opprettBehandling
import no.nav.etterlatte.revurdering
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.UUID
import javax.sql.DataSource

@ExtendWith(DatabaseExtension::class)
class ForlengetOmsServiceTest(
    private val ds: DataSource,
) {
    private val connection = ConnectionAutoclosingImpl(ds)
    private val dao = ForlengetOmsDao(connection)
    private val revurderingDao = RevurderingDao(connection)
    private val behandlingDao = BehandlingDao(KommerBarnetTilGodeDao(connection), revurderingDao, connection)
    private val behandlingService = mockk<BehandlingService>()
    private val vilkaarsvurderingService = mockk<VilkaarsvurderingService>()
    private val toggles = mockk<FeatureToggleService>()
    private val bruker = mockk<BrukerTokenInfo>()
    private val revurderingService =
        RevurderingService(
            oppgaveService = mockk(),
            grunnlagService = mockk(),
            behandlingHendelser = mockk(),
            behandlingDao = behandlingDao,
            hendelseDao = mockk(),
            kommerBarnetTilGodeService = mockk(),
            revurderingDao = revurderingDao,
            aktivitetspliktDao = mockk(),
            aktivitetspliktKopierService = mockk(),
            featureToggleService = toggles,
        )
    private val service =
        ForlengetOmsService(dao, behandlingService, revurderingService, vilkaarsvurderingService, toggles)
    private val periode = RevurderingInfo.ForlengetOms(YearMonth.of(2027, 1), YearMonth.of(2027, 6))
    private val utdanning =
        ForlengetOmsAktivitet.Utdanning("Skole", "Studium", JaNei.JA, YearMonth.of(2026, 8), YearMonth.of(2027, 6))
    private val tiltak =
        ForlengetOmsAktivitet.ArbeidsrettetTiltak("Tiltak", Tiltaksomfang.DELTID, JaNei.NEI, periode.fom, periode.tom)
    private val aktivitetRequest = LagreForlengetOmsAktivitet(aktivitet = utdanning, begrunnelse = "Begrunnelse")
    private val innvilgelse =
        LagreForlengetOmsUtfall(ForlengetOmsUtfall.INNVILGELSE, periode.fom, periode.tom, "Vedtaksperiode")
    private val avslag = LagreForlengetOmsUtfall(ForlengetOmsUtfall.AVSLAG, periode.fom, null, "Vedtaksperiode")
    private lateinit var behandlingId: UUID
    private lateinit var vilkaarsvurdering: Vilkaarsvurdering

    @BeforeEach
    fun setup() {
        nyKontekstMedBrukerOgDatabase(mockSaksbehandler("Z123456"), ds)
        every { bruker.ident() } returns "Z123456"
        every { toggles.isEnabled(RevurderingToggle.FORLENGET_OMS, false) } returns true
        inTransaction {
            val sak =
                SakSkrivDao(SakendringerDao(connection)).opprettSak(
                    "12345678901",
                    SakType.OMSTILLINGSSTOENAD,
                    Enheter.defaultEnhet.enhetNr,
                )
            val behandling =
                opprettBehandling(
                    BehandlingType.REVURDERING,
                    sak.id,
                    revurderingAarsak = Revurderingaarsak.FORLENGET_OMS,
                    virkningstidspunkt = null,
                )
            behandlingDao.opprettBehandling(behandling)
            behandlingId = behandling.id
        }
        vilkaarsvurdering =
            Vilkaarsvurdering(
                behandlingId = behandlingId,
                grunnlagVersjon = 1,
                virkningstidspunkt = null,
                vilkaar =
                    listOf(
                        Vilkaar(
                            hovedvilkaar =
                                Delvilkaar(
                                    type = VilkaarType.OMS_DAGENS_SIVILSTAND,
                                    lovreferanse = Lovreferanse(""),
                                    resultat = Utfall.IKKE_OPPFYLT,
                                ),
                            vurdering = VilkaarVurderingData("Begrunnelse", LocalDateTime.now(), "Z123456"),
                        ),
                    ),
            )
        every { behandlingService.hentBehandling(behandlingId) } answers { behandlingDao.hentBehandling(behandlingId) }
        coEvery { behandlingService.erGyldigVirkningstidspunkt(behandlingId, any(), false) } returns true
        coEvery {
            behandlingService.oppdaterVirkningstidspunkt(behandlingId, any(), bruker, any(), any())
        } answers {
            val virkningstidspunkt =
                Virkningstidspunkt.create(
                    secondArg(),
                    arg(3),
                    null,
                    Grunnlagsopplysning.Saksbehandler.create("Z123456"),
                )
            val behandling = behandlingDao.hentBehandling(behandlingId)!!.oppdaterVirkningstidspunkt(virkningstidspunkt)
            behandlingDao.lagreNyttVirkningstidspunkt(behandlingId, virkningstidspunkt)
            behandlingDao.lagreStatus(behandling)
            virkningstidspunkt
        }
        every { vilkaarsvurderingService.hentVilkaarsvurdering(behandlingId) } answers { vilkaarsvurdering }
        every { vilkaarsvurderingService.oppdaterTotalVurdering(behandlingId, bruker, any()) } answers {
            vilkaarsvurdering = vilkaarsvurdering.copy(resultat = thirdArg<VilkaarsvurderingResultat>())
            behandlingDao.lagreStatus(behandlingDao.hentBehandling(behandlingId)!!.tilVilkaarsvurdert())
            VilkaarsvurderingMedBehandlingGrunnlagsversjon(vilkaarsvurdering, 1)
        }
    }

    @AfterEach
    fun cleanup() {
        Kontekst.remove()
    }

    private fun lagreAktivitet(request: LagreForlengetOmsAktivitet = aktivitetRequest) =
        inTransaction { service.lagreAktivitet(behandlingId, request, bruker) }

    private fun lagreUtfall(request: LagreForlengetOmsUtfall = innvilgelse) =
        inTransaction { runBlocking { service.lagreUtfall(behandlingId, request, bruker) } }

    private fun hentRevurdering() = inTransaction { behandlingDao.hentBehandling(behandlingId) as Revurdering }

    private fun aapneForRedigering() =
        inTransaction {
            vilkaarsvurdering = vilkaarsvurdering.copy(resultat = null)
            behandlingDao.lagreStatus(behandlingDao.hentBehandling(behandlingId)!!.tilOpprettet())
        }

    @Test
    fun `lagring av aktivitet lagrer aktivitetsperioden uten aa endre virkningstidspunkt eller periode`() {
        val lagret = lagreAktivitet()

        lagret.aktivitet shouldBe utdanning
        lagret.begrunnelse shouldBe aktivitetRequest.begrunnelse
        lagret.utfall shouldBe null
        val behandling = hentRevurdering()
        behandling.virkningstidspunkt shouldBe null
        behandling.opphoerFraOgMed shouldBe null
        behandling.revurderingInfo?.revurderingInfo shouldBe null
        coVerify(exactly = 0) { behandlingService.oppdaterVirkningstidspunkt(any(), any(), any(), any(), any()) }
        inTransaction { service.hentAktivitetOgUtfall(behandlingId) shouldBe lagret }
    }

    @Test
    fun `innvilgelse lagrer vedtaksperiode, virkningstidspunkt og totalvurdering`() {
        lagreAktivitet()

        val lagret = lagreUtfall()

        lagret.vurdering.utfall shouldBe ForlengetOmsUtfall.INNVILGELSE
        lagret.vurdering.vedtaksperiodeBegrunnelse shouldBe innvilgelse.begrunnelse
        lagret.periode shouldBe periode
        lagret.virkningstidspunkt.dato shouldBe periode.fom
        lagret.vilkaarsvurdering.resultat?.utfall shouldBe VilkaarsvurderingUtfall.OPPFYLT
        lagret.vilkaarsvurdering.resultat?.kommentar shouldBe aktivitetRequest.begrunnelse
        lagret.vilkaarsvurdering.vilkaar
            .single()
            .hovedvilkaar.resultat shouldBe Utfall.IKKE_OPPFYLT
        val behandling = hentRevurdering()
        behandling.virkningstidspunkt?.dato shouldBe periode.fom
        behandling.opphoerFraOgMed shouldBe periode.tom.plusMonths(1)
        behandling.revurderingInfo?.revurderingInfo shouldBe periode
        behandling.status shouldBe BehandlingStatus.VILKAARSVURDERT
    }

    @Test
    fun `uendret fra og med-maaned oppdaterer ikke virkningstidspunktet paa nytt`() {
        lagreAktivitet()
        lagreUtfall()
        aapneForRedigering()
        lagreUtfall(innvilgelse.copy(begrunnelse = "Ny begrunnelse"))

        coVerify(exactly = 1) {
            behandlingService.oppdaterVirkningstidspunkt(
                behandlingId,
                periode.fom,
                bruker,
                any(),
                any(),
            )
        }

        val nyFom = periode.fom.plusMonths(1)
        aapneForRedigering()
        lagreUtfall(innvilgelse.copy(fom = nyFom))

        coVerify(exactly = 1) {
            behandlingService.oppdaterVirkningstidspunkt(
                behandlingId,
                nyFom,
                bruker,
                any(),
                any(),
            )
        }
        hentRevurdering().virkningstidspunkt?.dato shouldBe nyFom
    }

    @Test
    fun `avslag fjerner en tidligere lagret periode og setter virkningstidspunkt`() {
        lagreAktivitet()
        lagreUtfall()
        aapneForRedigering()

        val lagret = lagreUtfall(avslag)

        lagret.periode shouldBe null
        lagret.vurdering.utfall shouldBe ForlengetOmsUtfall.AVSLAG
        lagret.vilkaarsvurdering.resultat?.utfall shouldBe VilkaarsvurderingUtfall.IKKE_OPPFYLT
        val behandling = hentRevurdering()
        behandling.opphoerFraOgMed shouldBe null
        behandling.revurderingInfo?.revurderingInfo shouldBe null
        behandling.virkningstidspunkt?.dato shouldBe periode.fom
    }

    @Test
    fun `ugyldig vedtaksperiode avvises uten at noe lagres`() {
        lagreAktivitet()
        val ugyldige =
            listOf(
                innvilgelse.copy(begrunnelse = " "),
                innvilgelse.copy(tom = null),
                innvilgelse.copy(tom = periode.fom.minusMonths(1)),
                avslag.copy(tom = periode.tom),
            )
        ugyldige.forEach {
            assertThrows<UgyldigForlengetOmsVurdering> { lagreUtfall(it) }
        }
        inTransaction { dao.hentAktivitetOgUtfall(behandlingId)?.utfall shouldBe null }
        val behandling = hentRevurdering()
        behandling.virkningstidspunkt shouldBe null
        behandling.revurderingInfo?.revurderingInfo shouldBe null
    }

    @Test
    fun `ugyldig virkningstidspunkt lagrer ingenting`() {
        lagreAktivitet()
        coEvery { behandlingService.erGyldigVirkningstidspunkt(behandlingId, any(), false) } returns false

        assertThrows<UgyldigForlengetOmsVurdering> { lagreUtfall() }

        inTransaction { dao.hentAktivitetOgUtfall(behandlingId)?.utfall shouldBe null }
        val behandling = hentRevurdering()
        behandling.virkningstidspunkt shouldBe null
        behandling.opphoerFraOgMed shouldBe null
        behandling.revurderingInfo?.revurderingInfo shouldBe null
    }

    @Test
    fun `ufullstendig vurdering av aktivitet avvises`() {
        val ugyldige =
            listOf(
                aktivitetRequest.copy(begrunnelse = " "),
                aktivitetRequest.copy(aktivitet = utdanning.copy(skole = " ")),
                aktivitetRequest.copy(aktivitet = utdanning.copy(studium = " ")),
                aktivitetRequest.copy(aktivitet = utdanning.copy(tom = utdanning.fom.minusMonths(1))),
                aktivitetRequest.copy(aktivitet = tiltak.copy(tiltak = " ")),
            )
        ugyldige.forEach {
            assertThrows<UgyldigForlengetOmsVurdering> { lagreAktivitet(it) }
        }
        inTransaction { dao.hentAktivitetOgUtfall(behandlingId) shouldBe null }
    }

    @Test
    fun `ingen aktivitet lagres uten periode`() {
        lagreAktivitet(aktivitetRequest.copy(aktivitet = ForlengetOmsAktivitet.IngenAktivitet)).aktivitet shouldBe
            ForlengetOmsAktivitet.IngenAktivitet
    }

    @Test
    fun `utfall krever lagret aktivitet`() {
        assertThrows<UgyldigForlengetOmsVurdering> { lagreUtfall(avslag) }
        hentRevurdering().virkningstidspunkt shouldBe null
    }

    @Test
    fun `innvilgelse avvises uten aktivitet eller ved utdanning under 50 prosent`() {
        lagreAktivitet(aktivitetRequest.copy(aktivitet = ForlengetOmsAktivitet.IngenAktivitet))
        assertThrows<UgyldigForlengetOmsVurdering> { lagreUtfall() }

        lagreAktivitet(aktivitetRequest.copy(aktivitet = utdanning.copy(studererMinst50Prosent = JaNei.NEI)))
        assertThrows<UgyldigForlengetOmsVurdering> { lagreUtfall() }

        lagreUtfall(avslag).vurdering.utfall shouldBe ForlengetOmsUtfall.AVSLAG
    }

    @Test
    fun `deltid og manglende aktivitetsplan hindrer ikke innvilgelse`() {
        lagreAktivitet(aktivitetRequest.copy(aktivitet = tiltak))

        lagreUtfall().vurdering.aktivitet shouldBe tiltak
    }

    @Test
    fun `vilkaar uten vurdering hindrer lagring av utfall`() {
        lagreAktivitet()
        vilkaarsvurdering =
            vilkaarsvurdering.copy(vilkaar = vilkaarsvurdering.vilkaar.map { it.copy(vurdering = null) })

        assertThrows<UgyldigForlengetOmsVurdering> { lagreUtfall() }
        inTransaction { dao.hentAktivitetOgUtfall(behandlingId)?.utfall shouldBe null }
    }

    @Test
    fun `feil ved lagring av totalvurdering ruller tilbake utfall og vedtaksperiode`() {
        lagreAktivitet()
        every { vilkaarsvurderingService.oppdaterTotalVurdering(behandlingId, bruker, any()) } throws
            IllegalStateException("Feil ved lagring")

        assertThrows<IllegalStateException> { lagreUtfall() }

        inTransaction { dao.hentAktivitetOgUtfall(behandlingId)?.utfall shouldBe null }
        val behandling = hentRevurdering()
        behandling.revurderingInfo?.revurderingInfo shouldBe null
        behandling.opphoerFraOgMed shouldBe null
        behandling.virkningstidspunkt shouldBe null
        behandling.status shouldBe BehandlingStatus.OPPRETTET
    }

    @Test
    fun `lagret utfall og deaktivert toggle hindrer endring`() {
        lagreAktivitet()
        lagreUtfall()
        assertThrows<UgyldigForlengetOmsVurdering> { lagreAktivitet() }
        assertThrows<UgyldigForlengetOmsVurdering> { lagreUtfall() }

        every { toggles.isEnabled(RevurderingToggle.FORLENGET_OMS, false) } returns false
        assertThrows<UgyldigForlengetOmsVurdering> { lagreAktivitet() }
        assertThrows<UgyldigForlengetOmsVurdering> { lagreUtfall() }
    }

    @Test
    fun `attestert og iverksatt behandling kan ikke endres`() {
        val sakId = inTransaction { behandlingDao.hentBehandling(behandlingId)!!.sak.id }
        listOf(BehandlingStatus.ATTESTERT, BehandlingStatus.IVERKSATT).forEach { status ->
            every { behandlingService.hentBehandling(behandlingId) } returns
                revurdering(
                    id = behandlingId,
                    sakId = sakId,
                    sakType = SakType.OMSTILLINGSSTOENAD,
                    status = status,
                    revurderingAarsak = Revurderingaarsak.FORLENGET_OMS,
                )
            assertThrows<TilstandException.KanIkkeRedigere> { lagreAktivitet() }
            assertThrows<TilstandException.KanIkkeRedigere> { lagreUtfall() }
        }
        inTransaction { dao.hentAktivitetOgUtfall(behandlingId) shouldBe null }
    }

    @Test
    fun `vanlig revurdering kan ikke lagre vurdering for forlenget omstillingsstønad`() {
        val sakId = inTransaction { behandlingDao.hentBehandling(behandlingId)!!.sak.id }
        every { behandlingService.hentBehandling(behandlingId) } returns
            revurdering(
                id = behandlingId,
                sakId = sakId,
                sakType = SakType.OMSTILLINGSSTOENAD,
                revurderingAarsak = Revurderingaarsak.ANNEN,
            )
        assertThrows<UgyldigForlengetOmsVurdering> { lagreAktivitet() }
        assertThrows<UgyldigForlengetOmsVurdering> { lagreUtfall() }
        inTransaction { dao.hentAktivitetOgUtfall(behandlingId) shouldBe null }
    }
}
