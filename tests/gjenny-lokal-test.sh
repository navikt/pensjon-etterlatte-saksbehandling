#!/usr/bin/env bash
# Kjøres med /bin/bash tests/gjenny-lokal-test.sh. Bruker bare syntetiske data.
# Mocker kalles indirekte av funksjonene i gjenny-lokal.
# shellcheck disable=SC2329

set -o pipefail
source "$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)/gjenny-lokal"

antall=0
feilet=0

lik() {
  [ "$1" = "$2" ] || feil "Forventet '$1', fikk '$2'."
}

skal_feile() {
  if ("$@") >/dev/null 2>&1; then
    feil "Forventet at $1 skulle feile."
  fi
}

test_miljoe_bevarer_verdier() {
  MILJOE=()
  miljoe_les_json '{"TOM":"","TEKST":"  verdi=med * mellomrom  ","FLERE_LINJER":"en\nto\n"}'
  lik "" "$(miljoe_hent TOM)"
  lik "  verdi=med * mellomrom  " "$(miljoe_hent TEKST)"
  lik $'en\nto\n.' "$(
    miljoe_hent FLERE_LINJER
    printf .
  )"
  miljoe_sett TEKST erstattet
  lik erstattet "$(miljoe_hent TEKST)"
  lik 3 "${#MILJOE[@]}"
  miljoe_fjern TEKST
  skal_feile miljoe_hent TEKST
}

test_ugyldig_miljoe_stoppes() {
  skal_feile miljoe_les_json '{"UGYLDIG-NAVN":"verdi"}'
  skal_feile miljoe_les_json '{"GYLDIG":"inneholder\u0000null"}'
  skal_feile miljoe_les_json '{"GYLDIG":42}'
}

kubectl_fixture() {
  case "$1 $2 $3" in
    "get deployment testapp")
      cat <<'JSON'
{"spec":{"template":{"spec":{"containers":[{
  "name":"testapp",
  "envFrom":[
    {"secretRef":{"name":"felles"}},
    {"configMapRef":{"name":"oppsett"}},
    {"prefix":"P_","secretRef":{"name":"felles"}},
    {"secretRef":{"name":"valgfri","optional":true}}
  ],
  "env":[
    {"name":"VERDI","valueFrom":{"secretKeyRef":{"name":"felles","key":"REKKEFOELGE"}}},
    {"name":"VERDI","value":"eksplisitt"},
    {"name":"FRA_CONFIGMAP","valueFrom":{"configMapKeyRef":{"name":"oppsett","key":"REKKEFOELGE"}}},
    {"name":"FLERE_LINJER","valueFrom":{"secretKeyRef":{"name":"felles","key":"LINJER"}}},
    {"name":"MANGLER","valueFrom":{"secretKeyRef":{"name":"felles","key":"finnes-ikke","optional":true}}},
    {"name":"NAIS_POD_IP","valueFrom":{"fieldRef":{"fieldPath":"status.podIP"}}},
    {"name":"NAIS_CLUSTER_NAME","value":"dev-gcp"}
  ]
}]}}}}
JSON
      ;;
    "get secret felles")
      printf '%s' '{"data":{"REKKEFOELGE":"c2VjcmV0","LINJER":"ZW4KdG8K"}}'
      ;;
    "get configmap oppsett")
      printf '%s' '{"data":{"REKKEFOELGE":"configmap"}}'
      ;;
    "get secret valgfri")
      lik --ignore-not-found=true "$4"
      ;;
    *) return 1 ;;
  esac
}

test_kubernetes_rekkefoelge_og_referanser() {
  kubectl_dev() { kubectl_fixture "$@"; }
  hent_miljoe_fra_dev testapp
  lik configmap "$(miljoe_hent REKKEFOELGE)"
  lik secret "$(miljoe_hent P_REKKEFOELGE)"
  lik eksplisitt "$(miljoe_hent VERDI)"
  lik configmap "$(miljoe_hent FRA_CONFIGMAP)"
  lik $'en\nto\n.' "$(
    miljoe_hent FLERE_LINJER
    printf .
  )"
  skal_feile miljoe_hent MANGLER
  skal_feile miljoe_hent NAIS_POD_IP
}

test_api_og_dekodingsfeil_stoppes() {
  kubectl_dev() {
    printf '%s' '{"data":{"TOKEN":"dmVyZGk="}}'
    return 1
  }
  skal_feile les_inn_ressurs secret felles
  skal_feile les_inn_ressurs secret felles "" "" "" true

  kubectl_dev() { printf '%s' '{"data":{"TOKEN":"ikke base64!"}}'; }
  skal_feile les_inn_ressurs secret felles

  kubectl_dev() { printf '%s' '{"data":{}}'; }
  skal_feile les_inn_ressurs secret felles "" MANGLER TOKEN
  les_inn_ressurs secret felles "" MANGLER TOKEN true

  kubectl_dev() { return 0; }
  skal_feile les_inn_ressurs secret felles
  les_inn_ressurs secret felles "" "" "" true
}

test_feil_cluster_stoppes() {
  kubectl_dev() {
    kubectl_fixture "$@" | sed 's/"dev-gcp"/"prod-gcp"/'
  }
  skal_feile hent_miljoe_fra_dev testapp
}

