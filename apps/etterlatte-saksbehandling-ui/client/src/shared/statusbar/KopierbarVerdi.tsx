import { CopyButton } from '@navikt/ds-react'
import { skjulFnr } from '~utils/sensitiveOpplysninger'

export const KopierbarVerdi = ({ value, iconPosition }: { value: string; iconPosition?: 'left' | 'right' }) => {
  return <CopyButton copyText={value} size="small" text={skjulFnr(value)} iconPosition={iconPosition} />
}
