import { NavLink } from 'react-router'
import { PersonOversiktFane } from '~components/person/Person'
import { lagrePersonLocationState } from '~components/person/lenker/usePersonLocationState'
import { Link, LinkProps } from '@navikt/ds-react'
import { ClickEvent, trackClick } from '~utils/analytics'
import { skjulFnr } from '~utils/sensitiveOpplysninger'

interface PersonLinkProps extends Omit<LinkProps, 'href' | 'onClick'> {
  fane?: PersonOversiktFane
  fnr: string
  label?: string
  clickEvent?: ClickEvent
}

/**
 * Lenker til personsiden med location state slik at vi unngår fnr i URL-en.
 *
 * Helt alminnelig lenke i tilfeller hvor man ønsker det (vanlig lenke med blå skrift)
 **/
export const PersonLink = ({ fane, fnr, clickEvent, children, ...rest }: PersonLinkProps) => {
  const key = window.crypto.randomUUID()

  const params = new URLSearchParams({
    key: key || '',
    fane: fane || PersonOversiktFane.SAKER,
  })

  return (
    <Link
      {...rest}
      as={NavLink}
      onContextMenu={() => lagrePersonLocationState(key, fnr)}
      onClick={() => {
        lagrePersonLocationState(key, fnr)
        if (clickEvent) trackClick(clickEvent)
      }}
      to={`/person?${params}`}
      state={{ fnr }}
    >
      {typeof children === 'string' ? skjulFnr(children) : children}
    </Link>
  )
}
