import { ISak } from '~shared/types/sak'
import { Box, Heading, Table } from '@navikt/ds-react'
import { formaterSakstype } from '~utils/formatering/formatering'
import React from 'react'
import { skjulFnr } from '~utils/sensitiveOpplysninger'

export const SakOverfoeringDetailjer = ({ fra, til }: { fra: ISak; til: ISak }) => (
  <Box borderWidth="1" padding="space-16" borderRadius="4" borderColor="neutral-subtle" background="neutral-soft">
    <Heading size="xsmall" spacing>
      Flyttedetaljer
    </Heading>

    <Table size="small">
      <Table.Header>
        <Table.Row>
          <Table.HeaderCell />
          <Table.HeaderCell>Fra</Table.HeaderCell>
          <Table.HeaderCell>Til</Table.HeaderCell>
        </Table.Row>
      </Table.Header>

      <Table.Body>
        <Table.Row>
          <Table.HeaderCell>Sakid</Table.HeaderCell>
          <Table.DataCell>{fra.id}</Table.DataCell>
          <Table.DataCell>{til.id}</Table.DataCell>
        </Table.Row>
        <Table.Row>
          <Table.HeaderCell>Ident</Table.HeaderCell>
          <Table.DataCell>{skjulFnr(fra.ident)}</Table.DataCell>
          <Table.DataCell>{skjulFnr(til.ident)}</Table.DataCell>
        </Table.Row>
        <Table.Row>
          <Table.HeaderCell>Sakstype</Table.HeaderCell>
          <Table.DataCell>{formaterSakstype(fra.sakType)}</Table.DataCell>
          <Table.DataCell>{formaterSakstype(til.sakType)}</Table.DataCell>
        </Table.Row>
      </Table.Body>
    </Table>
  </Box>
)
