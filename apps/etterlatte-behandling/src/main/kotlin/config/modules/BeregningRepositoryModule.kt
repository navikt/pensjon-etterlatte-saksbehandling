package no.nav.etterlatte.config.modules

import no.nav.etterlatte.modules.beregning.AnvendtTrygdetidRepositoryOperasjoner
import no.nav.etterlatte.modules.beregning.AvkortingRepositoryOperasjoner
import no.nav.etterlatte.modules.beregning.BeregningRepository
import no.nav.etterlatte.modules.beregning.BeregningRepositoryOperasjoner
import no.nav.etterlatte.modules.beregning.BeregningsGrunnlagRepositoryOperasjoner
import no.nav.etterlatte.modules.beregning.EtteroppgjoerRepositoryOperasjoner
import no.nav.etterlatte.modules.beregning.SanksjonRepositoryOperasjoner
import no.nav.etterlatte.modules.beregning.anvendttrygdetid.AnvendtTrygdetidRepository
import no.nav.etterlatte.modules.beregning.avkorting.AvkortingRepository
import no.nav.etterlatte.modules.beregning.etteroppgjoer.EtteroppgjoerRepository
import no.nav.etterlatte.modules.beregning.grunnlag.BeregningsGrunnlagRepository
import no.nav.etterlatte.modules.beregning.sanksjon.SanksjonRepository
import javax.sql.DataSource

class BeregningRepositoryModule(
    dataSource: DataSource,
) {
    val beregningRepository: BeregningRepositoryOperasjoner by lazy {
        BeregningRepository(dataSource)
    }

    val beregningsGrunnlagRepository: BeregningsGrunnlagRepositoryOperasjoner by lazy {
        BeregningsGrunnlagRepository(dataSource)
    }

    val anvendtTrygdetidRepository: AnvendtTrygdetidRepositoryOperasjoner by lazy {
        AnvendtTrygdetidRepository(dataSource)
    }

    val avkortingRepository: AvkortingRepositoryOperasjoner by lazy {
        AvkortingRepository(dataSource)
    }

    val etteroppgjoerRepository: EtteroppgjoerRepositoryOperasjoner by lazy {
        EtteroppgjoerRepository(dataSource)
    }

    val sanksjonRepository: SanksjonRepositoryOperasjoner by lazy {
        SanksjonRepository(dataSource)
    }
}
