import { Button, Dropdown, Heading, HStack, Modal } from '@navikt/ds-react'
import React, { useState } from 'react'
import { hentDokumentPDF } from '~shared/api/dokument'
import Spinner from '~shared/Spinner'
import { DokumentVisningModal, PdfVisning } from '~shared/brev/PdfVisning'
import { Journalpost } from '~shared/types/Journalpost'
import styled from 'styled-components'
import { useApiCall } from '~shared/hooks/useApiCall'
import { mapApiResult } from '~shared/api/apiUtils'
import { ApiErrorAlert } from '~ErrorBoundary'
import { ChevronDownIcon, EyeIcon, PadlockLockedIcon } from '@navikt/aksel-icons'

export default function DokumentModal({ journalpost }: { journalpost: Journalpost }) {
  const { tittel, journalpostId, dokumenter } = journalpost

  const [fileURL, setFileURL] = useState<string>('')
  const [isOpen, setIsOpen] = useState<boolean>(false)

  const [pdfStatus, hentPdf] = useApiCall(hentDokumentPDF)
  const harTilgangTilDokumenter = dokumenter.some((dok) =>
    dok.dokumentvarianter.some((variant) => variant.saksbehandlerHarTilgang)
  )

  const open = async (dokumentInfoId: string) => {
    setIsOpen(true)

    hentPdf({ journalpostId, dokumentInfoId }, (res: Blob) => {
      const url = URL.createObjectURL(new Blob([res], { type: 'application/pdf' }))

      setFileURL(url)

      setTimeout(() => {
        if (fileURL) URL.revokeObjectURL(fileURL)
      }, 1000)
    })
  }

  return (
    <>
      {dokumenter.length > 1 && harTilgangTilDokumenter ? (
        <Dropdown>
          <Button icon={<ChevronDownIcon aria-hidden />} size="small" as={Dropdown.Toggle}>
            Vis
          </Button>
          <DropdownMenu>
            <Dropdown.Menu.GroupedList>
              <Dropdown.Menu.GroupedList.Heading>Velg dokument</Dropdown.Menu.GroupedList.Heading>
              <Dropdown.Menu.Divider />
              {dokumenter.map((dok, index) => (
                <HStack key={index} gap="space-16">
                  {dok.dokumentvarianter.some((variant) => variant.saksbehandlerHarTilgang) ? (
                    <Dropdown.Menu.GroupedList.Item key={dok.dokumentInfoId} onClick={() => open(dok.dokumentInfoId)}>
                      {dok.tittel}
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
          </DropdownMenu>
        </Dropdown>
      ) : dokumenter[0].dokumentvarianter[0]?.saksbehandlerHarTilgang ? (
        <Button
          icon={<EyeIcon aria-hidden />}
          size="small"
          onClick={() => open(dokumenter[0].dokumentInfoId)}
          disabled={!dokumenter[0].dokumentvarianter[0]?.saksbehandlerHarTilgang}
        >
          Vis
        </Button>
      ) : (
        <HStack gap="space-8" align="center">
          <PadlockLockedIcon aria-label="Mangler tilgang til dokument" title="Mangler tilgang til dokument" />
          <span>Ingen tilgang</span>
        </HStack>
      )}
      <DokumentVisningModal open={isOpen} onClose={() => setIsOpen(false)} aria-label={tittel}>
        <Modal.Header>
          <Heading spacing level="2" size="medium">
            {tittel}
          </Heading>
        </Modal.Header>

        <Modal.Body>
          {mapApiResult(
            pdfStatus,
            <Spinner label="Laster inn PDF" />,
            (error) => (
              <ApiErrorAlert>{error.detail || 'Feil oppsto ved visning av dokument'}</ApiErrorAlert>
            ),
            () => (
              <PdfVisning fileUrl={fileURL} />
            )
          )}
        </Modal.Body>

        <Modal.Footer>
          <HStack justify="end">
            <Button variant="secondary" onClick={() => setIsOpen(false)}>
              Lukk
            </Button>
          </HStack>
        </Modal.Footer>
      </DokumentVisningModal>
    </>
  )
}

const DropdownMenu = styled(Dropdown.Menu)`
  width: 50ch;
`
