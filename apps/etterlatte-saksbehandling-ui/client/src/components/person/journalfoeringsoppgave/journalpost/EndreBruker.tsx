import { Bruker, BrukerIdType } from '~shared/types/Journalpost'
import React, { useEffect, useState } from 'react'
import { Alert, BodyShort, Box, Button, CopyButton, Heading, HStack, Label, TextField, VStack } from '@navikt/ds-react'
import { useForm } from 'react-hook-form'
import { InputFlexRow } from '~components/person/journalfoeringsoppgave/journalpost/OppdaterJournalpost'
import { useApiCall } from '~shared/hooks/useApiCall'
import { hentPersonNavnOgFoedsel } from '~shared/api/pdltjenester'
import { FalskIdentitetAlert } from '~shared/alerts/FalskIdentitetAlert'
import { fnrHarGyldigFormat } from '~utils/fnr'
import { mapResult, mapSuccess } from '~shared/api/apiUtils'
import Spinner from '~shared/Spinner'
import { formaterNavn } from '~shared/types/Person'
import { PersonSoekModal } from '~components/person/journalfoeringsoppgave/journalpost/modal/PersonSoekModal'
import { skjulFnr } from '~utils/sensitiveOpplysninger'

const formaterType = (type: BrukerIdType) => {
  switch (type) {
    case BrukerIdType.ORGNR:
      return 'Orgnr.'
    case BrukerIdType.AKTOERID:
      return 'Aktørid'
    case BrukerIdType.FNR:
      return 'Fødselsnummer'
  }
}

export const EndreBruker = ({
  bruker,
  oppdaterBruker,
}: {
  bruker?: Bruker
  oppdaterBruker: (bruker: Bruker) => void
}) => {
  const [initieltFnr, setInitieltFnr] = useState<string>()
  const [personResult, hentPerson, resetPerson] = useApiCall(hentPersonNavnOgFoedsel)

  const {
    register,
    formState: { errors },
    handleSubmit,
    watch,
    reset,
    setValue,
  } = useForm<Bruker>({ defaultValues: bruker })

  const [rediger, setRediger] = useState(false)

  const lagreEndring = (bruker: Bruker) => {
    oppdaterBruker({ ...bruker, type: BrukerIdType.FNR })
    setRediger(false)
  }

  const avbryt = () => {
    reset({ ...bruker })
    resetPerson()
    setRediger(false)
  }

  useEffect(() => {
    const id = watch((bruker) => {
      if (fnrHarGyldigFormat(bruker?.id)) {
        hentPerson(bruker.id!!)
      }
    })

    return () => id.unsubscribe()
  }, [watch])

  useEffect(() => {
    if (bruker?.id) {
      hentPerson(bruker.id, (result) => {
        setInitieltFnr(result.foedselsnummer)
      })
    }
  }, [bruker])

  return (
    <div>
      <Heading size="small" spacing>
        Bruker
      </Heading>
      {rediger ? (
        <Box background="neutral-soft" padding="space-16" borderColor="neutral-subtle" borderWidth="1" borderRadius="4">
          <VStack gap="space-32">
            <VStack gap="space-16">
              <TextField
                {...register('id', {
                  pattern: {
                    value: /[0-9]{11}/,
                    message: 'Fødselsnummer må bestå av 11 siffer',
                  },
                })}
                label="Fødselsnummer"
                error={errors?.id?.message}
                htmlSize={50}
              />

              {mapResult(personResult, {
                pending: <Spinner label="Søker etter person..." />,
                success: (person) => (
                  <>
                    <Alert variant="info" size="small">
                      {formaterNavn(person)}
                    </Alert>
                    <FalskIdentitetAlert erFalskIdentitet={person.erFalskIdentitet} />
                    {!!initieltFnr && person.foedselsnummer !== initieltFnr && (
                      <Alert variant="warning" size="small">
                        Du flytter nå journalposten til en annen bruker
                      </Alert>
                    )}
                  </>
                ),
                error: (error) => (
                  <Alert variant="error" size="small">
                    Kunne ikke hente person: {error.detail}
                  </Alert>
                ),
              })}
            </VStack>

            <VStack gap="space-16">
              <Label>Har du ikke fødselsnummeret?</Label>
              <PersonSoekModal
                velgPerson={({ id }) => {
                  setValue('id', id, { shouldDirty: true, shouldValidate: true })
                  setValue('type', BrukerIdType.FNR)
                }}
              />
            </VStack>
          </VStack>

          <HStack gap="space-16" justify="end">
            <Button variant="tertiary" onClick={avbryt} size="small">
              Avbryt
            </Button>

            <Button onClick={handleSubmit(lagreEndring)} size="small">
              Lagre
            </Button>
          </HStack>
        </Box>
      ) : (
        <>
          <InputFlexRow>
            <BodyShort as="div" spacing>
              {mapSuccess(personResult, (person) => formaterNavn(person))}

              {bruker?.id && (
                <CopyButton
                  copyText={bruker.id}
                  size="small"
                  text={
                    skjulFnr(bruker.id) +
                    (!!bruker?.type && bruker.type !== BrukerIdType.FNR ? ` (${formaterType(bruker.type)})` : '')
                  }
                />
              )}
            </BodyShort>

            <Button variant="secondary" size="small" onClick={() => setRediger(true)}>
              Endre
            </Button>
          </InputFlexRow>

          <br />

          {!bruker?.id && <Alert variant="warning">Bruker må være satt</Alert>}
        </>
      )}
    </div>
  )
}
