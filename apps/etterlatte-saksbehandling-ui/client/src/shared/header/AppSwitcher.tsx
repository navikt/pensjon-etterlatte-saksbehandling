import { Dropdown, InternalHeader } from '@navikt/ds-react'
import { ExternalLinkIcon, MenuGridIcon } from '@navikt/aksel-icons'
import React, { useContext, useEffect, useState } from 'react'
import { ConfigContext } from '~clientConfig'
import { hentUrlForInntektOversikt } from '~shared/api/arbeidOgInntekt'
import { isPending, isPendingOrInitial, mapSuccess } from '~shared/api/apiUtils'
import { useApiCall } from '~shared/hooks/useApiCall'
import { usePerson } from '~shared/statusbar/usePerson'

export const AppSwitcher = () => {
  const configContext = useContext(ConfigContext)
  const person = usePerson()
  const [menyAapen, setMenyAapen] = useState(false)

  return (
    <Dropdown onOpenChange={setMenyAapen}>
      <InternalHeader.Button as={Dropdown.Toggle}>
        <MenuGridIcon style={{ fontSize: '1.5rem' }} title="Systemer og oppslagsverk" />
      </InternalHeader.Button>
      <Dropdown.Menu>
        <Dropdown.Menu.GroupedList>
          <Dropdown.Menu.GroupedList.Heading>Systemer og oppslagsverk</Dropdown.Menu.GroupedList.Heading>
          <AInntektLenke key={person?.foedselsnummer} fnr={person?.foedselsnummer} menyAapen={menyAapen} />
          <Dropdown.Menu.GroupedList.Item as="a" target="_blank" href={configContext['gosysUrl']}>
            Gosys <ExternalLinkIcon aria-hidden />
          </Dropdown.Menu.GroupedList.Item>
          <Dropdown.Menu.GroupedList.Item as="a" target="_blank" href={configContext['eessiPensjonUrl']}>
            EESSI <ExternalLinkIcon aria-hidden />
          </Dropdown.Menu.GroupedList.Item>
          <Dropdown.Menu.GroupedList.Item as="a" target="_blank" href={configContext['rinaUrl']}>
            RINA <ExternalLinkIcon aria-hidden />
          </Dropdown.Menu.GroupedList.Item>
          <Dropdown.Menu.GroupedList.Item as="a" target="_blank" href={configContext['psakUrl']}>
            PSAK <ExternalLinkIcon aria-hidden />
          </Dropdown.Menu.GroupedList.Item>
          <Dropdown.Menu.GroupedList.Item as="a" target="_blank" href={configContext['modiapersonoversiktUrl']}>
            Modia <ExternalLinkIcon aria-hidden />
          </Dropdown.Menu.GroupedList.Item>
          <Dropdown.Menu.GroupedList.Item as="a" target="_blank" href={configContext['bisysUrl']}>
            Bisys <ExternalLinkIcon aria-hidden />
          </Dropdown.Menu.GroupedList.Item>
        </Dropdown.Menu.GroupedList>
      </Dropdown.Menu>
    </Dropdown>
  )
}

const AInntektLenke = ({ fnr, menyAapen }: { fnr?: string; menyAapen: boolean }) => {
  const configContext = useContext(ConfigContext)
  const [inntektsoversiktUrlResult, hentInntektsoversiktUrl] = useApiCall(hentUrlForInntektOversikt)
  const inntektsoversiktDyplenke = mapSuccess(inntektsoversiktUrlResult, ({ url }) => url)
  const inntektsoversiktUrl = inntektsoversiktDyplenke || configContext['aInntektUrl']

  useEffect(() => {
    if (fnr && menyAapen && !inntektsoversiktDyplenke && !isPending(inntektsoversiktUrlResult)) {
      hentInntektsoversiktUrl(fnr)
    }
  }, [fnr, menyAapen])

  const henterLenke = !!fnr && isPendingOrInitial(inntektsoversiktUrlResult)

  if (henterLenke || !inntektsoversiktUrl) {
    return (
      <Dropdown.Menu.GroupedList.Item disabled aria-busy={henterLenke}>
        {henterLenke ? 'A-inntekt (henter lenke...)' : 'A-inntekt'}
      </Dropdown.Menu.GroupedList.Item>
    )
  }

  return (
    <Dropdown.Menu.GroupedList.Item as="a" target="_blank" rel="noreferrer" href={inntektsoversiktUrl}>
      A-inntekt <ExternalLinkIcon aria-hidden />
    </Dropdown.Menu.GroupedList.Item>
  )
}
