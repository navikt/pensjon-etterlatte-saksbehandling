import { Journalpost, Journalposttype, Journalstatus } from '~shared/types/Journalpost'
import { Result } from '~shared/api/apiUtils'
import { SakMedBehandlinger } from '~components/person/typer'
import React, { useState } from 'react'
import { Button, Dropdown, HStack, Link, Table } from '@navikt/ds-react'
import { JournalpostInnhold } from '~components/person/journalfoeringsoppgave/journalpost/JournalpostInnhold'
import { formaterJournalpostStatus, formaterJournalpostType } from '~utils/formatering/formatering'
import { formaterDato } from '~utils/formatering/dato'
import { UtsendingsinfoModal } from '~components/person/dokumenter/UtsendingsinfoModal'
import { OppgaveFraJournalpostModal } from '~components/person/dokumenter/OppgaveFraJournalpostModal'
import DokumentModal from '~components/person/dokumenter/DokumentModal'
import { HaandterAvvikModal } from './avvik/HaandterAvvikModal'
import { GosysTemaTag } from '~shared/tags/GosysTemaTag'
import { ChevronDownIcon, ExternalLinkIcon, PadlockLockedIcon } from '@navikt/aksel-icons'
import { skjulNavn } from '~utils/sensitiveOpplysninger'

export const DokumentRad = ({
  dokument,
  sakStatus,
}: {
  dokument: Journalpost
  sakStatus: Result<SakMedBehandlinger>
}) => {
  const [isOpen, setIsOpen] = useState(false)

  const visUtsendingsinfo =
    dokument.journalposttype === Journalposttype.U &&
    [Journalstatus.FERDIGSTILT, Journalstatus.JOURNALFOERT].includes(dokument.journalstatus)

  const kanRedigeres = [Journalstatus.MOTTATT, Journalstatus.UNDER_ARBEID].includes(dokument.journalstatus)
  const harTilgangTilDokumenter = dokument.dokumenter.some((dok) =>
    dok.dokumentvarianter.some((variant) => variant.saksbehandlerHarTilgang)
  )

  return (
    <Table.ExpandableRow shadeOnHover={false} content={<JournalpostInnhold journalpost={dokument} />}>
      <Table.DataCell>{dokument.journalpostId}</Table.DataCell>
      <Table.DataCell>
        <HStack gap="space-8" align="center">
          {!harTilgangTilDokumenter && (
            <PadlockLockedIcon aria-label="Mangler tilgang til dokument" title="Mangler tilgang til dokument" />
          )}
          <span>{dokument.tittel}</span>
        </HStack>
      </Table.DataCell>
      <Table.DataCell>{skjulNavn(dokument.avsenderMottaker.navn) || 'Ukjent'}</Table.DataCell>
      <Table.DataCell>{formaterDato(dokument.datoOpprettet)}</Table.DataCell>
      <Table.DataCell>
        {dokument?.sak ? `${dokument.sak.fagsaksystem}: ${dokument.sak.fagsakId || '-'}` : '-'}
      </Table.DataCell>
      <Table.DataCell>{formaterJournalpostStatus(dokument.journalstatus)}</Table.DataCell>
      <Table.DataCell title={`Tema ${dokument.tema}`}>
        <GosysTemaTag tema={dokument.tema} />
      </Table.DataCell>
      <Table.DataCell>{formaterJournalpostType(dokument.journalposttype)}</Table.DataCell>
      <Table.DataCell>
        <HStack gap="space-16" justify="end">
          {visUtsendingsinfo && <UtsendingsinfoModal journalpost={dokument} />}

          {kanRedigeres && (
            <OppgaveFraJournalpostModal
              isOpen={isOpen}
              setIsOpen={setIsOpen}
              journalpost={dokument}
              sakStatus={sakStatus}
            />
          )}

          <HaandterAvvikModal journalpost={dokument} sakStatus={sakStatus} />

          {dokument.dokumenter.length > 1 && harTilgangTilDokumenter ? (
            <Dropdown>
              <Button icon={<ChevronDownIcon aria-hidden />} size="small" as={Dropdown.Toggle} variant="secondary">
                Åpne
              </Button>
              <Dropdown.Menu>
                <Dropdown.Menu.GroupedList>
                  <Dropdown.Menu.GroupedList.Heading>Velg dokument</Dropdown.Menu.GroupedList.Heading>
                  <Dropdown.Menu.Divider />
                  {dokument.dokumenter.map((dok, index) => (
                    <HStack key={index} gap="space-16">
                      {dok.dokumentvarianter.some((variant) => variant.saksbehandlerHarTilgang) ? (
                        <Dropdown.Menu.GroupedList.Item key={dok.dokumentInfoId}>
                          <Link
                            href={`/api/dokumenter/${dokument.journalpostId}/${dok.dokumentInfoId}`}
                            target="_blank"
                            rel="noreferrer noopener"
                          >
                            {dok.tittel}
                            <ExternalLinkIcon aria-hidden title={dokument.tittel} />
                          </Link>
                        </Dropdown.Menu.GroupedList.Item>
                      ) : (
                        <Dropdown.Menu.GroupedList.Item key={dok.dokumentInfoId} disabled>
                          <HStack gap="space-8" align="center">
                            <PadlockLockedIcon aria-hidden />
                            <span>{dok.tittel}</span>
                          </HStack>
                        </Dropdown.Menu.GroupedList.Item>
                      )}
                    </HStack>
                  ))}
                </Dropdown.Menu.GroupedList>
              </Dropdown.Menu>
            </Dropdown>
          ) : dokument.dokumenter[0].dokumentvarianter.some((variant) => variant.saksbehandlerHarTilgang) ? (
            <Button
              as="a"
              href={`/api/dokumenter/${dokument.journalpostId}/${dokument.dokumenter[0].dokumentInfoId}`}
              target="_blank"
              rel="noreferrer noopener"
              size="small"
              variant="secondary"
              icon={<ExternalLinkIcon aria-hidden />}
              title={dokument.dokumenter[0].tittel || dokument.tittel}
            >
              Åpne
            </Button>
          ) : null}

          <DokumentModal journalpost={dokument} />
        </HStack>
      </Table.DataCell>
    </Table.ExpandableRow>
  )
}
