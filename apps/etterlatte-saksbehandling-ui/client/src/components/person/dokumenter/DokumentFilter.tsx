import { HStack, UNSAFE_Combobox } from '@navikt/ds-react'
import { Journalposttype, Journalstatus } from '~shared/types/Journalpost'
import { Dispatch, SetStateAction, useEffect } from 'react'
import { hentKodeverkArkivtemaer } from '~shared/api/kodeverk'
import { useApiCall } from '~shared/hooks/useApiCall'
import { isFailure, isPendingOrInitial, mapSuccess } from '~shared/api/apiUtils'

const TYPE_FILTER: Record<Journalposttype, string> = {
  I: 'Inngående',
  U: 'Utgående',
  N: 'Notat',
} as const

const STATUS_FILTER: Record<Journalstatus, string> = {
  MOTTATT: 'Mottatt',
  JOURNALFOERT: 'Journalført',
  FERDIGSTILT: 'Ferdigstilt',
  EKSPEDERT: 'Ekspedert',
  UNDER_ARBEID: 'Under arbeid',
  FEILREGISTRERT: 'Feilregistrert',
  UTGAAR: 'Utgår',
  AVBRUTT: 'Avbrutt',
  UKJENT_BRUKER: 'Ukjent bruker',
  RESERVERT: 'Reservert',
  OPPLASTING_DOKUMENT: 'Opplasting dokument',
  UKJENT: 'Ukjent',
} as const

export interface DokumentFilter {
  tema: string[]
  type: Journalposttype[]
  status: Journalstatus[]
  foerste?: number
  etter?: string
}

export const DokumentFilter = ({
  filter,
  setFilter,
}: {
  filter: DokumentFilter
  setFilter: Dispatch<SetStateAction<DokumentFilter>>
}) => {
  const [temaStatus, hentTemaer] = useApiCall(hentKodeverkArkivtemaer)

  useEffect(() => {
    hentTemaer(undefined)
  }, [])

  const temavalg =
    mapSuccess(temaStatus, (temaer) =>
      temaer
        .map((tema) => ({ value: tema.term, label: tema.tekst }))
        .sort((a, b) => a.label.localeCompare(b.label, 'nb'))
    ) ?? []

  return (
    <HStack gap="space-16">
      <UNSAFE_Combobox
        label="Tema"
        options={temavalg}
        selectedOptions={temavalg.filter((tema) => filter.tema.includes(tema.value))}
        isLoading={isPendingOrInitial(temaStatus)}
        error={isFailure(temaStatus) ? 'Kunne ikke hente temaer. Last siden på nytt.' : undefined}
        onToggleSelected={(tema, isSelected) =>
          setFilter((filter) => ({
            ...filter,
            tema: isSelected ? [...filter.tema, tema] : filter.tema.filter((t) => t !== tema),
          }))
        }
        isMultiSelect
      />

      <UNSAFE_Combobox
        label="Type"
        options={Object.entries(TYPE_FILTER).map(([, value]) => value)}
        selectedOptions={filter.type.map((key) => TYPE_FILTER[key])}
        onToggleSelected={(option, isSelected) => {
          const type = Object.keys(TYPE_FILTER).find((key) => TYPE_FILTER[key as Journalposttype] === option)
          if (isSelected) {
            setFilter({ ...filter, type: [...filter.type, type as Journalposttype] })
          } else {
            setFilter({ ...filter, type: filter.type.filter((t) => t !== type) })
          }
        }}
        isMultiSelect
      />

      <UNSAFE_Combobox
        label="Status"
        options={Object.entries(STATUS_FILTER).map(([, value]) => value)}
        selectedOptions={filter.status.map((key) => STATUS_FILTER[key])}
        onToggleSelected={(option, isSelected) => {
          const status = Object.keys(STATUS_FILTER).find((key) => STATUS_FILTER[key as Journalstatus] === option)
          if (isSelected) {
            setFilter({ ...filter, status: [...filter.status, status as Journalstatus] })
          } else {
            setFilter({ ...filter, status: filter.status.filter((t) => t !== status) })
          }
        }}
        isMultiSelect
      />
    </HStack>
  )
}
