package no.nav.etterlatte.config.modules

import no.nav.etterlatte.common.ConnectionAutoclosing
import no.nav.etterlatte.grunnlagsendring.GrunnlagsendringshendelseDao
import no.nav.etterlatte.grunnlagsendring.doedshendelse.DoedshendelseDao
import no.nav.etterlatte.grunnlagsendring.doedshendelse.UkjentBeroertDao
import no.nav.etterlatte.institusjonsopphold.InstitusjonsoppholdDao
import no.nav.etterlatte.metrics.BehandlingMetrikkerDao
import no.nav.etterlatte.metrics.GjenopprettingMetrikkerDao
import no.nav.etterlatte.metrics.OppgaveMetrikkerDao
import no.nav.etterlatte.modules.behandling.BehandlingDao
import no.nav.etterlatte.modules.behandling.aktivitetsplikt.AktivitetspliktBrevDao
import no.nav.etterlatte.modules.behandling.aktivitetsplikt.AktivitetspliktDao
import no.nav.etterlatte.modules.behandling.aktivitetsplikt.vurdering.AktivitetspliktAktivitetsgradDao
import no.nav.etterlatte.modules.behandling.aktivitetsplikt.vurdering.AktivitetspliktUnntakDao
import no.nav.etterlatte.modules.behandling.behandlinginfo.BehandlingInfoDao
import no.nav.etterlatte.modules.behandling.bosattutland.BosattUtlandDao
import no.nav.etterlatte.modules.behandling.etteroppgjoer.EtteroppgjoerDao
import no.nav.etterlatte.modules.behandling.etteroppgjoer.forbehandling.EtteroppgjoerForbehandlingDao
import no.nav.etterlatte.modules.behandling.etteroppgjoer.sigrun.SkatteoppgjoerHendelserDao
import no.nav.etterlatte.modules.behandling.forlengetoms.ForlengetOmsDao
import no.nav.etterlatte.modules.behandling.generellbehandling.GenerellBehandlingDao
import no.nav.etterlatte.modules.behandling.hendelse.HendelseDao
import no.nav.etterlatte.modules.behandling.jobs.hengendebehandling.HengendeBehandlingDao
import no.nav.etterlatte.modules.behandling.jobs.sjekkadressebeskyttelse.SjekkAdressebeskyttelseJobDao
import no.nav.etterlatte.modules.behandling.klage.KlageDaoImpl
import no.nav.etterlatte.modules.behandling.kommerbarnettilgode.KommerBarnetTilGodeDao
import no.nav.etterlatte.modules.behandling.omregning.OmregningDao
import no.nav.etterlatte.modules.behandling.revurdering.RevurderingDao
import no.nav.etterlatte.modules.behandling.sjekkliste.SjekklisteDao
import no.nav.etterlatte.modules.behandling.tilbakekreving.TilbakekrevingDao
import no.nav.etterlatte.modules.behandling.vedtaksbehandling.BehandlingMedBrevDao
import no.nav.etterlatte.modules.grunnlag.OpplysningDao
import no.nav.etterlatte.modules.grunnlag.aldersovergang.AldersovergangDao
import no.nav.etterlatte.modules.oppgave.OppgaveDaoImpl
import no.nav.etterlatte.modules.oppgave.OppgaveDaoMedEndringssporingImpl
import no.nav.etterlatte.modules.oppgave.kommentar.OppgaveKommentarDaoImpl
import no.nav.etterlatte.modules.sak.SakLesDao
import no.nav.etterlatte.modules.sak.SakSkrivDao
import no.nav.etterlatte.modules.sak.SakTilgangDao
import no.nav.etterlatte.modules.sak.SakendringerDao
import no.nav.etterlatte.modules.trygdetid.TrygdetidRepository
import no.nav.etterlatte.modules.trygdetid.avtale.AvtaleRepository
import no.nav.etterlatte.modules.vedtaksvurdering.VedtaksvurderingRepository
import no.nav.etterlatte.modules.vedtaksvurdering.outbox.OutboxRepository
import no.nav.etterlatte.modules.vilkaarsvurdering.dao.DelvilkaarDao
import no.nav.etterlatte.modules.vilkaarsvurdering.dao.VilkaarsvurderingDao
import no.nav.etterlatte.saksbehandler.SaksbehandlerInfoDao
import javax.sql.DataSource

