import { IBrev } from '~shared/types/Brev'
import { BodyShort, Box, Heading, Label } from '@navikt/ds-react'
import BrevStatusTag from '~components/person/brev/BrevStatusTag'
import { skjulFnr } from '~utils/sensitiveOpplysninger'

export default function BrevStatusPanel({ brev }: { brev: IBrev }) {
  return (
    <Box padding="space-16" borderWidth="1" borderRadius="2" style={{ margin: '1rem' }}>
      <Heading size="medium" spacing>
        Oversikt
      </Heading>
      <BodyShort spacing size="small">
        <Label>ID:</Label>
        <br />
        {brev.id}
      </BodyShort>
      <BodyShort spacing size="small">
        <Label>Søker fnr:</Label>
        <br />
        {skjulFnr(brev.soekerFnr)}
      </BodyShort>
      <BodyShort spacing size="small">
        <Label>Status:</Label>
        <br />
        <BrevStatusTag status={brev.status} />
      </BodyShort>
    </Box>
  )
}
