package no.nav.etterlatte.modules.beregning.avkorting

import no.nav.etterlatte.funksjonsbrytere.FeatureToggle
import no.nav.etterlatte.funksjonsbrytere.FeatureToggleService
import no.nav.etterlatte.inTransactionIfNeeded
import no.nav.etterlatte.libs.common.behandling.BehandlingStatus
import no.nav.etterlatte.libs.common.behandling.BehandlingType
import no.nav.etterlatte.libs.common.behandling.DetaljertBehandling
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.behandling.virkningstidspunkt
import no.nav.etterlatte.libs.common.beregning.AvkortingDto
import no.nav.etterlatte.libs.common.beregning.AvkortingFrontendDto
import no.nav.etterlatte.libs.common.beregning.AvkortingGrunnlagLagreDto
import no.nav.etterlatte.libs.common.beregning.MaanederMedGammelSanksjonIAvkorting
import no.nav.etterlatte.libs.common.feilhaandtering.IkkeFunnetException
import no.nav.etterlatte.libs.common.feilhaandtering.IkkeTillattException
import no.nav.etterlatte.libs.common.feilhaandtering.InternfeilException
import no.nav.etterlatte.libs.common.feilhaandtering.ManglerTilgang
import no.nav.etterlatte.libs.common.feilhaandtering.UgyldigForespoerselException
import no.nav.etterlatte.libs.common.feilhaandtering.krevIkkeNull
import no.nav.etterlatte.libs.common.periode.Periode
import no.nav.etterlatte.libs.common.sak.Sak
import no.nav.etterlatte.libs.common.sak.SakId
import no.nav.etterlatte.libs.common.vedtak.VedtakType
import no.nav.etterlatte.libs.ktor.route.BehandlingTilgangsSjekk
import no.nav.etterlatte.libs.ktor.token.BrukerTokenInfo
import no.nav.etterlatte.libs.ktor.token.Saksbehandler
import no.nav.etterlatte.modules.behandling.BehandlingService
import no.nav.etterlatte.modules.behandling.BehandlingStatusService
import no.nav.etterlatte.modules.behandling.domain.Behandling.BehandlingStoetterIkkeStatusEndringException
import no.nav.etterlatte.modules.behandling.domain.TilstandException
import no.nav.etterlatte.modules.beregning.AvkortingRepositoryOperasjoner
import no.nav.etterlatte.modules.beregning.BeregningService
import no.nav.etterlatte.modules.beregning.BeregningToggles
import no.nav.etterlatte.modules.beregning.avkorting.AvkortingMapper.avkortingForFrontend
import no.nav.etterlatte.modules.beregning.avkorting.AvkortingValider.validerInntekter
import no.nav.etterlatte.modules.beregning.sanksjon.SanksjonService
import no.nav.etterlatte.modules.grunnlag.aldersovergang.AldersovergangService
import no.nav.etterlatte.modules.vedtaksvurdering.service.VedtaksvurderingService
import no.nav.etterlatte.modules.vedtaksvurdering.toVedtakSammendragDto
import org.slf4j.LoggerFactory
import java.time.Month
import java.time.YearMonth
import java.util.UUID

enum class InntektToggles(
    private val toggle: String,
) : FeatureToggle {
    INNTEKT_NESTE_AAR("legge-inn-flere-inntekter"),
    TILLAT_REVURDERE_BEHANDLING_I_ET_AR_SOM_ALLEREDE_HAR_ETTEROPPGJOR("revurdere-behandling-i-et-ar-som-allerede-har-et-etteroppgjor"),
    ;

    override fun key(): String = toggle
}

