package no.nav.etterlatte.brev

import com.fasterxml.jackson.annotation.JsonSubTypes
import com.fasterxml.jackson.annotation.JsonTypeInfo
import no.nav.etterlatte.brev.behandling.Avdoed
import no.nav.etterlatte.brev.behandling.Innsender
import no.nav.etterlatte.brev.behandling.Soeker
import no.nav.etterlatte.brev.model.Spraak
import no.nav.etterlatte.brev.model.klage.AvvistKlageBrevInnholdDataNy
import no.nav.etterlatte.brev.model.klage.AvvistKlageBrevRedigerbarInnholdData
import no.nav.etterlatte.brev.model.oms.EtteroppgjoerBrevData
import no.nav.etterlatte.brev.model.oms.OmstillingsstoenadBeregningRedigerbartVedleggData
import no.nav.etterlatte.brev.model.oms.OmstillingsstoenadForlengetVedtakBrevData
import no.nav.etterlatte.brev.model.oms.OmstillingsstoenadInnvilgelseVedtakBrevData
import no.nav.etterlatte.brev.model.oms.OmstillingsstoenadRevurderingVedtakBrevData
import no.nav.etterlatte.brev.model.tilbakekreving.TilbakekrevingBrevInnholdDataNy
import no.nav.etterlatte.libs.common.person.Verge
import no.nav.etterlatte.libs.common.sak.Sak

/* Ikke utvid denne direkte,
utvid heller BrevDataFerdigstilling eller BrevDataRedigerbar,
avhengig av hva du lager
*/
interface BrevData

interface BrevDataFerdigstilling : BrevData {
    val innhold: List<Slate.Element>
    val data: Any?
}

interface BrevDataRedigerbar : BrevData {
    val data: Any?
}

interface HarVedlegg : BrevData {
    val innhold: List<Slate.Element>
}

data class ManueltBrevData(
    val innhold: List<Slate.Element> = emptyList(),
    override val data: Any? = null,
) : BrevDataRedigerbar

data class ManueltBrevMedTittelDataData(
    val tittel: String? = null,
)

data class ManueltBrevMedTittelData(
    override val innhold: List<Slate.Element>,
    override val data: ManueltBrevMedTittelDataData = ManueltBrevMedTittelDataData(),
) : BrevDataFerdigstilling

// TODO Når alt er over på ny løsning bør gamle klasser slettes og nye renames

data class BrevDataFerdigstillingNy(
    override val innhold: List<Slate.Element>,
    // TODO: få inn vedleggInnhold?
    override val data: BrevFastInnholdData,
) : BrevDataFerdigstilling

data class BrevDataRedigerbarNy(
    override val data: BrevRedigerbarInnholdData?,
) : BrevDataRedigerbar

data class BrevVedleggRedigerbarNy(
    override val data: BrevVedleggInnholdData?,
    val vedlegg: Vedlegg,
    val vedleggId: BrevVedleggKey,
) : BrevDataRedigerbar

data class BrevRequest(
    val spraak: Spraak, // TODO ?
    val sak: Sak,
    val innsender: Innsender?,
    val soeker: Soeker,
    val avdoede: List<Avdoed>,
    val verge: Verge?,
    val gjenlevende: List<String> = emptyList(),
    val saksbehandlerIdent: String,
    val attestantIdent: String?,
    val skalLagre: Boolean,
    val brevFastInnholdData: BrevFastInnholdData,
    val brevRedigerbarInnholdData: BrevRedigerbarInnholdData?,
    val brevVedleggData: List<BrevVedleggRedigerbarNy>,
)

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.EXISTING_PROPERTY, property = "type")
@JsonSubTypes(
    JsonSubTypes.Type(value = TilbakekrevingBrevInnholdDataNy::class, name = "TILBAKEKREVING"),
    JsonSubTypes.Type(value = EtteroppgjoerBrevData.Forhaandsvarsel::class, name = "OMS_EO_FORHAANDSVARSEL"),
    JsonSubTypes.Type(value = EtteroppgjoerBrevData.Vedtak::class, name = "OMS_EO_VEDTAK"),
    JsonSubTypes.Type(value = OmstillingsstoenadInnvilgelseVedtakBrevData.Vedtak::class, name = "OMSTILLINGSSTOENAD_INNVILGELSE"),
    JsonSubTypes.Type(value = OmstillingsstoenadRevurderingVedtakBrevData.Vedtak::class, name = "OMSTILLINGSSTOENAD_REVURDERING"),
    JsonSubTypes.Type(value = AvvistKlageBrevInnholdDataNy::class, name = "AVVIST_KLAGE"),
    JsonSubTypes.Type(
        value = OmstillingsstoenadRevurderingVedtakBrevData.VedtakAarligInntektsjustering::class,
        name = "OMS_AARLIG_INNTEKTSJUSTERING",
    ),
    JsonSubTypes.Type(
        value = OmstillingsstoenadRevurderingVedtakBrevData.VedtakOpphoer::class,
        name = "OMSTILLINGSSTOENAD_OPPHOER",
    ),
    JsonSubTypes.Type(
        value = OmstillingsstoenadForlengetVedtakBrevData.Vedtak::class,
        name = "OMSTILLINGSSTOENAD_FORLENGET_INNVILGELSE",
    ),
    JsonSubTypes.Type(
        value = OmstillingsstoenadForlengetVedtakBrevData.Avslag::class,
        name = "OMSTILLINGSSTOENAD_FORLENGET_AVSLAG",
    ),
)
abstract class BrevFastInnholdData : BrevData {
    abstract val brevKode: Brevkoder
    abstract val type: String

