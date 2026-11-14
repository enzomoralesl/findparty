#!/bin/sh
# ----------------------------------------------------------------------------
# Maven Wrapper (modo "only-script"): baixa a distribuição do Maven definida em
# .mvn/wrapper/maven-wrapper.properties para ~/.m2/wrapper/dists na primeira
# execução e repassa todos os argumentos para ela.
#   Variáveis opcionais: MAVEN_USER_HOME (padrão ~/.m2), MVNW_VERBOSE=true
# ----------------------------------------------------------------------------
set -eu

BASEDIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd -P)
PROPS="$BASEDIR/.mvn/wrapper/maven-wrapper.properties"

[ -f "$PROPS" ] || { echo "mvnw: $PROPS não encontrado" >&2; exit 1; }

DIST_URL=$(sed -n 's/^distributionUrl=//p' "$PROPS" | tr -d '\r')
[ -n "$DIST_URL" ] || { echo "mvnw: distributionUrl ausente em $PROPS" >&2; exit 1; }

DIST_NAME=$(basename "$DIST_URL" -bin.zip)            # ex.: apache-maven-3.10.0
URL_HASH=$(printf '%s' "$DIST_URL" | cksum | cut -d' ' -f1)
MAVEN_USER_HOME=${MAVEN_USER_HOME:-"$HOME/.m2"}
DIST_DIR="$MAVEN_USER_HOME/wrapper/dists/$DIST_NAME/$URL_HASH"
MVN_BIN="$DIST_DIR/$DIST_NAME/bin/mvn"

verbose() {
  [ "${MVNW_VERBOSE:-false}" = "true" ] && echo "mvnw: $*" >&2 || true
}

if [ ! -x "$MVN_BIN" ]; then
  echo "mvnw: baixando $DIST_URL" >&2
  mkdir -p "$DIST_DIR"
  TMP_DIR=$(mktemp -d "${TMPDIR:-/tmp}/mvnw.XXXXXX")

  if command -v curl >/dev/null 2>&1; then
    curl -fsSL -o "$TMP_DIR/maven.zip" "$DIST_URL"
  elif command -v wget >/dev/null 2>&1; then
    wget -q -O "$TMP_DIR/maven.zip" "$DIST_URL"
  else
    echo "mvnw: é preciso curl ou wget para baixar o Maven" >&2
    rm -rf "$TMP_DIR"; exit 1
  fi

  if command -v unzip >/dev/null 2>&1; then
    unzip -q "$TMP_DIR/maven.zip" -d "$TMP_DIR/extracted"
  else
    echo "mvnw: é preciso unzip para extrair o Maven" >&2
    rm -rf "$TMP_DIR"; exit 1
  fi

  # move atômico: outra execução paralela pode ter terminado primeiro
  if [ ! -d "$DIST_DIR/$DIST_NAME" ]; then
    mv "$TMP_DIR/extracted/$DIST_NAME" "$DIST_DIR/" 2>/dev/null || true
  fi
  rm -rf "$TMP_DIR"
  chmod +x "$MVN_BIN" 2>/dev/null || true
fi

verbose "usando $MVN_BIN"
export MAVEN_PROJECTBASEDIR="$BASEDIR"
exec "$MVN_BIN" "$@"
