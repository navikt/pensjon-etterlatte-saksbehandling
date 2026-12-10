package no.nav.etterlatte.brev.model.oms

import no.nav.etterlatte.brev.BrevFastInnholdData
import no.nav.etterlatte.brev.BrevInnholdVedlegg
import no.nav.etterlatte.brev.BrevRedigerbarInnholdData
import no.nav.etterlatte.brev.BrevVedleggKey
import no.nav.etterlatte.brev.Brevkoder
import no.nav.etterlatte.brev.model.OmstillingsstoenadBeregning
import java.time.LocalDate

object OmstillingsstoenadForlengetVedtakBrevData {
    data class Vedtak(
        val beregning: OmstillingsstoenadBeregning,
        val harUtbetaling: Boolean,
        val erEtterbetaling: Boolean,
        val bosattUtland: Boolean,
        val tidligereFamiliepleier: Boolean,
    ) : BrevFastInnholdData() {
        override val type: String = "OMSTILLINGSSTOENAD_FORLENGET_INNVILGELSE"

        override fun medVedleggInnhold(innhold: () -> List<BrevInnholdVedlegg>): BrevFastInnholdData =
            this.copy(
                beregning =
                    beregning.copy(
                        innhold =
                            innhold()
                                .single { it.key == BrevVedleggKey.OMS_BEREGNING }
                                .payload
                                .elements,
                    ),
            )

        override val brevKode: Brevkoder = Brevkoder.OMS_FORLENGET_INNVILGELSE
    }

    data class VedtakInnhold(
        val virkningsdato: LocalDate,
        val tilOgMed: LocalDate,
        val harUtbetaling: Boolean,
        val beregning: OmstillingsstoenadBeregning,
        val tidligereFamiliepleier: Boolean,
    ) : BrevRedigerbarInnholdData() {
        override val type: String = "OMSTILLINGSSTOENAD_FORLENGET_INNVILGELSE_UTFALL"

        override val brevKode: Brevkoder = Brevkoder.OMS_FORLENGET_INNVILGELSE
    }

    data class Avslag(
        val bosattUtland: Boolean,
    ) : BrevFastInnholdData() {
        override val type: String = "OMSTILLINGSSTOENAD_FORLENGET_AVSLAG"

        override fun medVedleggInnhold(innhold: () -> List<BrevInnholdVedlegg>): BrevFastInnholdData = this

        override val brevKode: Brevkoder = Brevkoder.OMS_FORLENGET_AVSLAG
    }
}
