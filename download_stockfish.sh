#!/bin/bash
# Download and extract Stockfish source for Android NDK compilation

set -e

STOCKFISH_VERSION="16.1"
STOCKFISH_URL="https://github.com/official-stockfish/Stockfish/archive/refs/tags/sf_${STOCKFISH_VERSION}.tar.gz"
TARGET_DIR="app/src/main/cpp/stockfish"

echo "Downloading Stockfish ${STOCKFISH_VERSION}..."
mkdir -p "${TARGET_DIR}"
cd "${TARGET_DIR}"

if [ ! -f "sf_${STOCKFISH_VERSION}.tar.gz" ]; then
    curl -L -o "sf_${STOCKFISH_VERSION}.tar.gz" "${STOCKFISH_URL}"
fi

echo "Extracting..."
tar -xzf "sf_${STOCKFISH_VERSION}.tar.gz" --strip-components=1

echo "Stockfish source ready at ${TARGET_DIR}"
echo "Source structure:"
ls -la src/