class AvkortingService(
    private val behandlingService: BehandlingService,
    private val avkortingRepository: AvkortingRepositoryOperasjoner,
    private val beregningService: BeregningService,
    private val sanksjonService: SanksjonService,
    private val aldersovergangService: AldersovergangService,
    private val vedtaksvurderingService: VedtaksvurderingService,
    private val avkortingReparerAarsoppgjoeret: AvkortingReparerAarsoppgjoeret,
    private val featureToggleService: FeatureToggleService,
    private val behandlingStatusService: BehandlingStatusService,
    private val behandlingTilgangsSjekk: BehandlingTilgangsSjekk,
) {
    private val logger = LoggerFactory.getLogger(this::class.java)

    fun manglendeInntektsaar(
        behandlingId: UUID,
        avkortingSomSjekkes: Avkorting? = null,
        brukerTokenInfo: BrukerTokenInfo,
    ): List<Int> {
        val behandling =
            inTransactionIfNeeded { behandlingService.hentDetaljertBehandling(behandlingId, brukerTokenInfo) }
                ?: throw InternfeilException("Klarte ikke hente behandling med behandlingId=$behandlingId")
        val avkorting = avkortingSomSjekkes ?: hentAvkorting(behandlingId)
        val beregning = beregningService.hentBeregningNonnull(behandlingId)
        val aarMedAvkorting =
            avkorting
                ?.aarsoppgjoer
                .orEmpty()
                .map { it.aar }
                .toSet()
        val skalKreveInntektNesteAar =
            featureToggleService.isEnabled(
                toggleId = InntektToggles.INNTEKT_NESTE_AAR,
                defaultValue = true,
            )
        val paakrevdeAar =
            AvkortingValider
                .paakrevdeInntekterForBeregningAvAvkorting(
                    avkorting = avkorting ?: Avkorting(),
                    beregning = beregning,
                    behandlingType = behandling.behandlingType,
                    sanksjoner = sanksjonService.hentSanksjon(behandlingId),
                    krevInntektForNesteAar = skalKreveInntektNesteAar,
                    opphoerFom = behandling.opphoerFraOgMed,
                ).toSet()
        // Hvis vi har en eksisterende avkorting der den første inntekten ikke gjelder fra januar, og vi har
        // i denne behandlingen som er før den første virk vi allerede har på årsoppgjør må vi også kreve det
        // året som en ny inntekt
        val tidligsteInntektFom =
            avkorting
                ?.aarsoppgjoer
                .orEmpty()
                .minByOrNull { it.fom }
                ?.fom
        val ekstraAar =
            if (tidligsteInntektFom != null && tidligsteInntektFom.month != Month.JANUARY &&
                tidligsteInntektFom > behandling.virkningstidspunkt!!.dato
            ) {
                tidligsteInntektFom.year
            } else {
                null
            }
        val manglendeAar = paakrevdeAar - aarMedAvkorting
        val alleAarMedBehovForNyInntekt = manglendeAar.toList() + ekstraAar
        return alleAarMedBehovForNyInntekt.filterNotNull().sorted()
    }

    suspend fun hentOpprettEllerReberegnAvkorting(
        behandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
    ): AvkortingFrontendDto? {
        logger.info("Henter avkorting for behandlingId=$behandlingId")
        val behandling =
            inTransactionIfNeeded { behandlingService.hentDetaljertBehandling(behandlingId, brukerTokenInfo) }
                ?: throw InternfeilException("Klarte ikke hente behandling med behandlingId=$behandlingId")
        val eksisterendeAvkorting = hentAvkorting(behandlingId)
        val forrigeAvkorting =
            when (behandling.behandlingType) {
                BehandlingType.FØRSTEGANGSBEHANDLING -> {
                    null
                }

                BehandlingType.REVURDERING -> {
                    hentAvkortingForrigeBehandling(
                        behandling,
                        behandling.virkningstidspunkt().dato,
                    )
                }
            }
        if (eksisterendeAvkorting == null && forrigeAvkorting == null) {
            return null
        }
        val manglendeInntektsaar =
            manglendeInntektsaar(
                behandlingId = behandlingId,
                avkortingSomSjekkes = eksisterendeAvkorting ?: forrigeAvkorting,
                brukerTokenInfo = brukerTokenInfo,
            )
        if (manglendeInntektsaar.isNotEmpty()) {
            logger.info(
                "Vi har en omsstillingsstønad ${behandling.behandlingType} som mangler " +
                    "inntekt påkrevd(e) år: $manglendeInntektsaar i sak=${behandling.sak}, " +
                    "behandlingId=${behandling.id}.",
            )
            val avkorting =
                krevIkkeNull(eksisterendeAvkorting ?: forrigeAvkorting) {
                    "Både eksisterende og forrige avkorting er null, men da skulle vi returnert null fra metoden"
                }
            val avkortingFrontend = avkortingForFrontend(avkorting, behandling, forrigeAvkorting)
            // Selv om vi ikke reberegner avkortingen må vi lagre ned en kopi slik at vi tar med oss det kopierte
            // når vi legger inn grunnlag senere i behandlingen.
            if (eksisterendeAvkorting == null) {
                avkortingRepository.lagreAvkorting(
                    behandlingId,
                    behandling.sak,
                    avkorting.kopierAvkorting(opphoerFom = behandling.opphoerFraOgMed, nullstillAvkortetYtelse = true),
                )
            }
            return avkortingFrontend
        }

        val beregnetAvkorting =
            if (behandling.status == BehandlingStatus.BEREGNET && eksisterendeAvkorting != null) {
                reberegnAvkorting(
                    behandling,
                    eksisterendeAvkorting,
                    brukerTokenInfo,
                )
            } else if (eksisterendeAvkorting == null && forrigeAvkorting != null) {
                kopierOgReberegnAvkorting(behandling, forrigeAvkorting, brukerTokenInfo)
            } else if (eksisterendeAvkorting != null) {
                return avkortingForFrontend(eksisterendeAvkorting, behandling, forrigeAvkorting)
            } else {
                throw InternfeilException(
                    "Vi mangler både avkorting og eksisterende avkorting, som allerede er " +
                        "sjekket. Dette burde ikke skje. BehandlingId=${behandling.id}",
                )
            }
        val avkortingFrontend = avkortingForFrontend(beregnetAvkorting, behandling, forrigeAvkorting)
        lagreAvkortingOgSettStatus(behandling, beregnetAvkorting, brukerTokenInfo)
        return avkortingFrontend
    }

    fun hentAvkorting(behandlingId: UUID) = avkortingRepository.hentAvkorting(behandlingId)

    fun hentFullfoertAvkorting(
        behandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
    ): AvkortingDto {
        val behandling =
            inTransactionIfNeeded { behandlingService.hentDetaljertBehandling(behandlingId, brukerTokenInfo) }
                ?: throw InternfeilException("Klarte ikke hente behandling med behandlingId=$behandlingId")
        val avkorting =
            avkortingRepository.hentAvkorting(behandlingId)
                ?: throw AvkortingFinnesIkkeException(behandlingId)
        return avkorting.toDto(behandling.virkningstidspunkt().dato)
    }

    suspend fun beregnAvkortingMedNyeGrunnlag(
        behandlingId: UUID,
        nyeGrunnlag: List<AvkortingGrunnlagLagreDto>,
        brukerTokenInfo: BrukerTokenInfo,
    ): AvkortingFrontendDto {
        tilstandssjekk(behandlingId, brukerTokenInfo)
        val behandling =
            inTransactionIfNeeded { behandlingService.hentDetaljertBehandling(behandlingId, brukerTokenInfo) }
                ?: throw InternfeilException("Klarte ikke hente behandling med behandlingId=$behandlingId")
        val eksisterendeAvkorting = avkortingRepository.hentAvkorting(behandlingId)

        if (eksisterendeAvkorting == null && behandling.behandlingType == BehandlingType.REVURDERING) {
            throw InternfeilException(
                "Prøver å reberegne en avkorting i en revurdering, der det ikke " +
                    "finnes en avkorting for revurderingen. Dette betyr at kopiering av forrige avkorting har " +
                    "feilet. Stopper beregningen slik at vi ikke lager behandlinger med hull i " +
                    "avkortingsgrunnlag. behandlingId=${behandling.id}, sakId=${behandling.sak}",
            )
        }
        // Sjekken over garanterer at vi får en ny tom avkorting kun i førstegangsbehandling
        val avkorting = eksisterendeAvkorting ?: Avkorting()
        val beregning = beregningService.hentBeregningNonnull(behandlingId)
        val skalKreveInntektNesteAar =
            featureToggleService.isEnabled(
                toggleId = InntektToggles.INNTEKT_NESTE_AAR,
                defaultValue = true,
            )
        val tillatRevurderingBehandlingMedFerdigstiltEtteroppgjor =
            featureToggleService.isEnabled(
                toggleId = InntektToggles.TILLAT_REVURDERE_BEHANDLING_I_ET_AR_SOM_ALLEREDE_HAR_ETTEROPPGJOR,
                defaultValue = false,
            )
        val sanksjoner = sanksjonService.hentSanksjon(behandlingId)
        val innvilgedePerioder =
            inTransactionIfNeeded { vedtaksvurderingService.hentInnvilgedePerioder(behandling.sak) }
        // hent siste periode, hvis den har en slutt (har en tom satt), legg til 1 måned for å få den neste perioden (som da er opphørt)
        val eksisterendeOpphoerFom =
            innvilgedePerioder
                .maxByOrNull { it.periode.fom }
                ?.periode
                ?.tom
                ?.plusMonths(1)

        validerInntekter(
            behandling,
            beregning,
            avkorting,
            nyeGrunnlag,
            sanksjoner,
            skalKreveInntektNesteAar,
            eksisterendeOpphoerFom,
            tillatRevurderingBehandlingMedFerdigstiltEtteroppgjor = tillatRevurderingBehandlingMedFerdigstiltEtteroppgjor,
        )
        val aldersovergangMaaned =
            when (behandling.opphoerFraOgMed) {
                null -> {
                    val aldersovergang =
                        aldersovergangService.aldersovergangMaaned(behandling.sak, behandling.sakType)
                            ?: throw InternfeilException(
                                "Mangler måned for aldersovergang for sakId=${behandling.sak} sakType=${behandling.sakType}",
                            )
                    when (aldersovergang.year) {
                        in nyeGrunnlag.map { it.fom.year } -> aldersovergang
                        else -> null
                    }
                }

                else -> {
                    null
                }
            }
        // liste av nye grunnlag, hvert element er for et konkret år
        // + måned bruker har aldersovergang (hvis de har det)
        val oppdatert =
            avkorting.beregnAvkortingMedNyeGrunnlag(
                nyttGrunnlag = nyeGrunnlag,
                bruker = brukerTokenInfo,
                beregning = beregning,
                sanksjoner = sanksjoner,
                opphoerFom = behandling.opphoerFraOgMed,
                aldersovergang = aldersovergangMaaned,
                brukNyeReglerAvkorting =
                    featureToggleService.isEnabled(
                        BeregningToggles.BEREGNING_BRUK_NYE_BEREGNINGSREGLER,
                        false,
                    ),
                tillatRevurderingBehandlingMedFerdigstiltEtteroppgjor = tillatRevurderingBehandlingMedFerdigstiltEtteroppgjor,
            )

        val avkortingFrontend =
            if (behandling.behandlingType == BehandlingType.FØRSTEGANGSBEHANDLING) {
                avkortingForFrontend(oppdatert, behandling)
            } else {
                val forrigeAvkorting =
                    hentAvkortingForrigeBehandling(
                        behandling,
                        behandling.virkningstidspunkt().dato,
                    )
                avkortingForFrontend(
                    oppdatert,
                    behandling,
                    forrigeAvkorting,
                )
            }

        lagreAvkortingOgSettStatus(behandling, oppdatert, brukerTokenInfo)
        return avkortingFrontend
    }

    fun slettAvkorting(behandlingId: UUID) = avkortingRepository.slettForBehandling(behandlingId)

    /*
     * Brukes ved omregning
     */
    suspend fun kopierAvkorting(
        behandlingId: UUID,
        forrigeBehandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
    ): Avkorting {
        tilstandssjekk(behandlingId, brukerTokenInfo)
        logger.info("Kopierer avkorting fra forrige behandling med behandlingId=$forrigeBehandlingId")
        val behandling =
            inTransactionIfNeeded { behandlingService.hentDetaljertBehandling(behandlingId, brukerTokenInfo) }
                ?: throw InternfeilException("Klarte ikke hente behandling med behandlingId=$behandlingId")
        sjekkSammeSak(behandling, forrigeBehandlingId)

        val forrigeAvkorting = hentForrigeAvkorting(forrigeBehandlingId)
        val virkIBehandling =
            behandling.virkningstidspunkt?.dato ?: throw UgyldigForespoerselException(
                "MANGLER_VIRKNINGSTIDSPUNKT",
                "Mangler virkningstidspunkt i behandling vi skal omregne i, behandlingId=${behandling.id}, sakId=${behandling.sak.sakId}",
            )
        if (forrigeAvkorting.aarsoppgjoer.none { it.aar == virkIBehandling.year }) {
            throw UgyldigForespoerselException(
                "MANGLER_AVKORTING_FOR_AAR",
                "Behandling med id=$behandlingId prøver å omregne fra en forrige avkorting i behandling med " +
                    "id=$forrigeBehandlingId, som ikke har et årsoppgjør for omregningsdatoen $virkIBehandling. " +
                    "Dette vil ikke gå. SakId=${behandling.sak.sakId}",
            )
        }
        val avkorting = kopierOgReberegnAvkorting(behandling, forrigeAvkorting, brukerTokenInfo)
        lagreAvkortingOgSettStatus(behandling, avkorting, brukerTokenInfo)
        return avkorting
    }

    private suspend fun kopierOgReberegnAvkorting(
        behandling: DetaljertBehandling,
        forrigeAvkorting: Avkorting,
        brukerTokenInfo: BrukerTokenInfo,
    ): Avkorting {
        val opphoerFraOgMed = behandling.opphoerFraOgMed
        val kopiertAvkorting = forrigeAvkorting.kopierAvkorting(opphoerFraOgMed)

        return reberegnAvkorting(
            behandling = behandling,
            eksisterendeAvkorting = kopiertAvkorting,
            brukerTokenInfo = brukerTokenInfo,
        )
    }

    private fun avkortingMedOppdatertAarsoppgjoerFraForbehandling(
        forbehandlingId: UUID,
        kopiertAvkorting: Avkorting,
    ): Avkorting {
        val avkortingFraForbehandling =
            avkortingRepository.hentAvkorting(forbehandlingId)
                ?: throw InternfeilException("Mangler avkorting fra etteroppgjør forbehandling")
        val kopiertAarsoppgjoerFraForbehandling = avkortingFraForbehandling.kopierAvkorting().aarsoppgjoer.single()
        val avkortingMedErstattetAarsoppgjoer =
            kopiertAvkorting.erstattAarsoppgjoer(kopiertAarsoppgjoerFraForbehandling)

        if (kopiertAvkorting.aarsoppgjoer == avkortingMedErstattetAarsoppgjoer.aarsoppgjoer) {
            throw InternfeilException("Årsoppgjør ble ikke oppdatert med årsoppgjør fra etteroppgjør forbehandling")
        }

        return avkortingMedErstattetAarsoppgjoer
    }

    private suspend fun reberegnAvkorting(
        behandling: DetaljertBehandling,
        eksisterendeAvkorting: Avkorting,
        brukerTokenInfo: BrukerTokenInfo,
    ): Avkorting {
        tilstandssjekk(behandling.id, brukerTokenInfo)
        val beregning = beregningService.hentBeregningNonnull(behandling.id)
        val sanksjoner = sanksjonService.hentSanksjon(behandling.id)
        val avkorting =
            when (behandling.revurderingsaarsak) {
                Revurderingaarsak.ETTEROPPGJOER -> {
                    val forbehandlingId =
                        behandling.relatertBehandlingId
                            ?: throw InternfeilException(
                                "Mangler relatertBehandlingId for revurdering etteroppgjør, " +
                                    "i behandling med id=${behandling.id} i sak=${behandling.sak}",
                            )

                    avkortingMedOppdatertAarsoppgjoerFraForbehandling(forbehandlingId, eksisterendeAvkorting)
                }

                else -> {
                    eksisterendeAvkorting
                }
            }
        return avkorting.beregnAvkorting(
            behandling.virkningstidspunkt().dato,
            beregning,
            sanksjoner,
            behandling.opphoerFraOgMed,
            featureToggleService.isEnabled(
                BeregningToggles.BEREGNING_BRUK_NYE_BEREGNINGSREGLER,
                false,
            ),
        )
    }

    private fun lagreAvkortingOgSettStatus(
        behandling: DetaljertBehandling,
        avkorting: Avkorting,
        brukerTokenInfo: BrukerTokenInfo,
    ) {
        inTransactionIfNeeded {
            behandlingStatusService.settAvkortet(behandling.id, brukerTokenInfo, dryRun = false)
            avkortingRepository.lagreAvkorting(behandling.id, behandling.sak, avkorting)
        }
    }

    private fun hentAvkortingNonNull(behandlingId: UUID) =
        avkortingRepository.hentAvkorting(behandlingId)
            ?: throw AvkortingFinnesIkkeException(behandlingId)

    fun hentAvkortingForrigeBehandling(
        behandling: DetaljertBehandling,
        virkningstidspunkt: YearMonth,
    ): Avkorting {
        val alleVedtak =
            inTransactionIfNeeded { vedtaksvurderingService.hentIverksatteVedtakISak(behandling.sak).map { it.toVedtakSammendragDto() } }
        val forrigeVedtak =
            alleVedtak
                .filter {
                    it.vedtakType != VedtakType.OPPHOER // Opphør har ikke avkorting
                }.maxBy {
                    it.datoAttestert ?: throw InternfeilException("Iverksatt vedtak mangler dato attestert")
                }
        val forrigeAvkorting = hentForrigeAvkorting(forrigeVedtak.behandlingId)

        if (behandling.status == BehandlingStatus.IVERKSATT) {
            return forrigeAvkorting
        }
        val innvilgedePerioder =
            inTransactionIfNeeded { vedtaksvurderingService.hentInnvilgedePerioder(behandling.sak).map { it.tilDto() } }
        // hent siste periode, hvis den har en slutt (har en tom satt), legg til 1 måned for å få den neste perioden (som da er opphørt)
        val eksisterendeOpphoerFom =
            innvilgedePerioder
                .maxByOrNull { it.periode.fom }
                ?.periode
                ?.tom
                ?.plusMonths(1)

        sjekkAtNyttAarMedInntektStarterVedStart(forrigeAvkorting, virkningstidspunkt, eksisterendeOpphoerFom)

        return avkortingReparerAarsoppgjoeret.hentAvkortingMedReparertAarsoppgjoer(
            forrigeAvkorting,
            alleVedtak,
            innvilgedePerioder,
        )
    }

    fun hentAvkortingMedReparertAarsoppgjoer(
        sakId: SakId,
        behandlingId: UUID,
        brukerTokenInfo: BrukerTokenInfo,
    ): Avkorting {
        val alleVedtak =
            inTransactionIfNeeded { vedtaksvurderingService.hentIverksatteVedtakISak(sakId).map { it.toVedtakSammendragDto() } }
        val avkorting = hentAvkortingNonNull(behandlingId)
        val innvilgedePerioder = inTransactionIfNeeded { vedtaksvurderingService.hentInnvilgedePerioder(sakId).map { it.tilDto() } }
        return avkortingReparerAarsoppgjoeret.hentAvkortingMedReparertAarsoppgjoer(
            avkorting = avkorting,
            innvilgedePerioder = innvilgedePerioder,
            iverksatteVedtakPaaSak = alleVedtak,
        )
    }

    fun hentForrigeAvkorting(forrigeBehandlingId: UUID): Avkorting =
        avkortingRepository.hentAvkorting(forrigeBehandlingId)
            ?: throw TidligereAvkortingFinnesIkkeException(forrigeBehandlingId)

    suspend fun tilstandssjekk(
        behandlingId: UUID,
        bruker: BrukerTokenInfo,
    ) {
        if (bruker is Saksbehandler && !behandlingTilgangsSjekk.harTilgangTilBehandling(behandlingId, true, bruker)) {
            throw ManglerTilgang()
        }
        try {
            inTransactionIfNeeded {
                behandlingStatusService.settAvkortet(behandlingId, bruker, dryRun = true)
            }
        } catch (e: Exception) {
            throw when (e) {
                is TilstandException.UgyldigTilstand,
                is TilstandException.IkkeFyltUt,
                is TilstandException.KanIkkeRedigere,
                is BehandlingStoetterIkkeStatusEndringException,
                -> AvkortingBehandlingFeilStatus(behandlingId, e)

                else -> e
            }
        }
    }

    /**
     * start = januar i normale tilfeller
     * hvis saken er opphørt og skal startes på nytt kan virk være senere i året
     */
    private fun sjekkAtNyttAarMedInntektStarterVedStart(
        avkorting: Avkorting,
        virkningstidspunkt: YearMonth,
        eksisterendeOpphoerFom: YearMonth?,
    ) {
        val sisteAarsoppgjoer = avkorting.aarsoppgjoer.maxByOrNull { it.aar }
        val virkErINyttAar =
            sisteAarsoppgjoer
                ?.aar
                ?.let { sisteAar -> sisteAar < virkningstidspunkt.year } ?: false

        if (virkErINyttAar) {
            if (!(
                    virkningstidspunkt ==
                        YearMonth.of(
                            virkningstidspunkt.year,
                            1,
                        ) || (eksisterendeOpphoerFom != null && virkningstidspunkt > eksisterendeOpphoerFom)
                )
            ) {
                throw NyeAarMedInntektMaaStarteIJanuar()
            }
        }
    }

    fun harAvkortingMedSanksjonGamleRegler(
        behandlingId: UUID,
        inntektsaar: Int,
        brukerTokenInfo: BrukerTokenInfo,
    ): MaanederMedGammelSanksjonIAvkorting {
        val avkorting =
            avkortingRepository.hentAvkorting(behandlingId) ?: throw AvkortingFinnesIkkeException(behandlingId)
        val aarsoppgjoerInntektsaarEksisterende =
            avkorting.aarsoppgjoer.singleOrNull { it.aar == inntektsaar }
        val aarsoppgjoerInntektsaar =
            if (aarsoppgjoerInntektsaarEksisterende == null) {
                val behandling =
                    inTransactionIfNeeded { behandlingService.hentDetaljertBehandling(behandlingId, brukerTokenInfo) }
                        ?: throw InternfeilException("Klarte ikke hente behandling med behandlingId=$behandlingId")
                val alleVedtak =
                    inTransactionIfNeeded {
                        vedtaksvurderingService
                            .hentIverksatteVedtakISak(
                                behandling.sak,
                            ).map { it.toVedtakSammendragDto() }
                    }
                val innvilgedePerioder =
                    inTransactionIfNeeded { vedtaksvurderingService.hentInnvilgedePerioder(behandling.sak).map { it.tilDto() } }
                avkortingReparerAarsoppgjoeret
                    .hentAvkortingMedReparertAarsoppgjoer(
                        avkorting = avkorting,
                        iverksatteVedtakPaaSak = alleVedtak,
                        innvilgedePerioder = innvilgedePerioder,
                    ).aarsoppgjoer
                    .singleOrNull { it.aar == inntektsaar } ?: throw UgyldigForespoerselException(
                    "MANGLER_AVKORTING_INNTEKTSAAR",
                    "Det er ingen avkorting for $inntektsaar i behandling med id $behandlingId",
                )
            } else {
                aarsoppgjoerInntektsaarEksisterende
            }
        val maaneder =
            aarsoppgjoerInntektsaar.avkortetYtelse
                .filter { it.sanksjon != null && it.ytelseFoerAvkorting > 0 }
                .flatMap { maanederIPeriodeInnenforAaret(it.periode) }
        return MaanederMedGammelSanksjonIAvkorting(
            harGammelBeregningMedSanksjon = maaneder.isNotEmpty(),
            maanederMedGammelBeregning = maaneder,
        )
    }

    private fun maanederIPeriodeInnenforAaret(periode: Periode): Iterable<YearMonth> {
        val tom = periode.tom ?: YearMonth.of(periode.fom.year, Month.DECEMBER)
        return (periode.fom.month.value..tom.month.value).map {
            YearMonth.of(periode.fom.year, it)
        }
    }

    private fun hentSak(behandlingId: UUID): Sak =
        behandlingService.hentBehandling(behandlingId)?.sak
            ?: throw InternfeilException("Behandling $behandlingId har ingen sak")

    private fun sjekkSammeSak(
        behandling1: DetaljertBehandling,
        behandling2Id: UUID,
    ) {
        val sakForForrigeBehandling = (behandlingService.hentBehandling(behandling2Id)?.sak
            ?: throw InternfeilException("Behandling $behandling2Id har ingen sak"))
        inTransactionIfNeeded {
            if ((sakForForrigeBehandling).id != behandling1.sak) {
                throw UgyldigForespoerselException(
                    "BEHANDLINGER_I_ULIKE_SAKER",
                    "Behandling ${behandling1.id} og $behandling2Id hører til forskjellige saker",
                )
            }
        }
    }
}