class DaoModule(
    private val autoClosingDatabase: ConnectionAutoclosing,
    private val dataSource: DataSource,
) {
    val hendelseDao by lazy { HendelseDao(autoClosingDatabase) }
    val kommerBarnetTilGodeDao by lazy { KommerBarnetTilGodeDao(autoClosingDatabase) }
    val aktivitetspliktDao by lazy { AktivitetspliktDao(autoClosingDatabase) }
    val aktivitetspliktAktivitetsgradDao by lazy { AktivitetspliktAktivitetsgradDao(autoClosingDatabase) }
    val aktivitetspliktUnntakDao by lazy { AktivitetspliktUnntakDao(autoClosingDatabase) }
    val sjekklisteDao by lazy { SjekklisteDao(autoClosingDatabase) }
    val revurderingDao by lazy { RevurderingDao(autoClosingDatabase) }
    val forlengetOmsDao by lazy { ForlengetOmsDao(autoClosingDatabase) }

    val behandlingDao by lazy {
        BehandlingDao(
            kommerBarnetTilGodeDao = kommerBarnetTilGodeDao,
            revurderingDao = revurderingDao,
            connectionAutoclosing = autoClosingDatabase,
        )
    }

    val generellbehandlingDao by lazy { GenerellBehandlingDao(autoClosingDatabase) }
    val behandlingMedBrevDao by lazy { BehandlingMedBrevDao(autoClosingDatabase) }

    private val oppgaveDaoNy by lazy { OppgaveDaoImpl(autoClosingDatabase) }
    val oppgaveDaoEndringer by lazy { OppgaveDaoMedEndringssporingImpl(oppgaveDaoNy, autoClosingDatabase) }
    val oppgaveKommentarDao by lazy { OppgaveKommentarDaoImpl(autoClosingDatabase) }

    val sakLesDao by lazy { SakLesDao(autoClosingDatabase) }
    val sakendringerDao by lazy { SakendringerDao(autoClosingDatabase) }
    val sakSkrivDao by lazy { SakSkrivDao(sakendringerDao) }
    val sakTilgangDao by lazy { SakTilgangDao(dataSource) }

    val grunnlagsendringshendelseDao by lazy { GrunnlagsendringshendelseDao(autoClosingDatabase) }
    val institusjonsoppholdDao by lazy { InstitusjonsoppholdDao(autoClosingDatabase) }

    val oppgaveMetrikkerDao by lazy { OppgaveMetrikkerDao(dataSource) }
    val behandlingMetrikkerDao by lazy { BehandlingMetrikkerDao(dataSource) }
    val gjenopprettingMetrikkerDao by lazy { GjenopprettingMetrikkerDao(dataSource) }

    val klageDao by lazy { KlageDaoImpl(autoClosingDatabase) }
    val tilbakekrevingDao by lazy { TilbakekrevingDao(autoClosingDatabase) }

    val etteroppgjoerForbehandlingDao by lazy { EtteroppgjoerForbehandlingDao(autoClosingDatabase) }
    val skatteoppgjoerHendelserDao by lazy { SkatteoppgjoerHendelserDao(autoClosingDatabase) }
    val etteroppgjoerDao by lazy { EtteroppgjoerDao(autoClosingDatabase) }

    val behandlingInfoDao by lazy { BehandlingInfoDao(autoClosingDatabase) }
    val bosattUtlandDao by lazy { BosattUtlandDao(autoClosingDatabase) }
    val saksbehandlerInfoDao by lazy { SaksbehandlerInfoDao(autoClosingDatabase) }
    val aktivitetspliktBrevDao by lazy { AktivitetspliktBrevDao(autoClosingDatabase) }
    val doedshendelseDao by lazy { DoedshendelseDao(autoClosingDatabase) }
    val omregningDao by lazy { OmregningDao(autoClosingDatabase) }

    val vedtaksvurderingRepository: VedtaksvurderingRepository by lazy { VedtaksvurderingRepository(autoClosingDatabase) }

    val vilkaarsvurderingDao by lazy { VilkaarsvurderingDao(autoClosingDatabase, DelvilkaarDao()) }
    val ukjentBeroertDao by lazy { UkjentBeroertDao(autoClosingDatabase) }

    val aldersovergangDao by lazy { AldersovergangDao(dataSource) }
    val opplysningDao by lazy { OpplysningDao(dataSource) }

    val sjekkAdressebeskyttelseJobDao by lazy { SjekkAdressebeskyttelseJobDao(autoClosingDatabase) }

    val hengendeBehandlingDao by lazy { HengendeBehandlingDao(autoClosingDatabase) }

    val outboxRepository by lazy { OutboxRepository(dataSource) }

    val trygdetidRepository by lazy { TrygdetidRepository(dataSource) }
    val avtaleRepository by lazy { AvtaleRepository(dataSource) }
}