    // TODO: finn bedre måte senere
    abstract fun medVedleggInnhold(innhold: () -> List<BrevInnholdVedlegg>): BrevFastInnholdData
}

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.EXISTING_PROPERTY, property = "type")
@JsonSubTypes(
    JsonSubTypes.Type(
        value = EtteroppgjoerBrevData.ForhaandsvarselInnhold::class,
        name = "OMS_EO_FORHAANDSVARSEL_REDIGERBAR",
    ),
    JsonSubTypes.Type(value = EtteroppgjoerBrevData.VedtakInnhold::class, name = "OMS_EO_VEDTAK_UTFALL"),
    JsonSubTypes.Type(
        value = OmstillingsstoenadInnvilgelseVedtakBrevData.VedtakInnhold::class,
        name = "OMSTILLINGSSTOENAD_INNVILGELSE_UTFALL",
    ),
    JsonSubTypes.Type(
        value = OmstillingsstoenadRevurderingVedtakBrevData.VedtakInnhold::class,
        name = "OMSTILLINGSSTOENAD_REVURDERING_UTFALL",
    ),
    JsonSubTypes.Type(value = AvvistKlageBrevRedigerbarInnholdData::class, name = "AVVIST_KLAGE_UTFALL"),
    JsonSubTypes.Type(
        value = OmstillingsstoenadRevurderingVedtakBrevData.VedtakInnholdAarligInntektsjustering::class,
        name = "OMS_AARLIG_INNTEKTSJUSTERING_UTFALL",
    ),
    JsonSubTypes.Type(
        value = OmstillingsstoenadRevurderingVedtakBrevData.VedtakInnholdOpphoer::class,
        name = "OMSTILLINGSSTOENAD_OPPHOER",
    ),
    JsonSubTypes.Type(
        value = OmstillingsstoenadForlengetVedtakBrevData.VedtakInnhold::class,
        name = "OMSTILLINGSSTOENAD_FORLENGET_INNVILGELSE_UTFALL",
    ),
)
abstract class BrevRedigerbarInnholdData : BrevDataRedigerbar {
    abstract val brevKode: Brevkoder // TODO Ikke i bruk?
    abstract val type: String
    override val data: Any? = null
}

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.EXISTING_PROPERTY, property = "type")
@JsonSubTypes(
    JsonSubTypes.Type(
        value = EtteroppgjoerBrevData.BeregningsVedleggInnhold::class,
        name = "OMS_EO_BEREGNINGVEDLEGG_INNHOLD",
    ),
    JsonSubTypes.Type(
        value = OmstillingsstoenadBeregningRedigerbartVedleggData::class,
        name = "OMS_BEREGNINGVEDLEGG_UTFALL",
    ),
)
abstract class BrevVedleggInnholdData : BrevDataRedigerbar {
    abstract val brevKode: Vedlegg
    abstract val type: String
    override val data: Any? = null
}

data class BrevInnholdVedlegg(
    val tittel: String,
    val key: BrevVedleggKey,
    val payload: Slate,
)

enum class BrevVedleggKey {
    OMS_BEREGNING,
    OMS_FORHAANDSVARSEL_FEILUTBETALING,
    BP_BEREGNING_TRYGDETID,
    BP_FORHAANDSVARSEL_FEILUTBETALING,
    OMS_EO_BEREGNINGSVEDLEGG,
}

data class BrevPayload(
    val hoveddel: Slate?,
    val vedlegg: List<BrevInnholdVedlegg>?,
)