class AvkortingFinnesIkkeException(
    behandlingId: UUID,
) : IkkeFunnetException(
        code = "AVKORTING_IKKE_FUNNET",
        detail = "Uthenting av avkorting for behandling $behandlingId finnes ikke",
    )

class TidligereAvkortingFinnesIkkeException(
    behandlingId: UUID,
) : IkkeFunnetException(
        code = "TIDLIGERE_AVKORTING_IKKE_FUNNET",
        detail = "Fant ikke avkorting for tidligere behandling $behandlingId",
    )

class AvkortingBehandlingFeilStatus(
    behandlingId: UUID,
    cause: Throwable,
) : IkkeTillattException(
        code = "BEHANDLING_FEIL_STATUS_FOR_AVKORTING",
        detail = "Kan ikke avkorte da behandling med id=$behandlingId har feil status",
        cause = cause,
    )

object AvkortingMapper {
    fun avkortingForFrontend(
        avkorting: Avkorting,
        behandling: DetaljertBehandling,
        forrigeAvkorting: Avkorting? = null,
    ): AvkortingFrontendDto {
        val virkningstidspunkt = behandling.virkningstidspunkt().dato
        val redigerbareInntekter =
            if (behandling.behandlingType == BehandlingType.FØRSTEGANGSBEHANDLING) {
                // vi kan avkorte alle
                avkorting.aarsoppgjoer.map {
                    (it as? AarsoppgjoerLoepende)
                        ?.inntektsavkorting
                        ?.singleOrNull()
                        ?.grunnlag
                        ?.toDto()
                        ?: throw InternfeilException(
                            "Har en førstegangsbehandling med avkorting som har mangler " +
                                "årsoppgjør med forventet inntekt, eller har flere inntekter lagt " +
                                "inn i samme årsoppgjør. behandlingId=${behandling.id}",
                        )
                }
            } else {
                listOfNotNull(
                    avkorting.aarsoppgjoer
                        .singleOrNull { it.aar == virkningstidspunkt.year }
                        ?.let {
                            when (it) {
                                is AarsoppgjoerLoepende -> it
                                else -> null
                            }
                        }?.inntektsavkorting
                        ?.singleOrNull {
                            it.grunnlag.periode.fom == virkningstidspunkt
                        }?.grunnlag
                        ?.toDto(),
                )
            }
        val dto = avkorting.toDto(virkningstidspunkt)

        return AvkortingFrontendDto(
            redigerbareInntekter = redigerbareInntekter,
            avkortingGrunnlag = dto.avkortingGrunnlag.sortedByDescending { it.fom },
            avkortetYtelse = dto.avkortetYtelse,
            tidligereAvkortetYtelse =
                if (forrigeAvkorting != null && behandling.status != BehandlingStatus.IVERKSATT) {
                    forrigeAvkorting.aarsoppgjoer
                        .flatMap { it.avkortetYtelse }
                        .map { it.toDto() }
                } else {
                    emptyList()
                },
        )
    }
}
