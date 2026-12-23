package no.nav.etterlatte.modules.vedtaksvurdering.service

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import no.nav.etterlatte.inTransaction
import no.nav.etterlatte.libs.common.Regelverk
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.DetaljertBehandling
import no.nav.etterlatte.libs.common.behandling.Prosesstype
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.SakType
import no.nav.etterlatte.libs.common.behandling.virkningstidspunkt
import no.nav.etterlatte.libs.common.beregning.BeregnetEtteroppgjoerResultatDto
import no.nav.etterlatte.libs.common.beregning.Beregningsperiode
import no.nav.etterlatte.libs.common.beregning.EtteroppgjoerResultatType
import no.nav.etterlatte.libs.common.feilhaandtering.GenerellIkkeFunnetException
import no.nav.etterlatte.libs.common.feilhaandtering.InternfeilException
import no.nav.etterlatte.libs.common.feilhaandtering.UgyldigForespoerselException
import no.nav.etterlatte.libs.common.feilhaandtering.krevIkkeNull
import no.nav.etterlatte.libs.common.oppgave.SakIdOgReferanse
import no.nav.etterlatte.libs.common.oppgave.VedtakEndringDTO
import no.nav.etterlatte.libs.common.person.Folkeregisteridentifikator
import no.nav.etterlatte.libs.common.rapidsandrivers.REVURDERING_AARSAK
import no.nav.etterlatte.libs.common.rapidsandrivers.SKAL_SENDE_BREV
import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.libs.common.tidspunkt.Tidspunkt
import no.nav.etterlatte.libs.common.toJsonNode
import no.nav.etterlatte.libs.common.toObjectNode
import no.nav.etterlatte.libs.common.vedtak.Attestasjon
import no.nav.etterlatte.libs.common.vedtak.Periode
import no.nav.etterlatte.libs.common.vedtak.Utbetalingsperiode
import no.nav.etterlatte.libs.common.vedtak.UtbetalingsperiodeType
import no.nav.etterlatte.libs.common.vedtak.VedtakDto
import no.nav.etterlatte.libs.common.vedtak.VedtakFattet
import no.nav.etterlatte.libs.common.vedtak.VedtakKafkaHendelseHendelseType
import no.nav.etterlatte.libs.common.vedtak.VedtakStatus
import no.nav.etterlatte.libs.common.vedtak.VedtakType
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingDto
import no.nav.etterlatte.libs.common.vilkaarsvurdering.VilkaarsvurderingUtfall
import no.nav.etterlatte.libs.ktor.token.BrukerTokenInfo
import no.nav.etterlatte.migrering.KILDE_KEY
import no.nav.etterlatte.modules.behandling.BehandlingService
import no.nav.etterlatte.modules.behandling.BehandlingStatusService
import no.nav.etterlatte.modules.behandling.beregning.BeregningKlientIntern
import no.nav.etterlatte.modules.behandling.etteroppgjoer.forbehandling.EtteroppgjoerForbehandling
import no.nav.etterlatte.modules.behandling.etteroppgjoer.revurdering.EtteroppgjoerRevurderingService
import no.nav.etterlatte.modules.behandling.klienter.TrygdetidKlient
import no.nav.etterlatte.modules.beregning.avkorting.AvkortingTidligAlderspensjonService
import no.nav.etterlatte.modules.grunnlag.GrunnlagService
import no.nav.etterlatte.modules.grunnlag.GrunnlagVersjonValidering.validerVersjon
import no.nav.etterlatte.modules.sak.SakLesDao
import no.nav.etterlatte.modules.vedtaksvurdering.BehandlingsopplysningerForVedtak
import no.nav.etterlatte.modules.vedtaksvurdering.BeregningOgAvkorting
import no.nav.etterlatte.modules.vedtaksvurdering.EksterneVedtaksdata
import no.nav.etterlatte.modules.vedtaksvurdering.OppdaterSamordningsmelding
import no.nav.etterlatte.modules.vedtaksvurdering.OpprettVedtak
import no.nav.etterlatte.modules.vedtaksvurdering.Samordningsvedtak
import no.nav.etterlatte.modules.vedtaksvurdering.SamordningsvedtakWrapper
import no.nav.etterlatte.modules.vedtaksvurdering.Vedtak
import no.nav.etterlatte.modules.vedtaksvurdering.VedtakData
import no.nav.etterlatte.modules.vedtaksvurdering.VedtakInnhold
import no.nav.etterlatte.modules.vedtaksvurdering.VedtakOgBeregningSammenligner
import no.nav.etterlatte.modules.vedtaksvurdering.VedtaksvurderingRepository
import no.nav.etterlatte.modules.vedtaksvurdering.erVedtakMedEtterbetaling
import no.nav.etterlatte.modules.vedtaksvurdering.klienter.SamordningsKlient
import no.nav.etterlatte.modules.vedtaksvurdering.routes.UnderkjennVedtakDto
import no.nav.etterlatte.modules.vilkaarsvurdering.service.VilkaarsvurderingService
import no.nav.etterlatte.vedtaksvurdering.RapidInfo
import no.nav.etterlatte.vedtaksvurdering.VedtakHendelse
import no.nav.etterlatte.vedtaksvurdering.VedtakOgRapid
import org.slf4j.LoggerFactory
import java.time.YearMonth
import java.util.UUID

