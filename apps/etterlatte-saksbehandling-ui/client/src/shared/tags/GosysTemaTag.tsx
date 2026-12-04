import { Tag } from '@navikt/ds-react'

export const GosysTemaTag = ({ tema }: { tema: string }) => {
  switch (tema) {
    case 'EYO':
      return <Tag variant="alt2-moderate">Omstillingsstønad</Tag>
    case 'EYB':
      return <Tag variant="alt1-moderate">Barnepensjon</Tag>
    case 'PEN':
      return <Tag variant="info-filled">Pensjon</Tag>
    default:
      return (
        <Tag variant="moderate" data-color="neutral">
          {tema || 'Ukjent tema'}
        </Tag>
      )
  }
}
