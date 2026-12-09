package no.nav.etterlatte.config.modules

import no.nav.etterlatte.grunnlagsendring.doedshendelse.DoedshendelserKafkaServiceImpl
import no.nav.etterlatte.kafka.KafkaProdusent
import no.nav.etterlatte.modules.behandling.BehandlingsHendelserKafkaProducerImpl
import no.nav.etterlatte.modules.behandling.klage.KlageHendelserServiceImpl
import no.nav.etterlatte.modules.behandling.tilbakekreving.TilbakekrevingHendelserServiceImpl
import no.nav.etterlatte.modules.vedtaksvurdering.outbox.VedtakshendelseEksternProdusent

class KafkaModule(
    private val rapid: KafkaProdusent<String, String>,
    private val rapidVedtak: KafkaProdusent<String, String>,
) {
    val behandlingsHendelser by lazy { BehandlingsHendelserKafkaProducerImpl(rapid) }

    val klageHendelser by lazy { KlageHendelserServiceImpl(rapid) }

    val tilbakekrevingHendelserService by lazy { TilbakekrevingHendelserServiceImpl(rapid) }

    val doedshendelserProducer by lazy { DoedshendelserKafkaServiceImpl(rapid) }

    val vedtakshendelserEksternProdusent by lazy { VedtakshendelseEksternProdusent(rapidVedtak) }
}