class VedtakBehandlingService(
    private val vedtaksvurderingRepository: VedtaksvurderingRepository,
    private val beregningKlient: BeregningKlientIntern,
    private val vilkaarsvurderingService: VilkaarsvurderingService,
    private val behandlingStatusService: BehandlingStatusService,
    private val behandlingService: BehandlingService,
    private val samordningsKlient: SamordningsKlient,
    private val trygdetidKlient: TrygdetidKlient,
    private val etteroppgjorRevurderingService: EtteroppgjoerRevurderingService,
    private val sakLesDao: SakLesDao,
    private val grunnlagService: GrunnlagService,
) {
    private val logger = LoggerFactory.getLogger(this::class.java)

    suspend fun hentEksterneVedtaksdata(
        behandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
    ): EksterneVedtaksdata {
        val (lokaleData, vedtakVedHenting) =
            inTransaction {
                val vedtak = vedtaksvurderingRepository.hentVedtak(behandlingId)
                vedtak?.let {
                    verifiserGyldigVedtakStatus(it.status, listOf(VedtakStatus.OPPRETTET, VedtakStatus.RETURNERT))
                }
                val behandling =
                    behandlingService.hentDetaljertBehandling(behandlingId, brukerTokenInfo)
                        ?: throw GenerellIkkeFunnetException()
                sakLesDao.hentSak(behandling.sak) ?: throw GenerellIkkeFunnetException()
                Triple(
                    behandling,
                    vilkaarsvurderingService.hentVilkaarsvurderingDto(behandlingId)?.resultat?.utfall,
                    hentEtteroppgjoerForbehandling(behandling),
                ) to vedtak
            }

        val (behandling, vilkaarsvurderingUtfall, etteroppgjoerForbehandling) = lokaleData
        return hentFraBeregning(
            behandling,
            behandling.sakType,
            vilkaarsvurderingUtfall,
            etteroppgjoerForbehandling,
            brukerTokenInfo,
        ).copy(vedtakVedHenting = vedtakVedHenting)
    }

    fun opprettEllerOppdaterVedtak(
        behandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
        eksterneVedtaksdata: EksterneVedtaksdata? = null,
    ): Vedtak {
        val vedtak = vedtaksvurderingRepository.hentVedtak(behandlingId)

        if (vedtak != null) {
            verifiserGyldigVedtakStatus(vedtak.status, listOf(VedtakStatus.OPPRETTET, VedtakStatus.RETURNERT))
        }

        val (behandling, vilkaarsvurdering, beregningOgAvkorting, _, trygdetider, etteroppgjoerResultat) =
            runBlocking {
                hentDataForVedtak(behandlingId, brukerTokenInfo, eksterneVedtaksdata).also {
                    validerIngenManglendeInntektsaar(it, brukerTokenInfo)
                }
            }
        validerVersjon(vilkaarsvurdering, beregningOgAvkorting, trygdetider, behandling)

        val virkningstidspunkt = behandling.virkningstidspunkt().dato
        val vedtakType =
            vedtakType(
                behandling.behandlingType,
                behandling.revurderingsaarsak,
                vilkaarsvurdering,
                etteroppgjoerResultat,
            )

        return if (vedtak != null) {
            logger.info("Oppdaterer vedtak for behandling med behandlingId=$behandlingId")
            val oppdatertVedtak =
                vedtak.oppdatert(
                    behandling,
                    vedtakType,
                    virkningstidspunkt,
                    beregningOgAvkorting,
                    vilkaarsvurdering,
                )
            if (eksterneVedtaksdata != null &&
                !vedtak.harSammeBeregningsdata(eksterneVedtaksdata.vedtakVedHenting) &&
                !vedtak.harSammeBeregningsdata(oppdatertVedtak)
            ) {
                throw VedtaksdataEndretUnderveis()
            }
            vedtaksvurderingRepository.oppdaterVedtak(oppdatertVedtak)
        } else {
            logger.info("Oppretter vedtak for behandling med behandlingId=$behandlingId")

            vedtaksvurderingRepository.opprettVedtak(
                lagOpprettVedtak(behandling, vedtakType, virkningstidspunkt, beregningOgAvkorting, vilkaarsvurdering),
            )
        }
    }

    suspend fun fattVedtak(
        behandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
        saksbehandler: String = brukerTokenInfo.ident(),
    ): VedtakOgRapid {
        logger.info("Fatter vedtak for behandling med behandlingId=$behandlingId")
        val vedtak = hentVedtakNonNull(behandlingId)

        behandlingStatusService.sjekkOmKanFatteVedtak(behandlingId)
        verifiserGyldigVedtakStatus(vedtak.status, listOf(VedtakStatus.OPPRETTET, VedtakStatus.RETURNERT))

        val (behandling, vilkaarsvurdering, beregningOgAvkorting, sak, trygdetider, etteroppgjoerResultat) =
            hentDataForVedtak(
                behandlingId,
                brukerTokenInfo,
            ).also { validerIngenManglendeInntektsaar(it, brukerTokenInfo) }
        validerVersjon(vilkaarsvurdering, beregningOgAvkorting, trygdetider, behandling)

        val virkningstidspunkt = behandling.virkningstidspunkt().dato

        val tidspunkt = Tidspunkt.now()
        val detaljertBehandling =
            behandlingService.hentBehandling(behandlingId) ?: throw GenerellIkkeFunnetException()
        val opphoerFraOgMed = (vedtak.innhold as VedtakInnhold.Behandling).opphoerFraOgMed

        behandlingStatusService.settFattetVedtak(
            behandling = detaljertBehandling,
            vedtak =
                VedtakEndringDTO(
                    sakIdOgReferanse =
                        SakIdOgReferanse(
                            sakId = sak.id,
                            referanse = behandlingId.toString(),
                        ),
                    vedtakHendelse =
                        VedtakHendelse(
                            vedtakId = vedtak.id,
                            inntruffet = tidspunkt,
                            saksbehandler = saksbehandler,
                        ),
                    vedtakType = vedtak.type,
                    opphoerFraOgMed = opphoerFraOgMed,
                ),
            brukerTokenInfo = brukerTokenInfo,
        )
        if (vedtak.type == VedtakType.OPPHOER) {
            behandlingService.lagreOpphoerFom(
                behandling.id,
                opphoerFraOgMed ?: throw UgyldigForespoerselException(
                    code = "MANGLER_OPPHOER_FOM",
                    detail = "Vedtak for ${behandling.id} mangler opphør fra og med dato",
                ),
            )
        }

        val vedtakType =
            vedtakType(
                behandling.behandlingType,
                behandling.revurderingsaarsak,
                vilkaarsvurdering,
                etteroppgjoerResultat,
            )

        val oppdatertVedtak =
            vedtak.oppdatert(
                behandling = behandling,
                vedtakType = vedtakType,
                virkningstidspunkt = virkningstidspunkt,
                beregningOgAvkorting = beregningOgAvkorting,
                vilkaarsvurdering = vilkaarsvurdering,
            )

        beregningOgAvkorting?.let {
            VedtakOgBeregningSammenligner.sammenlign(beregning = it, vedtak = oppdatertVedtak)
        }

        vedtaksvurderingRepository.oppdaterVedtak(oppdatertVedtak)

        val fattetVedtak =
            vedtaksvurderingRepository
                .fattVedtak(
                    behandlingId = behandlingId,
                    vedtakFattet =
                        VedtakFattet(
                            ansvarligSaksbehandler = saksbehandler,
                            ansvarligEnhet = sak.enhet,
                            tidspunkt = tidspunkt,
                        ),
                )

        return VedtakOgRapid(
            fattetVedtak.toDto(),
            RapidInfo(
                vedtakhendelse = VedtakKafkaHendelseHendelseType.FATTET,
                vedtak = fattetVedtak.toDto(),
                tekniskTid = fattetVedtak.vedtakFattet!!.tidspunkt,
                behandlingId = behandlingId,
            ),
        )
    }

    suspend fun attesterVedtak(
        behandlingId: UUID,
        kommentar: String,
        brukerTokenInfo: BrukerTokenInfo,
        attestant: String = brukerTokenInfo.ident(),
    ): VedtakOgRapid {
        logger.info("Attesterer vedtak for behandling med behandlingId=$behandlingId")
        val vedtak = hentVedtakNonNull(behandlingId)

        behandlingStatusService.sjekkOmKanAttestere(behandlingId)
        verifiserGyldigVedtakStatus(vedtak.status, listOf(VedtakStatus.FATTET_VEDTAK))
        sjekkAttestantHarAnnenIdentEnnSaksbehandler(vedtak.vedtakFattet!!.ansvarligSaksbehandler, brukerTokenInfo)

        val (detaljertBehandling, _, _, sak) = hentDataForVedtak(behandlingId, brukerTokenInfo)

        val behandling = behandlingService.hentBehandling(behandlingId) ?: throw GenerellIkkeFunnetException()

        val attestasjon = Attestasjon(attestant, sak.enhet, Tidspunkt.now())

        behandlingStatusService.settAttestertVedtak(
            brukerTokenInfo = brukerTokenInfo,
            vedtak =
                VedtakEndringDTO(
                    sakIdOgReferanse =
                        SakIdOgReferanse(
                            sakId = vedtak.sakId,
                            referanse = vedtak.behandlingId.toString(),
                        ),
                    vedtakHendelse =
                        VedtakHendelse(
                            vedtakId = vedtak.id,
                            inntruffet = attestasjon.tidspunkt,
                            saksbehandler = attestasjon.attestant,
                            kommentar = kommentar,
                        ),
                    vedtakType = vedtak.type,
                ),
            behandling = behandling,
        )

        val attestertVedtak =
            vedtaksvurderingRepository.attesterVedtak(
                behandlingId,
                attestasjon,
            )
        grunnlagService.laasVersjonForBehandling(behandlingId)
        if (detaljertBehandling.sakType == SakType.OMSTILLINGSSTOENAD &&
            vedtak.type in listOf(VedtakType.INNVILGELSE, VedtakType.ENDRING)
        ) {
            beregningKlient.opprettOppgaveHvisTidligAlderspensjon(detaljertBehandling, brukerTokenInfo)
        }

        return VedtakOgRapid(
            attestertVedtak.toDto(),
            RapidInfo(
                vedtakhendelse = VedtakKafkaHendelseHendelseType.ATTESTERT,
                vedtak = attestertVedtak.toDto(),
                tekniskTid = attestertVedtak.attestasjon!!.tidspunkt,
                behandlingId = behandlingId,
                extraParams =
                    mapOf(
                        SKAL_SENDE_BREV to detaljertBehandling.sendeBrev,
                        KILDE_KEY to detaljertBehandling.vedtaksloesning,
                        REVURDERING_AARSAK to detaljertBehandling.revurderingsaarsak.toString(),
                    ),
            ),
        )
    }

    suspend fun underkjennVedtak(
        behandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
        begrunnelse: UnderkjennVedtakDto,
    ): VedtakOgRapid {
        logger.info("Underkjenner vedtak for behandling med behandlingId=$behandlingId")
        val vedtak = hentVedtakNonNull(behandlingId)

        behandlingStatusService.sjekkOmKanReturnereVedtak(behandlingId)
        verifiserGyldigVedtakStatus(vedtak.status, listOf(VedtakStatus.FATTET_VEDTAK))

        val behandling = behandlingService.hentBehandling(behandlingId) ?: throw GenerellIkkeFunnetException()
        val underkjentTid = Tidspunkt.now()

        behandlingStatusService.settReturnertVedtak(
            behandling = behandling,
            vedtak =
                VedtakEndringDTO(
                    sakIdOgReferanse = SakIdOgReferanse(vedtak.sakId, behandlingId.toString()),
                    vedtakHendelse =
                        VedtakHendelse(
                            vedtakId = vedtak.id,
                            inntruffet = underkjentTid,
                            saksbehandler = brukerTokenInfo.ident(),
                            kommentar = begrunnelse.kommentar,
                            valgtBegrunnelse = begrunnelse.valgtBegrunnelse,
                        ),
                    vedtakType = vedtak.type,
                ),
            brukerTokenInfo = brukerTokenInfo,
        )
        val underkjentVedtak = vedtaksvurderingRepository.underkjennVedtak(behandlingId)

        return VedtakOgRapid(
            underkjentVedtak.toDto(),
            RapidInfo(
                vedtakhendelse = VedtakKafkaHendelseHendelseType.UNDERKJENT,
                vedtak = underkjentVedtak.toDto(),
                tekniskTid = underkjentTid,
                behandlingId = behandlingId,
            ),
        )
    }

    fun tilSamordningVedtak(
        behandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
    ): VedtakOgRapid {
        logger.info("Setter vedtak til til_samordning for behandling med behandlingId=$behandlingId")
        val vedtak = hentVedtakNonNull(behandlingId)

        verifiserGyldigVedtakStatus(vedtak.status, listOf(VedtakStatus.ATTESTERT))

        behandlingStatusService.settTilSamordnetVedtak(
            behandlingId,
            VedtakHendelse(
                vedtakId = vedtak.id,
                inntruffet = Tidspunkt.now(),
            ),
        )
        val oppdatertVedtak = vedtaksvurderingRepository.tilSamordningVedtak(behandlingId)

        val tilSamordning =
            RapidInfo(
                vedtakhendelse = VedtakKafkaHendelseHendelseType.TIL_SAMORDNING,
                vedtak = oppdatertVedtak.toDto(),
                tekniskTid = Tidspunkt.now(),
                behandlingId = behandlingId,
            )
        return VedtakOgRapid(oppdatertVedtak.toDto(), tilSamordning)
    }

    suspend fun samordne(
        behandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
    ): Boolean {
        logger.info("Kaller SAM for å samordne vedtak behandlingId=$behandlingId")
        val vedtak = hentVedtakNonNull(behandlingId)

        if (vedtak.isRegulering()) {
            logger.info("Oppretter ikke samordning ved regulering [behandlingId=$behandlingId]")
            return false
        }

        val grunnbeloep = beregningKlient.hentGrunnbeloep(brukerTokenInfo)
        val etterbetaling = vedtak.erVedtakMedEtterbetaling(vedtaksvurderingRepository, grunnbeloep)

        return samordningsKlient
            .samordneVedtak(vedtak, etterbetaling, brukerTokenInfo)
            .also {
                logger.info("Samordning: skal vente? $it [vedtak=${vedtak.id}, behandlingId=$behandlingId]")
            }
    }

    fun samordnetVedtak(
        behandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
    ): VedtakOgRapid? {
        logger.info("Setter vedtak til samordnet for behandling med behandlingId=$behandlingId")
        val vedtak = hentVedtakNonNull(behandlingId)

        when (vedtak.status) {
            VedtakStatus.TIL_SAMORDNING -> {
                behandlingStatusService.settSamordnetVedtak(
                    behandlingId,
                    VedtakHendelse(
                        vedtakId = vedtak.id,
                        inntruffet = Tidspunkt.now(),
                    ),
                )
                val samordnetVedtak = vedtaksvurderingRepository.samordnetVedtak(behandlingId)

                return VedtakOgRapid(
                    samordnetVedtak.toDto(),
                    RapidInfo(
                        vedtakhendelse = VedtakKafkaHendelseHendelseType.SAMORDNET,
                        vedtak = samordnetVedtak.toDto(),
                        tekniskTid = Tidspunkt.now(),
                        behandlingId = behandlingId,
                    ),
                )
            }

            VedtakStatus.SAMORDNET -> {
                logger.warn(
                    "Vedtak ${vedtak.id} er allerede samordnet [behandlingId=$behandlingId]. Skipper oppdatering",
                )
            }

            VedtakStatus.IVERKSATT -> {
                logger.warn(
                    "Behandlet svar på samording for vedtak ${vedtak.id}, " +
                        "men vedtaket er allerede iverksatt [behandling=$behandlingId. Skipper",
                )
            }

            else -> {
                verifiserGyldigVedtakStatus(vedtak.status, listOf(VedtakStatus.TIL_SAMORDNING))
            }
        }
        return null
    }

    suspend fun samordningsinfo(sakId: SakId): List<SamordningsvedtakWrapper> {
        val vedtaksliste = vedtaksvurderingRepository.hentVedtakForSak(sakId)
        return vedtaksliste.firstOrNull()?.let { vedtak ->
            return samordningsKlient
                .hentSamordningsdata(vedtak, alleVedtak = true)
                .map { supplementSamordningsinfo(it, vedtaksliste) }
        } ?: emptyList()
    }

    suspend fun samordningsinfo(behandlingId: UUID): List<SamordningsvedtakWrapper> {
        val vedtak = hentVedtakNonNull(behandlingId)
        return samordningsKlient
            .hentSamordningsdata(vedtak, alleVedtak = false)
            .map { supplementSamordningsinfo(it, listOf(vedtak)) }
    }

    private fun supplementSamordningsinfo(
        samordningsvedtak: Samordningsvedtak,
        vedtaksliste: List<Vedtak>,
    ): SamordningsvedtakWrapper {
        val vedtak =
            vedtaksliste.find { it.id == samordningsvedtak.vedtakId }
                ?: throw UgyldigForespoerselException(
                    code = "VEDTAK_IKKE_FUNNET",
                    detail = "Fant ikke vedtak med id=${samordningsvedtak.vedtakId}",
                )
        return SamordningsvedtakWrapper(samordningsvedtak, vedtak.behandlingId)
    }

    suspend fun oppdaterSamordningsmelding(
        samordningmelding: OppdaterSamordningsmelding,
        sakId: SakId,
        brukerTokenInfo: BrukerTokenInfo,
    ) {
        vedtaksvurderingRepository.lagreManuellBehandlingSamordningsmelding(samordningmelding, sakId, brukerTokenInfo)

        try {
            samordningsKlient.oppdaterSamordningsmelding(samordningmelding, brukerTokenInfo)
        } catch (e: Exception) {
            vedtaksvurderingRepository.slettManuellBehandlingSamordningsmelding(samordningmelding.samId)
            throw InternfeilException("Klarte ikke å oppdatere samordningsmelding", e)
        }
    }

    fun iverksettVedtak(behandlingId: UUID): KanskjeAlleredeUtfoertOppdatering {
        logger.info("Setter vedtak til iverksatt for behandling med behandlingId=$behandlingId")
        val vedtak = hentVedtakNonNull(behandlingId)

        if (vedtak.status == VedtakStatus.IVERKSATT) {
            logger.warn("Vi har allerede satt dette vedtaket til iverksatt. Returnerer iverksatt vedtak")
            return KanskjeAlleredeUtfoertOppdatering.AlleredeUtfoert(vedtak.toDto())
        }

        verifiserGyldigVedtakStatus(vedtak.status, listOf(VedtakStatus.ATTESTERT, VedtakStatus.SAMORDNET))
        runBlocking {
            behandlingStatusService.settIverksattVedtak(
                behandlingId,
                VedtakHendelse(
                    vedtakId = vedtak.id,
                    inntruffet = Tidspunkt.now(),
                ),
            )
        }
        val iverksattVedtak = vedtaksvurderingRepository.iverksettVedtak(behandlingId)

        return KanskjeAlleredeUtfoertOppdatering.NyOppdatering(
            VedtakOgRapid(
                iverksattVedtak.toDto(),
                RapidInfo(
                    vedtakhendelse = VedtakKafkaHendelseHendelseType.IVERKSATT,
                    vedtak = iverksattVedtak.toDto(),
                    tekniskTid = Tidspunkt.now(),
                    behandlingId = behandlingId,
                ),
            ),
        )
    }

    private fun hentVedtakNonNull(behandlingId: UUID): Vedtak =
        krevIkkeNull(vedtaksvurderingRepository.hentVedtak(behandlingId)) {
            "Vedtak for behandling $behandlingId finnes ikke"
        }

    private fun lagOpprettVedtak(
        behandling: DetaljertBehandling,
        vedtakType: VedtakType,
        virkningstidspunkt: YearMonth,
        beregningOgAvkorting: BeregningOgAvkorting?,
        vilkaarsvurdering: VilkaarsvurderingDto?,
    ): OpprettVedtak {
        val opphoerFraOgMed = utledOpphoerFraOgMed(vedtakType, virkningstidspunkt, behandling)

        return OpprettVedtak(
            soeker = behandling.soeker.let { Folkeregisteridentifikator.of(it) },
            sakId = behandling.sak,
            sakType = behandling.sakType,
            behandlingId = behandling.id,
            status = VedtakStatus.OPPRETTET,
            type = vedtakType,
            innhold =
                VedtakInnhold.Behandling(
                    behandlingType = behandling.behandlingType,
                    virkningstidspunkt = virkningstidspunkt,
                    beregning = beregningOgAvkorting?.beregning?.toObjectNode(),
                    avkorting = beregningOgAvkorting?.avkorting?.toObjectNode(),
                    vilkaarsvurdering = vilkaarsvurdering?.toObjectNode(),
                    utbetalingsperioder =
                        opprettUtbetalingsperioder(
                            vedtakType = vedtakType,
                            beregningOgAvkorting = beregningOgAvkorting,
                            sakType = behandling.sakType,
                            opphoerFraOgMed = opphoerFraOgMed,
                        ),
                    revurderingAarsak = behandling.revurderingsaarsak,
                    revurderingInfo = behandling.revurderingInfo?.toJsonNode(),
                    opphoerFraOgMed = opphoerFraOgMed,
                ),
        )
    }

    private fun Vedtak.oppdatert(
        behandling: DetaljertBehandling,
        vedtakType: VedtakType,
        virkningstidspunkt: YearMonth,
        beregningOgAvkorting: BeregningOgAvkorting?,
        vilkaarsvurdering: VilkaarsvurderingDto?,
    ): Vedtak {
        val opphoerFraOgMed = utledOpphoerFraOgMed(vedtakType, virkningstidspunkt, behandling)
        val oppdatertVedtak =
            copy(
                type = vedtakType,
                innhold =
                    (innhold as VedtakInnhold.Behandling).copy(
                        virkningstidspunkt = virkningstidspunkt,
                        beregning = beregningOgAvkorting?.beregning?.toObjectNode(),
                        avkorting = beregningOgAvkorting?.avkorting?.toObjectNode(),
                        vilkaarsvurdering = vilkaarsvurdering?.toObjectNode(),
                        utbetalingsperioder =
                            opprettUtbetalingsperioder(
                                vedtakType = vedtakType,
                                beregningOgAvkorting = beregningOgAvkorting,
                                sakType = behandling.sakType,
                                opphoerFraOgMed = opphoerFraOgMed,
                            ),
                        revurderingInfo = behandling.revurderingInfo?.toJsonNode(),
                        opphoerFraOgMed = opphoerFraOgMed,
                    ),
            )
        return oppdatertVedtak
    }

    private fun Vedtak.harSammeBeregningsdata(annet: Vedtak?): Boolean {
        val innhold = innhold as VedtakInnhold.Behandling
        val annetInnhold = annet?.innhold as? VedtakInnhold.Behandling ?: return false
        // Utbetalingsperioder får nye database-ID-er også når beregningsdataene er uendret.
        return type == annet.type && innhold.beregning == annetInnhold.beregning && innhold.avkorting == annetInnhold.avkorting
    }

    private fun utledOpphoerFraOgMed(
        vedtakType: VedtakType,
        virkningstidspunkt: YearMonth,
        behandling: DetaljertBehandling,
    ) = when (vedtakType) {
        VedtakType.OPPHOER -> {
            virkningstidspunkt
        }

        VedtakType.AVSLAG -> {
            if (behandling.revurderingsaarsak == Revurderingaarsak.FORLENGET_OMS) {
                null
            } else {
                behandling.opphoerFraOgMed
            }
        }

        else -> {
            if (virkningstidspunkt == behandling.opphoerFraOgMed) {
                throw VirkningstidspunktOgOpphoerFomPaaSammeDatoException()
            } else if (behandling.opphoerFraOgMed != null && virkningstidspunkt > behandling.opphoerFraOgMed) {
                throw VirkningstidspunktEtterOpphoerException()
            } else {
                behandling.opphoerFraOgMed
            }
        }
    }

    private fun vedtakType(
        behandlingType: BehandlingType,
        revurderingaarsak: Revurderingaarsak?,
        vilkaarsvurdering: VilkaarsvurderingDto?,
        etteroppgjoerResultat: BeregnetEtteroppgjoerResultatDto?,
    ): VedtakType =
        when (behandlingType) {
            BehandlingType.FØRSTEGANGSBEHANDLING -> {
                when (vilkaarsvurderingUtfallNonNull(vilkaarsvurdering?.resultat?.utfall)) {
                    VilkaarsvurderingUtfall.OPPFYLT -> VedtakType.INNVILGELSE
                    VilkaarsvurderingUtfall.IKKE_OPPFYLT -> VedtakType.AVSLAG
                }
            }

            BehandlingType.REVURDERING -> {
                when (vilkaarsvurderingUtfallNonNull(vilkaarsvurdering?.resultat?.utfall)) {
                    VilkaarsvurderingUtfall.OPPFYLT -> {
                        val resultatIngenEndring =
                            etteroppgjoerResultat?.resultatType == EtteroppgjoerResultatType.INGEN_ENDRING_MED_UTBETALING ||
                                etteroppgjoerResultat?.resultatType == EtteroppgjoerResultatType.INGEN_ENDRING_UTEN_UTBETALING

                        if (revurderingaarsak == Revurderingaarsak.FORLENGET_OMS) {
                            VedtakType.INNVILGELSE // TODO sjekke både på vilkårsvurdering OG på aktivitetsside
                        } else if (revurderingaarsak == Revurderingaarsak.ETTEROPPGJOER && resultatIngenEndring) {
                            VedtakType.INGEN_ENDRING
                        } else {
                            VedtakType.ENDRING
                        }
                    }

                    VilkaarsvurderingUtfall.IKKE_OPPFYLT -> {
                        if (revurderingaarsak in listOf(Revurderingaarsak.NY_SOEKNAD, Revurderingaarsak.FORLENGET_OMS)) {
                            VedtakType.AVSLAG
                        } else {
                            VedtakType.OPPHOER
                        }
                    }
                }
            }
        }

    private fun opprettUtbetalingsperioder(
        vedtakType: VedtakType,
        beregningOgAvkorting: BeregningOgAvkorting?,
        sakType: SakType,
        opphoerFraOgMed: YearMonth?,
    ): List<Utbetalingsperiode> {
        val perioderMedUtbetaling =
            when (vedtakType) {
                VedtakType.INNVILGELSE, VedtakType.ENDRING -> {
                    when (sakType) {
                        SakType.BARNEPENSJON -> {
                            val beregningsperioder = beregningOgAvkorting?.beregning?.beregningsperioder
                            if (beregningsperioder.isNullOrEmpty()) {
                                throw ManglerBeregningsperioder()
                            }
                            beregningsperioder.map {
                                Utbetalingsperiode(
                                    periode =
                                        Periode(
                                            fom = it.datoFOM,
                                            tom = it.datoTOM ?: opphoerFraOgMed?.minusMonths(1),
                                        ),
                                    beloep = it.utbetaltBeloep.toBigDecimal(),
                                    type = UtbetalingsperiodeType.UTBETALING,
                                    regelverk = it.regelverk ?: Regelverk.fraDato(it.datoFOM.atDay(1)),
                                )
                            }
                        }

                        SakType.OMSTILLINGSSTOENAD -> {
                            val avkortetYtelse =
                                beregningOgAvkorting?.avkorting?.avkortetYtelse
                            if (avkortetYtelse.isNullOrEmpty()) {
                                throw ManglerAvkortetYtelse()
                            }
                            avkortetYtelse.map {
                                Utbetalingsperiode(
                                    periode =
                                        Periode(
                                            fom = it.fom,
                                            tom = it.tom ?: opphoerFraOgMed?.minusMonths(1),
                                        ),
                                    beloep = it.ytelseEtterAvkorting.toBigDecimal(),
                                    type = UtbetalingsperiodeType.UTBETALING,
                                    regelverk =
                                        hentRegelverkFraBeregningForPeriode(
                                            beregningOgAvkorting.beregning.beregningsperioder,
                                            it.fom,
                                        ),
                                )
                            }
                        }
                    }
                }

                VedtakType.OPPHOER,
                VedtakType.TILBAKEKREVING,
                VedtakType.AVSLAG,
                VedtakType.AVVIST_KLAGE,
                VedtakType.INGEN_ENDRING,
                -> {
                    emptyList()
                }
            }

        val perioderMedOpphoer =
            if (opphoerFraOgMed != null) {
                listOf(
                    Utbetalingsperiode(
                        periode = Periode(opphoerFraOgMed, null),
                        beloep = null,
                        type = UtbetalingsperiodeType.OPPHOER,
                        regelverk = Regelverk.fraDato(opphoerFraOgMed.atDay(1)),
                    ),
                )
            } else {
                emptyList()
            }

        return perioderMedUtbetaling + perioderMedOpphoer
    }

    private fun hentRegelverkFraBeregningForPeriode(
        beregningsperioder: List<Beregningsperiode>,
        fom: YearMonth,
    ): Regelverk {
        val samsvarendeBeregningsperiode =
            beregningsperioder
                .sortedBy { it.datoFOM }
                .firstOrNull { fom >= it.datoFOM && (it.datoTOM == null || fom <= it.datoTOM) }
                ?: throw InternfeilException("Fant ingen beregningsperioder som samsvarte med avkortingsperiode $fom")

        return samsvarendeBeregningsperiode.regelverk
            ?: Regelverk.fraDato(samsvarendeBeregningsperiode.datoFOM.atDay(1))
    }

    private suspend fun hentDataForVedtak(
        behandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
        forhaandshentedeVedtaksdata: EksterneVedtaksdata? = null,
    ): VedtakData =
        coroutineScope {
            val behandling =
                behandlingService.hentDetaljertBehandling(
                    behandlingId = behandlingId,
                    brukerTokenInfo = brukerTokenInfo,
                ) ?: throw GenerellIkkeFunnetException()
            val sak =
                sakLesDao.hentSak(behandling.sak)
                    ?: throw GenerellIkkeFunnetException()

            val trygdetider =
                trygdetidKlient.hentTrygdetid(
                    behandlingId = behandlingId,
                    brukerTokenInfo = brukerTokenInfo,
                )

            when (behandling.behandlingType) {
                BehandlingType.FØRSTEGANGSBEHANDLING, BehandlingType.REVURDERING -> {
                    val vilkaarsvurdering = vilkaarsvurderingService.hentVilkaarsvurderingDto(behandling.id)
                    val vilkaarsvurderingUtfall =
                        vilkaarsvurdering?.resultat?.utfall
                            ?: throw InternfeilException(
                                "Mangler resultat av vilkårsvurdering for behandling $behandlingId",
                            )

                    val eksterneVedtaksdata =
                        if (forhaandshentedeVedtaksdata == null) {
                            hentFraBeregning(
                                behandling,
                                sak.sakType,
                                vilkaarsvurderingUtfall,
                                hentEtteroppgjoerForbehandling(behandling),
                                brukerTokenInfo,
                            )
                        } else {
                            if (forhaandshentedeVedtaksdata.vilkaarsvurderingUtfall != vilkaarsvurderingUtfall) {
                                throw VilkaarsvurderingEndretUnderveis()
                            }
                            if (forhaandshentedeVedtaksdata.behandlingsopplysninger != BehandlingsopplysningerForVedtak.fra(behandling)) {
                                throw VedtaksdataEndretUnderveis()
                            }
                            forhaandshentedeVedtaksdata
                        }

                    VedtakData(
                        detaljertBehandling = behandling,
                        vilkaarsvurdering = vilkaarsvurdering,
                        beregningOgAvkorting = eksterneVedtaksdata.beregningOgAvkorting,
                        sak = sak,
                        trygdetid = trygdetider,
                        etteroppgjoerResultat = eksterneVedtaksdata.etteroppgjoerResultat,
                    )
                }
            }
        }

    private fun hentEtteroppgjoerForbehandling(behandling: DetaljertBehandling): EtteroppgjoerForbehandling? =
        if (behandling.revurderingsaarsak == Revurderingaarsak.ETTEROPPGJOER) {
            etteroppgjorRevurderingService.hentForbehandlingForRevurdering(behandling.id)
        } else {
            null
        }

    private suspend fun hentFraBeregning(
        behandling: DetaljertBehandling,
        sakType: SakType,
        vilkaarsvurderingUtfall: VilkaarsvurderingUtfall?,
        etteroppgjoerForbehandling: EtteroppgjoerForbehandling?,
        brukerTokenInfo: BrukerTokenInfo,
    ): EksterneVedtaksdata =
        EksterneVedtaksdata(
            vilkaarsvurderingUtfall = vilkaarsvurderingUtfall,
            beregningOgAvkorting =
                hentBeregningOgAvkorting(behandling.id, sakType, vilkaarsvurderingUtfall, brukerTokenInfo),
            etteroppgjoerResultat =
                etteroppgjoerForbehandling?.let {
                    etteroppgjorRevurderingService.hentBeregnetResultatForRevurdering(behandling.id, it, brukerTokenInfo)
                },
            behandlingsopplysninger = BehandlingsopplysningerForVedtak.fra(behandling),
        )

    private suspend fun hentBeregningOgAvkorting(
        behandlingId: UUID,
        sakType: SakType,
        vilkaarsvurderingUtfall: VilkaarsvurderingUtfall?,
        brukerTokenInfo: BrukerTokenInfo,
    ): BeregningOgAvkorting? {
        if (vilkaarsvurderingUtfall != VilkaarsvurderingUtfall.OPPFYLT) {
            return null
        }
        val beregning =
            beregningKlient.hentBeregning(
                behandlingId = behandlingId,
                brukerTokenInfo = brukerTokenInfo,
            ) ?: throw GenerellIkkeFunnetException()

        val avkorting =
            if (sakType == SakType.OMSTILLINGSSTOENAD) {
                beregningKlient.hentAvkorting(
                    behandlingId = behandlingId,
                    brukerTokenInfo = brukerTokenInfo,
                )
            } else {
                null
            }

        return BeregningOgAvkorting(beregning = beregning, avkorting = avkorting)
    }

    private fun vilkaarsvurderingUtfallNonNull(vilkaarsvurderingUtfall: VilkaarsvurderingUtfall?) =
        krevIkkeNull(vilkaarsvurderingUtfall) { "Behandling mangler utfall på vilkårsvurdering" }

    // Etteroppgjør-revurderinger og automatiske behandlinger unntas, siden saksbehandler ikke kan legge inn inntekt der
    private suspend fun validerIngenManglendeInntektsaar(
        vedtakData: VedtakData,
        brukerTokenInfo: BrukerTokenInfo,
    ) {
        val behandling = vedtakData.detaljertBehandling
        val skalSjekkes =
            vedtakData.sak.sakType == SakType.OMSTILLINGSSTOENAD &&
                behandling.prosesstype == Prosesstype.MANUELL &&
                behandling.revurderingsaarsak != Revurderingaarsak.ETTEROPPGJOER &&
                vedtakData.vilkaarsvurdering?.resultat?.utfall == VilkaarsvurderingUtfall.OPPFYLT
        if (!skalSjekkes) {
            return
        }
        val manglendeInntektsaar = beregningKlient.hentManglendeInntektsaar(behandling.id, brukerTokenInfo)
        if (manglendeInntektsaar.isNotEmpty()) {
            logger.warn(
                "Behandling ${behandling.id} i sak ${behandling.sak} mangler inntekt for år $manglendeInntektsaar. " +
                    "Vedtak kan ikke opprettes eller fattes.",
            )
            throw ManglerInntektForPaakrevdeAar(manglendeInntektsaar)
        }
    }

    fun tilbakestillIkkeIverksatteVedtak(behandlingId: UUID): Vedtak? =
        vedtaksvurderingRepository.tilbakestillIkkeIverksatteVedtak(behandlingId)

    private fun Vedtak.isRegulering() =
        this.innhold is VedtakInnhold.Behandling &&
            Revurderingaarsak.REGULERING == this.innhold.revurderingAarsak
}