test_prod_sperre() {
  MILJOE=("AZURE_APP_TENANT_ID=$DEV_AZURE_TENANT_ID" "DB_HOST=localhost")
  vakt_mot_prod testapp
  miljoe_sett API_SCOPE api://prod-gcp.etterlatte.testapp/.default
  skal_feile vakt_mot_prod testapp
  miljoe_sett API_SCOPE api://prod-fss.etterlatte.testapp/.default
  skal_feile vakt_mot_prod testapp
  miljoe_fjern API_SCOPE
  miljoe_sett AZURE_APP_TENANT_ID feil-tenant
  skal_feile vakt_mot_prod testapp
  miljoe_sett AZURE_APP_TENANT_ID "$DEV_AZURE_TENANT_ID"
  miljoe_sett DB_HOST ekstern-database
  skal_feile vakt_mot_prod testapp
}

test_arvet_konfigurasjon_fjernes() {
  export NAIS_CLUSTER_NAME=dev-gcp
  export JAVA_TOOL_OPTIONS=arvet
  export _JAVA_OPTIONS=arvet
  export GJENNY_TEST_ARVET=arvet
  MILJOE=("DB_HOST=localhost" "GJENNY_TEST_LOKAL=lokal")
  eksporter_miljoe
  lik "" "${NAIS_CLUSTER_NAME:-}"
  lik "" "${JAVA_TOOL_OPTIONS:-}"
  lik "" "${_JAVA_OPTIONS:-}"
  lik "" "${GJENNY_TEST_ARVET:-}"
  lik localhost "$DB_HOST"
  lik lokal "$GJENNY_TEST_LOKAL"
  [ -n "$PATH" ] && [ -n "$HOME" ] || feil "PATH og HOME må beholdes."
}

test_ui_override_inneholder_ikke_secrets() {
  MILJOE=("AZURE_APP_CLIENT_ID=syntetisk-client-id" "AZURE_APP_JWK=syntetisk-secret")
  lag_ui_compose_override
  case "$UI_COMPOSE_OVERRIDE" in
    *syntetisk*) feil "Override-filen må bare inneholde miljøvariabelnavn." ;;
  esac
  case "$UI_COMPOSE_OVERRIDE" in
    *"env_file: !reset []"*"AZURE_APP_JWK"*) ;;
    *) feil "UI må hente miljøvariabler uten env-filer." ;;
  esac
}

klon_fixture() {
  local modus="$1"
  trap 'rydd_opp >/dev/null 2>&1' EXIT
  lokal_verdi() { printf database; }
  gcloud() { printf test@example.invalid; }
  krev_ledig_port() { :; }
  nais() {
    printf '%s\n' "$*" >&2
    exec sleep 120
  }
  psql() { return 0; }
  pg_dump() {
    printf 'syntetisk dump'
    [ "$modus" != dumpfeil ]
  }
  compose_db() {
    printf '%s\n' "$*" >&2
    case "$*" in
      *pg_restore*)
        cat >/dev/null
        [ "$modus" != restorefeil ]
        ;;
      *) return 0 ;;
    esac
  }
  klon_dev_db testapp
}

test_kloning_byttes_bare_etter_suksess() {
  local modus utdata
  for modus in dumpfeil restorefeil; do
    if utdata="$(klon_fixture "$modus" 2>&1)"; then
      feil "Kloning må stoppe ved $modus."
    fi
    case "$utdata" in
      *"DROP DATABASE postgres WITH (FORCE)"*) feil "Eksisterende database ble slettet ved $modus." ;;
    esac
  done
  utdata="$(klon_fixture ok 2>&1)" || feil "Kloning skulle lykkes."
  case "$utdata" in
    *"ALTER DATABASE gjenny_lokal_klone RENAME TO postgres"*) ;;
    *) feil "Databasen ble ikke byttet etter vellykket kloning." ;;
  esac
}

test_ugyldig_port_stoppes() {
  skal_feile krev_ledig_port 0
  skal_feile krev_ledig_port 65536
  skal_feile krev_ledig_port ugyldig
}

test_ugyldige_valg_stoppes() {
  skal_feile main --kun-ui --uten-ui
  skal_feile main --kun-ui --klon-db
  skal_feile main --kun-ui etterlatte-behandling
  skal_feile main --uten-ui ../etterlatte-behandling
  krev_kommando() { :; }
  velg_apper_med_fzf() { :; }
  skal_feile main --klon-db
}

for test in \
  test_miljoe_bevarer_verdier \
  test_ugyldig_miljoe_stoppes \
  test_kubernetes_rekkefoelge_og_referanser \
  test_api_og_dekodingsfeil_stoppes \
  test_feil_cluster_stoppes \
  test_prod_sperre \
  test_arvet_konfigurasjon_fjernes \
  test_ui_override_inneholder_ikke_secrets \
  test_kloning_byttes_bare_etter_suksess \
  test_ugyldig_port_stoppes \
  test_ugyldige_valg_stoppes; do
  antall=$((antall + 1))
  if ("$test"); then
    printf 'OK: %s\n' "$test"
  else
    feilet=$((feilet + 1))
    printf 'FEILET: %s\n' "$test" >&2
  fi
done

printf '%s tester, %s feil\n' "$antall" "$feilet"
[ "$feilet" -eq 0 ]
