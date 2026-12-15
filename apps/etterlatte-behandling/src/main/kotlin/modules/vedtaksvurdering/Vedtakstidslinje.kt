package no.nav.etterlatte.modules.vedtaksvurdering

import no.nav.etterlatte.libs.common.behandling.RevurderingInfo
import no.nav.etterlatte.libs.common.behandling.Revurderingaarsak
import no.nav.etterlatte.libs.common.feilhaandtering.InternfeilException
import no.nav.etterlatte.libs.common.feilhaandtering.UgyldigForespoerselException
import no.nav.etterlatte.libs.common.objectMapper
import no.nav.etterlatte.libs.common.revurdering.TreAarsOpphoerKonflikt
import no.nav.etterlatte.libs.common.vedtak.InnvilgetPeriodeDto
import no.nav.etterlatte.libs.common.vedtak.Periode
import no.nav.etterlatte.libs.common.vedtak.Utbetalingsperiode
import no.nav.etterlatte.libs.common.vedtak.VedtakStatus
import no.nav.etterlatte.libs.common.vedtak.VedtakType
import java.time.LocalDate
import java.time.YearMonth

class Vedtakstidslinje(
    vedtak: List<Vedtak>,
) {
    private val sakType = vedtak.firstOrNull()?.sakType

    private val attesterteBehandlingVedtak =
        vedtak
            .filter { it.innhold is VedtakInnhold.Behandling }
            .filter { it.attestasjon != null }

    private val iverksatteBehandlingVedtak =
        attesterteBehandlingVedtak
            .filter { it.status == VedtakStatus.IVERKSATT }

    fun finnTreAarsOpphoerKonflikt(opphoersmaaned: YearMonth): TreAarsOpphoerKonflikt? {
        val forlengelser =
            iverksatteBehandlingVedtak
                .filter { it.type == VedtakType.INNVILGELSE }
                .mapNotNull { vedtak ->
                    val innhold = vedtak.innhold as VedtakInnhold.Behandling
                    if (innhold.revurderingAarsak != Revurderingaarsak.FORLENGET_OMS) return@mapNotNull null

                    vedtak.id to forlengelsesperiode(vedtak, innhold)
                }.toMap()
        if (forlengelser.isEmpty()) return null

        val vedtakSomPaavirkerRetten =
            iverksatteBehandlingVedtak
                .filter { it.type in setOf(VedtakType.INNVILGELSE, VedtakType.ENDRING, VedtakType.OPPHOER) }
                .sortedByDescending { it.attestasjon!!.tidspunkt }

        fun harGjeldendeForlengelse(maaned: YearMonth): Boolean {
            val gjeldende = vedtakSomPaavirkerRetten.firstOrNull { it.virkningstidspunkt <= maaned } ?: return false
            if (gjeldende.type == VedtakType.OPPHOER || gjeldende.opphoerFraOgMed?.let { it <= maaned } == true) return false

            val rett =
                vedtakSomPaavirkerRetten.firstOrNull {
                    it.virkningstidspunkt <= maaned && it.type != VedtakType.ENDRING
                }
            val periode = forlengelser[rett?.id] ?: return false
            return maaned in periode.fom..periode.tom
        }

        if (harGjeldendeForlengelse(opphoersmaaned)) return TreAarsOpphoerKonflikt.FORLENGET_OMS_DEKKER_OPPHOERSMAANED

        val senereStartmaaneder = forlengelser.values.map { it.fom } + vedtakSomPaavirkerRetten.map { it.virkningstidspunkt }
        return if (senereStartmaaneder.any { it > opphoersmaaned && harGjeldendeForlengelse(it) }) {
            TreAarsOpphoerKonflikt.FORLENGET_OMS_STARTER_ETTER_OPPHOERSMAANED
        } else {
            null
        }
    }

    private fun forlengelsesperiode(
        vedtak: Vedtak,
        innhold: VedtakInnhold.Behandling,
    ): RevurderingInfo.ForlengetOms =
        objectMapper.treeToValue(innhold.revurderingInfo, RevurderingInfo::class.java) as? RevurderingInfo.ForlengetOms
            ?: throw InternfeilException("Mangler periode for innvilget forlenget OMS [vedtakId=${vedtak.id}]")

    fun harLoependeVedtakForTreAarsOpphoer(dato: LocalDate): LoependeYtelse =
        harLoependeVedtakPaaEllerEtter(
            dato,
            attesterteBehandlingVedtak.filterNot { vedtak ->
                val aarsak = (vedtak.innhold as VedtakInnhold.Behandling).revurderingAarsak
                aarsak == Revurderingaarsak.FORLENGET_OMS &&
                    (vedtak.status != VedtakStatus.IVERKSATT || vedtak.type == VedtakType.AVSLAG)
            },
        )

    fun harLoependeVedtakPaaEllerEtter(dato: LocalDate): LoependeYtelse = harLoependeVedtakPaaEllerEtter(dato, attesterteBehandlingVedtak)

    private fun harLoependeVedtakPaaEllerEtter(
        dato: LocalDate,
        attesterteVedtakForOppslag: List<Vedtak>,
    ): LoependeYtelse {
        val erUnderSamordning =
            attesterteVedtakForOppslag.any { listOf(VedtakStatus.TIL_SAMORDNING, VedtakStatus.SAMORDNET).contains(it.status) }

        val iverksatteVedtakForOppslag = attesterteVedtakForOppslag.filter { it.status == VedtakStatus.IVERKSATT }
        if (iverksatteVedtakForOppslag.isEmpty()) return LoependeYtelse(false, erUnderSamordning, dato, sakType)

        val foersteMuligeVedtaksdag = maxOf(dato, iverksatteVedtakForOppslag.minOf { it.virkningstidspunkt }.atDay(1))
        val senesteVedtakPaaDato = hentSenesteVedtakSomKanLoepePaaDato(dato, foersteMuligeVedtaksdag, iverksatteVedtakForOppslag)
        val erLoepende = senesteVedtakPaaDato?.type in listOf(VedtakType.INNVILGELSE, VedtakType.ENDRING)
        return LoependeYtelse(
            erLoepende = erLoepende,
            underSamordning = erUnderSamordning,
            dato = if (erLoepende) foersteMuligeVedtaksdag else dato,
            sakType = sakType,
            behandlingId = if (erLoepende) senesteVedtakPaaDato!!.behandlingId else null,
            sisteLoependeBehandlingId =
                if (erLoepende) {
                    sammenstill(YearMonth.from(dato), attesterteVedtakForOppslag)
                        .filter { it.type != VedtakType.OPPHOER }
                        .maxByOrNull { it.attestasjon?.tidspunkt!! }
                        ?.behandlingId
                } else {
                    null
                },
        )
    }

    /**
     * Oppretter en kontinuerlig, "gjeldende" tidslinje med vedtak og underliggende perioder.
     * Returnerer en liste av de vedtakene som er gjeldenede på eller etter fomDato.
     */
    fun sammenstill(fomDato: YearMonth): List<Vedtak> = sammenstill(fomDato, attesterteBehandlingVedtak)

    private fun sammenstill(
        fomDato: YearMonth,
        attesterteVedtak: List<Vedtak>,
    ): List<Vedtak> {
        val vedtakByVirkningsdato = mutableMapOf<Periode, Vedtak>()
        var currentVirkningstidspunkt: YearMonth? = null

        for (currentVedtak in attesterteVedtak
            .filter { it.attestasjon != null }
            .sortedByDescending { it.attestasjon!!.tidspunkt }) {
            with(currentVedtak) {
                if (currentVirkningstidspunkt?.isAfter(virkningstidspunkt) != false) {
                    val periode = Periode(virkningstidspunkt, currentVirkningstidspunkt?.minusMonths(1))
                    vedtakByVirkningsdato[periode] = currentVedtak
                    currentVirkningstidspunkt = virkningstidspunkt
                }
            }
        }

        return vedtakByVirkningsdato
            .filter { (periode, _) -> periode.tom == null || periode.tom == fomDato || periode.tom!!.isAfter(fomDato) }
            .map { (periode, vedtak) -> vedtak.kopier(periode) }
            .sortedBy { it.virkningstidspunkt }
    }

    fun innvilgedePerioder(): List<InnvilgetPeriode> {
        if (attesterteBehandlingVedtak.isEmpty()) {
            return emptyList()
        }
        val foersteVirk = attesterteBehandlingVedtak.minOf { it.virkningstidspunkt }
        val sammenstilt = sammenstill(foersteVirk)
        if (sammenstilt.size == 1) {
            // Håndter special case
            val vedtak = sammenstilt.single()
            if (vedtak.virkningstidspunkt == vedtak.opphoerFraOgMed) {
                // Vi har ingen innvilget periode, hvis det eneste vedtaket vi har i tidslinjen er opphør fra start
                return emptyList()
            }
            return listOf(
                InnvilgetPeriode(Periode(vedtak.virkningstidspunkt, vedtak.opphoerFraOgMed?.minusMonths(1)), vedtak = listOf(vedtak)),
            )
        }

        // Enhver overgang mellom vedtak betyr at vi kan potensielt hoppe ut av en innvilget periode
        val innvilgedePerioder = mutableListOf<InnvilgetPeriode>()
        var startPaaEksisterendePeriode: Vedtak? = null
        val vedtakMedIPerioden = mutableListOf<Vedtak>()

        val naavaerendeOgNesteVedtakListe = sammenstilt.zipWithNext()
        naavaerendeOgNesteVedtakListe.forEach { (naavaerendeVedtak, nesteVedtak) ->
            // Hvis vi ikke har en åpen periode, start med nåværende vedtak
            if (startPaaEksisterendePeriode == null) {
                startPaaEksisterendePeriode = naavaerendeVedtak
            }

            // Det kan være en periode uten ytelse mellom nåværende vedtak sin periode, og neste vedtak
            // Dette skjer når: nåværende vedtak har et opphør / er et opphør og neste vedtak har virk strengt etter opphør fom
            val naavaerendeVedtakOpphoererDato = naavaerendeVedtak.opphoer()
            if (naavaerendeVedtakOpphoererDato != null && naavaerendeVedtakOpphoererDato < nesteVedtak.virkningstidspunkt) {
                // Legg kun til denne perioden hvis den er reell, dvs. perioden ikke har et opphør fra starten
                if (startPaaEksisterendePeriode.virkningstidspunkt < naavaerendeVedtakOpphoererDato) {
                    innvilgedePerioder.add(
                        InnvilgetPeriode(
                            Periode(
                                startPaaEksisterendePeriode.virkningstidspunkt,
                                naavaerendeVedtakOpphoererDato.minusMonths(1),
                            ),
                            vedtakMedIPerioden + naavaerendeVedtak,
                        ),
                    )
                }
                startPaaEksisterendePeriode = null
                vedtakMedIPerioden.clear()
            } else {
                vedtakMedIPerioden.add(naavaerendeVedtak)
            }
        }
        val opphoerSisteVedtak = sammenstilt.last().opphoer()

        // Håndter siste vedtak - dette er enten en fortsettelse på perioden til forrige vedtak eller en egen periode

        when (val eksisterendePeriode = startPaaEksisterendePeriode) {
            // vi har ikke en eksisterende periode
            // Legg kun til perioden hvis den reell, dvs. at vi ikke har et opphør eller opphøret skjer _etter_ første virk
            null -> {
                if (opphoerSisteVedtak == null || sammenstilt.last().virkningstidspunkt < opphoerSisteVedtak) {
                    innvilgedePerioder.add(
                        InnvilgetPeriode(
                            Periode(sammenstilt.last().virkningstidspunkt, opphoerSisteVedtak?.minusMonths(1)),
                            vedtak = listOf(sammenstilt.last()),
                        ),
                    )
                }
            }

            // Legg kun til perioden hvis den reell, dvs. at vi ikke har et opphør eller opphøret skjer _etter_ første virk
            else -> {
                if (opphoerSisteVedtak == null || eksisterendePeriode.virkningstidspunkt < opphoerSisteVedtak) {
                    innvilgedePerioder.add(
                        InnvilgetPeriode(
                            Periode(eksisterendePeriode.virkningstidspunkt, opphoerSisteVedtak?.minusMonths(1)),
                            vedtak = vedtakMedIPerioden + sammenstilt.last(),
                        ),
                    )
                }
            }
        }

        return innvilgedePerioder
    }

    private fun hentSenesteVedtakSomKanLoepePaaDato(
        dato: LocalDate,
        foersteMuligeVedtaksdag: LocalDate,
        iverksatteVedtak: List<Vedtak>,
    ): Vedtak? =
        iverksatteVedtak
            .filter { it.type.vanligBehandling }
            .filter { it.virkningstidspunkt.atDay(1) <= foersteMuligeVedtaksdag }
            .maxByOrNull { it.attestasjon?.tidspunkt!! }
            ?.let { senesteVedtak ->
                return if (senesteVedtak.opphoerFraOgMed == null || senesteVedtak.opphoerFraOgMed!!.atDay(1) > dato) {
                    senesteVedtak
                } else {
                    null
                }
            }

    // Opprette kopier av data class-struktur, med (potensielt) endret liste med utbetalingsperioder
    private fun Vedtak.kopier(gyldighetsperiode: Periode): Vedtak =
        copy(
            id = id,
            soeker = soeker,
            sakId = sakId,
            sakType = sakType,
            behandlingId = behandlingId,
            status = status,
            type = type,
            vedtakFattet = vedtakFattet,
            attestasjon = attestasjon,
            innhold =
                when (innhold) {
                    is VedtakInnhold.Behandling -> innhold.kopier(gyldighetsperiode)

                    is VedtakInnhold.Tilbakekreving, is VedtakInnhold.Klage -> throw UgyldigForespoerselException(
                        code = "VEDTAKSINNHOLD_IKKE_STOETTET",
                        detail = "Skal ikke benyttes på annet enn vedtak med behandlingsinnhold",
                    )
                },
        )

    private fun VedtakInnhold.Behandling.kopier(gyldighetsperiode: Periode): VedtakInnhold.Behandling =
        copy(
            behandlingType = behandlingType,
            revurderingAarsak = revurderingAarsak,
            virkningstidspunkt = virkningstidspunkt,
            beregning = beregning,
            avkorting = avkorting,
            vilkaarsvurdering = vilkaarsvurdering,
            utbetalingsperioder = filtrerUtbetalingsperioder(gyldighetsperiode),
            revurderingInfo = revurderingInfo,
        )

    /**
     * 2 oppgaver:
     * - fjerne perioder som er utenfor vedtakets tidsrom (kan være endret pga revurdering tilbake i tid osv)
     * - lukke siste perioder dersom vedtakets gyldighetsperiode også er lukket, dvs det finnes vedtak med senere virkningstidspunkt
     */
    private fun VedtakInnhold.Behandling.filtrerUtbetalingsperioder(gyldighetsperiode: Periode): List<Utbetalingsperiode> =
        utbetalingsperioder
            .filter {
                gyldighetsperiode.tom?.let { tom -> !it.periode.fom.isAfter(tom) } ?: true
            }.map {
                if (it.periode.tom == null || gyldighetsperiode.tom?.isBefore(it.periode.tom) == true) {
                    it.copy(
                        id = it.id,
                        periode = Periode(it.periode.fom, gyldighetsperiode.tom),
                        beloep = it.beloep,
                        type = it.type,
                    )
                } else {
                    it
                }
            }

    private val Vedtak.virkningstidspunkt: YearMonth
        get() = (this.innhold as VedtakInnhold.Behandling).virkningstidspunkt

    private val Vedtak.opphoerFraOgMed: YearMonth?
        get() = (this.innhold as VedtakInnhold.Behandling).opphoerFraOgMed

    private fun Vedtak.opphoer(): YearMonth? =
        when (this.type) {
            VedtakType.OPPHOER -> this.virkningstidspunkt
            else -> this.opphoerFraOgMed
        }
}

data class InnvilgetPeriode(
    val periode: Periode,
    val vedtak: List<Vedtak>,
) {
    fun tilDto(): InnvilgetPeriodeDto =
        InnvilgetPeriodeDto(
            periode = this.periode,
            vedtak = this.vedtak.map(Vedtak::toDto),
        )
}