sealed class KanskjeAlleredeUtfoertOppdatering {
    abstract val vedtak: VedtakDto

    data class AlleredeUtfoert(
        override val vedtak: VedtakDto,
    ) : KanskjeAlleredeUtfoertOppdatering()

    data class NyOppdatering(
        val vedtakOgRapid: VedtakOgRapid,
    ) : KanskjeAlleredeUtfoertOppdatering() {
        override val vedtak: VedtakDto = vedtakOgRapid.vedtak
    }
}

class ManglerAvkortetYtelse :
    UgyldigForespoerselException(
        code = "VEDTAKSVURDERING_MANGLER_AVKORTET_YTELSE",
        detail =
            "Det må legges til inntektsavkorting selv om mottaker ikke har inntekt. Legg inn \"0\" kr i alle felter.",
    )

class ManglerInntektForPaakrevdeAar(
    manglendeInntektsaar: List<Int>,
) : UgyldigForespoerselException(
        code = "VEDTAKSVURDERING_MANGLER_INNTEKTSAAR",
        detail =
            "Det mangler forventet inntekt for ${manglendeInntektsaar.joinToString(", ")}. " +
                "Legg inn forventet inntekt i inntektsavkortingen før vedtaket kan opprettes.",
    )

class ManglerBeregningsperioder :
    UgyldigForespoerselException(
        code = "VEDTAKSVURDERING_MANGLER_BEREGNINGSPERIODER",
        detail =
            "Det mangler beregnet ytelse. Gå igjennom stegene fra beregningsgrunnlag en gang til.",
    )

class VilkaarsvurderingEndretUnderveis :
    UgyldigForespoerselException(
        code = "VILKAARSVURDERING_ENDRET_UNDERVEIS",
        detail = "Vilkårsvurderingen ble endret mens vedtaket ble oppdatert. Prøv igjen.",
    )

class VedtaksdataEndretUnderveis :
    UgyldigForespoerselException(
        code = "VEDTAKSDATA_ENDRET_UNDERVEIS",
        detail = "Behandlingen eller vedtaket ble endret mens vedtaket ble oppdatert. Prøv igjen.",
    )

class VirkningstidspunktEtterOpphoerException :
    UgyldigForespoerselException(
        code = "VIRKNINGSTIDSPUNKT_ETTER_OPPHOER",
        detail = "Virkningstidspunkt kan ikke være senere enn opphør fra og med",
    )

class VirkningstidspunktOgOpphoerFomPaaSammeDatoException :
    UgyldigForespoerselException(
        code = "VIRKNINGSTIDSPUNKT_OG_OPPHOER_FRA_OG_MED_PAA_SAMME_DATO",
        detail = "Virkningstidspunkt og opphør fra og med kan ikke være på samme dato",
    )
