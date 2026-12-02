import { Search } from './Search'
import { ReleaseAlerts } from './ReleaseAlerts'
import { Box, Dropdown, HStack, InternalHeader, Spacer, Switch, Tag } from '@navikt/ds-react'
import { EyeSlashIcon, LeaveIcon } from '@navikt/aksel-icons'
import { useInnloggetSaksbehandler } from '~components/behandling/useInnloggetSaksbehandler'
import { AppSwitcher } from '~shared/header/AppSwitcher'
import {
  settSkjulSensitiveOpplysninger,
  SKJUL_SENSITIVE_OPPLYSNINGER_KEY,
  skalSkjuleSensitiveOpplysninger,
} from '~utils/sensitiveOpplysninger'
import { useEffect } from 'react'

export const HeaderBanner = () => {
  const innloggetSaksbehandler = useInnloggetSaksbehandler()

  const erDesember = new Date().getMonth() === 11

  const erPaaske = false

  const skjulerSensitiveOpplysninger = skalSkjuleSensitiveOpplysninger()

  useEffect(() => {
    // Andre faner må også lastes på nytt, ellers blir maskeringen blandet
    const lastPaaNyttVedEndring = (event: StorageEvent) => {
      if (event.key === SKJUL_SENSITIVE_OPPLYSNINGER_KEY) {
        window.location.reload()
      }
    }
    window.addEventListener('storage', lastPaaNyttVedEndring)
    return () => window.removeEventListener('storage', lastPaaNyttVedEndring)
  }, [])

  const endreSkjulSensitiveOpplysninger = (skjul: boolean) => {
    const bekreftet = window.confirm(
      'Alle åpne Gjenny-faner, også denne, lastes på nytt. Ulagrede endringer i fanene går tapt. Vil du fortsette?'
    )
    if (!bekreftet) return
    settSkjulSensitiveOpplysninger(skjul)
    // Laster siden på nytt så all visning bruker den nye innstillingen
    window.location.reload()
  }

  return (
    <InternalHeader data-theme="light">
      <InternalHeader.Title href="/">
        <HStack gap="space-16">
          {erPaaske && (
            <div>
              <img src="/paaskekylling.png" alt="Påskekylling" style={{ height: '1.75rem', width: '1.75rem' }} />
            </div>
          )}
          {erDesember && (
            <div>
              <img src="/Christmas_tree_02.png" alt="juletre" style={{ height: '1.5rem', width: '1.5rem' }} />
            </div>
          )}
          Gjenny
          {erPaaske && (
            <div>
              <img src="/paaskeegg.png" alt="Påskeegg" style={{ height: '1.75rem', width: '1.75rem' }} />
            </div>
          )}
          {erDesember && (
            <img
              style={{ position: 'absolute', top: '13px', left: '55px' }}
              src="/nisselue.png"
              alt="nisselue"
              height={20}
            />
          )}
        </HStack>
      </InternalHeader.Title>
      <Spacer />
      <Search />
      <AppSwitcher />
      <ReleaseAlerts />
      {skjulerSensitiveOpplysninger && (
        <HStack align="center" paddingInline="space-8">
          <Tag variant="strong" data-color="warning" size="small" icon={<EyeSlashIcon aria-hidden />}>
            Sensitive opplysninger skjult
          </Tag>
        </HStack>
      )}
      <Dropdown>
        <InternalHeader.UserButton
          data-theme="dark"
          as={Dropdown.Toggle}
          name={innloggetSaksbehandler.navn}
          description={innloggetSaksbehandler.ident}
        />
        <Dropdown.Menu placement="bottom-start" style={{ width: 'fit-content' }}>
          <Box paddingInline="space-8" paddingBlock="space-4">
            <Switch
              size="small"
              checked={skjulerSensitiveOpplysninger}
              onChange={(e) => endreSkjulSensitiveOpplysninger(e.target.checked)}
              description="Maskerer navn, fødselsnummer og adresser i skjermbildene. Gjelder ikke brev og dokumenter."
            >
              Skjul sensitive opplysninger
            </Switch>
          </Box>
          <Dropdown.Menu.Divider />
          <Dropdown.Menu.List>
            <Dropdown.Menu.List.Item as="a" href="/oauth2/logout">
              <LeaveIcon aria-hidden /> Logg ut
            </Dropdown.Menu.List.Item>
          </Dropdown.Menu.List>
        </Dropdown.Menu>
      </Dropdown>
    </InternalHeader>
  )
}
